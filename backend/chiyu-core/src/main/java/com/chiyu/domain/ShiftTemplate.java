package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 周期性排班模板：医生 × 星期 × 时段。
 * <p>
 * 模板只是「批量生成器」，本身不是号源：真正参与号源判断的仍是 {@link DoctorShift}。
 * 这样模板改版不会影响已经生成的班次，也不会出现「模板即号源」导致的重复占用。
 * <p>
 * (tenant_id, doctor_id, weekday, start_time) 唯一，保存同一时段只会更新不会堆数据。
 */
@Data
@TableName("shift_template")
public class ShiftTemplate {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long doctorId;

    /** 姓名快照：医生改名不影响历史模板展示 */
    private String doctorName;

    /** 1=周一 … 7=周日（ISO），与 doctor.schedule_days 口径一致 */
    private Integer weekday;

    /** HH:mm */
    private String startTime;

    /** HH:mm */
    private String endTime;

    /** 号源粒度，仅允许 15/20/30/60 */
    private Integer slotMinutes;

    /** 默认椅位，可空 */
    private Long chairId;

    /** NORMAL 出诊 / OFF 停诊 */
    private String status;

    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
