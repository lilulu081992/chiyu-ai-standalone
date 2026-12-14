package com.chiyu.share;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.Patient;
import com.chiyu.domain.ShareLink;
import com.chiyu.domain.ShareReward;
import com.chiyu.domain.Tenant;
import com.chiyu.merchant.MiniAppCodeService;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.points.PointsService;
import com.chiyu.points.PointsTxnType;
import com.chiyu.repository.PatientMapper;
import com.chiyu.repository.ShareLinkMapper;
import com.chiyu.repository.ShareRewardMapper;
import com.chiyu.repository.TenantMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;

/**
 * 患者分享：短链、带推荐参数的小程序码、好友进入后的推荐人积分奖励。
 * <p>
 * 防刷三道闸：
 * <ol>
 *   <li>自己扫自己的码不奖励；</li>
 *   <li>同一好友在同一门店只奖励一次（share_reward 唯一键 + points_txn 幂等键）；</li>
 *   <li>只有首次注册的好友才触发奖励，老用户换码扫码不会反复刷分。</li>
 * </ol>
 */
@Service
public class ShareService {

    private static final Logger log = LoggerFactory.getLogger(ShareService.class);
    private static final String CODE_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CODE_LEN = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShareLinkMapper linkMapper;
    private final ShareRewardMapper rewardMapper;
    private final TenantMapper tenantMapper;
    private final PatientMapper patientMapper;
    private final PointsService pointsService;
    private final MiniAppCodeService codeService;
    private final TenantModuleService moduleService;
    private final String configuredBaseUrl;

    public ShareService(ShareLinkMapper linkMapper,
                        ShareRewardMapper rewardMapper,
                        TenantMapper tenantMapper,
                        PatientMapper patientMapper,
                        PointsService pointsService,
                        MiniAppCodeService codeService,
                        TenantModuleService moduleService,
                        @Value("${chiyu.share.base-url:}") String configuredBaseUrl) {
        this.linkMapper = linkMapper;
        this.rewardMapper = rewardMapper;
        this.tenantMapper = tenantMapper;
        this.patientMapper = patientMapper;
        this.pointsService = pointsService;
        this.codeService = codeService;
        this.moduleService = moduleService;
        this.configuredBaseUrl = configuredBaseUrl;
    }

    public record LinkView(String code, Long storeId, String storeName, String shortUrl,
                           String scene, String qrMimeType, String qrImageBase64,
                           String qrError, int rewardPoints) {
    }

    /** 短链域名：优先用配置（生产必须配 HTTPS 域名），本地开发按请求推导。 */
    public String baseUrl(HttpServletRequest request) {
        if (StringUtils.hasText(configuredBaseUrl)) {
            return stripSlash(configuredBaseUrl.trim());
        }
        if (request == null) {
            return "";
        }
        String scheme = request.getScheme();
        String host = request.getServerName();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return scheme + "://" + host + (defaultPort ? "" : ":" + port);
    }

    /** 当前患者创建或复用本店分享短链，并生成带推荐参数的小程序码。 */
    public LinkView myLink(Long patientId, Long storeId, String baseUrl) {
        Tenant store = requireStore(storeId);
        if (!moduleService.isEnabled(storeId, ModuleCatalog.MARKETING)) {
            throw new BizException(403, "该门店未开通营销模块，暂不能分享得积分");
        }
        ShareLink link = findActive(storeId, patientId);
        if (link == null) {
            link = createLink(storeId, patientId);
        }
        return toView(link, store, baseUrl);
    }

    /** 公开解析短码，供 H5 落地页展示门店与码图。 */
    public LinkView resolve(String code, String baseUrl) {
        ShareLink link = requireLink(code);
        Tenant store = requireStore(link.getTenantId());
        return toView(link, store, baseUrl);
    }

