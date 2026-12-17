package com.chiyu.dto;

import java.math.BigDecimal;

/** 会员规则维护命令。 */
public final class MembershipCommands {

    private MembershipCommands() {
    }

    /**
     * 新建 / 编辑等级。{@code discountRate} 是折后价与原价之比（0.9000 = 9 折），
     * 必须落在 (0, 1]；门槛按累计实收计算，含本数。
     */
    public record RuleCommand(
            String levelCode,
            String levelName,
            BigDecimal thresholdAmount,
            BigDecimal discountRate,
            BigDecimal pointsRate,
            Integer sortNo,
            String remark) {
    }
}
