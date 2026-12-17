package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 处置单：一次就诊里「医生实际做了什么、该收多少钱」的单据头。
 * <p>
 * 与治疗计划的区别：计划是「准备怎么做」（可跨多诊次、带分期收款），
 * 处置单是「这一次做完了什么」，做完即出账。两者的金额都由明细在服务端重算，
 * 前端传来的汇总一律不采信。
 * <p>
 * 状态机：DRAFT → CONFIRMED → IN_PROGRESS → COMPLETED → CHARGED;
 * 未收费（bill_id 为空或其收费单已作废）前可从任意非终态转 VOID。
 * <p>
 * {@code techAmount + materialAmount = totalAmount} 是技耗分离的对账口径：
 * 日报、技工成本、耗材占比都按这两个字段拆，不再从项目名猜。
 */
@Data
@TableName("treatment_order")
public class TreatmentOrder {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    /** 来源就诊，可为空（前台直接开单） */
    private Long visitId;

    private String orderNo;

    /** 处置摘要，为空时由明细名称派生，仅用于列表展示 */
    private String title;

    private Long doctorId;

    private String doctorName;

    /** DRAFT / CONFIRMED / IN_PROGRESS / COMPLETED / CHARGED / VOID */
    private String status;

    /** 明细金额合计，服务端计算 */
    private BigDecimal totalAmount;

    /** 其中技术费合计 */
    private BigDecimal techAmount;

    /** 其中材料费合计 */
    private BigDecimal materialAmount;

    /** 优惠金额，报价时计算、收费时固化 */
    private BigDecimal discountAmount;

    /** 应收 = 合计 - 优惠 */
    private BigDecimal receivable;

    /** 收费单；账单作废后允许重收并替换 */
    private Long billId;

    /** MANUAL 手工 / RECORD 病历带出 / PLAN 治疗计划 */
    private String source;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
