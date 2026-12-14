package com.chiyu.wxmp;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.notify.DailyReport;
import com.chiyu.report.DailyReportService;
import com.chiyu.repository.WxMpBindCodeMapper;
import com.chiyu.repository.WxMpFollowerMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 公众号消息处理与绑定。
 * <p>
 * 订阅号没有带参二维码、没有网页授权，扫码绑定与 OAuth 取 openid 都走不通，
 * 所以绑定只能靠"手输绑定码"：后台生成 6 位码 → 负责人在公众号里发「绑定 AB3F2D」
 * → 微信把这个 openid 推给我们 → 落库。全流程零额外权限。
 * <p>
 * 消息处理必须跑在 5 秒内（微信硬限制，超时会重试 3 次，负责人会看到重复回复），
 * 所以这里只做"查绑定 + 生成日报文本"，不调用任何外部接口，唯一例外是绑定时顺带取昵称，
 * 且那次请求单独限时 2 秒并允许失败。
 */
@Service
public class WxMpMessageService {

    private static final Logger log = LoggerFactory.getLogger(WxMpMessageService.class);

    /** 去掉容易看错的 0/O/1/I，负责人是手输，不是复制 */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final WxMpProperties props;
    private final WxMpClient client;
    private final WxMpFollowerMapper followerMapper;
    private final WxMpBindCodeMapper bindCodeMapper;
    private final DailyReportService dailyReportService;

    public WxMpMessageService(WxMpProperties props,
                              WxMpClient client,
                              WxMpFollowerMapper followerMapper,
                              WxMpBindCodeMapper bindCodeMapper,
                              DailyReportService dailyReportService) {
        this.props = props;
        this.client = client;
        this.followerMapper = followerMapper;
        this.bindCodeMapper = bindCodeMapper;
        this.dailyReportService = dailyReportService;
    }

    // ==================== 后台：绑定码 ====================

    /** 生成一次性绑定码。同一门店只保留最新一个待用码，避免生成一堆分不清哪个有效 */
    public BindCodeView createBindCode(Long tenantId, Long userId) {
        LocalDateTime now = LocalDateTime.now();
        // 旧的待用码直接作废
        List<WxMpBindCode> olds = bindCodeMapper.selectList(new LambdaQueryWrapper<WxMpBindCode>()
                .eq(WxMpBindCode::getTenantId, tenantId)
                .eq(WxMpBindCode::getStatus, "WAIT"));
        for (WxMpBindCode old : olds) {
            old.setStatus("EXPIRED");
            bindCodeMapper.updateById(old);
        }

        String code = randomCode();
        WxMpBindCode row = new WxMpBindCode();
        row.setTenantId(tenantId);
        row.setUserId(userId);
        row.setCode(code);
        row.setStatus("WAIT");
        row.setExpireAt(now.plusSeconds(props.getBindCodeTtlSeconds()));
        row.setCreatedAt(now);
        bindCodeMapper.insert(row);
        return new BindCodeView(code, row.getExpireAt());
    }

    public List<WxMpFollower> listFollowers(Long tenantId) {
        return followerMapper.selectList(new LambdaQueryWrapper<WxMpFollower>()
                .eq(WxMpFollower::getTenantId, tenantId)
                .orderByDesc(WxMpFollower::getBoundAt));
    }

    public void unbind(Long tenantId, Long id) {
        WxMpFollower row = followerMapper.selectById(id);
        if (row == null || !tenantId.equals(row.getTenantId())) {
            throw new BizException(40401, "绑定记录不存在");
        }
        followerMapper.deleteById(id);
    }

    // ==================== 微信回调：消息处理 ====================

