package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.StoreAdminView;
import com.chiyu.dto.StoreCommand;
import com.chiyu.dto.StoreView;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 平台门店管理。
 * <p>
 * 与商户详情里的门店列表相比，这里面向平台运营：
 * 跨商户查看全部门店、直接维护号码与营业信息、停用门店。
 * 新增门店仍走 {@link MerchantService#addStore}，保证合同门店数上限不被绕过。
 */
@Service
public class StoreAdminService {

    private static final Logger log = LoggerFactory.getLogger(StoreAdminService.class);

    private final TenantMapper tenantMapper;
    private final MerchantMapper merchantMapper;
    private final ServiceGuard serviceGuard;
    private final MerchantService merchantService;

    public StoreAdminService(TenantMapper tenantMapper,
                             MerchantMapper merchantMapper,
                             ServiceGuard serviceGuard,
                             MerchantService merchantService) {
        this.tenantMapper = tenantMapper;
        this.merchantMapper = merchantMapper;
        this.serviceGuard = serviceGuard;
        this.merchantService = merchantService;
    }

    public List<StoreAdminView> list(String keyword) {
        List<Tenant> stores = tenantMapper.selectList(new LambdaQueryWrapper<Tenant>()
                .orderByAsc(Tenant::getMerchantId)
                .orderByAsc(Tenant::getId));
        Map<Long, Merchant> merchants = merchantMap(stores);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        return stores.stream()
                .filter(store -> kw.isEmpty() || matches(store, merchants.get(store.getMerchantId()), kw))
                .map(store -> toView(store, merchants.get(store.getMerchantId())))
                .toList();
    }

    /** 单门店详情：编辑表单回显，字段与列表视图完全一致 */
    public StoreAdminView detail(Long id) {
        Tenant store = mustExist(id);
        return toView(store, merchantMapper.selectById(store.getMerchantId()));
    }

    @Transactional
    public StoreAdminView update(Long id, StoreCommand cmd) {
        Tenant store = mustExist(id);
        store.setName(cmd.name().trim());
        store.setPublicPhone(cmd.publicPhone().trim());
        store.setTransferNumber(cmd.transferNumber().trim());
        store.setContactName(trimToNull(cmd.contactName()));
        store.setContactPhone(trimToNull(cmd.contactPhone()));
        store.setBusinessHours(trimToNull(cmd.businessHours()));
        store.setAddress(trimToNull(cmd.address()));
        store.setParking(trimToNull(cmd.parking()));
        if (cmd.monthlyFee() != null) {
            store.setMonthlyFee(cmd.monthlyFee());
        }
        tenantMapper.updateById(store);
        log.info("门店 {}（{}）资料已更新，公布号码 {}，转移落地 {}",
                store.getId(), store.getName(), store.getPublicPhone(), store.getTransferNumber());
        return toView(store, merchantMapper.selectById(store.getMerchantId()));
    }

    /**
     * 启用/停用门店。停用时同时关闭呼叫转移，避免电话继续转到已停用门店。
     */
    @Transactional
    public StoreAdminView setStatus(Long id, int status) {
        if (status != 0 && status != 1) {
            throw new BizException(40046, "门店状态只能是 0 或 1");
        }
        Tenant store = mustExist(id);
        store.setStatus(status);
        if (status == 0) {
            store.setTransferEnabled(0);
        }
        tenantMapper.updateById(store);
        if (status == 0) {
            serviceGuard.fallbackToOwnPhone(serviceGuard.state(id));
        }
        log.info("门店 {}（{}）状态改为 {}，呼叫转移 {}", id, store.getName(), status,
                status == 0 ? "已回落" : "保持不变");
        return toView(tenantMapper.selectById(id), merchantMapper.selectById(store.getMerchantId()));
    }

    @Transactional
    public StoreAdminView create(Long merchantId, StoreCommand cmd) {
        StoreView created = merchantService.addStore(merchantId, cmd);
        Tenant store = tenantMapper.selectById(created.id());
        return toView(store, merchantMapper.selectById(merchantId));
    }

    private Tenant mustExist(Long id) {
        Tenant store = tenantMapper.selectById(id);
        if (store == null) {
            throw new BizException(40441, "门店不存在");
        }
        return store;
    }

    private Map<Long, Merchant> merchantMap(List<Tenant> stores) {
        List<Long> ids = stores.stream().map(Tenant::getMerchantId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return merchantMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Merchant::getId, Function.identity()));
    }

    private boolean matches(Tenant store, Merchant merchant, String keyword) {
        return contains(store.getName(), keyword)
                || contains(store.getPublicPhone(), keyword)
                || contains(store.getTransferNumber(), keyword)
                || (merchant != null && contains(merchant.getName(), keyword));
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase().contains(keyword);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private StoreAdminView toView(Tenant store, Merchant merchant) {
        ServiceGuard.ServiceState state = serviceGuard.state(store.getId());
        return new StoreAdminView(store.getId(), store.getMerchantId(),
                merchant == null ? null : merchant.getName(),
                store.getName(), store.getPublicPhone(), store.getTransferNumber(),
                store.getTransferEnabled(), store.getStatus(), store.getContactName(),
                store.getContactPhone(), store.getBusinessHours(), store.getAddress(),
                store.getParking(), store.getMonthlyFee(), statusText(state), state.usable());
    }

    private String statusText(ServiceGuard.ServiceState state) {
        return switch (state.status()) {
            case VALID -> "服务中";
            case EXPIRING -> "即将到期（" + state.serviceEnd() + "）";
            case EXPIRED -> "已到期（" + state.serviceEnd() + "）";
            case DISABLED -> "已停用";
            case AI_DISABLED -> "AI 接听未订阅";
            case AI_QUOTA_EXCEEDED -> "AI 分钟已达封顶";
            case AI_OVERDUE -> "账单逾期，AI 已暂停";
            case UNKNOWN -> "未配置服务期";
        };
    }
}
