package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 医生与本地排班。
 * <p>
 * v2 不依赖 HIS 给出可约时段，改为 {@code scheduleDays} + {@code scheduleSlots}
 * 本地生成候选时段，再扣除已占用的预约。接 HIS 后这两个字段可退化为兜底数据。
 */
@Data
@TableName("doctor")
public class Doctor {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /**
     * 医生编号，门店内唯一，如 D001。
     * <p>
     * 界面一律展示编号+姓名，不暴露雪花 ID —— 前台记不住 19 位数字，
     * 手填 ID 正是 v7 排班页报「医生不存在」的根源。
     */
    private String code;

    private String name;

    /** 主任医师 / 副主任医师 / 主治医师 */
    private String title;

    private String specialty;

    /** ISO 星期几，逗号分隔，如 "1,2,3,4,5" */
    private String scheduleDays;

    /** 可约时段，逗号分隔 HH:mm */
    private String scheduleSlots;

    /** HIS 中的医生 ID，接 HIS 后使用 */
    private String hisDoctorId;

    private Integer status;
}
