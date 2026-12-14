package com.chiyu.dto;

import java.math.BigDecimal;

/** 营销后台手工发放代金券与积分调整命令。 */
public final class MarketingCommands {

    private MarketingCommands() {
    }

    /** 门店手工发券；面额为整数元，有效期默认 30 天。 */
    public record CouponGrantCommand(
            Long clinicPatientId,
            BigDecimal amount,
            BigDecimal minSpend,
            Integer validDays,
            String remark) {
    }

    /** 手工增减积分；amount 为正表示增加，为负表示扣除。 */
    public record PointsAdjustCommand(
            Long clinicPatientId,
            Integer amount,
            String remark) {
    }

    /** 门店自定义积分兑换比例：多少积分抵 1 元。 */
    public record PointsRateCommand(Integer pointsPerYuan) {
    }

    /** 好友通过分享首次进入时，给推荐人发放的积分数。 */
    public record ShareRewardCommand(Integer points) {
    }
}
