package com.chiyu.kb;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.KbArticle;
import com.chiyu.dto.KbArticleCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地知识库检索与金额守卫。
 * <p>
 * 这组用例守的是三条边界：门店隔离、停用即不可见、含未登记金额的答案不得播报。
 * 第三条是最容易出事的一条——运营改了价目表忘了改话术，患者就会听到过期价格。
 */
@SpringBootTest
@ActiveProfiles("local")
class KbServiceTest {

    private static final Long TENANT_A = 1001L;
    private static final Long TENANT_B = 1002L;

    @Autowired
    private KbService kbService;

    @Autowired
    private MoneyGuard moneyGuard;

    @BeforeEach
    void bindTenant() {
        TenantContext.set(TENANT_A);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("按关键词命中，且答案可直接播报")
    void hitsByKeyword() {
        KbService.KbReply reply = kbService.answer("能刷医保吗");
        assertThat(reply.hit()).isTrue();
        assertThat(reply.answer()).contains("医保");
        assertThat(reply.score()).isGreaterThanOrEqualTo(10);
    }

    @Test
    @DisplayName("换了说法仍能命中（口语别名起作用）")
    void hitsByAlias() {
        // 问题写的是"可以用医保卡吗"，患者说的是"社保能报销吗"
        assertThat(kbService.answer("社保能报销吗").hit()).isTrue();
        assertThat(kbService.answer("医保卡能用吗").hit()).isTrue();
    }

    @Test
    @DisplayName("完全无关的话不命中，交给转人工兜底")
    void missesUnrelated() {
        KbService.KbReply reply = kbService.answer("今天天气不错");
        assertThat(reply.hit()).isFalse();
        assertThat(reply.reason()).isEqualTo("未命中");
    }

    @Test
    @DisplayName("停用的条目不参与检索")
    void disabledNotReturned() {
        KbArticle article = kbService.create(new KbArticleCommand(
                "可以用花呗分期吗", "可以，支持花呗分期，具体期数到院前台确认。",
                "花呗,分期,分期付款", "医保", 10, 1));
        assertThat(kbService.answer("可以用花呗分期吗").hit()).isTrue();

        kbService.setStatus(article.getId(), 0);
        assertThat(kbService.answer("可以用花呗分期吗").hit()).isFalse();
    }

    @Test
    @DisplayName("答案含价目表之外的金额时拒绝播报")
    void rejectsUnknownAmount() {
        Long id = kbService.create(new KbArticleCommand(
                "隐适美多少钱", "隐适美全口大概 39999 元，含两次复查。",
                "隐适美,全隐形,隐适美价格", "价格", 10, 1)).getId();

        KbService.KbReply reply = kbService.answer("隐适美多少钱");
        assertThat(reply.hit()).isFalse();
        assertThat(reply.reason()).contains("金额校验未通过");

        // 换成价目表里真实存在的价格，就可以播报
        kbService.update(id, new KbArticleCommand(
                "隐适美多少钱", "隐适美全口 12800 元起，含两次复查。",
                "隐适美,全隐形,隐适美价格", "价格", 10, 1));
        KbService.KbReply ok = kbService.answer("隐适美多少钱");
        assertThat(ok.hit()).isTrue();
        assertThat(ok.answer()).contains("12800");
    }

    @Test
    @DisplayName("金额守卫：小额数字与时间单位不被误判为价格")
    void moneyGuardIgnoresSmallNumbers() {
        assertThat(moneyGuard.findUnknownAmounts("拔牙后 2 小时内不要进食，3 天后复诊")).isEmpty();
        assertThat(moneyGuard.findUnknownAmounts("洗牙 298 元")).isEmpty();
        assertThat(moneyGuard.findUnknownAmounts("种植牙 3999 元")).isNotEmpty();
        assertThat(moneyGuard.findUnknownAmounts("全口 1.2 万")).isNotEmpty();
    }

    @Test
    @DisplayName("门店隔离：望京店的条目不会被国贸店的来电命中")
    void tenantIsolation() {
        TenantContext.set(TENANT_B);
        KbService.KbReply b = kbService.answer("能刷医保吗");
        assertThat(b.hit()).isTrue();
        assertThat(b.answer()).contains("望京店");

        TenantContext.set(TENANT_A);
        KbService.KbReply a = kbService.answer("能刷医保吗");
        assertThat(a.answer()).doesNotContain("望京店");
    }

    @Test
    @DisplayName("同一门店问题不可重复，重复创建给出明确提示")
    void duplicateQuestionRejected() {
        kbService.create(new KbArticleCommand("牙齿美白怎么收费", "冷光美白到院评估。",
                "美白,冷光,牙齿变白", "价格", 5, 1));
        try {
            kbService.create(new KbArticleCommand("牙齿美白怎么收费", "另一段答案。",
                    "美白", "价格", 5, 1));
            org.assertj.core.api.Assertions.fail("应当拒绝重复问题");
        } catch (com.chiyu.common.BizException e) {
            assertThat(e.getMessage()).contains("已存在");
        }
    }

    @Test
    @DisplayName("命中计数会累加，供运营看话术使用情况")
    void hitCountIncrements() {
        KbArticle before = kbService.list("拔牙后多久可以吃东西", null, null).get(0);
        int start = before.getHitCount() == null ? 0 : before.getHitCount();
        kbService.answer("拔牙后多久可以吃东西");
        KbArticle after = kbService.list("拔牙后多久可以吃东西", null, null).get(0);
        assertThat(after.getHitCount()).isEqualTo(start + 1);
    }

    @Test
    @DisplayName("概览统计返回条数与命中总数")
    void statsShape() {
        var stats = kbService.stats();
        assertThat(stats).containsKeys("total", "enabled", "disabled", "totalHits", "top");
        assertThat((Integer) stats.get("total")).isGreaterThan(0);
        assertThat((List<?>) stats.get("top")).isNotEmpty();
    }
}
