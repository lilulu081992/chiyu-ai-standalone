package com.chiyu.marketing;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.MarketingCampaign;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.PatientViews;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.patient.PatientStoreGuard;
import com.chiyu.points.PointsService;
import com.chiyu.points.PointsTxnType;
import com.chiyu.repository.MarketingCampaignMapper;
import com.chiyu.repository.MarketingClaimMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 患者端营销活动：活动详情、领取奖励、领取记录。
 * <p>
 * 防重复领取有三层：
 * <ol>
 *   <li>页面加载活动详情时直接带出 claimed 状态，已领过不再展示表单；</li>
 *   <li>提交前按 campaign + patient 查重，重复直接拒绝；</li>
 *   <li>数据库唯一索引兜底，并发下也只会成功一条。</li>
 * </ol>
 * 库存用条件更新扣减，避免超发。
 */
@Service
public class MarketingService {

    private static final Logger log = LoggerFactory.getLogger(MarketingService.class);

    private static final Set<String> SOURCES = Set.of("SHARE", "STORE", "DIRECT");
    private static final String PHONE_PATTERN = "^1[3-9]\\d{9}$";

    private final MarketingCampaignMapper campaignMapper;
    private final MarketingClaimMapper claimMapper;
    private final TenantMapper tenantMapper;
    private final PatientStoreGuard storeGuard;
    private final TenantModuleService moduleService;
    private final PointsService pointsService;

    public MarketingService(MarketingCampaignMapper campaignMapper,
                            MarketingClaimMapper claimMapper,
                            TenantMapper tenantMapper,
                            PatientStoreGuard storeGuard,
                            TenantModuleService moduleService,
                            PointsService pointsService) {
        this.campaignMapper = campaignMapper;
        this.claimMapper = claimMapper;
        this.tenantMapper = tenantMapper;
        this.storeGuard = storeGuard;
        this.moduleService = moduleService;
        this.pointsService = pointsService;
    }

    private void assertMarketingEnabled(Long storeId) {
        if (!moduleService.isEnabled(storeId, ModuleCatalog.MARKETING)) {
            throw new BizException(403, "该门店未开通营销活动，请联系门店");
        }
    }

    /** 门店当前进行中的活动（按创建顺序取第一个） */
    public PatientViews.Campaign active(Long storeId, Long patientId) {
        assertMarketingEnabled(storeId);
        return storeGuard.call(storeId, () -> {
            LocalDateTime now = LocalDateTime.now();
            MarketingCampaign campaign = campaignMapper.selectOne(
                    new LambdaQueryWrapper<MarketingCampaign>()
                            .eq(MarketingCampaign::getStatus, 1)
                            .le(MarketingCampaign::getStartAt, now)
                            .ge(MarketingCampaign::getEndAt, now)
                            .orderByAsc(MarketingCampaign::getId)
                            .last("LIMIT 1"));
            if (campaign == null) {
                throw new BizException(40401, "当前门店暂无进行中的活动");
            }
            return toView(campaign, patientId);
        });
    }

    /**
     * 门店进行中的全部活动，按创建时间倒序。
     * <p>
     * 患者小程序首页用这份列表同时展示"到店礼（代金券）"和"分享有礼（积分）"；
     * 租户后台新建活动后，无需发布即可出现在这里。
     */
    public List<PatientViews.Campaign> activeList(Long storeId, Long patientId) {
        assertMarketingEnabled(storeId);
        return storeGuard.call(storeId, () -> {
            LocalDateTime now = LocalDateTime.now();
            List<MarketingCampaign> campaigns = campaignMapper.selectList(
                    new LambdaQueryWrapper<MarketingCampaign>()
                            .eq(MarketingCampaign::getStatus, 1)
                            .le(MarketingCampaign::getStartAt, now)
                            .ge(MarketingCampaign::getEndAt, now)
                            .orderByDesc(MarketingCampaign::getCreatedAt)
                            .orderByDesc(MarketingCampaign::getId)
                            .last("LIMIT 20"));
            return campaigns.stream().map(c -> toView(c, patientId)).toList();
        });
    }

