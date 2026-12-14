package com.chiyu.module;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.tenant.PrivateMode;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.Tenant;
import com.chiyu.domain.TenantModule;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.repository.TenantModuleMapper;
import com.chiyu.repository.TenantSubscriptionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 门店模块订阅的读取与写入。
 * <p>
 * 是否可用同时看三层：门店/商户是否停用、合同与订阅是否在服务期内、模块是否被订阅。
 * 任一不满足，除强制的基础模块外全部失效：菜单隐藏、接口拒绝、AI 电话回落。
 * <p>
 * 兼容存量数据：没有订阅记录的门店按"全模块 + 合同服务期"处理，
 * 避免升级后老客户菜单突然消失。
 */
@Service
public class TenantModuleService {

    private final TenantMapper tenantMapper;
    private final MerchantMapper merchantMapper;
    private final TenantSubscriptionMapper subscriptionMapper;
    private final TenantModuleMapper tenantModuleMapper;
    private final PrivateMode privateMode;

    public TenantModuleService(TenantMapper tenantMapper,
                               MerchantMapper merchantMapper,
                               TenantSubscriptionMapper subscriptionMapper,
                               TenantModuleMapper tenantModuleMapper,
                               PrivateMode privateMode) {
        this.tenantMapper = tenantMapper;
        this.merchantMapper = merchantMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.tenantModuleMapper = tenantModuleMapper;
        this.privateMode = privateMode;
    }

    public TenantSubscription subscriptionOf(Long tenantId) {
        if (tenantId == null) {
            return null;
        }
        return subscriptionMapper.selectOne(new LambdaQueryWrapper<TenantSubscription>()
                .eq(TenantSubscription::getTenantId, tenantId)
                .last("LIMIT 1"));
    }

    /** 已订阅的模块（只看勾选记录，不看是否到期） */
    public Set<String> subscribedModules(Long tenantId) {
        if (tenantId == null) {
            return new LinkedHashSet<>(ModuleCatalog.mandatoryModules());
        }
        if (subscriptionOf(tenantId) == null) {
            // 存量门店没有订阅记录：按全模块处理
            return ModuleCatalog.allModuleCodes();
        }
        Set<String> result = new LinkedHashSet<>(ModuleCatalog.mandatoryModules());
        for (TenantModule row : tenantModuleMapper.selectList(
                new LambdaQueryWrapper<TenantModule>()
                        .eq(TenantModule::getTenantId, tenantId)
                        .eq(TenantModule::getStatus, 1))) {
            if (ModuleCatalog.knownModule(row.getModuleCode())) {
                result.add(row.getModuleCode());
            }
        }
        return result;
    }

    /** 当前真正可用的模块（含强制模块，已考虑停用与到期） */
    public Set<String> enabledModules(Long tenantId) {
        // 私有化单机：无商户合同/订阅概念，所有模块视为已启用，
        // 否则没有订阅记录的门店会只剩强制模块，电话与小程序等菜单凭空消失。
        if (privateMode.skipBillingGates()) {
            return ModuleCatalog.allModuleCodes();
        }
        Set<String> result = new LinkedHashSet<>(ModuleCatalog.mandatoryModules());
        if (!subscriptionActive(tenantId)) {
            return result;
        }
        result.addAll(subscribedModules(tenantId));
        return result;
    }

    public boolean isEnabled(Long tenantId, String moduleCode) {
        if (ModuleCatalog.mandatoryModules().contains(moduleCode)) {
            return true;
        }
        return enabledModules(tenantId).contains(moduleCode);
    }

    /** 门店/商户停用、合同或订阅到期，视为订阅不可用 */
    public boolean subscriptionActive(Long tenantId) {
        Tenant tenant = tenantId == null ? null : tenantMapper.selectById(tenantId);
        if (tenant == null || (tenant.getStatus() != null && tenant.getStatus() == 0)) {
            return false;
        }
        Merchant merchant = tenant.getMerchantId() == null
                ? null : merchantMapper.selectById(tenant.getMerchantId());
        if (merchant != null && merchant.getStatus() != null && merchant.getStatus() == 0) {
            return false;
        }
        TenantSubscription sub = subscriptionOf(tenantId);
        if (sub != null && sub.getStatus() != null && sub.getStatus() == 0) {
            return false;
        }
        LocalDate end = effectiveEnd(merchant, sub);
        return end == null || !end.isBefore(LocalDate.now());
    }

