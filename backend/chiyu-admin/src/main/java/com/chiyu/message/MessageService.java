package com.chiyu.message;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.MessageRecord;
import com.chiyu.domain.MessageTemplate;
import com.chiyu.dto.MessageCommands.SendCommand;
import com.chiyu.dto.MessageCommands.TemplateCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.MessageRecordMapper;
import com.chiyu.repository.MessageTemplateMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 消息触达：模板、群发、记录与重发。
 * <p>
 * 由「智齿云」短信/微信/站内信模块改造。源系统直接把「调用成功」当「已送达」，
 * 这里把投递结果与原因分开记录：没有手机号、未接网关都会如实写 remark，
 * 列表上能看出「这条到底发出去没有」，而不是全绿 letting 前台误判。
 */
@Service
public class MessageService {

    private static final Logger log = LoggerFactory.getLogger(MessageService.class);

    private static final Set<String> CHANNELS = Set.of("SMS", "WECHAT", "INAPP");
    private static final Set<String> SCENES = Set.of("APPOINT_REMIND", "RECALL", "PAYMENT",
            "BIRTHDAY", "FOLLOWUP", "CUSTOM");
    private static final Set<String> STATUSES = Set.of("PENDING", "SENT", "FAILED", "READ");

    private static final int MAX_RECIPIENTS = 200;
    private static final int MAX_LIST = 300;

    private static final String MOCK_NOTE = "模拟发送：未接入短信/微信网关，仅登记未真实下发";

    /** 内置模板：按门店首次进入时初始化，门店可改文案（内置项不可删） */
    private static final List<String[]> BUILTINS = List.of(
            new String[]{"APPOINT_REMIND", "SMS", "预约提醒",
                    "{patient}您好，您在{date}有就诊预约，请提前 10 分钟到店；如需改约请联系前台。"},
            new String[]{"APPOINT_REMIND", "WECHAT", "预约提醒",
                    "{patient}您好，您预约的{date}就诊已确认，到店后请出示本消息。"},
            new String[]{"RECALL", "SMS", "复查提醒",
                    "{patient}您好，距离上次治疗已到复查时间，建议近期返院检查，回复本消息可预约。"},
            new String[]{"PAYMENT", "SMS", "收费通知",
                    "{patient}您好，本次治疗费用已结算，感谢信任，如有疑问请联系前台。"},
            new String[]{"BIRTHDAY", "SMS", "生日关怀",
                    "{patient}您好，祝您生日快乐！本月到店可享洁牙专属优惠，欢迎预约。"},
            new String[]{"FOLLOWUP", "SMS", "术后随访",
                    "{patient}您好，治疗后请注意口腔清洁与饮食，若出现明显肿痛请及时联系我们。"},
            new String[]{"CUSTOM", "INAPP", "站内通知",
                    "{patient}您好，这里是一条来自门诊的站内通知。"});

    private static final DateTimeFormatter BATCH_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final MessageTemplateMapper templateMapper;
    private final MessageRecordMapper recordMapper;
    private final ClinicPatientMapper patientMapper;

    public MessageService(MessageTemplateMapper templateMapper, MessageRecordMapper recordMapper,
                          ClinicPatientMapper patientMapper) {
        this.templateMapper = templateMapper;
        this.recordMapper = recordMapper;
        this.patientMapper = patientMapper;
    }

    public record MessageStats(long monthSent, long monthFailed, long pending, long todayCount,
                               long inappUnread) {
    }

    // ---------------------------------------------------------------- 模板

    public List<MessageTemplate> templates() {
        ensureTemplates();
        return templateMapper.selectList(new LambdaQueryWrapper<MessageTemplate>()
                .eq(MessageTemplate::getStatus, 1)
                .orderByAsc(MessageTemplate::getScene)
                .orderByAsc(MessageTemplate::getChannel));
    }

