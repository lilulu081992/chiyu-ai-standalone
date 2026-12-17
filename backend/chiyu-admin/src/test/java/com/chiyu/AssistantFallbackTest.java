package com.chiyu;

import com.chiyu.assistant.AssistantService;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** P1-5/6：未配 Key 时规则型指标全部可用，且问句限定有明确提示。 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class AssistantFallbackTest {

    @Autowired private AssistantService assistantService;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
        AuthContext.set(new AuthUser(9200L, "fallback", "降级测试", AuthUser.TYPE_PLATFORM,
                Map.of(1001L, RoleCode.PLATFORM_ADMIN), false));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuthContext.clear();
    }

    private ChartResult ask(String question) {
        Object result = assistantService.ask(new QueryCommand(question, null, null));
        assertThat(result).isInstanceOf(ChartResult.class);
        return (ChartResult) result;
    }

    @Test
    @DisplayName("未配 Key：到店人次不会被误判成实收趋势")
    void visitQuestionDoesNotFallBackToIncome() {
        ChartResult chart = ask("今年每月到店人次趋势");
        assertThat(chart.metric()).isEqualTo("visit.monthly");
        assertThat(chart.warnings()).anyMatch(w -> w.contains("未配置门店 API Key"));
    }

    @Test
    @DisplayName("未配 Key：推荐问题里的规则型指标都能查")
    void allSuggestedRuleMetricsWorkWithoutKey() {
        assertThat(ask("这个月生意怎么样，说说数据").metric()).isEqualTo("store.monthly");
        assertThat(ask("今年复诊率怎么样").metric()).isEqualTo("revisit.rate");
        assertThat(ask("今年各位医生的业绩排行").metric()).isEqualTo("doctor.performance");
        assertThat(ask("还有哪些欠费没收回").metric()).isEqualTo("receivable.outstanding");
    }

    @Test
    @DisplayName("时间限定未支持单月时明确说明当前按全年趋势展示")
    void monthQuestionExplainsAnnualCaliber() {
        ChartResult chart = ask("上个月的总收入是多少");
        assertThat(chart.metric()).isEqualTo("income.monthly");
        assertThat(chart.warnings()).anyMatch(w -> w.contains("上个月") && w.contains("全年趋势"));
    }

    @Test
    @DisplayName("客单价趋势（官方推荐问句）不再 500")
    void customerPriceTrendWorks() {
        ChartResult chart = ask("今年客单价趋势");
        assertThat(chart.metric()).isEqualTo("customer.price");
        assertThat(chart.labels()).hasSize(12);
        assertThat(chart.caliber()).contains("客单价 = 当月实收 ÷ 当月账单数");
    }

    @Test
    @DisplayName("问句点名其它门店时直接拒绝并说明怎么切店，不静默按当前门店数据作答")
    void crossStoreQuestionIsRejectedWithSwitchHint() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ask("望京店上个月收入多少"))
                .isInstanceOf(com.chiyu.common.BizException.class)
                .satisfies(e -> {
                    com.chiyu.common.BizException biz = (com.chiyu.common.BizException) e;
                    assertThat(biz.getCode()).isEqualTo(409);
                    assertThat(biz.getMessage())
                            .contains("望京店")
                            .contains("其它门店")
                            .contains("切换到");
                });
    }
}