    /** 合同期与订阅期的交集：两者都不能超 */
    public LocalDate effectiveEnd(Tenant tenant, TenantSubscription sub) {
        Merchant merchant = tenant == null || tenant.getMerchantId() == null
                ? null : merchantMapper.selectById(tenant.getMerchantId());
        return effectiveEnd(merchant, sub);
    }

    private LocalDate effectiveEnd(Merchant merchant, TenantSubscription sub) {
        LocalDate merchantEnd = merchant == null ? null : merchant.getServiceEnd();
        LocalDate subEnd = sub == null ? null : sub.getServiceEnd();
        if (merchantEnd == null) {
            return subEnd;
        }
        if (subEnd == null) {
            return merchantEnd;
        }
        return merchantEnd.isBefore(subEnd) ? merchantEnd : subEnd;
    }

    /**
     * 单个权限点是否可用。未收录模块的平台专属权限放行，避免影响平台自身功能。
     */
    public boolean permissionAllowed(Long tenantId, String permission) {
        String module = ModuleCatalog.moduleOfPermission(permission);
        if (module == null || ModuleCatalog.mandatoryModules().contains(module)) {
            return true;
        }
        if (tenantId == null) {
            return true;
        }
        return enabledModules(tenantId).contains(module);
    }

    /** 过滤角色权限：模块未订阅时，对应按钮与接口一并隐藏 */
    public Set<String> filterPermissions(Long tenantId, Set<String> permissions) {
        if (tenantId == null || permissions == null) {
            return permissions;
        }
        Set<String> enabled = enabledModules(tenantId);
        Set<String> result = new LinkedHashSet<>();
        for (String permission : permissions) {
            String module = ModuleCatalog.moduleOfPermission(permission);
            if (module == null || ModuleCatalog.mandatoryModules().contains(module)
                    || enabled.contains(module)) {
                result.add(permission);
            }
        }
        return result;
    }

    /** 是否允许使用某个菜单（菜单编码就是模块内的权限点） */
    public boolean menuAllowed(Long tenantId, String menuCode) {
        return permissionAllowed(tenantId, menuCode);
    }

    /** 用给定模块集合替换门店订阅；强制模块会自动补上 */
    @Transactional
    public void replaceModules(Long tenantId, Collection<String> moduleCodes) {
        Set<String> selected = new LinkedHashSet<>(ModuleCatalog.mandatoryModules());
        if (moduleCodes != null) {
            for (String code : moduleCodes) {
                if (ModuleCatalog.knownModule(code)) {
                    selected.add(code);
                }
            }
        }
        tenantModuleMapper.delete(new LambdaQueryWrapper<TenantModule>()
                .eq(TenantModule::getTenantId, tenantId));
        LocalDateTime now = LocalDateTime.now();
        for (String code : selected) {
            TenantModule row = new TenantModule();
            row.setTenantId(tenantId);
            row.setModuleCode(code);
            row.setStatus(1);
            row.setUpdatedAt(now);
            tenantModuleMapper.insert(row);
        }
    }

    /** 按套餐写入模块，用于开通/新建门店 */
    @Transactional
    public void seedForSku(Long tenantId, String skuCode) {
        replaceModules(tenantId, ModuleCatalog.skuModules(skuCode));
    }

    /** 平台可强制刷新（例如套餐变更后） */
    public List<TenantModule> modulesOf(Long tenantId) {
        return tenantModuleMapper.selectList(new LambdaQueryWrapper<TenantModule>()
                .eq(TenantModule::getTenantId, tenantId));
    }
}