    /** 活动详情，带上当前患者的领取状态 */
    public PatientViews.Campaign detail(Long campaignId, Long patientId) {
        MarketingCampaign campaign = loadCampaign(campaignId);
        assertMarketingEnabled(campaign.getTenantId());
        return storeGuard.call(campaign.getTenantId(), () -> toView(campaign, patientId));
    }

    /**
     * 领取奖励。活动可能是跨门店投放的，因此先按全局主键取活动，
     * 再进入活动所属门店的租户上下文完成查重、扣库存与落库。
     */
    @Transactional
    public PatientViews.CampaignClaim claim(Long patientId, Long campaignId, PatientRequests.Claim req) {
        MarketingCampaign campaign = loadCampaign(campaignId);
        assertMarketingEnabled(campaign.getTenantId());
        validateWindow(campaign);
        String name = normalizeName(req);
        String phone = normalizePhone(req);
        String source = normalizeSource(req);
        String referrer = truncate(req == null ? null : req.referrer(), 64);

        return storeGuard.call(campaign.getTenantId(),
                () -> grant(campaign, patientId, name, phone, source, referrer));
    }

    /** 我的领取记录，跨门店展示 */
    public List<PatientViews.CampaignClaim> claims(Long patientId) {
        TenantContext.clear();
        return claimMapper.selectList(new LambdaQueryWrapper<MarketingClaim>()
                        .eq(MarketingClaim::getPatientId, patientId)
                        .orderByDesc(MarketingClaim::getCreatedAt)
                        .last("LIMIT 50"))
                .stream()
                .map(this::toClaimView)
                .toList();
    }

    private MarketingCampaign loadCampaign(Long campaignId) {
        // 公共接口进入时没有登录态上下文；显式清空避免线程复用残留导致按租户过滤
        TenantContext.clear();
        MarketingCampaign campaign = campaignId == null ? null : campaignMapper.selectById(campaignId);
        if (campaign == null || campaign.getStatus() == null || campaign.getStatus() != 1) {
            throw new BizException(40401, "活动不存在或已下线");
        }
        return campaign;
    }

    private void validateWindow(MarketingCampaign campaign) {
        LocalDateTime now = LocalDateTime.now();
        if (campaign.getStartAt() != null && now.isBefore(campaign.getStartAt())) {
            throw new BizException(40903, "活动还未开始");
        }
        if (campaign.getEndAt() != null && now.isAfter(campaign.getEndAt())) {
            throw new BizException(40903, "活动已结束");
        }
    }

    private PatientViews.CampaignClaim grant(MarketingCampaign campaign, Long patientId,
                                             String name, String phone, String source, String referrer) {
        MarketingClaim existed = claimMapper.selectOne(new LambdaQueryWrapper<MarketingClaim>()
                .eq(MarketingClaim::getCampaignId, campaign.getId())
                .eq(MarketingClaim::getPatientId, patientId));
        if (existed != null) {
            throw new BizException(40901, "您已领取过该活动奖励，可在「我的福利」查看");
        }

        int updated = campaignMapper.update(null, new LambdaUpdateWrapper<MarketingCampaign>()
                .eq(MarketingCampaign::getId, campaign.getId())
                .apply("claimed_count < total_stock")
                .setSql("claimed_count = claimed_count + 1"));
        if (updated == 0) {
            throw new BizException(40902, "活动奖励已领完");
        }

        Tenant store = tenantMapper.selectById(campaign.getTenantId());
        String unit = rewardUnit(campaign.getRewardType());
        MarketingClaim claim = new MarketingClaim();
        claim.setTenantId(campaign.getTenantId());
        claim.setCampaignId(campaign.getId());
        claim.setPatientId(patientId);
        claim.setPatientName(name);
        claim.setPhoneMasked(mask(phone));
        claim.setSource(source);
        claim.setReferrer(referrer);
        claim.setCampaignTitle(campaign.getTitle());
        claim.setStoreName(store == null ? null : store.getName());
        claim.setRewardType(campaign.getRewardType());
        claim.setRewardName(campaign.getRewardName());
        claim.setRewardValue(campaign.getRewardValue());
        claim.setRewardUnit(unit);
        claim.setRewardCode(rewardCode());
        claim.setStatus("GRANTED");
        claim.setMinSpend(campaign.getMinSpend() == null ? BigDecimal.ZERO : campaign.getMinSpend());
        LocalDateTime now = LocalDateTime.now();
        claim.setValidFrom(now);
        int validDays = campaign.getValidDays() == null || campaign.getValidDays() <= 0 ? 30 : campaign.getValidDays();
        claim.setValidTo(now.plusDays(validDays));
        claim.setCreatedAt(now);
        try {
            claimMapper.insert(claim);
        } catch (DuplicateKeyException e) {
            // 并发下另一请求已先落库：事务回滚，本次按重复领取处理
            throw new BizException(40901, "您已领取过该活动奖励，可在「我的福利」查看");
        }
        // 积分型奖励必须真正进积分账户，否则「我的福利」的余额与积分明细都看不到这笔。
        // 幂等键绑定领取记录，重复领取或并发重试都不会重复加分。
        if ("POINTS".equals(campaign.getRewardType())
                && campaign.getRewardValue() != null && campaign.getRewardValue() > 0) {
            pointsService.grant(campaign.getTenantId(), patientId, campaign.getRewardValue(),
                    PointsTxnType.CAMPAIGN, "patient:" + patientId,
                    "CAMPAIGN:" + claim.getId(), "活动奖励：" + campaign.getTitle());
        }
        log.info("营销奖励已发放：campaign={} patient={} reward={}{}",
                campaign.getId(), patientId, campaign.getRewardValue(), unit);
        return toClaimView(claim);
    }

