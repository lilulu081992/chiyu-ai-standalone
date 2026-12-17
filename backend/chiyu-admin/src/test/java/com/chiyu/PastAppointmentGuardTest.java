package com.chiyu;

import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.dto.OpsCommands.AppointmentCommand;
import com.chiyu.dto.OpsCommands.RescheduleCommand;
import com.chiyu.ops.ScheduleService;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** P1-7：后台手工预约与改约都不能落到过去日期。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class PastAppointmentGuardTest {

    @Autowired private ScheduleService scheduleService;
    @Autowired private CatalogService catalogService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
        AuthContext.set(new AuthUser(9300L, "pastguard", "日期校验", AuthUser.TYPE_PLATFORM,
                Map.of(1001L, RoleCode.PLATFORM_ADMIN), false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuthContext.clear();
    }

    private String[] freeSlot() {
        Doctor doctor = catalogService.doctorById(3001L);
        for (int i = 1; i <= 14; i++) {
            LocalDate date = LocalDate.now().plusDays(i);
            List<String> free = catalogService.availableSlots(doctor, date);
            if (!free.isEmpty()) {
                return new String[]{date.toString(), free.get(0)};
            }
        }
        throw new IllegalStateException("未来两周内没有可约时段，测试数据异常");
    }

    @Test
    @DisplayName("创建预约：过去日期直接拒绝")
    void rejectsPastDateOnCreate() {
        AppointmentCommand cmd = new AppointmentCommand(3001L, "过去日期测试", "13900000998",
                LocalDate.of(2020, 1, 1), "10:00", null, null, null);
        assertThatThrownBy(() -> scheduleService.create(cmd))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("就诊日期不能早于今天");
    }

    @Test
    @DisplayName("改约：过去日期直接拒绝")
    void rejectsPastDateOnReschedule() {
        String[] slot = freeSlot();
        Appointment appointment = scheduleService.create(new AppointmentCommand(3001L, "改约日期测试",
                "13900000997", LocalDate.parse(slot[0]), slot[1], null, null, null));
        RescheduleCommand cmd = new RescheduleCommand(LocalDate.of(2020, 1, 1), "10:00", "测试过去日期");
        assertThatThrownBy(() -> scheduleService.reschedule(appointment.getId(), cmd))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("新就诊日期不能早于今天");
    }
}
