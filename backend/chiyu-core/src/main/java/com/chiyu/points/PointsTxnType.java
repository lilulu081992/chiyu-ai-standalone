package com.chiyu.points;

/**
 * 积分流水类型。
 * <p>
 * 之前是散落在各 Service 里的字符串字面量，容易出现拼写漂移、也无法统一判断
 * 「这一笔是增加还是减少」。小程序端只需要按 {@link #direction()} 呈现增加/减少，
 * 后台与运营则可以用 {@link #label()} 看到更细的来源。
 */
public enum PointsTxnType {

    /** 门店后台手工赠送 / 发放 */
    GRANT("赠送", Direction.IN),
    /** 分享小程序，好友首次进入后给推荐人的奖励 */
    SHARE("分享奖励", Direction.IN),
    /** 参与营销活动领取的积分奖励 */
    CAMPAIGN("活动奖励", Direction.IN),
    /** 账单作废后返还已抵扣的积分 */
    RELEASE("作废返还", Direction.IN),
    /** 门店后台手工扣减 */
    DEDUCT("扣减", Direction.OUT),
    /** 收费开单时抵扣现金 */
    REDEEM("收费抵扣", Direction.OUT);

    public enum Direction {
        /** 积分增加 */
        IN,
        /** 积分减少 */
        OUT
    }

    private final String label;
    private final Direction direction;

    PointsTxnType(String label, Direction direction) {
        this.label = label;
        this.direction = direction;
    }

    public String label() {
        return label;
    }

    public Direction direction() {
        return direction;
    }

    public boolean incoming() {
        return direction == Direction.IN;
    }

    /** 历史数据兜底：未知类型按「增加」展示，但保留原始字符串，不让页面报错。 */
    public static PointsTxnType of(String raw) {
        if (raw == null || raw.isBlank()) {
            return GRANT;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return GRANT;
        }
    }
}