    /**
     * 处理一条上行消息/事件，返回要被动回复的文本；返回 null 表示不回。
     *
     * @param openid   发送者 openid
     * @param msgType  text / event
     * @param content  文本内容（msgType=text 时有效）
     * @param event    subscribe / unsubscribe / CLICK（msgType=event 时有效）
     * @param eventKey 菜单 key（CLICK 事件时有效）
     */
    public String handle(String openid, String msgType, String content, String event, String eventKey) {
        if (openid == null || openid.isBlank()) {
            return null;
        }
        // 任何一次互动都要记时间戳：这就是客服消息 48 小时窗口的依据。
        // 注意微信规则里「点菜单」只给 1 分钟内 3 条额度，不产生 48 小时窗口，
        // 所以这里只对"用户真的发了消息/关注"更新窗口，点菜单不更新。
        boolean refreshedWindow = "text".equalsIgnoreCase(msgType) || "subscribe".equalsIgnoreCase(event);

        if ("unsubscribe".equalsIgnoreCase(event)) {
            markUnsubscribed(openid);
            return null;
        }

        if ("subscribe".equalsIgnoreCase(event)) {
            touch(openid, true);
            return "欢迎关注" + props.getName() + "。\n"
                    + "门店负责人发送「" + props.getBindKeyword() + " 绑定码」完成绑定（绑定码在后台门店概览生成），\n"
                    + "绑定后发送「" + props.getReportKeyword() + "」或点下方菜单「今日日报」即可查看当天经营数据。";
        }

        if ("text".equalsIgnoreCase(msgType)) {
            touch(openid, refreshedWindow);
            String text = content == null ? "" : content.trim();
            if (text.startsWith(props.getBindKeyword())) {
                return bind(openid, text.substring(props.getBindKeyword().length()).trim());
            }
            if (text.contains(props.getReportKeyword())) {
                return report(openid);
            }
            return "发送「" + props.getReportKeyword() + "」查看当天经营日报；\n"
                    + "首次使用请发送「" + props.getBindKeyword() + " 绑定码」完成绑定。";
        }

        if ("CLICK".equalsIgnoreCase(event)) {
            touch(openid, false);
            if ("DAILY_REPORT".equalsIgnoreCase(eventKey)) {
                return report(openid);
            }
            return null;
        }

        return null;
    }

    /** 生成当天日报文本给这个 openid 所在门店 */
    private String report(String openid) {
        WxMpFollower follower = findByOpenid(openid);
        if (follower == null) {
            return "还没有绑定门店。请在后台「门店概览 → 绑定微信接收日报」生成绑定码，"
                    + "然后发送「" + props.getBindKeyword() + " 绑定码」。";
        }
        // 日报的统计依赖租户上下文（MyBatis 租户插件按它过滤），回调里没有登录态，需要手动设置
        TenantContext.set(follower.getTenantId());
        try {
            DailyReport rep = dailyReportService.build(LocalDate.now());
            String text = rep.toText();
            String suffix = props.getConsoleUrl() == null || props.getConsoleUrl().isBlank()
                    ? ""
                    : "\n详情：" + props.getConsoleUrl();
            return text + suffix;
        } catch (RuntimeException e) {
            log.warn("生成日报失败 openid={}：{}", mask(openid), e.getMessage());
            return "日报生成失败，请稍后重试或联系服务商。";
        } finally {
            TenantContext.clear();
        }
    }

    // ==================== 绑定 ====================