    /**
     * 好友首次登录时给推荐人发积分。奖励失败绝不阻断登录，由调用方兜底记录日志。
     */
    @Transactional
    public void rewardOnInvite(String refCode, Long inviteeId) {
        if (refCode == null || refCode.isBlank() || inviteeId == null) {
            return;
        }
        ShareLink link = linkMapper.selectOne(new LambdaQueryWrapper<ShareLink>()
                .eq(ShareLink::getCode, refCode.trim().toUpperCase())
                .eq(ShareLink::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (link == null || !valid(link)) {
            return;
        }
        if (inviteeId.equals(link.getPatientId())) {
            return;
        }
        Long rewarded = rewardMapper.selectCount(new LambdaQueryWrapper<ShareReward>()
                .eq(ShareReward::getTenantId, link.getTenantId())
                .eq(ShareReward::getInviteeId, inviteeId));
        if (rewarded != null && rewarded > 0) {
            return;
        }
        Patient referrer = patientMapper.selectById(link.getPatientId());
        if (referrer == null || (referrer.getStatus() != null && referrer.getStatus() == 0)) {
            return;
        }
        int points = rewardPoints(link.getTenantId());
        ShareReward reward = new ShareReward();
        reward.setTenantId(link.getTenantId());
        reward.setReferrerId(link.getPatientId());
        reward.setInviteeId(inviteeId);
        reward.setLinkCode(link.getCode());
        reward.setPoints(points);
        reward.setCreatedAt(LocalDateTime.now());
        try {
            rewardMapper.insert(reward);
        } catch (DuplicateKeyException e) {
            // 并发下另一路已先落库：本次不再发积分
            return;
        }
        pointsService.grant(link.getTenantId(), link.getPatientId(), points,
                PointsTxnType.SHARE, "patient:" + inviteeId,
                "SHARE:" + link.getTenantId() + ":" + inviteeId,
                "好友通过分享进入，奖励 " + points + " 积分");
        linkMapper.update(null, new LambdaUpdateWrapper<ShareLink>()
                .eq(ShareLink::getId, link.getId())
                .setSql("visit_count = visit_count + 1")
                .set(ShareLink::getUpdatedAt, LocalDateTime.now()));
        log.info("分享奖励已发放：store={} referrer={} invitee={} points={}",
                link.getTenantId(), link.getPatientId(), inviteeId, points);
    }

    public int rewardPoints(Long tenantId) {
        // 与运营后台「分享奖励积分」配置共用同一套默认值与上限
        return pointsService.shareRewardPoints(tenantId);
    }

    private ShareLink findActive(Long tenantId, Long patientId) {
        ShareLink link = linkMapper.selectOne(new LambdaQueryWrapper<ShareLink>()
                .eq(ShareLink::getTenantId, tenantId)
                .eq(ShareLink::getPatientId, patientId)
                .eq(ShareLink::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        return link != null && valid(link) ? link : null;
    }

    @Transactional
    protected ShareLink createLink(Long tenantId, Long patientId) {
        for (int i = 0; i < 10; i++) {
            ShareLink link = new ShareLink();
            link.setTenantId(tenantId);
            link.setPatientId(patientId);
            link.setCode(nextCode());
            link.setStatus("ACTIVE");
            link.setVisitCount(0);
            link.setCreatedAt(LocalDateTime.now());
            link.setUpdatedAt(link.getCreatedAt());
            try {
                linkMapper.insert(link);
                return link;
            } catch (DuplicateKeyException ignored) {
                // 短码冲突，换一个
            }
        }
        throw new BizException(500, "分享短码生成失败，请重试");
    }

    private ShareLink requireLink(String code) {
        if (code == null || !code.matches("[A-Za-z0-9]{4,16}")) {
            throw new BizException(404, "分享链接不存在");
        }
        ShareLink link = linkMapper.selectOne(new LambdaQueryWrapper<ShareLink>()
                .eq(ShareLink::getCode, code.toUpperCase())
                .eq(ShareLink::getStatus, "ACTIVE")
                .last("LIMIT 1"));
        if (link == null || !valid(link)) {
            throw new BizException(404, "分享链接已失效");
        }
        return link;
    }

    private boolean valid(ShareLink link) {
        return link.getExpireAt() == null || LocalDateTime.now().isBefore(link.getExpireAt());
    }

    private Tenant requireStore(Long storeId) {
        Tenant store = storeId == null ? null : tenantMapper.selectById(storeId);
        if (store == null) {
            throw new BizException(404, "门店不存在");
        }
        return store;
    }

    private LinkView toView(ShareLink link, Tenant store, String baseUrl) {
        String shortUrl = stripSlash(baseUrl) + "/s/" + link.getCode();
        String scene = "r=" + link.getCode();
        String mime = null;
        String image = null;
        String error = null;
        try {
            var qr = codeService.generate(link.getTenantId(), link.getCode());
            mime = qr.mimeType();
            image = qr.imageBase64();
        } catch (BizException e) {
            // 本地未配置微信凭证、或小程序尚未发布时，短链仍可用，只是拿不到码图
            error = e.getMessage();
            log.warn("分享短链 {} 生成小程序码失败：{}", link.getCode(), error);
        }
        return new LinkView(link.getCode(), link.getTenantId(), store.getName(), shortUrl,
                scene, mime, image, error, rewardPoints(link.getTenantId()));
    }

    private String nextCode() {
        StringBuilder sb = new StringBuilder(CODE_LEN);
        for (int i = 0; i < CODE_LEN; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private String stripSlash(String value) {
        String v = value == null ? "" : value.trim();
        while (v.endsWith("/")) {
            v = v.substring(0, v.length() - 1);
        }
        return v;
    }
}
