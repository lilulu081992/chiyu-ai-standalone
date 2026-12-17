package com.chiyu.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 处置单（treatment_order）的写入命令。
 * <p>
 * 金额字段全部由服务端重算：引用价目时按价目快照取值，未引用价目的手工项才使用
 * 前端传来的单价。{@code techFee} / {@code materialFee} 表示「本行合计」的技耗拆分，
 * 两者未填时默认全部计入技术费；填了就必须与单价 × 数量一致，否则直接拒绝。
 */
public final class TreatmentOrderCommands {

    private TreatmentOrderCommands() {
    }

    /**
     * 处置明细。{@code chargeItemId} 非空时名称、单价、分类、医保类别、技耗拆分
     * 全部取服务端价目，前端传的 itemName / unitPrice 被忽略。
     */
    public record ItemCommand(
            Long chargeItemId,
            String toothCode,
            String itemName,
            String itemKind,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal techFee,
            BigDecimal materialFee,
            Long executorId,
            String executorName,
            String remark) {

        /** 引用价目的常用写法：只给价目和数量，价格与技耗拆分由服务端带出 */
        public ItemCommand(Long chargeItemId, String toothCode, BigDecimal quantity) {
            this(chargeItemId, toothCode, null, null, quantity, null, null, null, null, null, null);
        }

        /** 手工项的常用写法：不引用价目，自己给名称与单价 */
        public ItemCommand(String itemName, String toothCode, BigDecimal quantity, BigDecimal unitPrice) {
            this(null, toothCode, itemName, null, quantity, unitPrice, null, null, null, null, null);
        }
    }

    /**
     * 开单 / 改单。开单只产生草稿，改单只允许在未完成前进行；
     * {@code discountAmount} 可空，空视为 0。
     */
    public record OrderCommand(
            Long clinicPatientId,
            Long visitId,
            String title,
            Long doctorId,
            String doctorName,
            BigDecimal discountAmount,
            String source,
            String remark,
            List<ItemCommand> items) {
    }

    public record StatusCommand(String status) {
    }

    /**
     * 收费：把处置单转成收费单。{@code discountAmount} 非空时覆盖单据上的优惠，
     * 代金券与积分走与手工开单同一套校验，金额仍由服务端重算。
     */
    public record ChargeCommand(
            BigDecimal discountAmount,
            String couponCode,
            Integer pointsUsed,
            String remark) {
    }

    /** 报价：不落库，只回算技耗拆分与应收，供前台在开单前给患者看价。 */
    public record QuoteCommand(
            BigDecimal discountAmount,
            List<ItemCommand> items) {
    }
}
