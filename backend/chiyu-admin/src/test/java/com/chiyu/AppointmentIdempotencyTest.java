package com.chiyu;

import com.chiyu.appointment.AppointmentService;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.dto.BookCommand;
import com.chiyu.repository.AppointmentMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 预约幂等验证：这是整个系统最关键的一条不变量。
 * 同一通电话对同一号源重复提交，只能产生一条预约。
 * <p>
 * 号源日期与时段从 {@link CatalogService} 动态取，避免测试依赖"今天星期几"。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class AppointmentIdempotencyTest {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private AppointmentMapper appointmentMapper;

    @Autowired
    private CatalogService catalogService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /** 取医生 3001 第一个可约的日期+时段，保证测试不依赖运行日期 */
    private String[] firstFreeSlot() {
        Doctor doctor = catalogService.doctorById(3001L);
        for (int i = 1; i <= 14; i++) {
            LocalDate date = LocalDate.now().plusDays(i);
            List<String> free = catalogService.availableSlots(doctor, date);
            if (free.size() >= 2) {
                return new String[]{date.toString(), free.get(0), free.get(1)};
            }
        }
        throw new IllegalStateException("未来两周内没有可约时段，测试数据异常");
    }

    @Test
    @DisplayName("同一会话同一号源重复提交，返回同一条预约")
    void sameRequestShouldReturnSameAppointment() {
        String[] slot = firstFreeSlot();
        LocalDate date = LocalDate.parse(slot[0]);
        BookCommand cmd = new BookCommand(9001L, 3001L, 2001L, date, slot[1], "王芳", "13856785678");

        Appointment first = appointmentService.book(cmd);
        Appointment second = appointmentService.book(cmd);

        assertThat(first.getId()).isNotNull();
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(second.getStatus()).isEqualTo("CONFIRMED");
        assertThat(second.getNotified()).isEqualTo(1);

        Long count = appointmentMapper.selectCount(null);
        assertThat(count).isEqualTo(1L);
    }

    @Test
    @DisplayName("同一会话不同时段产生两条独立预约")
    void differentTimeShouldCreateAnotherAppointment() {
        String[] slot = firstFreeSlot();
        LocalDate date = LocalDate.parse(slot[0]);
        BookCommand a1 = new BookCommand(9002L, 3001L, 2001L, date, slot[1], "李明", "13900001111");
        BookCommand a2 = new BookCommand(9002L, 3001L, 2001L, date, slot[2], "李明", "13900001111");

        Appointment first = appointmentService.book(a1);
        Appointment second = appointmentService.book(a2);

        assertThat(second.getId()).isNotEqualTo(first.getId());
    }

    @Test
    @DisplayName("手机号只存脱敏值，不落明文")
    void phoneShouldBeMasked() {
        String[] slot = firstFreeSlot();
        Appointment appt = appointmentService.book(new BookCommand(
                9003L, 3001L, 2004L, LocalDate.parse(slot[0]), slot[1], "赵强", "13812345678"));

        assertThat(appt.getPatientPhoneMasked()).isEqualTo("138****5678");
        assertThat(appt.getPatientPhoneMasked()).doesNotContain("1234");
    }

    @Test
    @DisplayName("已被占用的时段不能再次下单")
    void bookedSlotShouldBeRejected() {
        String[] slot = firstFreeSlot();
        LocalDate date = LocalDate.parse(slot[0]);
        appointmentService.book(new BookCommand(9004L, 3001L, 2001L, date, slot[1], "孙丽", "13700001111"));

        // 另一个会话抢同一时段，应失败
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        appointmentService.book(new BookCommand(
                                9005L, 3001L, 2001L, date, slot[1], "周涛", "13700002222")))
                .isInstanceOf(com.chiyu.common.BizException.class)
                .hasMessageContaining("约走");
    }

    @Test
    @DisplayName("幂等键对同一号源稳定，对不同号源不同")
    void idempotencyKeyShouldBeStable() {
        LocalDate date = LocalDate.of(2026, 12, 10);
        String k1 = AppointmentService.idempotencyKey(1001L, 1L, 3001L, date, "09:00");
        String k2 = AppointmentService.idempotencyKey(1001L, 1L, 3001L, date, "09:00");
        String k3 = AppointmentService.idempotencyKey(1001L, 1L, 3001L, date, "09:30");

        assertThat(k1).isEqualTo(k2);
        assertThat(k1).isNotEqualTo(k3);
        assertThat(k1).hasSize(64);
    }
}