    private String bind(String openid, String rawCode) {
        String code = rawCode.replaceAll("[\\s\\-]", "").toUpperCase();
        if (code.isEmpty()) {
            return "请发送「" + props.getBindKeyword() + " 绑定码」，例如：" + props.getBindKeyword() + " AB3F2D。绑定码在后台门店概览里生成。";
        }
        WxMpBindCode row = bindCodeMapper.selectOne(new LambdaQueryWrapper<WxMpBindCode>()
                .eq(WxMpBindCode::getCode, code));
        if (row == null) {
            return "绑定码不存在，请核对后重试（注意区分字母 O 与数字 0）。";
        }
        if (!"WAIT".equals(row.getStatus())) {
            return "这个绑定码已被使用或已过期，请在后台重新生成。";
        }
        if (row.getExpireAt() != null && row.getExpireAt().isBefore(LocalDateTime.now())) {
            row.setStatus("EXPIRED");
            bindCodeMapper.updateById(row);
            return "绑定码已过期，请在后台重新生成。";
        }

        // 一个微信只绑一家门店：换店时把旧绑定清掉，避免同一个人收到两家店的数据
        List<WxMpFollower> existingOfOpenid = followerMapper.selectList(
                new LambdaQueryWrapper<WxMpFollower>().eq(WxMpFollower::getOpenid, openid));
        for (WxMpFollower f : existingOfOpenid) {
            if (!row.getTenantId().equals(f.getTenantId())) {
                followerMapper.deleteById(f.getId());
            }
        }

        LocalDateTime now = LocalDateTime.now();
        WxMpFollower follower = followerMapper.selectOne(new LambdaQueryWrapper<WxMpFollower>()
                .eq(WxMpFollower::getTenantId, row.getTenantId())
                .eq(WxMpFollower::getOpenid, openid));
        String nickname = client.nickname(openid);
        if (follower == null) {
            follower = new WxMpFollower();
            follower.setTenantId(row.getTenantId());
            follower.setUserId(row.getUserId());
            follower.setOpenid(openid);
            follower.setNickname(nickname);
            follower.setSubscribed(1);
            follower.setBoundAt(now);
            follower.setLastInteractAt(now);
            follower.setCreatedAt(now);
            follower.setUpdatedAt(now);
            followerMapper.insert(follower);
        } else {
            follower.setSubscribed(1);
            follower.setNickname(nickname == null ? follower.getNickname() : nickname);
            follower.setUserId(row.getUserId());
            follower.setLastInteractAt(now);
            follower.setUpdatedAt(now);
            followerMapper.updateById(follower);
        }

        row.setStatus("USED");
        row.setUsedOpenid(openid);
        bindCodeMapper.updateById(row);

        log.info("[WXMP] openid {} 绑定门店 {}", mask(openid), row.getTenantId());
        return "绑定成功。\n之后每天发送「" + props.getReportKeyword() + "」或点菜单「今日日报」，即可查看当天的来电、预约与转人工情况。";
    }

    private void markUnsubscribed(String openid) {
        List<WxMpFollower> rows = followerMapper.selectList(
                new LambdaQueryWrapper<WxMpFollower>().eq(WxMpFollower::getOpenid, openid));
        for (WxMpFollower f : rows) {
            f.setSubscribed(0);
            f.setUpdatedAt(LocalDateTime.now());
            followerMapper.updateById(f);
        }
    }

    private void touch(String openid, boolean refreshWindow) {
        List<WxMpFollower> rows = followerMapper.selectList(
                new LambdaQueryWrapper<WxMpFollower>().eq(WxMpFollower::getOpenid, openid));
        for (WxMpFollower f : rows) {
            if (refreshWindow) {
                f.setLastInteractAt(LocalDateTime.now());
            }
            if (Integer.valueOf(0).equals(f.getSubscribed())) {
                f.setSubscribed(1);
            }
            f.setUpdatedAt(LocalDateTime.now());
            followerMapper.updateById(f);
        }
    }

    public WxMpFollower findByOpenid(String openid) {
        List<WxMpFollower> rows = followerMapper.selectList(new LambdaQueryWrapper<WxMpFollower>()
                .eq(WxMpFollower::getOpenid, openid)
                .eq(WxMpFollower::getSubscribed, 1)
                .orderByDesc(WxMpFollower::getBoundAt));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String randomCode() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String mask(String openid) {
        if (openid == null || openid.length() <= 8) {
            return "***";
        }
        return openid.substring(0, 4) + "***" + openid.substring(openid.length() - 4);
    }

    public record BindCodeView(String code, LocalDateTime expireAt) {
    }
}
