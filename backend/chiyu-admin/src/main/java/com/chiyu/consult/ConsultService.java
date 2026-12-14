package com.chiyu.consult;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ConsultMessage;
import com.chiyu.domain.ConsultSession;
import com.chiyu.domain.PatientReferral;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.dto.ConsultCommands.ConvertCommand;
import com.chiyu.dto.ConsultCommands.ReferralCommand;
import com.chiyu.dto.ConsultCommands.ReferralStatusCommand;
import com.chiyu.dto.ConsultCommands.SessionCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ConsultMessageMapper;
import com.chiyu.repository.ConsultSessionMapper;
import com.chiyu.repository.PatientReferralMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 咨询与转介（迁移自「智齿云」online_consults / patient_messages / consult_notes /
 * patients.referrer_id / patient_referrals）。
 * <p>
 * 链路原则：
 * <ul>
 *   <li>咨询必须能一路走到「到店」——转化时按手机号自动匹配档案，没有就当场建档，
 *       而不是只把状态改成已转化留下空链路；</li>
 *   <li>转介成交自动给介绍人发积分，发不出去（未关联小程序、营销未开）不吞掉，
 *       置为待发放并写明原因，人工补齐后可一键重试；</li>
 *   <li>所有状态推进严格限制在合法转移内，已结束的记录不能反复改写。</li>
 * </ul>
 */
@Service
public class ConsultService {

    private static final Set<String> CHANNELS = Set.of("WECHAT", "WEB", "PHONE", "INAPP");

    private static final Set<String> SESSION_STATUS = Set.of("NEW", "CLAIMED", "CONVERTED", "CLOSED", "INVALID");

    private static final Set<String> SESSION_ACTIVE = Set.of("NEW", "CLAIMED");

    private static final Set<String> REFERRAL_TYPES = Set.of("NEW", "BRANCH");

    private static final Set<String> REFERRAL_STATUS = Set.of("PENDING", "ARRIVED", "CONVERTED", "EXPIRED", "CANCELLED");

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final int MAX_LIST = 200;

    private final ConsultSessionMapper sessionMapper;
    private final ConsultMessageMapper messageMapper;
    private final PatientReferralMapper referralMapper;
    private final ClinicPatientMapper patientMapper;
    private final ClinicPatientService patientService;
    private final ReferralRewardService rewardService;

