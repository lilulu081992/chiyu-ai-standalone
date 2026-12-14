package com.chiyu.marketing;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.MarketingCampaign;
import com.chiyu.domain.MarketingClaim;
import com.chiyu.dto.CampaignAdminView;
import com.chiyu.dto.CampaignClaimView;
import com.chiyu.dto.CampaignCommand;
import com.chiyu.repository.MarketingCampaignMapper;
import com.chiyu.repository.MarketingClaimMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 租户侧营销活动维护。
 * <p>
 * 数据直接写入 {@code marketing_campaign}，与患者小程序的
 * {@code /api/v1/public/patient/campaigns} 使用同一张表：
 * 后台保存并上线后，患者首页的活动卡片和详情立即可见，领取后库存与领取记录同步回后台。
 * <p>
 * 作用域严格取自登录态 {@link TenantContext#require()}，请求方不能指定租户。
 */
@Service
public class MarketingAdminService {

    private static final Set<String> REWARD_TYPES = Set.of("POINTS", "COUPON");
    private static final int CLAIM_LIST_LIMIT = 200;

    private final MarketingCampaignMapper campaignMapper;
    private final MarketingClaimMapper claimMapper;

    public MarketingAdminService(MarketingCampaignMapper campaignMapper,
                                 MarketingClaimMapper claimMapper) {
        this.campaignMapper = campaignMapper;
        this.claimMapper = claimMapper;
    }

    /** 本租户活动列表，支持名称/编码/奖励搜索与状态筛选 */
    public List<CampaignAdminView> list(String keyword, Integer status) {
        Long tenantId = TenantContext.require();
        LambdaQueryWrapper<MarketingCampaign> query = new LambdaQueryWrapper<MarketingCampaign>()
                .eq(MarketingCampaign::getTenantId, tenantId)
                .orderByDesc(MarketingCampaign::getCreatedAt)
                .orderByDesc(MarketingCampaign::getId);
        if (StringUtils.hasText(keyword)) {
            String value = keyword.trim();
            query.and(w -> w.like(MarketingCampaign::getTitle, value)
                    .or().like(MarketingCampaign::getCode, value)
                    .or().like(MarketingCampaign::getRewardName, value));
        }
        if (status != null) {
            query.eq(MarketingCampaign::getStatus, status);
        }
        return campaignMapper.selectList(query).stream().map(this::toView).toList();
    }

    /** 页面顶部的发放概览 */
    public Map<String, Object> stats() {
        Long tenantId = TenantContext.require();
        List<MarketingCampaign> campaigns = campaignMapper.selectList(
                new LambdaQueryWrapper<MarketingCampaign>()
                        .eq(MarketingCampaign::getTenantId, tenantId));
        int active = 0;
        int claimedTotal = 0;
        int remainingStock = 0;
        LocalDateTime now = LocalDateTime.now();
        for (MarketingCampaign campaign : campaigns) {
            int claimed = claimedCount(campaign);
            claimedTotal += claimed;
            if (isRunning(campaign, now)) {
                active++;
                remainingStock += Math.max(0, totalStock(campaign) - claimed);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("campaignCount", campaigns.size());
        result.put("activeCount", active);
        result.put("claimedTotal", claimedTotal);
        result.put("remainingStock", remainingStock);
        return result;
    }

    @Transactional
    public CampaignAdminView create(CampaignCommand cmd) {
        Long tenantId = TenantContext.require();
        validWindow(cmd, true);
        MarketingCampaign campaign = new MarketingCampaign();
        campaign.setTenantId(tenantId);
        campaign.setCode(nextCode());
        campaign.setClaimedCount(0);
        campaign.setCreatedAt(LocalDateTime.now());
        apply(campaign, cmd);
        if (campaign.getEndAt() != null && !campaign.getEndAt().isAfter(LocalDateTime.now())) {
            throw new BizException("结束时间必须晚于当前时间");
        }
        try {
            campaignMapper.insert(campaign);
        } catch (DuplicateKeyException e) {
            throw new BizException("活动编码冲突，请重试");
        }
        return toView(campaign);
    }

    @Transactional
    public CampaignAdminView update(Long id, CampaignCommand cmd) {
        MarketingCampaign campaign = owned(id);
        validWindow(cmd, false);
        int claimed = claimedCount(campaign);
        if (claimed > 0 && rewardChanged(campaign, cmd)) {
            throw new BizException("已有患者领取，奖励内容不可修改；如需调整请新建活动");
        }
        if (cmd.totalStock() != null && cmd.totalStock() < claimed) {
            throw new BizException("发放总量不能小于已领取数量 " + claimed);
        }
        Integer status = normalizeStatus(cmd.status(), campaign.getStatus());
        if (status == 1 && campaignEnded(cmd.endAt())) {
            throw new BizException("活动已结束，请调整结束时间后再上线");
        }
        LambdaUpdateWrapper<MarketingCampaign> update = new LambdaUpdateWrapper<MarketingCampaign>()
                .eq(MarketingCampaign::getId, campaign.getId())
                .set(MarketingCampaign::getTitle, cmd.title().trim())
                .set(MarketingCampaign::getSubtitle, trimToNull(cmd.subtitle()))
                .set(MarketingCampaign::getDescription, trimToNull(cmd.description()))
                .set(MarketingCampaign::getRewardType, normalizeType(cmd.rewardType()))
                .set(MarketingCampaign::getRewardName, cmd.rewardName().trim())
                .set(MarketingCampaign::getRewardValue, cmd.rewardValue())
                .set(MarketingCampaign::getRewardThreshold, trimToNull(cmd.rewardThreshold()))
                .set(MarketingCampaign::getMinSpend, minSpend(cmd))
                .set(MarketingCampaign::getValidDays, validDays(cmd))
                .set(MarketingCampaign::getTotalStock, cmd.totalStock())
                .set(MarketingCampaign::getStartAt, cmd.startAt())
                .set(MarketingCampaign::getEndAt, cmd.endAt())
                .set(MarketingCampaign::getStatus, status);
        campaignMapper.update(null, update);
        return toView(owned(id));
    }

    @Transactional
    public CampaignAdminView setStatus(Long id, int status) {
        MarketingCampaign campaign = owned(id);
        if (status != 0 && status != 1) {
            throw new BizException("状态只能是 0（下线）或 1（上线）");
        }
        if (status == 1 && campaignEnded(campaign.getEndAt())) {
            throw new BizException("活动已结束，请调整结束时间后再上线");
        }
        campaignMapper.update(null, new LambdaUpdateWrapper<MarketingCampaign>()
                .eq(MarketingCampaign::getId, campaign.getId())
                .set(MarketingCampaign::getStatus, status));
        return toView(owned(id));
    }

    /** 单个活动的领取记录，最多 200 条 */
    public List<CampaignClaimView> claims(Long id) {
        MarketingCampaign campaign = owned(id);
        return claimMapper.selectList(new LambdaQueryWrapper<MarketingClaim>()
                        .eq(MarketingClaim::getTenantId, campaign.getTenantId())
                        .eq(MarketingClaim::getCampaignId, campaign.getId())
                        .orderByDesc(MarketingClaim::getCreatedAt)
                        .last("LIMIT " + CLAIM_LIST_LIMIT))
                .stream()
                .map(this::toClaimView)
                .toList();
    }

    /** 取本租户活动；跨租户 ID 一律按不存在处理 */
    private MarketingCampaign owned(Long id) {
        Long tenantId = TenantContext.require();
        MarketingCampaign campaign = id == null ? null : campaignMapper.selectById(id);
        if (campaign == null || !tenantId.equals(campaign.getTenantId())) {
            throw new BizException(404, "活动不存在");
        }
        return campaign;
    }

    private void validWindow(CampaignCommand cmd, boolean creating) {
        if (cmd.startAt() == null || cmd.endAt() == null) {
            throw new BizException("请填写活动开始与结束时间");
        }
        if (!cmd.startAt().isBefore(cmd.endAt())) {
            throw new BizException("开始时间必须早于结束时间");
        }
        if (creating && !cmd.endAt().isAfter(LocalDateTime.now())) {
            throw new BizException("结束时间必须晚于当前时间");
        }
        if (!REWARD_TYPES.contains(normalizeType(cmd.rewardType()))) {
            throw new BizException("奖励类型只支持积分（POINTS）或代金券（COUPON）");
        }
    }

    private void apply(MarketingCampaign campaign, CampaignCommand cmd) {
        campaign.setTitle(cmd.title().trim());
        campaign.setSubtitle(trimToNull(cmd.subtitle()));
        campaign.setDescription(trimToNull(cmd.description()));
        campaign.setRewardType(normalizeType(cmd.rewardType()));
        campaign.setRewardName(cmd.rewardName().trim());
        campaign.setRewardValue(cmd.rewardValue());
        campaign.setRewardThreshold(trimToNull(cmd.rewardThreshold()));
        campaign.setMinSpend(minSpend(cmd));
        campaign.setValidDays(validDays(cmd));
        campaign.setTotalStock(cmd.totalStock());
        campaign.setStartAt(cmd.startAt());
        campaign.setEndAt(cmd.endAt());
        campaign.setStatus(normalizeStatus(cmd.status(), 1));
    }

    private boolean rewardChanged(MarketingCampaign campaign, CampaignCommand cmd) {
        return !normalizeType(campaign.getRewardType()).equals(normalizeType(cmd.rewardType()))
                || !campaign.getRewardName().equals(cmd.rewardName().trim())
                || !campaign.getRewardValue().equals(cmd.rewardValue())
                || minSpend(cmd).compareTo(campaign.getMinSpend() == null ? BigDecimal.ZERO : campaign.getMinSpend()) != 0
                || validDays(cmd) != validDays(campaign.getValidDays());
    }

    private BigDecimal minSpend(CampaignCommand cmd) {
        BigDecimal value = cmd.minSpend() == null ? BigDecimal.ZERO : cmd.minSpend();
        if (value.signum() < 0) {
            throw new BizException("使用门槛不能为负数");
        }
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private int validDays(CampaignCommand cmd) {
        return validDays(cmd.validDays());
    }

    private int validDays(Integer value) {
        int days = value == null ? 30 : value;
        if (days < 1 || days > 3650) {
            throw new BizException("有效天数必须在 1 到 3650 天之间");
        }
        return days;
    }

    private boolean campaignEnded(LocalDateTime endAt) {
        return endAt != null && !endAt.isAfter(LocalDateTime.now());
    }

    private boolean isRunning(MarketingCampaign campaign, LocalDateTime now) {
        return campaign.getStatus() != null && campaign.getStatus() == 1
                && campaign.getStartAt() != null && campaign.getEndAt() != null
                && !now.isBefore(campaign.getStartAt())
                && !now.isAfter(campaign.getEndAt());
    }

    private CampaignAdminView toView(MarketingCampaign campaign) {
        int total = totalStock(campaign);
        int claimed = claimedCount(campaign);
        int remaining = Math.max(0, total - claimed);
        int rate = total == 0 ? 0 : Math.min(100, claimed * 100 / total);
        return new CampaignAdminView(
                campaign.getId(), campaign.getCode(), campaign.getTitle(),
                campaign.getSubtitle(), campaign.getDescription(),
                campaign.getRewardType(), campaign.getRewardName(), campaign.getRewardValue(),
                unitOf(campaign.getRewardType()), campaign.getRewardThreshold(),
                campaign.getMinSpend(), campaign.getValidDays(),
                total, claimed, remaining, rate,
                campaign.getStartAt(), campaign.getEndAt(), campaign.getStatus(),
                statusText(campaign), campaign.getCreatedAt());
    }

    private CampaignClaimView toClaimView(MarketingClaim claim) {
        return new CampaignClaimView(claim.getId(), claim.getPatientName(), claim.getPhoneMasked(),
                claim.getSource(), claim.getReferrer(), claim.getRewardName(),
                claim.getRewardValue(), claim.getRewardUnit(), claim.getRewardCode(),
                claim.getStatus(), claim.getCreatedAt());
    }

    private String statusText(MarketingCampaign campaign) {
        if (campaign.getStatus() == null || campaign.getStatus() == 0) {
            return "已下线";
        }
        LocalDateTime now = LocalDateTime.now();
        if (campaign.getStartAt() != null && now.isBefore(campaign.getStartAt())) {
            return "未开始";
        }
        if (campaign.getEndAt() != null && now.isAfter(campaign.getEndAt())) {
            return "已结束";
        }
        return "进行中";
    }

    private String unitOf(String rewardType) {
        return "POINTS".equals(normalizeType(rewardType)) ? "积分" : "元";
    }

    private String normalizeType(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private Integer normalizeStatus(Integer value, Integer fallback) {
        if (value == null) {
            return fallback == null ? 1 : fallback;
        }
        if (value != 0 && value != 1) {
            throw new BizException("状态只能是 0（下线）或 1（上线）");
        }
        return value;
    }

    private int claimedCount(MarketingCampaign campaign) {
        return campaign.getClaimedCount() == null ? 0 : campaign.getClaimedCount();
    }

    private int totalStock(MarketingCampaign campaign) {
        return campaign.getTotalStock() == null ? 0 : campaign.getTotalStock();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String nextCode() {
        return "M" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 12).toUpperCase(Locale.ROOT);
    }
}
