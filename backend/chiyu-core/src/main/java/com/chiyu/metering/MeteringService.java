package com.chiyu.metering;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.tenant.TenantContext;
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

    public MeteringService(UsageRecordMapper usageRecordMapper, TenantMapper tenantMapper) {
        this.usageRecordMapper = usageRecordMapper;
        this.tenantMapper = tenantMapper;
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

    /** 账单：固定月费 + 用量明细 */
    public Bill bill(Long tenantId, String month) {
        Tenant tenant = tenantMapper.selectById(tenantId);
        UsageRecord record = usageRecordMapper.selectOne(
                new LambdaQueryWrapper<UsageRecord>()
                        .eq(UsageRecord::getTenantId, tenantId)
                        .eq(UsageRecord::getStatMonth, month));

        BigDecimal fee = tenant == null || tenant.getMonthlyFee() == null
                ? BigDecimal.ZERO : tenant.getMonthlyFee();
        BigDecimal subtotal = fee;
        BigDecimal tax = subtotal.multiply(new BigDecimal("0.06")).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(tax);

        return new Bill(
                tenant == null ? "" : tenant.getName(),
                month,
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