    public ConsultService(ConsultSessionMapper sessionMapper, ConsultMessageMapper messageMapper,
                          PatientReferralMapper referralMapper, ClinicPatientMapper patientMapper,
                          ClinicPatientService patientService, ReferralRewardService rewardService) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.referralMapper = referralMapper;
        this.patientMapper = patientMapper;
        this.patientService = patientService;
        this.rewardService = rewardService;
    }

    // ------------------------------------------------------------------ 总览

    /**
     * 待办口径：
     * newCount+claimedCount 是客服今天真正要处理的；convertedThisMonth 用来看转化效果；
     * referral 的 rewardPending 提示还有奖励没发出去。
     */
    public record ConsultStats(long newCount, long claimedCount, long convertedThisMonth,
                               long todayNew, long closedCount, long totalSessions,
                               long referralPending, long referralArrived, long referralConvertedThisMonth,
                               long rewardPending) {
    }

    public ConsultStats stats() {
        Long tenantId = TenantContext.require();
        LocalDateTime monthStart = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();

        long news = countSession(tenantId, "NEW");
        long claimed = countSession(tenantId, "CLAIMED");
        long converted = sessionMapper.selectCount(new LambdaQueryWrapper<ConsultSession>()
                .eq(ConsultSession::getTenantId, tenantId)
                .eq(ConsultSession::getStatus, "CONVERTED")
                .ge(ConsultSession::getConvertedAt, monthStart));
        long todayNew = sessionMapper.selectCount(new LambdaQueryWrapper<ConsultSession>()
                .eq(ConsultSession::getTenantId, tenantId)
                .ge(ConsultSession::getCreatedAt, todayStart));
        long closed = countSession(tenantId, "CLOSED");
        long total = sessionMapper.selectCount(new LambdaQueryWrapper<ConsultSession>()
                .eq(ConsultSession::getTenantId, tenantId));

        long pending = countReferral(tenantId, "PENDING");
        long arrived = countReferral(tenantId, "ARRIVED");
        long refConverted = referralMapper.selectCount(new LambdaQueryWrapper<PatientReferral>()
                .eq(PatientReferral::getTenantId, tenantId)
                .eq(PatientReferral::getStatus, "CONVERTED")
                .ge(PatientReferral::getUpdatedAt, monthStart));
        long rewardPending = referralMapper.selectCount(new LambdaQueryWrapper<PatientReferral>()
                .eq(PatientReferral::getTenantId, tenantId)
                .eq(PatientReferral::getRewardStatus, "PENDING"));

        return new ConsultStats(news, claimed, converted, todayNew, closed, total,
                pending, arrived, refConverted, rewardPending);
    }

    private long countSession(Long tenantId, String status) {
        return sessionMapper.selectCount(new LambdaQueryWrapper<ConsultSession>()
                .eq(ConsultSession::getTenantId, tenantId)
                .eq(ConsultSession::getStatus, status));
    }

    private long countReferral(Long tenantId, String status) {
        return referralMapper.selectCount(new LambdaQueryWrapper<PatientReferral>()
                .eq(PatientReferral::getTenantId, tenantId)
                .eq(PatientReferral::getStatus, status));
    }

    // ------------------------------------------------------------------ 咨询会话

    public List<ConsultSession> sessions(String status, String keyword) {
        Long tenantId = TenantContext.require();
        String st = status == null || status.isBlank() ? null : normalizeStatus(status);
        String kw = trimToNull(keyword);
        LambdaQueryWrapper<ConsultSession> w = new LambdaQueryWrapper<ConsultSession>()
                .eq(ConsultSession::getTenantId, tenantId);
        if (st != null) {
            w.eq(ConsultSession::getStatus, st);
        }
        if (kw != null) {
            w.and(q -> q.like(ConsultSession::getPatientName, kw)
                    .or().like(ConsultSession::getPhone, kw)
                    .or().like(ConsultSession::getContent, kw)
                    .or().like(ConsultSession::getIntentItem, kw));
        }
        w.orderByAsc(ConsultSession::getStatus)
                .orderByDesc(ConsultSession::getCreatedAt)
                .last("LIMIT " + MAX_LIST);
        return sessionMapper.selectList(w);
    }

    public List<ConsultMessage> messages(Long sessionId) {
        ConsultSession session = requireSession(sessionId);
        return messageMapper.selectList(new LambdaQueryWrapper<ConsultMessage>()
                .eq(ConsultMessage::getTenantId, session.getTenantId())
                .eq(ConsultMessage::getSessionId, session.getId())
                .orderByAsc(ConsultMessage::getCreatedAt)
                .orderByAsc(ConsultMessage::getId));
    }

    @Transactional
    public ConsultSession createSession(SessionCommand cmd, String operator) {
        if (cmd == null) {
            throw new BizException(400, "缺少咨询内容");
        }
        String content = requireText(cmd.content(), "咨询内容", 1000);
        String channel = cmd.channel() == null || cmd.channel().isBlank()
                ? "WEB" : cmd.channel().trim().toUpperCase(Locale.ROOT);
        if (!CHANNELS.contains(channel)) {
            throw new BizException(400, "咨询渠道不合法");
        }
        Long tenantId = TenantContext.require();
        ClinicPatient patient = cmd.patientId() == null ? null : requirePatient(cmd.patientId());
        String name = trimToNull(cmd.patientName());
        String phone = trimToNull(cmd.phone());
        if (patient != null) {
            name = patient.getName();
            phone = patient.getPhone();
        }
        if (name == null) {
            name = "未留名咨询";
        }

        ConsultSession s = new ConsultSession();
        s.setTenantId(tenantId);
        s.setSessionNo(nextNo("CS"));
        s.setPatientId(patient == null ? null : patient.getId());
        s.setPatientName(name);
        s.setPhone(phone);
        s.setChannel(channel);
        s.setSource(trimToNull(cmd.source()));
        s.setIntentItem(trimToNull(cmd.intentItem()));
        s.setContent(content);
        s.setStatus("NEW");
        s.setRemark(trimToNull(cmd.remark()));
        s.setCreatedBy(operator);
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.insert(s);

        ConsultMessage first = new ConsultMessage();
        first.setTenantId(tenantId);
        first.setSessionId(s.getId());
        first.setSenderRole("PATIENT");
        first.setContent(content);
        first.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(first);
        return s;
    }

    /** 接待：NEW → CLAIMED。已结束的会话不能再接待。 */
    @Transactional
    public ConsultSession claim(Long id, String operator) {
        ConsultSession s = requireSession(id);
        if (!SESSION_ACTIVE.contains(s.getStatus())) {
            throw new BizException(400, "该咨询已结束（" + statusText(s.getStatus()) + "），无法接待");
        }
        s.setStatus("CLAIMED");
        s.setAssignedTo(operator);
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        addSystemMessage(s, "接待人：" + operator);
        return s;
    }

    /** 回复：首次回复同时完成「接待」，并记录首响时间用于考核。 */
    @Transactional
    public ConsultSession reply(Long id, String content, String operator) {
        ConsultSession s = requireSession(id);
        if (!SESSION_ACTIVE.contains(s.getStatus())) {
            throw new BizException(400, "该咨询已结束，不能再回复");
        }
        String text = requireText(content, "回复内容", 1000);
        if ("NEW".equals(s.getStatus())) {
            s.setStatus("CLAIMED");
            s.setAssignedTo(operator);
        }
        if (s.getFirstReplyAt() == null) {
            s.setFirstReplyAt(LocalDateTime.now());
        }
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);

        ConsultMessage m = new ConsultMessage();
        m.setTenantId(s.getTenantId());
        m.setSessionId(s.getId());
        m.setSenderRole("STAFF");
        m.setContent(text);
        m.setCreatedBy(operator);
        m.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(m);
        return s;
    }

    /**
     * 转化到店：优先用指定档案，其次按手机号匹配，最后当场建档。
     * 这样「在线咨询」不会停在状态字段上，一定能落到一份真实档案。
     */
    @Transactional
    public ConsultSession convert(Long id, ConvertCommand cmd, String operator) {
        ConsultSession s = requireSession(id);
        if (!SESSION_ACTIVE.contains(s.getStatus())) {
            throw new BizException(400, "该咨询已结束，不能重复转化");
        }
        ClinicPatient patient = null;
        if (cmd != null && cmd.patientId() != null) {
            patient = requirePatient(cmd.patientId());
        } else {
            patient = findByPhone(s.getPhone());
            if (patient == null) {
                if (s.getPhone() == null) {
                    throw new BizException(400, "该咨询没有手机号，请先选择患者档案再转化");
                }
                patient = createFromSession(s, operator);
            }
        }
        s.setStatus("CONVERTED");
        s.setConvertedPatientId(patient.getId());
        s.setConvertedAt(LocalDateTime.now());
        if (cmd != null && trimToNull(cmd.remark()) != null) {
            s.setRemark(appendRemark(s.getRemark(), cmd.remark()));
        }
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        addSystemMessage(s, "已转为到店档案：" + patient.getName() + "（" + patient.getChartNo() + "）");
        return s;
    }

    private ClinicPatient createFromSession(ConsultSession s, String operator) {
        String name = s.getPatientName() == null || s.getPatientName().isBlank()
                ? "咨询患者" : s.getPatientName();
        try {
            return patientService.create(new PatientCommand(null, name, s.getPhone(), null, null,
                    null, null, null, null, null, "在线咨询", null, null, "成人",
                    "来自在线咨询 " + s.getSessionNo()));
        } catch (BizException e) {
            // 建档瞬间被其他人抢先建了同号档案：回查一次，能复用就复用
            ClinicPatient again = findByPhone(s.getPhone());
            if (again != null) {
                return again;
            }
            throw e;
        }
    }

    /** 关闭：已答复但没有到店的咨询，需要写明结论。 */
    @Transactional
    public ConsultSession close(Long id, String remark, String operator) {
        ConsultSession s = requireSession(id);
        if (!SESSION_ACTIVE.contains(s.getStatus())) {
            throw new BizException(400, "该咨询已结束，无需关闭");
        }
        s.setStatus("CLOSED");
        if (trimToNull(remark) != null) {
            s.setRemark(appendRemark(s.getRemark(), remark));
        }
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        addSystemMessage(s, trimToNull(remark) == null ? "咨询已关闭" : "咨询已关闭：" + remark);
        return s;
    }

    /** 无效咨询：广告、骚扰、重复提交。 */
    @Transactional
    public ConsultSession invalid(Long id, String remark, String operator) {
        ConsultSession s = requireSession(id);
        if (!SESSION_ACTIVE.contains(s.getStatus())) {
            throw new BizException(400, "该咨询已结束，不能再标记无效");
        }
        s.setStatus("INVALID");
        s.setRemark(appendRemark(s.getRemark(), trimToNull(remark) == null ? "无效咨询" : remark));
        s.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(s);
        addSystemMessage(s, "已标记为无效：" + (trimToNull(remark) == null ? "无有效诉求" : remark));
        return s;
    }

    private void addSystemMessage(ConsultSession s, String content) {
        ConsultMessage m = new ConsultMessage();
        m.setTenantId(s.getTenantId());
        m.setSessionId(s.getId());
        m.setSenderRole("SYSTEM");
        m.setContent(content);
        m.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(m);
    }

    private ConsultSession requireSession(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少咨询 ID");
        }
        ConsultSession s = sessionMapper.selectById(id);
        if (s == null || !TenantContext.require().equals(s.getTenantId())) {
            throw new BizException(404, "咨询记录不存在");
        }
        return s;
    }

    private String normalizeStatus(String status) {
        String st = status.trim().toUpperCase(Locale.ROOT);
        if (!SESSION_STATUS.contains(st)) {
            throw new BizException(400, "咨询状态不合法：" + status);
        }
        return st;
    }

    private String statusText(String status) {
        return switch (status) {
            case "NEW" -> "待接待";
            case "CLAIMED" -> "接待中";
            case "CONVERTED" -> "已转化";
            case "CLOSED" -> "已关闭";
            case "INVALID" -> "无效";
            default -> status;
        };
    }

    // ------------------------------------------------------------------ 转介

    public List<PatientReferral> referrals(String status, String keyword) {
        Long tenantId = TenantContext.require();
        String st = status == null || status.isBlank() ? null : normalizeReferralStatus(status);
        String kw = trimToNull(keyword);
        LambdaQueryWrapper<PatientReferral> w = new LambdaQueryWrapper<PatientReferral>()
                .eq(PatientReferral::getTenantId, tenantId);
        if (st != null) {
            w.eq(PatientReferral::getStatus, st);
        }
        if (kw != null) {
            w.and(q -> q.like(PatientReferral::getReferredName, kw)
                    .or().like(PatientReferral::getReferredPhone, kw)
                    .or().like(PatientReferral::getReferrerName, kw)
                    .or().like(PatientReferral::getReferrerPhone, kw));
        }
        w.orderByAsc(PatientReferral::getStatus)
                .orderByDesc(PatientReferral::getCreatedAt)
                .last("LIMIT " + MAX_LIST);
        return referralMapper.selectList(w);
    }

    @Transactional
    public PatientReferral createReferral(ReferralCommand cmd, String operator) {
        if (cmd == null) {
            throw new BizException(400, "缺少转介信息");
        }
        String referredName = requireText(cmd.referredName(), "被介绍人姓名", 64);
        String phone = trimToNull(cmd.referredPhone());
        if (phone != null && phone.length() > 32) {
            throw new BizException(400, "手机号格式过长");
        }
        String type = cmd.referralType() == null || cmd.referralType().isBlank()
                ? "NEW" : cmd.referralType().trim().toUpperCase(Locale.ROOT);
        if (!REFERRAL_TYPES.contains(type)) {
            throw new BizException(400, "转介类型不合法");
        }
        int reward = cmd.rewardPoints() == null ? 0 : cmd.rewardPoints();
        if (reward < 0 || reward > 100000) {
            throw new BizException(400, "奖励积分需在 0~100000 之间");
        }

        Long tenantId = TenantContext.require();
        ClinicPatient referrer = null;
        if (cmd.referrerPatientId() != null) {
            referrer = requirePatient(cmd.referrerPatientId());
        } else {
            referrer = findByPhone(cmd.referrerPhone());
        }

        PatientReferral r = new PatientReferral();
        r.setTenantId(tenantId);
        r.setReferralNo(nextNo("RF"));
        r.setReferralType(type);
        r.setReferrerPatientId(referrer == null ? null : referrer.getId());
        r.setReferrerName(trimToNull(cmd.referrerName()) != null ? cmd.referrerName()
                : (referrer == null ? null : referrer.getName()));
        r.setReferrerPhone(trimToNull(cmd.referrerPhone()) != null ? cmd.referrerPhone()
                : (referrer == null ? null : referrer.getPhone()));
        r.setReferredName(referredName);
        r.setReferredPhone(phone);
        ClinicPatient referred = findByPhone(phone);
        r.setReferredPatientId(referred == null ? null : referred.getId());
        r.setStatus("PENDING");
        r.setRewardPoints(reward);
        r.setRewardStatus("NONE");
        r.setRemark(trimToNull(cmd.remark()));
        r.setCreatedBy(operator);
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        referralMapper.insert(r);
        return r;
    }

    /** 推进转介状态；成交时自动发放奖励积分，发不出去则置为待发放。 */
    @Transactional
    public PatientReferral updateReferral(Long id, ReferralStatusCommand cmd, String operator) {
        if (cmd == null || cmd.status() == null || cmd.status().isBlank()) {
            throw new BizException(400, "缺少目标状态");
        }
        PatientReferral r = requireReferral(id);
        String target = normalizeReferralStatus(cmd.status());
        if (!canTransit(r.getStatus(), target)) {
            throw new BizException(400, "转介状态不能从「" + referralText(r.getStatus())
                    + "」改为「" + referralText(target) + "」");
        }

        if (cmd.referredPatientId() != null) {
            ClinicPatient p = requirePatient(cmd.referredPatientId());
            r.setReferredPatientId(p.getId());
        } else if (r.getReferredPatientId() == null) {
            ClinicPatient match = findByPhone(r.getReferredPhone());
            if (match != null) {
                r.setReferredPatientId(match.getId());
            }
        }
        if (cmd.rewardPoints() != null) {
            if (cmd.rewardPoints() < 0 || cmd.rewardPoints() > 100000) {
                throw new BizException(400, "奖励积分需在 0~100000 之间");
            }
            if (!"GRANTED".equals(r.getRewardStatus())) {
                r.setRewardPoints(cmd.rewardPoints());
            }
        }
        r.setStatus(target);
        if (trimToNull(cmd.remark()) != null) {
            r.setRemark(appendRemark(r.getRemark(), cmd.remark()));
        }
        if ("CONVERTED".equals(target)) {
            grantReward(r, operator);
        }
        r.setUpdatedAt(LocalDateTime.now());
        referralMapper.updateById(r);
        return r;
    }

    /** 待发放的奖励在人工补齐（如关联小程序）后重试发放。 */
    @Transactional
    public PatientReferral retryReward(Long id, String operator) {
        PatientReferral r = requireReferral(id);
        if (!"CONVERTED".equals(r.getStatus())) {
            throw new BizException(400, "只有已成交的转介才需要发放奖励");
        }
        if ("GRANTED".equals(r.getRewardStatus())) {
            throw new BizException(400, "该奖励已经发放过");
        }
        if (r.getRewardPoints() == null || r.getRewardPoints() <= 0) {
            throw new BizException(400, "该转介没有设置奖励积分");
        }
        grantReward(r, operator);
        r.setUpdatedAt(LocalDateTime.now());
        referralMapper.updateById(r);
        return r;
    }

    private void grantReward(PatientReferral r, String operator) {
        int points = r.getRewardPoints() == null ? 0 : r.getRewardPoints();
        if (points <= 0) {
            r.setRewardStatus("NONE");
            r.setRewardRemark("未设置奖励积分");
            return;
        }
        if (r.getReferrerPatientId() == null) {
            r.setRewardStatus("PENDING");
            r.setRewardRemark("介绍人未建档，暂时无法自动发积分");
            return;
        }
        try {
            rewardService.grant(r.getReferrerPatientId(), points,
                    "转介成交奖励：" + r.getReferredName());
            r.setRewardStatus("GRANTED");
            r.setRewardGrantedAt(LocalDateTime.now());
            r.setRewardRemark("已发放 " + points + " 积分" + (operator == null ? "" : "（" + operator + "）"));
        } catch (RuntimeException e) {
            r.setRewardStatus("PENDING");
            r.setRewardRemark("自动发放失败：" + e.getMessage());
        }
    }

    private boolean canTransit(String from, String to) {
        if (from == null) {
            return false;
        }
        return switch (from) {
            case "PENDING" -> Set.of("ARRIVED", "CONVERTED", "EXPIRED", "CANCELLED").contains(to);
            case "ARRIVED" -> Set.of("CONVERTED", "EXPIRED", "CANCELLED").contains(to);
            default -> false;
        };
    }

    private PatientReferral requireReferral(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少转介 ID");
        }
        PatientReferral r = referralMapper.selectById(id);
        if (r == null || !TenantContext.require().equals(r.getTenantId())) {
            throw new BizException(404, "转介记录不存在");
        }
        return r;
    }

    private String normalizeReferralStatus(String status) {
        String st = status.trim().toUpperCase(Locale.ROOT);
        if (!REFERRAL_STATUS.contains(st)) {
            throw new BizException(400, "转介状态不合法：" + status);
        }
        return st;
    }

    private String referralText(String status) {
        return switch (status) {
            case "PENDING" -> "待跟进";
            case "ARRIVED" -> "已到店";
            case "CONVERTED" -> "已成交";
            case "EXPIRED" -> "已过期";
            case "CANCELLED" -> "已取消";
            default -> status;
        };
    }

    // ------------------------------------------------------------------ 公共

    private ClinicPatient requirePatient(Long id) {
        ClinicPatient p = patientMapper.selectById(id);
        if (p == null || !TenantContext.require().equals(p.getTenantId())
                || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已删除");
        }
        return p;
    }

    private ClinicPatient findByPhone(String phone) {
        String p = trimToNull(phone);
        if (p == null) {
            return null;
        }
        return patientMapper.selectOne(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getTenantId, TenantContext.require())
                .eq(ClinicPatient::getPhone, p)
                .eq(ClinicPatient::getDeleted, 0)
                .isNull(ClinicPatient::getMergedInto)
                .last("LIMIT 1"));
    }

    private String nextNo(String prefix) {
        return prefix + LocalDateTime.now().format(NO_FMT)
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
    }

    private String requireText(String value, String label, int max) {
        String v = trimToNull(value);
        if (v == null) {
            throw new BizException(400, "请填写" + label);
        }
        if (v.length() > max) {
            throw new BizException(400, label + "不能超过 " + max + " 字");
        }
        return v;
    }

    private String trimToNull(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }

    private String appendRemark(String old, String add) {
        String a = trimToNull(add);
        if (a == null) {
            return old;
        }
        if (old == null || old.isBlank()) {
            return a.length() > 255 ? a.substring(0, 255) : a;
        }
        String merged = old + "；" + a;
        return merged.length() > 255 ? merged.substring(0, 255) : merged;
    }
}
