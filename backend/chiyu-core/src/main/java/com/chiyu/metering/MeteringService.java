package com.chiyu.metering;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.UsageRecord;
import com.chiyu.repository.TenantMapper;
import com.chiyu.repository.UsageRecordMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * 用量统计与账单。
 * <p>
 * 服务模式按月/店收费，所以需要能回答两个问题：
 * 这家店这个月用了多少？该收多少钱？
 * 用量不用于动态计价（v2 定价固定），但它是续费谈判时唯一的事实依据。
 */
@Service
public class MeteringService {

    private final UsageRecordMapper usageRecordMapper;
    private final TenantMapper tenantMapper;
    private final com.chiyu.repository.TenantSubscriptionMapper subscriptionMapper;

    public MeteringService(UsageRecordMapper usageRecordMapper, TenantMapper tenantMapper,
                           com.chiyu.repository.TenantSubscriptionMapper subscriptionMapper) {
        this.usageRecordMapper = usageRecordMapper;
        this.tenantMapper = tenantMapper;
        this.subscriptionMapper = subscriptionMapper;
    }

    public void onCallStart(Long tenantId) {
        UsageRecord record = current(tenantId);
        record.setCallCount(record.getCallCount() + 1);
        save(record);
    }

    public void onAiHandled(Long tenantId) {
        UsageRecord record = current(tenantId);
        record.setAiHandledCount(record.getAiHandledCount() + 1);
        save(record);
    }

    public void onAppointment(Long tenantId) {
        UsageRecord record = current(tenantId);
        record.setAppointmentCount(record.getAppointmentCount() + 1);
        save(record);
    }

    public void onTransfer(Long tenantId) {
        UsageRecord record = current(tenantId);
        record.setTransferCount(record.getTransferCount() + 1);
        save(record);
    }

    public void onDuration(Long tenantId, int seconds) {
        if (seconds <= 0) {
            return;
        }
        UsageRecord record = current(tenantId);
        record.setDurationSec(record.getDurationSec() + seconds);
        save(record);
    }

    /** 当月用量 */
    public UsageRecord currentMonth(Long tenantId) {
        return current(tenantId);
    }

    /**
     * 指定月份用量（R6-P1-7）：月份必须为 YYYY-MM，非法直接 400；
     * 该月无数据时返回零值空态（statMonth 为请求月份），不再静默拿当月顶替。
     */
    public UsageRecord monthlyUsage(Long tenantId, String month) {
        YearMonth ym = parseMonth(month);
        String statMonth = ym.toString();
        UsageRecord record = usageRecordMapper.selectOne(
                new LambdaQueryWrapper<UsageRecord>()
                        .eq(UsageRecord::getTenantId, tenantId)
                        .eq(UsageRecord::getStatMonth, statMonth));
        if (record != null) {
            return record;
        }
        UsageRecord empty = new UsageRecord();
        empty.setTenantId(tenantId);
        empty.setStatMonth(statMonth);
        empty.setCallCount(0);
        empty.setAiHandledCount(0);
        empty.setAppointmentCount(0);
        empty.setTransferCount(0);
        empty.setDurationSec(0L);
        return empty;
    }

    /** 月份校验：非法格式抛 400，避免静默回落当月 */
    public static YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (java.time.format.DateTimeParseException e) {
            throw new com.chiyu.common.BizException(400, "月份格式应为 YYYY-MM，例如 2026-12");
        }
    }

    /** 账单：固定月费 + 用量明细 */
    public Bill bill(Long tenantId, String month) {
        YearMonth ym = parseMonth(month);
        String statMonth = ym.toString();
        Tenant tenant = tenantMapper.selectById(tenantId);
        UsageRecord record = usageRecordMapper.selectOne(
                new LambdaQueryWrapper<UsageRecord>()
                        .eq(UsageRecord::getTenantId, tenantId)
                        .eq(UsageRecord::getStatMonth, statMonth));

        // R7-P1-6：老板「这个月付多少钱」只能有一个答案——
        // 账单月费取门店当前订阅的 AI 套餐月费（与订阅发票同源）；
        // tenant.monthly_fee 是旧合同口径的门店系统月费，仅在没有订阅记录的存量门店上兜底。
        com.chiyu.domain.TenantSubscription sub = subscriptionMapper.selectOne(
                new LambdaQueryWrapper<com.chiyu.domain.TenantSubscription>()
                        .eq(com.chiyu.domain.TenantSubscription::getTenantId, tenantId)
                        .last("LIMIT 1"));
        BigDecimal fee = sub != null && sub.getMonthlyFee() != null ? sub.getMonthlyFee()
                : tenant == null || tenant.getMonthlyFee() == null ? BigDecimal.ZERO : tenant.getMonthlyFee();
        BigDecimal subtotal = fee;
        BigDecimal tax = subtotal.multiply(new BigDecimal("0.06")).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax);

        return new Bill(
                tenant == null ? "" : tenant.getName(),
                statMonth,
                record == null ? 0 : record.getCallCount(),
                record == null ? 0 : record.getAiHandledCount(),
                record == null ? 0 : record.getAppointmentCount(),
                fee,
                tax,
                total);
    }

    /** 全部门店当月用量，用于运营视角的总览 */
    public List<UsageRecord> listCurrentMonth() {
        return usageRecordMapper.selectList(
                new LambdaQueryWrapper<UsageRecord>()
                        .eq(UsageRecord::getStatMonth, YearMonth.now().toString()));
    }

    private UsageRecord current(Long tenantId) {
        String month = YearMonth.now().toString();
        UsageRecord record = usageRecordMapper.selectOne(
                new LambdaQueryWrapper<UsageRecord>()
                        .eq(UsageRecord::getTenantId, tenantId)
                        .eq(UsageRecord::getStatMonth, month));
        if (record == null) {
            record = new UsageRecord();
            record.setTenantId(tenantId);
            record.setStatMonth(month);
            record.setCallCount(0);
            record.setAiHandledCount(0);
            record.setAppointmentCount(0);
            record.setTransferCount(0);
            record.setDurationSec(0L);
            record.setUpdatedAt(LocalDateTime.now());
            usageRecordMapper.insert(record);
        }
        return record;
    }

    private void save(UsageRecord record) {
        record.setUpdatedAt(LocalDateTime.now());
        usageRecordMapper.updateById(record);
    }

    /** 月度账单 */
    public record Bill(String storeName, String month, int callCount, int aiHandledCount,
                       int appointmentCount, BigDecimal monthlyFee, BigDecimal tax, BigDecimal total) {
    }
}
