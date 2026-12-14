package com.chiyu.module;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 门店可订阅的模块与套餐目录。
 * <p>
 * 订阅单位是<b>门店</b>而不是商户：同一份合同下，A 店可以只买基础版，
 * B 店买增长包，C 店再叠加 AI 电话。
 * <p>
 * 模块对应一组菜单与接口权限：模块关闭后菜单不下发，接口也会被
 * {@code AuthInterceptor} 拒绝。基础模块（门店/账号/知识库/门诊）免费且强制，
 * 避免平台误操作把客户锁在系统外。
 */
public final class ModuleCatalog {

    public static final String BASE = "base";
    public static final String KB = "kb";
    public static final String CLINIC = "clinic";
    public static final String MINIAPP = "miniapp";
    public static final String MARKETING = "marketing";
    public static final String AI_INBOUND = "ai_inbound";
    public static final String AI_OUTBOUND = "ai_outbound";

    public static final String SKU_FREE = "FREE";
    public static final String SKU_GROWTH = "GROWTH";
    public static final String SKU_AI_PHONE = "AI_PHONE";
    public static final String SKU_GROWTH_AI = "GROWTH_AI";

    /** 模块定义：编码、名称、分组、说明、是否强制、包含的权限点 */
    public record ModuleDef(String code, String name, String group, String description,
                            boolean mandatory, List<String> permissions) {
    }

    /** 套餐定义：模块预设 + AI 分钟与价格快照 */
    public record SkuDef(String code, String name, String description, BigDecimal monthlyFee,
                         List<String> moduleCodes, int aiMinutesIncluded,
                         BigDecimal aiOveragePrice, int aiMinutesCap, int outboundMinutesCap) {
    }

    private static final List<ModuleDef> MODULES = List.of(
            new ModuleDef(BASE, "基础管理", "基础",
                    "门店概览、账号、角色、教程、使用反馈与操作日志", true,
                    List.of("store:view", "account:view", "account:manage",
                            "role:view", "role:manage", "tutorial:view",
                            "feedback:view", "feedback:submit", "audit:view", "usage:view")),
            new ModuleDef(KB, "知识库", "基础",
                    "本地话术与长尾问答，提升 AI 回答准确率", true,
                    List.of("kb:view", "kb:manage")),
            new ModuleDef(CLINIC, "门诊经营", "基础",
                    "患者档案、电子病历、收费、排班、对账与库房", true,
                    List.of("clinic:workbench", "clinic:patient:view", "clinic:patient:manage",
                            "clinic:record:view", "clinic:record:manage",
                            "clinic:bill:view", "clinic:bill:manage",
                            "ops:schedule:view", "ops:schedule:manage",
                            // v41：椅位与排班模板同属门诊经营（免费模块），
                            // 牙周指标挂在门诊模块下，避免未订阅增长包的门店录不了牙周病历
                            "ops:schedule:chair", "ops:schedule:template",
                            "clinic:oralexam:view", "clinic:oralexam:manage", "clinic:oralexam:perio",
                            "ops:finance:view", "ops:finance:manage",
                            "ops:inventory:view", "ops:inventory:manage")),
            new ModuleDef(MINIAPP, "患者小程序", "增长",
                    "门店小程序入口、在线预约与活动展示", false,
                    List.of("miniapp:view", "miniapp:manage")),
            new ModuleDef(MARKETING, "营销活动", "增长",
                    "代金券与积分活动，联动患者小程序发放奖励；依赖患者小程序", false,
                    List.of("marketing:view", "marketing:manage")),
            new ModuleDef(AI_INBOUND, "AI 电话接听", "AI 电话",
                    "患者来电由 AI 接听；关闭或超量后来电自动回落到门店原号码", false,
                    List.of("call:view", "ops:control", "report:view")),
            new ModuleDef(AI_OUTBOUND, "AI 电话外呼", "AI 电话",
                    "回访随访与 AI 外呼队列；关闭后相关菜单和接口不可用", false,
                    List.of("ops:followup:view", "ops:followup:manage"))
    );