    private void ensureTemplates() {
        List<MessageTemplate> existing = templateMapper.selectList(new LambdaQueryWrapper<>());
        Set<String> keys = existing.stream()
                .map(t -> t.getScene() + "|" + t.getChannel()).collect(Collectors.toSet());
        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        for (String[] row : BUILTINS) {
            if (keys.contains(row[0] + "|" + row[1])) {
                continue;
            }
            MessageTemplate t = new MessageTemplate();
            t.setTenantId(tenantId);
            t.setScene(row[0]);
            t.setChannel(row[1]);
            t.setTitle(row[2]);
            t.setContent(row[3]);
            t.setBuiltin(1);
            t.setStatus(1);
            t.setCreatedAt(now);
            t.setUpdatedAt(now);
            try {
                templateMapper.insert(t);
            } catch (DuplicateKeyException ignore) {
                // 并发初始化，另一请求已插入
            }
        }
    }

    @Transactional
    public MessageTemplate addTemplate(TemplateCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少模板内容");
        }
        String scene = normalize(SCENES, cmd.scene(), "模板场景");
        String channel = normalize(CHANNELS, cmd.channel(), "发送渠道");
        String title = requireText(cmd.title(), "模板标题", 100);
        String content = requireText(cmd.content(), "模板内容", 1000);
        if (templateMapper.selectCount(new LambdaQueryWrapper<MessageTemplate>()
                .eq(MessageTemplate::getScene, scene).eq(MessageTemplate::getChannel, channel)) > 0) {
            throw new BizException(400, "该场景与渠道的模板已存在，请直接修改现有模板");
        }
        MessageTemplate t = new MessageTemplate();
        t.setTenantId(TenantContext.require());
        t.setScene(scene);
        t.setChannel(channel);
        t.setTitle(title);
        t.setContent(content);
        t.setBuiltin(0);
        t.setStatus(1);
        t.setCreatedAt(LocalDateTime.now());
        t.setUpdatedAt(t.getCreatedAt());
        templateMapper.insert(t);
        return t;
    }

    @Transactional
    public MessageTemplate updateTemplate(Long id, TemplateCommand cmd) {
        MessageTemplate t = templateMapper.selectById(id);
        if (t == null || (t.getStatus() != null && t.getStatus() == 0)) {
            throw new BizException(404, "模板不存在或已停用");
        }
        if (cmd == null) {
            throw new BizException(400, "缺少模板内容");
        }
        t.setTitle(requireText(cmd.title(), "模板标题", 100));
        t.setContent(requireText(cmd.content(), "模板内容", 1000));
        t.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(t);
        return t;
    }

    @Transactional
    public void disableTemplate(Long id) {
        MessageTemplate t = templateMapper.selectById(id);
        if (t == null) {
            throw new BizException(404, "模板不存在");
        }
        if (t.getBuiltin() != null && t.getBuiltin() == 1) {
            throw new BizException(400, "内置模板不能删除，可修改文案后使用");
        }
        t.setStatus(0);
        t.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(t);
    }

    // ---------------------------------------------------------------- 发送

    @Transactional
    public List<MessageRecord> send(SendCommand cmd) {
        if (cmd == null || cmd.patientIds() == null || cmd.patientIds().isEmpty()) {
            throw new BizException(400, "请选择接收患者");
        }
        List<Long> ids = cmd.patientIds().stream().filter(java.util.Objects::nonNull)
                .distinct().collect(Collectors.toList());
        if (ids.size() > MAX_RECIPIENTS) {
            throw new BizException(400, "单次群发最多 " + MAX_RECIPIENTS + " 位患者");
        }
        String channel = normalize(CHANNELS, cmd.channel(), "发送渠道");
        String scene = cmd.scene() == null ? "CUSTOM" : normalize(SCENES, cmd.scene(), "消息场景");

        MessageTemplate template = null;
        if (cmd.templateId() != null) {
            template = templateMapper.selectById(cmd.templateId());
            if (template == null || (template.getStatus() != null && template.getStatus() == 0)) {
                throw new BizException(404, "模板不存在或已停用");
            }
            if (!channel.equals(template.getChannel()) || !scene.equals(template.getScene())) {
                throw new BizException(400, "模板的场景/渠道与本次发送不一致，请重新选择");
            }
        }
        String title = template != null ? template.getTitle() : requireText(cmd.title(), "消息标题", 100);
        String raw = template != null ? template.getContent() : requireText(cmd.content(), "消息内容", 1000);

        Map<Long, ClinicPatient> patients = patientMapper.selectBatchIds(ids).stream()
                .filter(p -> p.getDeleted() == null || p.getDeleted() == 0)
                .collect(Collectors.toMap(ClinicPatient::getId, Function.identity(), (a, b) -> a));
        if (patients.isEmpty()) {
            throw new BizException(404, "所选患者不存在或已在回收站");
        }

        String batchNo = "MS" + LocalDateTime.now().format(BATCH_FMT)
                + String.format("%03d", (int) (Math.random() * 900 + 100));
        LocalDateTime now = LocalDateTime.now();
        String operator = currentOperator();
        List<MessageRecord> out = new ArrayList<>(patients.size());
        for (Long id : ids) {
            ClinicPatient p = patients.get(id);
            if (p == null) {
                continue;
            }
            String phone = maskPhone(p.getPhone());
            MessageRecord r = new MessageRecord();
            r.setTenantId(TenantContext.require());
            r.setClinicPatientId(p.getId());
            r.setPatientName(p.getName());
            r.setPhone(phone);
            r.setChannel(channel);
            r.setScene(scene);
            r.setTemplateId(template == null ? null : template.getId());
            r.setTitle(render(title, p));
            r.setContent(render(raw, p));
            r.setBatchNo(batchNo);
            r.setCreatedBy(operator);
            r.setCreatedAt(now);

            if (!"INAPP".equals(channel) && (phone == null || phone.length() < 5)) {
                r.setStatus("FAILED");
                r.setRemark("患者未登记手机号，未发送");
            } else if ("INAPP".equals(channel)) {
                r.setStatus("SENT");
                r.setSentAt(now);
                r.setRemark("站内信已投递，患者端可查看");
            } else {
                r.setStatus("SENT");
                r.setSentAt(now);
                r.setRemark(MOCK_NOTE);
                log.info("message dispatch(mock) channel={} scene={} patient={} phone={}",
                        channel, scene, p.getName(), phone);
            }
            recordMapper.insert(r);
            out.add(r);
        }
        return out;
    }

    @Transactional
    public MessageRecord resend(Long id) {
        MessageRecord origin = recordMapper.selectById(id);
        if (origin == null) {
            throw new BizException(404, "消息记录不存在");
        }
        MessageRecord r = new MessageRecord();
        r.setTenantId(origin.getTenantId());
        r.setClinicPatientId(origin.getClinicPatientId());
        r.setPatientName(origin.getPatientName());
        r.setPhone(origin.getPhone());
        r.setChannel(origin.getChannel());
        r.setScene(origin.getScene());
        r.setTemplateId(origin.getTemplateId());
        r.setTitle(origin.getTitle());
        r.setContent(origin.getContent());
        r.setBatchNo(origin.getBatchNo());
        r.setCreatedBy(currentOperator());
        r.setCreatedAt(LocalDateTime.now());
        if (!"INAPP".equals(origin.getChannel())
                && (origin.getPhone() == null || origin.getPhone().length() < 5)) {
            r.setStatus("FAILED");
            r.setRemark("患者未登记手机号，未发送");
        } else {
            r.setStatus("SENT");
            r.setSentAt(LocalDateTime.now());
            r.setRemark("重发".concat("INAPP".equals(origin.getChannel()) ? "" : "：" + MOCK_NOTE));
        }
        recordMapper.insert(r);
        return r;
    }

    @Transactional
    public void markRead(Long id) {
        MessageRecord r = recordMapper.selectById(id);
        if (r == null) {
            throw new BizException(404, "消息记录不存在");
        }
        if (!"INAPP".equals(r.getChannel())) {
            throw new BizException(400, "只有站内信可以标记已读");
        }
        if ("READ".equals(r.getStatus())) {
            return;
        }
        r.setStatus("READ");
        r.setReadAt(LocalDateTime.now());
        recordMapper.updateById(r);
    }

    // ---------------------------------------------------------------- 查询与统计

    public List<MessageRecord> records(Long patientId, String channel, String status, String keyword,
                                       LocalDate from, LocalDate to) {
        String channelValue = channel == null ? null : normalize(CHANNELS, channel, "发送渠道");
        String statusValue = status == null ? null : normalize(STATUSES, status, "消息状态");
        String kw = trimToNull(keyword);
        return recordMapper.selectList(new LambdaQueryWrapper<MessageRecord>()
                .eq(patientId != null, MessageRecord::getClinicPatientId, patientId)
                .eq(channelValue != null, MessageRecord::getChannel, channelValue)
                .eq(statusValue != null, MessageRecord::getStatus, statusValue)
                .and(kw != null, q -> q.like(MessageRecord::getPatientName, kw)
                        .or().like(MessageRecord::getPhone, kw)
                        .or().like(MessageRecord::getContent, kw))
                .ge(from != null, MessageRecord::getCreatedAt, from == null ? null : from.atStartOfDay())
                .lt(to != null, MessageRecord::getCreatedAt, to == null ? null : to.plusDays(1).atStartOfDay())
                .orderByDesc(MessageRecord::getCreatedAt)
                .last("LIMIT " + MAX_LIST));
    }

    public MessageStats stats() {
        YearMonth month = YearMonth.now();
        LocalDateTime monthStart = month.atDay(1).atStartOfDay();
        List<MessageRecord> rows = recordMapper.selectList(new LambdaQueryWrapper<MessageRecord>()
                .ge(MessageRecord::getCreatedAt, monthStart));
        long sent = rows.stream().filter(r -> "SENT".equals(r.getStatus()) || "READ".equals(r.getStatus())).count();
        long failed = rows.stream().filter(r -> "FAILED".equals(r.getStatus())).count();
        long pending = rows.stream().filter(r -> "PENDING".equals(r.getStatus())).count();
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        long today = rows.stream().filter(r -> r.getCreatedAt() != null
                && !r.getCreatedAt().isBefore(todayStart)).count();
        long unread = recordMapper.selectCount(new LambdaQueryWrapper<MessageRecord>()
                .eq(MessageRecord::getChannel, "INAPP")
                .ne(MessageRecord::getStatus, "READ"));
        return new MessageStats(sent, failed, pending, today, unread);
    }

    // ---------------------------------------------------------------- 内部工具

    private static String render(String text, ClinicPatient p) {
        LocalDateTime now = LocalDateTime.now();
        return text.replace("{patient}", p.getName() == null ? "您" : p.getName())
                .replace("{date}", now.toLocalDate().toString())
                .replace("{time}", String.format("%02d:%02d", now.getHour(), now.getMinute()));
    }

    /** 记录里只存脱敏号码：完整号码留在患者档案，避免消息表成为第二个手机号库 */
    static String maskPhone(String phone) {
        String p = trimToNull(phone);
        if (p == null) {
            return null;
        }
        if (p.length() <= 4) {
            return "****";
        }
        if (p.length() < 8) {
            return p.substring(0, 2) + "****";
        }
        return p.substring(0, 3) + "****" + p.substring(p.length() - 4);
    }

    private static String normalize(Set<String> allowed, String raw, String label) {
        String t = trimToNull(raw);
        String v = t == null ? null : t.toUpperCase(Locale.ROOT);
        if (v == null || !allowed.contains(v)) {
            throw new BizException(400, label + "不合法");
        }
        return v;
    }

    private static String requireText(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t == null) {
            throw new BizException(400, label + "不能为空");
        }
        if (t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
