package com.chiyu;

import com.chiyu.clinic.ClinicPatientService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.Payment;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.ClinicCommands.PatientCommand;
import com.chiyu.ops.FinanceService;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.PaymentMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** P1-4：作废单一致排除、复诊率同一口径、累计实收从流水回算。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class MetricAlignmentTest {

    private static final long TENANT = 1098L;

    @Autowired private FinanceService financeService;
    @Autowired private ClinicPatientService patientService;
    @Autowired private BillMapper billMapper;
    @Autowired private PaymentMapper paymentMapper;
    @Autowired private ClinicVisitMapper visitMapper;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClinicPatient patient(String name, String phone) {
        return patientService.create(new PatientCommand(null, name, phone, "女",
                LocalDate.of(1990, 6, 1), null, null, null, null, null,
                "老客转介绍", null, "成人", "口径对齐测试", null));
    }

    private Bill bill(String billNo, Long patientId, String status) {
        Bill b = new Bill();
        b.setTenantId(TENANT);
        b.setBillNo(billNo);
        b.setClinicPatientId(patientId);
        b.setTotalAmount(BigDecimal.valueOf(600));
        b.setReceivable(BigDecimal.valueOf(600));
        b.setPaidAmount(BigDecimal.valueOf(500));
        b.setStatus(status);
        b.setCreatedAt(LocalDateTime.now());
        b.setUpdatedAt(b.getCreatedAt());
        billMapper.insert(b);
        return b;
    }

    private void payment(Long billId, String amount) {
        Payment p = new Payment();
        p.setTenantId(TENANT);
        p.setBillId(billId);
        p.setDirection("IN");
        p.setAmount(new BigDecimal(amount));
        p.setMethod("CASH");
        p.setOccurredAt(LocalDateTime.now());
        p.setCreatedAt(LocalDateTime.now());
        paymentMapper.insert(p);
    }

    private void visit(Long patientId, LocalDate date) {
        ClinicVisit v = new ClinicVisit();
        v.setTenantId(TENANT);
        v.setClinicPatientId(patientId);
        v.setVisitDate(date);
        v.setStatus("DONE");
        visitMapper.insert(v);
    }

    @Test
    @DisplayName("AI 实收趋势排除作废单：账单数与金额都只算有效单")
    void monthlyNetExcludesVoidBills() {
        ClinicPatient p = patient("口径甲", "13900000701");
        Bill valid = bill("ALIGN-OK-001", p.getId(), "PAID");
        Bill cancelled = bill("ALIGN-VOID-001", p.getId(), "VOID");
        // 有效单 500 + 作废单 500；作废单的账单数与流水都不应进入趋势
        payment(valid.getId(), "500");
        payment(cancelled.getId(), "500");

        ChartResult result = financeService.monthlyNet(LocalDate.now().getYear(),
                new QueryScope(TENANT, "ALL", null));
        int idx = LocalDate.now().getMonthValue() - 1;
        Map<String, Object> row = result.rows().get(idx);

        assertThat(row.get("billCount")).isEqualTo(1L);
        assertThat((BigDecimal) row.get("value")).isEqualByComparingTo("500");
    }

    @Test
    @DisplayName("复诊率趋势与门店概览同一口径：返回百分比而非倍数")
    void revisitRateReturnsPercentByFirstVisit() {
        int year = LocalDate.now().getYear();
        ClinicPatient old = patient("口径乙", "13900000702");
        ClinicPatient fresh = patient("口径丙", "13900000703");
        visit(old.getId(), LocalDate.of(year - 1, 11, 3));
        visit(old.getId(), LocalDate.of(year, 12, 5));
        visit(fresh.getId(), LocalDate.of(year, 12, 6));

        ChartResult result = financeService.revisitRate(year, new QueryScope(TENANT, "ALL", null));
        Map<String, Object> row = result.rows().get(11);

        assertThat((BigDecimal) row.get("value")).isEqualByComparingTo("50");
        assertThat(row.get("patients")).isEqualTo(2);
        assertThat(row.get("revisits")).isEqualTo(1);
    }

    @Test
    @DisplayName("患者档案累计实收从 Payment 流水回算，不信任过期的 total_spent 快照")
    void patientDetailRecalculatesTotalSpent() {
        ClinicPatient p = patient("口径丁", "13900000704");
        Bill b = bill("ALIGN-SPENT-001", p.getId(), "PAID");
        payment(b.getId(), "500");

        assertThat(patientService.detail(p.getId()).getTotalSpent()).isEqualByComparingTo("500");
    }
}