    private static final List<SkuDef> SKUS = List.of(
            new SkuDef(SKU_FREE, "基础版", "免费：门诊经营、知识库与账号权限",
                    new BigDecimal("0.00"),
                    List.of(BASE, KB, CLINIC), 0, new BigDecimal("0.00"), 0, 0),
            new SkuDef(SKU_GROWTH, "增长包", "小程序 + 营销活动，营销依赖小程序",
                    new BigDecimal("400.00"),
                    List.of(BASE, KB, CLINIC, MINIAPP, MARKETING), 0, new BigDecimal("0.00"), 0, 0),
            new SkuDef(SKU_AI_PHONE, "AI 电话包", "AI 接听 + 外呼，含 500 分钟/店/月",
                    new BigDecimal("200.00"),
                    List.of(BASE, KB, CLINIC, AI_INBOUND, AI_OUTBOUND),
                    500, new BigDecimal("0.35"), 1000, 300),
            new SkuDef(SKU_GROWTH_AI, "增长 + AI 电话", "增长包与 AI 电话包叠加",
                    new BigDecimal("600.00"),
                    List.of(BASE, KB, CLINIC, MINIAPP, MARKETING, AI_INBOUND, AI_OUTBOUND),
                    500, new BigDecimal("0.35"), 1000, 300)
    );

    private static final Map<String, ModuleDef> MODULE_BY_CODE = new LinkedHashMap<>();
    private static final Map<String, SkuDef> SKU_BY_CODE = new LinkedHashMap<>();
    private static final Map<String, String> PERMISSION_TO_MODULE = new LinkedHashMap<>();
    private static final Set<String> MANDATORY = new LinkedHashSet<>();

    static {
        for (ModuleDef module : MODULES) {
            MODULE_BY_CODE.put(module.code(), module);
            if (module.mandatory()) {
                MANDATORY.add(module.code());
            }
            for (String permission : module.permissions()) {
                PERMISSION_TO_MODULE.put(permission, module.code());
            }
        }
        for (SkuDef sku : SKUS) {
            SKU_BY_CODE.put(sku.code(), sku);
        }
    }

    private ModuleCatalog() {
    }

    public static List<ModuleDef> modules() {
        return MODULES;
    }

    public static List<SkuDef> skus() {
        return SKUS;
    }

    public static Optional<ModuleDef> module(String code) {
        return Optional.ofNullable(MODULE_BY_CODE.get(code));
    }

    public static Optional<SkuDef> sku(String code) {
        return Optional.ofNullable(SKU_BY_CODE.get(code));
    }

    public static SkuDef defaultSku() {
        return SKU_BY_CODE.get(SKU_FREE);
    }

    /** 权限点归属的模块；未收录的平台专属权限返回 null */
    public static String moduleOfPermission(String permission) {
        return permission == null ? null : PERMISSION_TO_MODULE.get(permission);
    }

    public static Set<String> mandatoryModules() {
        return new LinkedHashSet<>(MANDATORY);
    }

    public static Set<String> allModuleCodes() {
        return new LinkedHashSet<>(MODULE_BY_CODE.keySet());
    }

    public static boolean knownModule(String code) {
        return MODULE_BY_CODE.containsKey(code);
    }

    public static boolean knownSku(String code) {
        return SKU_BY_CODE.containsKey(code);
    }

    /** 套餐预设模块，包含强制模块 */
    public static Set<String> skuModules(String skuCode) {
        Set<String> result = new LinkedHashSet<>(MANDATORY);
        sku(skuCode).ifPresent(s -> result.addAll(s.moduleCodes()));
        return result;
    }

    public static String skuName(String skuCode) {
        return sku(skuCode).map(SkuDef::name).orElse("自定义");
    }

    /**
     * 模块依赖：营销活动必须有患者小程序，外呼必须有接听。
     * 返回缺失的依赖说明，空列表表示通过。
     */
    public static List<String> missingDependencies(Set<String> moduleCodes) {
        List<String> missing = new ArrayList<>();
        if (moduleCodes.contains(MARKETING) && !moduleCodes.contains(MINIAPP)) {
            missing.add("营销活动依赖患者小程序，请先开通小程序");
        }
        if (moduleCodes.contains(AI_OUTBOUND) && !moduleCodes.contains(AI_INBOUND)) {
            missing.add("AI 外呼依赖 AI 接听，请先开通 AI 接听");
        }
        return missing;
    }
}
