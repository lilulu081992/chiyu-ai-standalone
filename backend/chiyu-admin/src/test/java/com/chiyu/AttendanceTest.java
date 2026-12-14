package com.chiyu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.attendance.AttendanceService;
import com.chiyu.attendance.AttendanceService.BatchResult;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AttendanceRecord;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.Employee;
import com.chiyu.domain.EmployeeSchedule;
import com.chiyu.dto.AttendanceCommands.AttendanceCommand;
import com.chiyu.dto.AttendanceCommands.EmployeeCommand;
import com.chiyu.dto.AttendanceCommands.ScheduleBatchCommand;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.DoctorShiftMapper;
import com.chiyu.repository.EmployeeScheduleMapper;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v36 考勤排班回归测试。
 * <p>
 * 关注三件事：排班不能重复、打卡必须依据排班、迟到早退与工时算得准。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class AttendanceTest {

    @Autowired private AttendanceService service;

    @Autowired private DoctorMapper doctorMapper;

    @Autowired private DoctorShiftMapper doctorShiftMapper;

    @Autowired private EmployeeScheduleMapper scheduleMapper;

    @Test
    @DisplayName("关联医生后：排班同步生成出诊，删除只回收同步班次")
    void doctorShiftSync() {
        Doctor d = new Doctor();
        d.setTenantId(1001L);
        d.setCode("D-SYNC");
        d.setName("同步医生");
        d.setStatus(1);
        doctorMapper.insert(d);

        Employee e = service.createEmployee(new EmployeeCommand("T900", "同步医生员工", "医师", "口腔科",
                null, "ACTIVE", LocalDate.of(2024, 1, 1), null, d.getId()));
        assertThat(e.getDoctorId()).isEqualTo(d.getId());

        LocalDate day = LocalDate.now().plusDays(1);
        service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()), day, day, "早班", null, null, false, null));
        List<DoctorShift> shifts = doctorShiftMapper.selectList(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getTenantId, 1001L)
                .eq(DoctorShift::getDoctorId, d.getId())
                .eq(DoctorShift::getShiftDate, day));
        assertThat(shifts).hasSize(1);
        assertThat(shifts.get(0).getStartTime()).isEqualTo("08:00");
        assertThat(shifts.get(0).getEndTime()).isEqualTo("16:00");
        assertThat(shifts.get(0).getReason()).isEqualTo("考勤排班同步");

        EmployeeSchedule s = scheduleMapper.selectOne(new LambdaQueryWrapper<EmployeeSchedule>()
                .eq(EmployeeSchedule::getEmployeeId, e.getId())
                .eq(EmployeeSchedule::getWorkDate, day));
        service.deleteSchedule(s.getId());
        assertThat(doctorShiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, d.getId())
                .eq(DoctorShift::getShiftDate, day))).isZero();

        // 人工维护的医生班次不被考勤删除
        LocalDate day2 = LocalDate.now().plusDays(2);
        service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()), day2, day2, "早班", null, null, false, null));
        DoctorShift manual = doctorShiftMapper.selectOne(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, d.getId())
                .eq(DoctorShift::getShiftDate, day2));
        manual.setReason("人工调整");
        doctorShiftMapper.updateById(manual);
        EmployeeSchedule s2 = scheduleMapper.selectOne(new LambdaQueryWrapper<EmployeeSchedule>()
                .eq(EmployeeSchedule::getEmployeeId, e.getId())
                .eq(EmployeeSchedule::getWorkDate, day2));
        service.deleteSchedule(s2.getId());
        assertThat(doctorShiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, d.getId())
                .eq(DoctorShift::getShiftDate, day2))).isEqualTo(1);
    }

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Employee employee(String empNo, String name) {
        return service.createEmployee(new EmployeeCommand(empNo, name, "医师", "正畸科",
                "13500001111", "ACTIVE", LocalDate.of(2024, 1, 1), null));
    }

    @Test
    @DisplayName("员工工号唯一，离职后不能排班与打卡")
    void employeeRules() {
        Employee e = employee("T001", "考勤甲");
        assertThat(e.getStatus()).isEqualTo("ACTIVE");
        assertThatThrownBy(() -> employee("T001", "重复工号"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        service.updateEmployee(e.getId(), new EmployeeCommand(null, null, null, null, null, "LEFT", null, null));
        assertThatThrownBy(() -> service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 1), "早班", null, null, false, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("离职");
        assertThatThrownBy(() -> service.clockIn(e.getId(),
                LocalDateTime.of(2026, 8, 1, 8, 0), "测试"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("离职");
    }

    @Test
    @DisplayName("批量排班：跳过重复班次，工作日模式跳过周末")
    void batchSchedule() {
        Employee e = employee("T002", "考勤乙");
        BatchResult first = service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 3), "早班", null, null, false, null));
        assertThat(first.created()).isEqualTo(3);
        assertThat(first.skipped()).isZero();

        BatchResult again = service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 3), "早班", null, null, false, null));
        assertThat(again.created()).isZero();
        assertThat(again.skipped()).isEqualTo(3);

        // 2026-08-01 周六、02 周日：工作日模式只留 03
        Employee f = employee("T003", "考勤丙");
        BatchResult workday = service.batchSchedule(new ScheduleBatchCommand(List.of(f.getId()),
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 3), "中班", null, null, true, null));
        assertThat(workday.created()).isEqualTo(1);

        List<EmployeeSchedule> list = service.schedules("2026-08", null, null, f.getId());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getWorkDate()).isEqualTo(LocalDate.of(2026, 8, 3));
        assertThatThrownBy(() -> service.deleteSchedule(list.get(0).getId()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("历史排班");
    }

    @Test
    @DisplayName("打卡：按排班算迟到早退与工时，重复打卡与无排班打卡被拒")
    void clockFlow() {
        Employee e = employee("T004", "考勤丁");
        service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()),
                LocalDate.of(2026, 8, 4), LocalDate.of(2026, 8, 4), "早班", null, null, false, null));

        AttendanceRecord in = service.clockIn(e.getId(), LocalDateTime.of(2026, 8, 4, 8, 20), "测试");
        assertThat(in.getStatus()).isEqualTo("LATE");
        assertThat(in.getLateMinutes()).isEqualTo(20);
        assertThatThrownBy(() -> service.clockIn(e.getId(),
                LocalDateTime.of(2026, 8, 4, 8, 30), "测试"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("重复打卡");

        AttendanceRecord out = service.clockOut(e.getId(), LocalDateTime.of(2026, 8, 4, 15, 30), "测试");
        assertThat(out.getStatus()).isEqualTo("LATE_EARLY");
        assertThat(out.getEarlyMinutes()).isEqualTo(30);
        assertThat(out.getWorkMinutes()).isEqualTo(430);

        assertThatThrownBy(() -> service.clockIn(e.getId(),
                LocalDateTime.of(2026, 8, 5, 8, 0), "测试"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("没有排班");
    }

    @Test
    @DisplayName("补录覆盖当天记录，月度统计能算出缺卡与工时")
    void manualAndStats() {
        Employee e = employee("T005", "考勤戊");
        service.batchSchedule(new ScheduleBatchCommand(List.of(e.getId()),
                LocalDate.of(2026, 8, 6), LocalDate.of(2026, 8, 8), "早班", null, null, false, null));

        service.clockIn(e.getId(), LocalDateTime.of(2026, 8, 6, 8, 0), "测试");
        service.clockOut(e.getId(), LocalDateTime.of(2026, 8, 6, 16, 0), "测试");

        AttendanceRecord leave = service.manual(new AttendanceCommand(e.getId(),
                LocalDate.of(2026, 8, 7), "LEAVE", null, null, "年假"), "测试");
        assertThat(leave.getSource()).isEqualTo("MANUAL");
        assertThat(leave.getStatus()).isEqualTo("LEAVE");

        // 同一天再补录 → 覆盖而不是新增
        service.manual(new AttendanceCommand(e.getId(), LocalDate.of(2026, 8, 7), "LEAVE",
                LocalDateTime.of(2026, 8, 7, 9, 0), LocalDateTime.of(2026, 8, 7, 18, 0), "年假更正"),
                "测试");
        assertThat(service.records(LocalDate.of(2026, 8, 7), LocalDate.of(2026, 8, 7), e.getId(), null))
                .hasSize(1);

        AttendanceService.AttendanceStats stats = service.stats("2026-08");
        assertThat(stats.scheduledDays()).isGreaterThanOrEqualTo(3);
        assertThat(stats.monthMissing()).isGreaterThanOrEqualTo(1);
        assertThat(stats.monthWorkHours()).isGreaterThanOrEqualTo(8);
        assertThat(stats.employeeCount()).isGreaterThanOrEqualTo(1);
    }
}
