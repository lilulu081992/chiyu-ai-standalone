package com.chiyu.merchant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.domain.Merchant;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.AccountCommand;
import com.chiyu.dto.AccountView;
import com.chiyu.dto.CreateMerchantCommand;
import com.chiyu.dto.InitialCredential;
import com.chiyu.dto.MerchantDetail;
import com.chiyu.dto.MerchantProvisionResult;
import com.chiyu.dto.MerchantUpdateCommand;
import com.chiyu.dto.MerchantView;
import com.chiyu.dto.StoreCommand;
import com.chiyu.dto.StoreView;
import com.chiyu.domain.TenantSubscription;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.MerchantMapper;
import com.chiyu.repository.SysUserTenantMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.repository.TenantSubscriptionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 商户开通与合同维护（运营视角）。
 * <p>
 * 这里的每个方法都对应一次真实动作：签了合同就 {@link #create}，加开新店就
 * {@link #addStore}，收到续费就 {@link #renewService}，客户流失就 {@link #setStatus}。
 * <p>
 * 门店数上限是<b>合同条款</b>而不是技术限制：超了就报错，让运营去谈钱，
 * 而不是默默多开一家然后对不上账。
 */
@Service
public class MerchantService {

    private static final Logger log = LoggerFactory.getLogger(MerchantService.class);

    private final MerchantMapper merchantMapper;
    private final TenantMapper tenantMapper;
    private final SysUserTenantMapper userTenantMapper;
    private final AccountService accountService;
    private final ServiceGuard serviceGuard;
    private final TenantModuleService moduleService;
    private final TenantSubscriptionService subscriptionService;
    private final TenantSubscriptionMapper subscriptionMapper;

    public MerchantService(MerchantMapper merchantMapper,
                           TenantMapper tenantMapper,
                           SysUserTenantMapper userTenantMapper,
                           AccountService accountService,
                           ServiceGuard serviceGuard,
                           TenantModuleService moduleService,
                           TenantSubscriptionService subscriptionService,
                           TenantSubscriptionMapper subscriptionMapper) {
        this.merchantMapper = merchantMapper;
        this.tenantMapper = tenantMapper;
        this.userTenantMapper = userTenantMapper;
        this.accountService = accountService;
        this.serviceGuard = serviceGuard;
        this.moduleService = moduleService;
        this.subscriptionService = subscriptionService;
        this.subscriptionMapper = subscriptionMapper;
    }

    // ==================== 查询 ====================

    public List<MerchantView> list(String keyword) {
        LambdaQueryWrapper<Merchant> query = new LambdaQueryWrapper<Merchant>()
                .orderByDesc(Merchant::getCreatedAt);
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            query.and(w -> w.like(Merchant::getName, k)
                    .or().like(Merchant::getCode, k)
                    .or().like(Merchant::getContactName, k)
                    .or().like(Merchant::getContactPhone, k));
        }
        return merchantMapper.selectList(query).stream().map(this::toView).toList();
    }

    public MerchantDetail detail(Long merchantId) {
        Merchant merchant = mustExist(merchantId);
        List<Tenant> stores = storesOf(merchantId);
        List<Long> storeIds = stores.stream().map(Tenant::getId).toList();
        List<StoreView> storeViews = stores.stream().map(this::toStoreView).toList();
        List<AccountView> accounts = accountService.listForTenants(storeIds);
        return new MerchantDetail(toView(merchant), storeViews, accounts,
                subscriptionService.view(merchantId));
    }

    // ==================== 开通 ====================

    /**
     * 开通商户：建档 → 开首店 → 建管理员账号，一个事务内完成。
     * 任何一步失败整体回滚，不留"有商户没账号"的半成品。
     */
    @Transactional
    public MerchantProvisionResult create(CreateMerchantCommand cmd) {
        LocalDate start = cmd.resolveServiceStart();
        LocalDate end = cmd.resolveServiceEnd();
        if (end.isBefore(start)) {
            throw new BizException(40020, "服务到期日不能早于起始日");
        }

        Merchant merchant = new Merchant();
        merchant.setCode(blankTo(cmd.code(), nextCode()));
        merchant.setName(cmd.name().trim());
        merchant.setContactName(cmd.contactName());
        merchant.setContactPhone(blankTo(cmd.contactPhone(), cmd.adminPhone()));
        merchant.setStatus(1);
        merchant.setServiceStart(start);
        merchant.setServiceEnd(end);
        merchant.setStoreQuota(cmd.storeQuota() == null || cmd.storeQuota() < 1 ? 1 : cmd.storeQuota());
        merchant.setPlanCode(ModuleCatalog.SKU_GROWTH_AI);
        merchant.setRemark(cmd.remark());
        merchant.setCreatedAt(LocalDateTime.now());
        merchantMapper.insert(merchant);

        Tenant store = insertStore(merchant.getId(), cmd.firstStore());
        // 新门店默认开通增长 + AI 电话，平台再按合同下调；不先给套餐会导致开通后菜单为空
        seedSubscription(store.getId(), start, end);

        InitialCredential credential = accountService.createForTenants(
                List.of(store.getId()),
                new AccountCommand(cmd.adminUsername(), blankTo(cmd.adminDisplayName(), cmd.contactName()),
                        cmd.adminPhone(), RoleCode.TENANT_ADMIN, null));

        log.info("开通商户 {}（{}），首店 {}，管理员 {}，服务期 {} ~ {}",
                merchant.getName(), merchant.getCode(), store.getName(),
                credential.username(), start, end);
        return new MerchantProvisionResult(toView(merchant), credential);
    }

    /** 加开门店：校验合同上限，并把该商户现有管理员一并授权到新店 */
    @Transactional
    public StoreView addStore(Long merchantId, StoreCommand cmd) {
        Merchant merchant = mustExist(merchantId);
        List<Tenant> existing = storesOf(merchantId);
        int quota = merchant.getStoreQuota() == null ? 1 : merchant.getStoreQuota();
        if (existing.size() >= quota) {
            throw new BizException(40021, "该商户已开通 " + existing.size()
                    + " 家门店，达到合同上限 " + quota + " 家。请先调整门店数上限再开通");
        }

        Tenant store = insertStore(merchantId, cmd);
        seedSubscription(store.getId(), merchant.getServiceStart(), merchant.getServiceEnd());
        int granted = grantExistingAdmins(merchantId, store.getId(), existing);
        log.info("商户 {} 新增门店 {}（已自动授权 {} 个管理员）", merchantId, store.getName(), granted);
        return toStoreView(store);
    }

    // ==================== 合同维护 ====================

    /** 编辑商户主体信息（名称与联系人）。编号是合同引用，不允许改 */
    public MerchantView updateProfile(Long merchantId, MerchantUpdateCommand cmd) {
        mustExist(merchantId);
        // 用显式 set 而不是 updateById：联系人被清空时要真的写回 null
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .set(Merchant::getName, cmd.name().trim())
                .set(Merchant::getContactName, trimToNull(cmd.contactName()))
                .set(Merchant::getContactPhone, trimToNull(cmd.contactPhone())));
        log.info("商户 {} 资料已更新", merchantId);
        return toView(mustExist(merchantId));
    }

    /** 续费：在原到期日基础上顺延；已过期则从今天起算，避免"续了等于没续" */
    public MerchantView renewService(Long merchantId, int months) {
        if (months <= 0) {
            throw new BizException(40022, "续费月数必须大于 0");
        }
        Merchant merchant = mustExist(merchantId);
        LocalDate base = merchant.getServiceEnd() == null || merchant.getServiceEnd().isBefore(LocalDate.now())
                ? LocalDate.now() : merchant.getServiceEnd();
        LocalDate newEnd = base.plusMonths(months);
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .set(Merchant::getServiceEnd, newEnd)
                .set(Merchant::getStatus, 1));
        log.info("商户 {} 续费 {} 个月，到期日 {} → {}", merchantId, months, merchant.getServiceEnd(), newEnd);
        return toView(mustExist(merchantId));
    }

    /** 直接改到期日（补录合同或缩短服务期时用） */
    public MerchantView updateServiceEnd(Long merchantId, LocalDate serviceEnd) {
        mustExist(merchantId);
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .set(Merchant::getServiceEnd, serviceEnd)
                .set(Merchant::getStatus, 1));
        return toView(mustExist(merchantId));
    }

    public MerchantView updateQuota(Long merchantId, int storeQuota) {
        if (storeQuota < 1) {
            throw new BizException(40023, "门店数上限至少为 1");
        }
        mustExist(merchantId);
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .set(Merchant::getStoreQuota, storeQuota));
        return toView(mustExist(merchantId));
    }

    /**
     * 停用/启用商户。
     * 停用时立刻把旗下所有门店的呼叫转移关掉，电话回到门店原号码——
     * 停服不等于让客户接不到患者电话。
     */
    @Transactional
    public MerchantView setStatus(Long merchantId, int status) {
        Merchant merchant = mustExist(merchantId);
        merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .set(Merchant::getStatus, status));
        if (status == 0) {
            for (Tenant store : storesOf(merchantId)) {
                serviceGuard.fallbackToOwnPhone(serviceGuard.state(store.getId()));
            }
        }
        log.info("商户 {}（{}）状态改为 {}，旗下 {} 家门店已回落原号码",
                merchant.getName(), merchantId, status, storesOf(merchantId).size());
        return toView(mustExist(merchantId));
    }

    // ==================== 内部 ====================

    private Tenant insertStore(Long merchantId, StoreCommand cmd) {
        Tenant store = new Tenant();
        store.setMerchantId(merchantId);
        store.setName(cmd.name().trim());
        store.setStatus(1);
        store.setContactName(cmd.contactName());
        store.setContactPhone(cmd.contactPhone());
        store.setPublicPhone(cmd.publicPhone());
        store.setTransferNumber(cmd.transferNumber());
        store.setTransferEnabled(0);
        store.setBusinessHours(cmd.businessHours());
        store.setAddress(cmd.address());
        store.setParking(cmd.parking());
        store.setMonthlyFee(cmd.monthlyFee() == null ? new BigDecimal("3000.00") : cmd.monthlyFee());
        tenantMapper.insert(store);
        return store;
    }

    /** 新门店默认套餐：增长 + AI 电话。金额与分钟数按目录快照，后续调价不影响已签合同 */
    private void seedSubscription(Long tenantId, LocalDate start, LocalDate end) {
        ModuleCatalog.SkuDef sku = ModuleCatalog.sku(ModuleCatalog.SKU_GROWTH_AI).orElseThrow();
        TenantSubscription sub = new TenantSubscription();
        sub.setTenantId(tenantId);
        sub.setSkuCode(sku.code());
        sub.setMonthlyFee(sku.monthlyFee());
        sub.setAiMinutesIncluded(sku.aiMinutesIncluded());
        sub.setAiOveragePrice(sku.aiOveragePrice());
        sub.setAiMinutesCap(sku.aiMinutesCap());
        sub.setOutboundMinutesCap(sku.outboundMinutesCap());
        sub.setServiceStart(start);
        sub.setServiceEnd(end);
        sub.setStatus(1);
        sub.setAutoRenew(1);
        sub.setCreatedAt(LocalDateTime.now());
        sub.setUpdatedAt(LocalDateTime.now());
        subscriptionMapper.insert(sub);
        moduleService.seedForSku(tenantId, sku.code());
    }

    /** 把该商户已有的商户管理员授权到新门店，避免"开了新店客户看不到" */
    private int grantExistingAdmins(Long merchantId, Long newStoreId, List<Tenant> existingStores) {
        if (existingStores.isEmpty()) {
            return 0;
        }
        List<Long> storeIds = existingStores.stream().map(Tenant::getId).toList();
        Set<Long> adminUserIds = new LinkedHashSet<>();
        for (SysUserTenant link : userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                .in(SysUserTenant::getTenantId, storeIds)
                .eq(SysUserTenant::getRoleCode, RoleCode.TENANT_ADMIN)
                .eq(SysUserTenant::getStatus, 1))) {
            adminUserIds.add(link.getUserId());
        }
        int granted = 0;
        for (Long userId : adminUserIds) {
            Long exists = userTenantMapper.selectCount(new LambdaQueryWrapper<SysUserTenant>()
                    .eq(SysUserTenant::getUserId, userId)
                    .eq(SysUserTenant::getTenantId, newStoreId));
            if (exists != null && exists > 0) {
                continue;
            }
            SysUserTenant link = new SysUserTenant();
            link.setUserId(userId);
            link.setTenantId(newStoreId);
            link.setRoleCode(RoleCode.TENANT_ADMIN);
            link.setStatus(1);
            link.setCreatedAt(LocalDateTime.now());
            userTenantMapper.insert(link);
            granted++;
        }
        return granted;
    }

    private List<Tenant> storesOf(Long merchantId) {
        return tenantMapper.selectList(new LambdaQueryWrapper<Tenant>()
                .eq(Tenant::getMerchantId, merchantId)
                .orderByAsc(Tenant::getId));
    }

    private Merchant mustExist(Long merchantId) {
        Merchant merchant = merchantId == null ? null : merchantMapper.selectById(merchantId);
        if (merchant == null) {
            throw new BizException(40403, "商户不存在");
        }
        return merchant;
    }

    /** 商户编号：MY-0001 递增。一人公司的开单量下，落后一次查库足够 */
    private String nextCode() {
        long count = merchantMapper.selectCount(null) == null ? 0 : merchantMapper.selectCount(null);
        return "MY-" + String.format("%04d", count + 1);
    }

    private MerchantView toView(Merchant m) {
        List<Tenant> stores = storesOf(m.getId());
        BigDecimal monthly = stores.stream()
                .map(t -> t.getMonthlyFee() == null ? BigDecimal.ZERO : t.getMonthlyFee())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int active = (int) stores.stream().filter(t -> t.getStatus() != null && t.getStatus() == 1).count();

        LocalDate today = LocalDate.now();
        long daysLeft = m.getServiceEnd() == null ? 0 : ChronoUnit.DAYS.between(today, m.getServiceEnd());
        String statusText;
        if (m.getStatus() != null && m.getStatus() == 0) {
            statusText = "已停用";
        } else if (m.getServiceEnd() == null) {
            statusText = "未配置服务期";
        } else if (daysLeft < 0) {
            statusText = "已到期 " + (-daysLeft) + " 天";
        } else if (daysLeft <= 30) {
            statusText = "还剩 " + daysLeft + " 天到期";
        } else {
            statusText = "服务中";
        }
        return new MerchantView(m.getId(), m.getCode(), m.getName(), m.getContactName(),
                m.getContactPhone(), m.getStatus(), m.getServiceStart(), m.getServiceEnd(),
                m.getStoreQuota(), stores.size(), active, monthly, statusText, daysLeft);
    }

    private StoreView toStoreView(Tenant t) {
        ServiceGuard.ServiceState state = serviceGuard.state(t.getId());
        return new StoreView(t.getId(), t.getName(), t.getPublicPhone(), t.getTransferNumber(),
                t.getTransferEnabled(), t.getStatus(), t.getBusinessHours(), t.getAddress(),
                t.getMonthlyFee(), statusText(state), state.usable());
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

    private String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 供控制器取门店 ID 列表做校验用 */
    public List<Long> storeIdsOf(Long merchantId) {
        return new ArrayList<>(storesOf(merchantId).stream().map(Tenant::getId).toList());
    }
}
