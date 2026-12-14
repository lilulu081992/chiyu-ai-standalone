package com.chiyu.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** 考勤排班请求体。 */
public final class AttendanceCommands {

    private AttendanceCommands() {
    }

    /** 员工新建/编辑。 */
    public record EmployeeCommand(String empNo, String name, String role, String department,
                                  String phone, String status, LocalDate joinDate, String remark,
                                  Long doctorId) {

        /** 兼容未接医生档案的旧调用。 */
        public EmployeeCommand(String empNo, String name, String role, String department,
                               String phone, String status, LocalDate joinDate, String remark) {
            this(empNo, name, role, department, phone, status, joinDate, remark, null);
        }
    }

    /** 批量排班：employeeIds + 日期区间 + 班次。 */
    public record ScheduleBatchCommand(List<Long> employeeIds, LocalDate from, LocalDate to,
                                       String shift, LocalTime startTime, LocalTime endTime,
                                       Boolean workdayOnly, String remark) {
    }

    /** 手工补录考勤。 */
    public record AttendanceCommand(Long employeeId, LocalDate workDate, String status,
                                    LocalDateTime clockIn, LocalDateTime clockOut, String remark) {
    }
}
