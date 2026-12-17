package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 门诊患者档案（按门店隔离）。
 * <p>
 * 与 {@link Patient}（微信身份，全局表）分开：同一个微信用户在两家门店
 * 各有一份独立档案，clinical 数据不跨门店共享。patientId 为空表示现场建档。
 * <p>
 * deleted 是回收站标记，刻意不用 MyBatis-Plus 的 @TableLogic：
 * 回收站需要"能查到并恢复"，插件自动追加的 is_deleted=0 会让恢复接口查不到记录。
 */
@Data
@TableName("clinic_patient")
public class ClinicPatient {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 关联微信身份，可空 */
    private Long patientId;

    private String chartNo;

    private String name;

    private String phone;

    private String phoneMasked;

    private String sex;

    private LocalDate birthday;

    private String idCardMasked;

    private String address;

    private String allergyHistory;

    private String medicationHistory;

    private String pastHistory;

    private String source;

    private String referrer;

    /** 逗号分隔的标签名 */
    private String tags;

    private String patientGroup;

    /** 当前会员等级编码，空 = 未评级 */
    private String memberLevel;

    /** 达到当前等级的时间 */
    private LocalDateTime memberSince;

    /** 累计实收（收款 - 退款），由流水重算，不手工维护 */
    private BigDecimal totalSpent;

    private String remark;

    /** 合并后指向主档，合并前为 null */
    private Long mergedInto;

    /** 1 回收站 / 0 正常 */
    private Integer deleted;

    /** 1 正常 / 0 归档 */
    private Integer status;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
