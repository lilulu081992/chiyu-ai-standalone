package com.chiyu.common.tenant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 单诊所私有化模式开关。
 * <p>
 * 私有化部署（一台本地服务器/迷你主机，只服务一家诊所）下，SaaS 的商户合同、
 * 门店授权、模块订阅、AI 分钟额度这些"计费治理"概念都不适用——本机就是自己的，
 * 不存在欠费或越权访问其他门店的问题。若照搬 SaaS 校验，会出现两类事故：
 * <ol>
 *   <li>租户解析要求从登录态找出门店，单店场景多余且易配错；</li>
 *   <li>没有订阅记录/合同到期时，模块被判不可用、电话被回落，系统形同废掉。</li>
 * </ol>
 * <p>
 * 因此用一个配置把这几处统一短路，而不是散落 if 判断。默认关闭，行为与 SaaS 完全一致；
 * 只在 {@code private} profile 下打开。审计与角色权限仍然保留，不因私有化而削弱。
 */
@Component
public class PrivateMode {

    /** 私有化模式固定使用的门店 ID；为空表示 SaaS 模式 */
    private final Long fixedTenantId;

    public PrivateMode(@Value("${chiyu.private.fixed-tenant-id:}") String fixedTenantIdRaw) {
        Long parsed = null;
        if (fixedTenantIdRaw != null && !fixedTenantIdRaw.isBlank()) {
            try {
                parsed = Long.parseLong(fixedTenantIdRaw.trim());
            } catch (NumberFormatException e) {
                throw new IllegalStateException(
                        "chiyu.private.fixed-tenant-id 必须是数字，当前值：" + fixedTenantIdRaw, e);
            }
            if (parsed <= 0) {
                throw new IllegalStateException("chiyu.private.fixed-tenant-id 必须大于 0");
            }
        }
        this.fixedTenantId = parsed;
    }

    /** 是否启用单诊所私有化模式 */
    public boolean isEnabled() {
        return fixedTenantId != null;
    }

    /** 私有化模式下的固定门店 ID；SaaS 模式返回 null */
    public Long fixedTenantId() {
        return fixedTenantId;
    }

    /**
     * 是否跳过商户合同 / 模块订阅 / AI 额度这三类计费治理校验。
     * 私有化模式下返回 true：本机自用的系统不应因为"没有订阅记录"而停用功能。
     */
    public boolean skipBillingGates() {
        return isEnabled();
    }
}
