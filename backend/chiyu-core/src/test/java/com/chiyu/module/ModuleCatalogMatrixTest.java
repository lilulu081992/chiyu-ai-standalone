package com.chiyu.module;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 订阅矩阵守卫：菜单权限点必须挂在对应套餐的模块上。
 * <p>
 * 这张表是商务报价与后台开关的唯一依据，一旦有人调整套餐模块却漏改权限归属，
 * 就会出现“买了增长包看不到小程序”或“没买 AI 却能进通话记录”，这里直接失败。
 */
class ModuleCatalogMatrixTest {

    @Test
    @DisplayName("工作台/门诊/知识库/账号权限在四个套餐中都可用")
    void baseCapabilitiesInEverySku() {
        for (String sku : List.of(ModuleCatalog.SKU_FREE, ModuleCatalog.SKU_GROWTH,
                ModuleCatalog.SKU_AI_PHONE, ModuleCatalog.SKU_GROWTH_AI)) {
            assertThat(ModuleCatalog.skuModules(sku)).as(sku)
                    .contains(ModuleCatalog.BASE, ModuleCatalog.KB, ModuleCatalog.CLINIC);
        }
    }

    @Test
    @DisplayName("小程序设置与营销活动只在增长包（400/600）下发")
    void miniappAndMarketingOnlyInGrowth() {
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_GROWTH))
                .contains(ModuleCatalog.MINIAPP, ModuleCatalog.MARKETING);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_GROWTH_AI))
                .contains(ModuleCatalog.MINIAPP, ModuleCatalog.MARKETING);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_FREE))
                .doesNotContain(ModuleCatalog.MINIAPP, ModuleCatalog.MARKETING);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_AI_PHONE))
                .doesNotContain(ModuleCatalog.MINIAPP, ModuleCatalog.MARKETING);
    }

    @Test
    @DisplayName("通话记录/接听转移/外呼回访/通话报表只在 AI 电话包（200/600）下发")
    void callFeaturesOnlyInAiPhone() {
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_AI_PHONE))
                .contains(ModuleCatalog.AI_INBOUND, ModuleCatalog.AI_OUTBOUND);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_GROWTH_AI))
                .contains(ModuleCatalog.AI_INBOUND, ModuleCatalog.AI_OUTBOUND);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_FREE))
                .doesNotContain(ModuleCatalog.AI_INBOUND, ModuleCatalog.AI_OUTBOUND);
        assertThat(ModuleCatalog.skuModules(ModuleCatalog.SKU_GROWTH))
                .doesNotContain(ModuleCatalog.AI_INBOUND, ModuleCatalog.AI_OUTBOUND);
    }

    @Test
    @DisplayName("每个菜单权限点归属的模块与报价表一致")
    void permissionOwnershipMatrix() {
        Map<String, String> expected = new LinkedHashMap<>();
        // 免费：工作台、门店概览
        expected.put("store:view", ModuleCatalog.BASE);
        // 免费：患者档案、预约、病历、收费、排班、对账、库房
        expected.put("clinic:patient:view", ModuleCatalog.CLINIC);
        expected.put("clinic:record:view", ModuleCatalog.CLINIC);
        expected.put("clinic:bill:view", ModuleCatalog.CLINIC);
        expected.put("ops:schedule:view", ModuleCatalog.CLINIC);
        expected.put("ops:finance:view", ModuleCatalog.CLINIC);
        expected.put("ops:inventory:view", ModuleCatalog.CLINIC);
        // 免费：知识库
        expected.put("kb:view", ModuleCatalog.KB);
        // 免费：账号、角色、操作日志、教程、反馈
        expected.put("account:view", ModuleCatalog.BASE);
        expected.put("role:view", ModuleCatalog.BASE);
        expected.put("audit:view", ModuleCatalog.BASE);
        expected.put("tutorial:view", ModuleCatalog.BASE);
        expected.put("feedback:view", ModuleCatalog.BASE);
        // 增长 400：小程序设置、营销活动
        expected.put("miniapp:view", ModuleCatalog.MINIAPP);
        expected.put("miniapp:manage", ModuleCatalog.MINIAPP);
        expected.put("marketing:view", ModuleCatalog.MARKETING);
        expected.put("marketing:manage", ModuleCatalog.MARKETING);
        // AI 200：通话记录、接听/呼叫转移、外呼/回访、通话报表
        expected.put("call:view", ModuleCatalog.AI_INBOUND);
        expected.put("ops:control", ModuleCatalog.AI_INBOUND);
        expected.put("report:view", ModuleCatalog.AI_INBOUND);
        expected.put("ops:followup:view", ModuleCatalog.AI_OUTBOUND);
        expected.put("ops:followup:manage", ModuleCatalog.AI_OUTBOUND);

        expected.forEach((permission, module) -> assertThat(ModuleCatalog.moduleOfPermission(permission))
                .as(permission)
                .isEqualTo(module));
    }

    @Test
    @DisplayName("套餐价格与 AI 分钟快照固定为 0/400/200/600 与 500 分钟")
    void priceAndQuotaSnapshot() {
        assertThat(ModuleCatalog.sku(ModuleCatalog.SKU_FREE).orElseThrow().monthlyFee())
                .isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(ModuleCatalog.sku(ModuleCatalog.SKU_GROWTH).orElseThrow().monthlyFee())
                .isEqualByComparingTo(new BigDecimal("400.00"));
        assertThat(ModuleCatalog.sku(ModuleCatalog.SKU_AI_PHONE).orElseThrow().monthlyFee())
                .isEqualByComparingTo(new BigDecimal("200.00"));
        assertThat(ModuleCatalog.sku(ModuleCatalog.SKU_GROWTH_AI).orElseThrow().monthlyFee())
                .isEqualByComparingTo(new BigDecimal("600.00"));

        for (String sku : List.of(ModuleCatalog.SKU_AI_PHONE, ModuleCatalog.SKU_GROWTH_AI)) {
            ModuleCatalog.SkuDef def = ModuleCatalog.sku(sku).orElseThrow();
            assertThat(def.aiMinutesIncluded()).as(sku).isEqualTo(500);
            assertThat(def.aiOveragePrice()).as(sku).isEqualByComparingTo(new BigDecimal("0.35"));
            assertThat(def.aiMinutesCap()).as(sku).isEqualTo(1000);
            assertThat(def.outboundMinutesCap()).as(sku).isEqualTo(300);
        }
    }

    @Test
    @DisplayName("营销依赖小程序、外呼依赖接听")
    void dependencyRules() {
        assertThat(ModuleCatalog.missingDependencies(Set.of(ModuleCatalog.MARKETING)))
                .anyMatch(message -> message.contains("小程序"));
        assertThat(ModuleCatalog.missingDependencies(Set.of(ModuleCatalog.AI_OUTBOUND)))
                .anyMatch(message -> message.contains("AI 接听"));
        assertThat(ModuleCatalog.missingDependencies(
                Set.of(ModuleCatalog.MINIAPP, ModuleCatalog.MARKETING,
                        ModuleCatalog.AI_INBOUND, ModuleCatalog.AI_OUTBOUND)))
                .isEmpty();
    }
}
