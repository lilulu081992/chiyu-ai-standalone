package com.chiyu.patient;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * 公共接口的门店作用域。
 * <p>
 * 患者接口不经过 AuthInterceptor，TenantContext 需要手动维护。
 * 这里统一做三件事：校验门店存在且启用、设置上下文、无论成功失败都还原。
 * 还原而不是直接 clear，是为了避免嵌套调用把外层上下文清掉。
 */
@Component
public class PatientStoreGuard {

    private final TenantMapper tenantMapper;

    public PatientStoreGuard(TenantMapper tenantMapper) {
        this.tenantMapper = tenantMapper;
    }

    public Tenant require(Long storeId) {
        Tenant tenant = storeId == null ? null : tenantMapper.selectById(storeId);
        if (tenant == null || tenant.getStatus() == null || tenant.getStatus() != 1) {
            throw new BizException(40401, "门店不存在或已停用");
        }
        return tenant;
    }

    public <T> T call(Long storeId, Supplier<T> action) {
        Tenant store = require(storeId);
        Long previous = TenantContext.get();
        TenantContext.set(store.getId());
        try {
            return action.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previous);
            }
        }
    }
}
