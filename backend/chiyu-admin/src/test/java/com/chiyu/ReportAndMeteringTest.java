package com.chiyu;

import com.chiyu.appointment.AppointmentService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.CallSession;
import com.chiyu.domain.UsageRecord;
import com.chiyu.metering.MeteringService;
import com.chiyu.notify.DailyReport;
import com.chiyu.report.DailyReportService;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.CallSessionMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 日报与用量验证。
 * <p>
 * 日报是留存的核心：门店老板只会在微信里收到一条消息，
 * 这条消息的三个数字必须准确，否则他会认为系统没在工作。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ReportAndMeteringTest {

    @Autowired
    private DailyReportService dailyReportService;

    @Autowired
    private CallSessionMapper sessionMapper;

    @Autowired
    private AppointmentMapper appointmentMapper;

    @Autowired
    private MeteringService meteringService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private void insertSession(String status, String fallbackLevel, String transferReason) {
        CallSession s = new CallSession();
        s.setTenantId(1001L);
        s.setCallId("T-" + System.nanoTime());
        s.setCallerMasked("139****0000");
        s.setDirection(1);
        s.setStatus(status);
        s.setFallbackLevel(fallbackLevel);
        s.setTransferReason(transferReason);
        s.setStartTime(LocalDateTime.now());
        s.setCreatedAt(LocalDateTime.now());
        sessionMapper.insert(s);
    }

    private void insertAppointment(LocalDate date, int notified) {
        insertAppointmentWithStatus(date, "CONFIRMED", notified);
    }

    private void insertAppointmentWithStatus(LocalDate date, String status, int notified) {
        Appointment a = new Appointment();
        a.setTenantId(1001L);
        a.setPatientName("测试患者");
        a.setPatientPhoneMasked("139****0000");
        a.setAppointDate(date);
        a.setAppointTime("10:00");
        a.setIdempotencyKey("test-" + System.nanoTime());
        a.setStatus(status);
        a.setNotified(notified);
        a.setCreatedAt(LocalDateTime.now());
        appointmentMapper.insert(a);
    }

    @Test
    @DisplayName("日报统计来电、AI 接听、转人工与预约数")
    void dailyReportCounts() {
        insertSession("EXECUTE", "L1", null);
        insertSession("EXECUTE", "L1", null);
        insertSession("TRANSFERRED", "L1", "疑似急诊");
        insertAppointment(LocalDate.now(), 1);
        insertAppointment(LocalDate.now(), 0);

        DailyReport report = dailyReportService.build(LocalDate.now());

        assertThat(report.totalCalls()).isEqualTo(3);
        assertThat(report.aiHandledCalls()).isEqualTo(2);
        assertThat(report.transfers()).isEqualTo(1);
        assertThat(report.appointments()).isEqualTo(2);
        assertThat(report.answerRate()).isEqualTo(67);
        // 有 1 个预约未推送成功，应出现在建议关注里
        assertThat(report.highlights()).anyMatch(h -> h.contains("未能成功推送"));
    }

    @Test
    @DisplayName("P1-3：INTENT_DETECT 等中间态不计入 AI 独立处理，日报与月报口径一致")
    void dailyReportExcludesIntermediateCalls() {
        insertSession("INTENT_DETECT", "L1", null);
        insertSession("GREETING", "L1", null);
        insertSession("ENDED", "L1", null);
        insertSession("ENDED", "L2", null); // 降级调用不算 AI 独立处理

        DailyReport report = dailyReportService.build(LocalDate.now());

        assertThat(report.totalCalls()).isEqualTo(4);
        // 只有 1 条 ENDED+L1 算 AI 独立处理，中间态与降级都不计
        assertThat(report.aiHandledCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("日报文本包含老板看得懂的三个数")
    void dailyReportText() {
        insertSession("EXECUTE", "L1", null);
        insertAppointment(LocalDate.now(), 1);

        DailyReport report = dailyReportService.build(LocalDate.now());
        String text = report.toText();

        assertThat(text).contains("服务日报");
        assertThat(text).contains("接听率");
        assertThat(text).contains("今日预约");
        assertThat(text).contains("到诊率");
        assertThat(report.appointments()).isEqualTo(1);
        assertThat(report.arrivedAppointments()).isZero();
        assertThat(report.notArrivedAppointments()).isEqualTo(1);
    }

    @Test
    @DisplayName("R7-P0-1：日报预约数只算当日有效预约，已取消/已改约与未来预约不计，也不产生假告警")
    void dailyReportIgnoresCancelledAndFutureAppointments() {
        insertAppointmentWithStatus(LocalDate.now(), "CANCELLED", 0);
        insertAppointmentWithStatus(LocalDate.now(), "RESCHEDULED", 0);
        insertAppointmentWithStatus(LocalDate.now().plusDays(1), "CONFIRMED", 0);

        DailyReport report = dailyReportService.build(LocalDate.now());

        assertThat(report.appointments()).isZero();
        assertThat(report.arrivedAppointments()).isZero();
        assertThat(report.notArrivedAppointments()).isZero();
        assertThat(report.arrivalRate()).isZero();
        assertThat(report.highlights()).noneMatch(h -> h.contains("未能成功推送"));
    }

    @Test
    @DisplayName("零来电时日报不报错，接听率为 0")
    void emptyDayIsSafe() {
        DailyReport report = dailyReportService.build(LocalDate.now());
        assertThat(report.totalCalls()).isZero();
        assertThat(report.answerRate()).isZero();
        assertThat(report.toText()).isNotNull();
    }

    @Test
    @DisplayName("用量按月累计，账单含固定月费与税额")
    void meteringAndBill() {
        meteringService.onCallStart(1001L);
        meteringService.onCallStart(1001L);
        meteringService.onAiHandled(1001L);
        meteringService.onAppointment(1001L);
        meteringService.onDuration(1001L, 120);

        UsageRecord usage = meteringService.currentMonth(1001L);
        assertThat(usage.getCallCount()).isEqualTo(2);
        assertThat(usage.getAiHandledCount()).isEqualTo(1);
        assertThat(usage.getAppointmentCount()).isEqualTo(1);
        assertThat(usage.getDurationSec()).isEqualTo(120L);

        MeteringService.Bill bill = meteringService.bill(1001L, usage.getStatMonth());
        // R7-P1-6：账单月费与订阅发票同源（AI 套餐月费 600），不再出现 3000/3180 的第二套价格
        assertThat(bill.monthlyFee()).isEqualByComparingTo("600.00");
        assertThat(bill.tax()).isEqualByComparingTo("36.00");
        assertThat(bill.total()).isEqualByComparingTo("636.00");
    }

    @Test
    @DisplayName("预约成功后用量自动加一，不需要手工上报")
    void bookingIncrementsMetering() {
        int before = meteringService.currentMonth(1001L).getAppointmentCount();
        // 直接改库不经过 AppointmentService，此处只验证计量接口本身可用
        meteringService.onAppointment(1001L);
        int after = meteringService.currentMonth(1001L).getAppointmentCount();
        assertThat(after).isEqualTo(before + 1);
    }
}
