package com.chiyu.points;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.Patient;
import com.chiyu.domain.PatientPoints;
import com.chiyu.domain.PointsTxn;
import com.chiyu.domain.Tenant;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.PatientMapper;
import com.chiyu.repository.PatientPointsMapper;
import com.chiyu.repository.PointsTxnMapper;
import com.chiyu.repository.TenantMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 门店积分账户：查询余额、手工增减、收费抵扣与作废返还。
 * <p>
 * 记账口径：
 * <ul>
 *   <li>积分按「门店 + 小程序患者」隔离，门店自定义「多少积分抵 1 元」；</li>
 *   <li>余额是流水汇总缓存，只通过 {@link #adjust} / {@link #deduct} / {@link #releaseForVoid} 变更；</li>
 *   <li>扣减用条件更新（balance &gt;= 扣减数）防止并发超扣；</li>
 *   <li>收费抵扣与作废返还各带唯一幂等键，重复调用不会重复记账。</li>
 * </ul>
 */
@Service
public class PointsService {

    private static final int DEFAULT_POINTS_PER_YUAN = 100;
    private static final int MAX_POINTS_PER_YUAN = 100_000;
    private static final int MAX_ADJUST = 1_000_000;

    private final PatientPointsMapper pointsMapper;
    private final PointsTxnMapper txnMapper;
    private final ClinicPatientMapper clinicPatientMapper;
    private final PatientMapper patientMapper;
    private final TenantMapper tenantMapper;
    private final TenantModuleService moduleService;

    public PointsService(PatientPointsMapper pointsMapper,
                         PointsTxnMapper txnMapper,
                         ClinicPatientMapper clinicPatientMapper,
                         PatientMapper patientMapper,
                         TenantMapper tenantMapper,
                         TenantModuleService moduleService) {
        this.pointsMapper = pointsMapper;
        this.txnMapper = txnMapper;
        this.clinicPatientMapper = clinicPatientMapper;
        this.patientMapper = patientMapper;
        this.tenantMapper = tenantMapper;
        this.moduleService = moduleService;
    }

    /** 收费单可用的积分抵扣结果。 */
    public record PointsUse(Long clinicPatientId, Long patientId, int points, BigDecimal discount) {
    }

    /** 患者档案里展示的积分账户。 */
    public record PointsAccount(Long patientId, String nickname, String phoneMasked,
                                int balance, int pointsPerYuan, List<PointsTxn> txns) {
    }

    /** 门店积分兑换比例：多少积分抵 1 元。 */
    public int pointsPerYuan(Long tenantId) {
        Tenant tenant = tenantMapper.selectById(tenantId);
        Integer rate = tenant == null ? null : tenant.getPointsPerYuan();
        return rate == null || rate <= 0 ? DEFAULT_POINTS_PER_YUAN : rate;
    }

    /** 当前门店的积分兑换比例。 */
    public int currentRate() {
        return pointsPerYuan(TenantContext.require());
    }

    private static final int DEFAULT_SHARE_REWARD_POINTS = 100;
    private static final int MAX_SHARE_REWARD_POINTS = 10_000;

    /** 门店的分享奖励积分数；未配置或越界一律回到默认值。 */
    public int shareRewardPoints(Long tenantId) {
        Tenant tenant = tenantId == null ? null : tenantMapper.selectById(tenantId);
        Integer value = tenant == null ? null : tenant.getShareRewardPoints();
        return value == null || value < 1 || value > MAX_SHARE_REWARD_POINTS
                ? DEFAULT_SHARE_REWARD_POINTS : value;
    }

    public int currentShareRewardPoints() {
        return shareRewardPoints(TenantContext.require());
    }

    @Transactional
    public int updateShareRewardPoints(int points) {
        if (points < 1 || points > MAX_SHARE_REWARD_POINTS) {
            throw new BizException(400, "分享奖励积分必须在 1 ~ " + MAX_SHARE_REWARD_POINTS + " 之间");
        }
        Long tenantId = TenantContext.require();
        Tenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw new BizException(404, "门店不存在");
        }
        tenant.setShareRewardPoints(points);
        tenantMapper.updateById(tenant);
        return points;
    }

    @Transactional
    public int updateRate(int pointsPerYuan) {
        if (pointsPerYuan < 1 || pointsPerYuan > MAX_POINTS_PER_YUAN) {
            throw new BizException(400, "积分兑换比例必须在 1 ~ " + MAX_POINTS_PER_YUAN + " 之间");
        }
        Long tenantId = TenantContext.require();
        Tenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw new BizException(404, "门店不存在");
        }
        tenant.setPointsPerYuan(pointsPerYuan);
        tenantMapper.updateById(tenant);
        return pointsPerYuan;
    }

    /** 门诊患者档案对应的积分账户；未关联小程序时返回 0 余额。 */
    public PointsAccount account(Long clinicPatientId) {
        Long tenantId = TenantContext.require();
        ClinicPatient patient = requireClinicPatient(clinicPatientId, tenantId);
        int rate = pointsPerYuan(tenantId);
        if (patient.getPatientId() == null) {
            return new PointsAccount(null, null, null, 0, rate, List.of());
        }
        Patient member = patientMapper.selectById(patient.getPatientId());
        List<PointsTxn> txns = txnMapper.selectList(new LambdaQueryWrapper<PointsTxn>()
                .eq(PointsTxn::getTenantId, tenantId)
                .eq(PointsTxn::getPatientId, patient.getPatientId())
                .orderByDesc(PointsTxn::getCreatedAt)
                .last("LIMIT 20"));
        return new PointsAccount(patient.getPatientId(),
                member == null ? null : member.getNickname(),
                member == null ? null : member.getPhoneMasked(),
                balance(tenantId, patient.getPatientId()), rate, txns);
    }

    /** 小程序患者在当前门店的积分余额。 */
    public int balance(Long tenantId, Long patientId) {
        if (tenantId == null || patientId == null) {
            return 0;
        }
        PatientPoints row = pointsMapper.selectOne(new LambdaQueryWrapper<PatientPoints>()
                .eq(PatientPoints::getTenantId, tenantId)
                .eq(PatientPoints::getPatientId, patientId)
                .last("LIMIT 1"));
        return row == null || row.getBalance() == null ? 0 : row.getBalance();
    }

    /** 小程序「我的福利」：患者在各门店的积分余额。 */
    public List<PatientPoints> balancesOf(Long patientId) {
        if (patientId == null) {
            return List.of();
        }
        return pointsMapper.selectList(new LambdaQueryWrapper<PatientPoints>()
                .eq(PatientPoints::getPatientId, patientId)
                .gt(PatientPoints::getBalance, 0)
                .orderByDesc(PatientPoints::getUpdatedAt));
    }

    /**
     * 收费时计算积分抵扣，不修改余额。
     * requestedPoints 为空或 0 时直接返回 null，不触发营销模块校验。
     */
    public PointsUse quote(Long clinicPatientId, Integer requestedPoints, BigDecimal amount) {
        if (requestedPoints == null || requestedPoints <= 0) {
            return null;
        }
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        ClinicPatient patient = requireClinicPatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            throw new BizException(400, "该患者未关联小程序身份，不能使用积分");
        }
        int balance = balance(tenantId, patient.getPatientId());
        if (balance < requestedPoints) {
            throw new BizException(400, "积分余额不足，当前可用 " + balance + " 分");
        }
        BigDecimal orderAmount = money(amount);
        if (orderAmount.signum() <= 0) {
            throw new BizException(400, "手工优惠与代金券抵扣后的金额必须大于 0，才能使用积分");
        }
        int rate = pointsPerYuan(tenantId);
        BigDecimal discount = BigDecimal.valueOf(requestedPoints)
                .divide(BigDecimal.valueOf(rate), 2, RoundingMode.FLOOR)
                .min(orderAmount);
        if (discount.compareTo(new BigDecimal("0.01")) < 0) {
            throw new BizException(400, "积分不足以抵扣 0.01 元");
        }
        int points = discount.multiply(BigDecimal.valueOf(rate))
                .setScale(0, RoundingMode.CEILING).intValue();
        points = Math.min(points, requestedPoints);
        if (points <= 0) {
            throw new BizException(400, "积分不足以抵扣 0.01 元");
        }
        return new PointsUse(clinicPatientId, patient.getPatientId(), points, discount);
    }

    /** 收费单创建时扣减积分；条件更新防止并发超扣。 */
    @Transactional
    public void deduct(PointsUse use, Long billId) {
        if (use == null || use.points() <= 0 || billId == null) {
            return;
        }
        Long tenantId = TenantContext.require();
        Long patientId = use.patientId();
        String key = "BILL:" + billId + ":POINTS";
        if (txnExists(key)) {
            return;
        }
        int changed = pointsMapper.update(null, new LambdaUpdateWrapper<PatientPoints>()
                .eq(PatientPoints::getTenantId, tenantId)
                .eq(PatientPoints::getPatientId, patientId)
                .ge(PatientPoints::getBalance, use.points())
                .setSql("balance = balance - " + use.points())
                .set(PatientPoints::getUpdatedAt, LocalDateTime.now()));
        if (changed != 1) {
            throw new BizException(409, "积分余额不足或刚刚被使用，请重新确认");
        }
        writeTxn(tenantId, patientId, PointsTxnType.REDEEM, use.points(),
                balance(tenantId, patientId), billId, currentOperator(),
                key, "收费单抵扣 " + use.discount().toPlainString() + " 元");
    }

    /** 账单作废时返还积分；调用方已保证净已收为 0。 */
    @Transactional
    public void releaseForVoid(Bill bill) {
        if (bill == null || bill.getPointsUsed() == null || bill.getPointsUsed() <= 0) {
            return;
        }
        Long tenantId = bill.getTenantId();
        Long clinicPatientId = bill.getClinicPatientId();
        ClinicPatient patient = clinicPatientId == null ? null : clinicPatientMapper.selectById(clinicPatientId);
        if (patient == null || patient.getPatientId() == null) {
            return;
        }
        String key = "BILL:" + bill.getId() + ":POINTS_RELEASE";
        if (txnExists(key)) {
            return;
        }
        PatientPoints row = findOrCreate(tenantId, patient.getPatientId());
        pointsMapper.update(null, new LambdaUpdateWrapper<PatientPoints>()
                .eq(PatientPoints::getId, row.getId())
                .setSql("balance = balance + " + bill.getPointsUsed())
                .set(PatientPoints::getUpdatedAt, LocalDateTime.now()));
        writeTxn(tenantId, patient.getPatientId(), PointsTxnType.RELEASE, bill.getPointsUsed(),
                balance(tenantId, patient.getPatientId()), bill.getId(), currentOperator(),
                key, "账单 " + bill.getBillNo() + " 作废，积分已返还");
    }

    /**
     * 通用积分发放：分享奖励、活动积分等由调用方显式指定门店与幂等键。
     * 患者端没有 TenantContext，所以 tenantId 必须由调用方从可信来源解析后传入。
     * 幂等键冲突时抛错回滚，保证「余额 + 流水」要么都写、要么都不写。
     */
    @Transactional
    public void grant(Long tenantId, Long patientId, int amount, PointsTxnType type,
                      String operator, String idempotencyKey, String remark) {
        if (tenantId == null || patientId == null || amount <= 0 || type == null || !type.incoming()) {
            throw new BizException(400, "积分发放参数不合法");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BizException(400, "积分发放缺少幂等键");
        }
        if (txnExists(idempotencyKey)) {
            return;
        }
        PatientPoints row = findOrCreate(tenantId, patientId);
        int changed = pointsMapper.update(null, new LambdaUpdateWrapper<PatientPoints>()
                .eq(PatientPoints::getId, row.getId())
                .setSql("balance = balance + " + amount)
                .set(PatientPoints::getUpdatedAt, LocalDateTime.now()));
        if (changed != 1) {
            throw new BizException(409, "积分发放失败，请重试");
        }
        boolean written = writeTxn(tenantId, patientId, type, amount,
                balance(tenantId, patientId), null,
                operator == null ? "system" : operator, idempotencyKey, remark);
        if (!written) {
            throw new BizException(409, "该积分奖励已发放");
        }
    }

    /** 患者端积分变动明细：指定门店或全部门店，按时间倒序，最多 limit 条。 */
    public List<PointsTxn> txnsOf(Long tenantId, Long patientId, int limit) {
        if (patientId == null) {
            return List.of();
        }
        int size = Math.max(1, Math.min(limit, 200));
        return txnMapper.selectList(new LambdaQueryWrapper<PointsTxn>()
                .eq(tenantId != null, PointsTxn::getTenantId, tenantId)
                .eq(PointsTxn::getPatientId, patientId)
                .orderByDesc(PointsTxn::getCreatedAt)
                .orderByDesc(PointsTxn::getId)
                .last("LIMIT " + size));
    }

    /** 门店后台手工增加/扣除积分；amount 为有符号数。 */
    @Transactional
    public PointsAccount adjust(Long clinicPatientId, Integer amount, String remark) {
        if (amount == null || amount == 0) {
            throw new BizException(400, "变动积分不能为 0");
        }
        if (Math.abs(amount) > MAX_ADJUST) {
            throw new BizException(400, "单次调整积分不能超过 " + MAX_ADJUST);
        }
        Long tenantId = TenantContext.require();
        assertMarketingEnabled(tenantId);
        ClinicPatient patient = requireClinicPatient(clinicPatientId, tenantId);
        if (patient.getPatientId() == null) {
            throw new BizException(400, "请先关联小程序患者，再调整积分");
        }
        PatientPoints row = findOrCreate(tenantId, patient.getPatientId());
        PatientPoints current = pointsMapper.selectById(row.getId());
        int before = current == null || current.getBalance() == null ? 0 : current.getBalance();
        int after;
        if (amount > 0) {
            pointsMapper.update(null, new LambdaUpdateWrapper<PatientPoints>()
                    .eq(PatientPoints::getId, row.getId())
                    .setSql("balance = balance + " + amount)
                    .set(PatientPoints::getUpdatedAt, LocalDateTime.now()));
            after = before + amount;
        } else {
            int deduct = -amount;
            int changed = pointsMapper.update(null, new LambdaUpdateWrapper<PatientPoints>()
                    .eq(PatientPoints::getId, row.getId())
                    .ge(PatientPoints::getBalance, deduct)
                    .setSql("balance = balance - " + deduct)
                    .set(PatientPoints::getUpdatedAt, LocalDateTime.now()));
            if (changed != 1) {
                throw new BizException(400, "积分余额不足，当前可用 " + before + " 分");
            }
            after = before - deduct;
        }
        String operator = currentOperator();
        writeTxn(tenantId, patient.getPatientId(),
                amount > 0 ? PointsTxnType.GRANT : PointsTxnType.DEDUCT,
                Math.abs(amount), after, null, operator,
                "MANUAL:" + UUID.randomUUID().toString().replace("-", ""),
                trimToNull(remark));
        return account(clinicPatientId);
    }

    private PatientPoints findOrCreate(Long tenantId, Long patientId) {
        PatientPoints row = pointsMapper.selectOne(new LambdaQueryWrapper<PatientPoints>()
                .eq(PatientPoints::getTenantId, tenantId)
                .eq(PatientPoints::getPatientId, patientId)
                .last("LIMIT 1"));
        if (row != null) {
            return row;
        }
        PatientPoints created = new PatientPoints();
        created.setTenantId(tenantId);
        created.setPatientId(patientId);
        created.setBalance(0);
        created.setUpdatedAt(LocalDateTime.now());
        try {
            pointsMapper.insert(created);
            return created;
        } catch (DuplicateKeyException e) {
            return pointsMapper.selectOne(new LambdaQueryWrapper<PatientPoints>()
                    .eq(PatientPoints::getTenantId, tenantId)
                    .eq(PatientPoints::getPatientId, patientId)
                    .last("LIMIT 1"));
        }
    }

    private boolean txnExists(String key) {
        Long count = txnMapper.selectCount(new LambdaQueryWrapper<PointsTxn>()
                .eq(PointsTxn::getIdempotencyKey, key));
        return count != null && count > 0;
    }

    /**
     * 写流水。返回 false 表示幂等键已存在（同一动作已经记过账）；
     * 需要严格防重的调用方（如分享奖励）据此抛错回滚，避免余额被重复增加。
     */
    private boolean writeTxn(Long tenantId, Long patientId, PointsTxnType type, int amount, int balanceAfter,
                             Long billId, String operator, String key, String remark) {
        PointsTxn txn = new PointsTxn();
        txn.setTenantId(tenantId);
        txn.setPatientId(patientId);
        txn.setType(type.name());
        txn.setAmount(amount);
        txn.setBalanceAfter(balanceAfter);
        txn.setBillId(billId);
        txn.setOperator(operator);
        txn.setIdempotencyKey(key);
        txn.setRemark(remark);
        txn.setCreatedAt(LocalDateTime.now());
        try {
            txnMapper.insert(txn);
            return true;
        } catch (DuplicateKeyException ignored) {
            return false;
        }
    }

    private ClinicPatient requireClinicPatient(Long clinicPatientId, Long tenantId) {
        ClinicPatient patient = clinicPatientId == null ? null : clinicPatientMapper.selectById(clinicPatientId);
        if (patient == null || !tenantId.equals(patient.getTenantId())
                || (patient.getDeleted() != null && patient.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return patient;
    }

    private void assertMarketingEnabled(Long tenantId) {
        if (!moduleService.isEnabled(tenantId, ModuleCatalog.MARKETING)) {
            throw new BizException(403, "当前门店未开通营销模块，不能使用积分");
        }
    }

    private BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
