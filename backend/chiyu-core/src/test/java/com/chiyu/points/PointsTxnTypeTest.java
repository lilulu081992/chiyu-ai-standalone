package com.chiyu.points;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * v21 积分类型枚举：小程序端只按「增加 / 减少」呈现，
 * 后台与运营仍能看到中文来源名称，方向必须由枚举统一判定而不是散落的字符串。
 */
class PointsTxnTypeTest {

    @Test
    @DisplayName("六种流水类型的中文名与增减方向固定")
    void labelsAndDirections() {
        assertThat(PointsTxnType.GRANT.label()).isEqualTo("赠送");
        assertThat(PointsTxnType.SHARE.label()).isEqualTo("分享奖励");
        assertThat(PointsTxnType.CAMPAIGN.label()).isEqualTo("活动奖励");
        assertThat(PointsTxnType.RELEASE.label()).isEqualTo("作废返还");
        assertThat(PointsTxnType.DEDUCT.label()).isEqualTo("扣减");
        assertThat(PointsTxnType.REDEEM.label()).isEqualTo("收费抵扣");

        assertThat(PointsTxnType.GRANT.direction()).isEqualTo(PointsTxnType.Direction.IN);
        assertThat(PointsTxnType.SHARE.incoming()).isTrue();
        assertThat(PointsTxnType.CAMPAIGN.incoming()).isTrue();
        assertThat(PointsTxnType.RELEASE.incoming()).isTrue();
        assertThat(PointsTxnType.DEDUCT.incoming()).isFalse();
        assertThat(PointsTxnType.REDEEM.incoming()).isFalse();
    }

    @Test
    @DisplayName("历史或未知类型按增加兜底，不让明细页报错")
    void unknownTypeFallsBack() {
        assertThat(PointsTxnType.of(null)).isEqualTo(PointsTxnType.GRANT);
        assertThat(PointsTxnType.of("  ")).isEqualTo(PointsTxnType.GRANT);
        assertThat(PointsTxnType.of("legacy_reward")).isEqualTo(PointsTxnType.GRANT);
        assertThat(PointsTxnType.of(" share ")).isEqualTo(PointsTxnType.SHARE);
        assertThat(PointsTxnType.of("REDEEM").direction()).isEqualTo(PointsTxnType.Direction.OUT);
    }
}