    private PatientViews.Campaign toView(MarketingCampaign campaign, Long patientId) {
        Tenant store = tenantMapper.selectById(campaign.getTenantId());
        MarketingClaim claim = claimMapper.selectOne(new LambdaQueryWrapper<MarketingClaim>()
                .eq(MarketingClaim::getCampaignId, campaign.getId())
                .eq(MarketingClaim::getPatientId, patientId));
        return new PatientViews.Campaign(
                campaign.getId(), campaign.getTenantId(),
                store == null ? null : store.getName(),
                store == null ? null : store.getAddress(),
                store == null ? null : store.getPublicPhone(),
                campaign.getTitle(), campaign.getSubtitle(), campaign.getDescription(),
                campaign.getRewardType(), campaign.getRewardName(), campaign.getRewardValue(),
                rewardUnit(campaign.getRewardType()), campaign.getRewardThreshold(),
                campaign.getStartAt(), campaign.getEndAt(),
                campaign.getTotalStock(), campaign.getClaimedCount(),
                claim != null, claim == null ? null : toClaimView(claim));
    }

    private PatientViews.CampaignClaim toClaimView(MarketingClaim claim) {
        return new PatientViews.CampaignClaim(claim.getId(), claim.getCampaignId(),
                claim.getCampaignTitle(), claim.getStoreName(), claim.getRewardType(),
                claim.getRewardName(), claim.getRewardValue(), claim.getRewardUnit(),
                claim.getRewardCode(), claim.getStatus(), claim.getSource(), claim.getCreatedAt());
    }

    private String normalizeName(PatientRequests.Claim req) {
        String name = req == null ? null : trim(req.name());
        if (name == null || name.isEmpty()) {
            throw new BizException("请填写姓名");
        }
        if (name.length() > 20) {
            throw new BizException("姓名不能超过 20 个字");
        }
        return name;
    }

    private String normalizePhone(PatientRequests.Claim req) {
        String phone = req == null ? null : trim(req.phone());
        if (phone == null || phone.isEmpty()) {
            throw new BizException("请填写手机号");
        }
        phone = phone.replace(" ", "").replace("-", "");
        if (!phone.matches(PHONE_PATTERN)) {
            throw new BizException("手机号格式不正确");
        }
        return phone;
    }

    private String normalizeSource(PatientRequests.Claim req) {
        String source = req == null ? null : trim(req.source());
        if (source == null || source.isEmpty()) {
            return "DIRECT";
        }
        source = source.toUpperCase(Locale.ROOT);
        return SOURCES.contains(source) ? source : "DIRECT";
    }

    private String mask(String phone) {
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    private String rewardUnit(String rewardType) {
        return "POINTS".equals(rewardType) ? "积分" : "元";
    }

    private String rewardCode() {
        return "CY" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 10).toUpperCase(Locale.ROOT);
    }

    private String trim(String value) {
        return value == null ? null : value.trim();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
