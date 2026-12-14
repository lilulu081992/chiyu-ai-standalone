package com.chiyu.wxmp;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.audit.Audited;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.notify.ReportPushLog;
import com.chiyu.repository.ReportPushLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 公众号日报的后台接口：生成绑定码、查看已绑定的人、同步菜单、看推送结果。
 * <p>
 * 全部按「当前门店」作用域（{@code TenantContext}），复用日报的 {@link Perm#REPORT_VIEW}——
 * 能看到日报的人才有必要配置谁来收日报，不必再造一个权限点。
 */
@Tag(name = "公众号日报")
@RestController
@RequestMapping("/api/v1/wxmp")
public class WxMpAdminController {

    private final WxMpProperties props;
    private final WxMpClient client;
    private final WxMpMessageService messageService;
    private final ReportPushLogMapper pushLogMapper;

    public WxMpAdminController(WxMpProperties props,
                               WxMpClient client,
                               WxMpMessageService messageService,
                               ReportPushLogMapper pushLogMapper) {
        this.props = props;
        this.client = client;
        this.messageService = messageService;
        this.pushLogMapper = pushLogMapper;
    }

    @Operation(summary = "公众号接入状态", description = "前端据此提示「已接入 / 未配置 / 只能被动取报」")
    @RequiresPerm(Perm.REPORT_VIEW)
    @GetMapping("/status")
    public R<Map<String, Object>> status() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", props.isEnabled());
        data.put("configured", props.configured());
        data.put("callbackReady", props.callbackReady());
        data.put("pushEnabled", props.isPushEnabled());
        data.put("mock", props.isMock());
        data.put("reportKeyword", props.getReportKeyword());
        data.put("bindKeyword", props.getBindKeyword());
        data.put("name", props.getName());
        data.put("note", note());
        return R.ok(data);
    }

    @Operation(summary = "生成绑定码", description = "负责人在公众号里发送「绑定 + 这个码」即可完成绑定，30 分钟内有效")
    @RequiresPerm(Perm.REPORT_VIEW)
    @Audited(action = "WXMP_BIND_CODE", targetType = "TENANT")
    @PostMapping("/bind-code")
    public R<Map<String, Object>> bindCode() {
        if (!props.isEnabled()) {
            return R.fail(40001, "公众号日报未启用（chiyu.wx-mp.enabled=false），请先完成公众号配置");
        }
        Long tenantId = TenantContext.require();
        Long userId = AuthContext.get() == null ? null : AuthContext.require().userId();
        WxMpMessageService.BindCodeView view = messageService.createBindCode(tenantId, userId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", view.code());
        data.put("expireAt", view.expireAt());
        data.put("bindKeyword", props.getBindKeyword());
        data.put("reportKeyword", props.getReportKeyword());
        data.put("mpName", props.getName());
        data.put("instruction", "让门店负责人用微信关注「" + props.getName() + "」公众号，"
                + "然后发送：" + props.getBindKeyword() + " " + view.code());
        return R.ok(data);
    }

    @Operation(summary = "已绑定公众号的负责人")
    @RequiresPerm(Perm.REPORT_VIEW)
    @GetMapping("/followers")
    public R<List<Map<String, Object>>> followers() {
        Long tenantId = TenantContext.require();
        LocalDateTime windowFrom = LocalDateTime.now().minusSeconds(props.getInteractWindowSeconds());
        List<Map<String, Object>> list = new ArrayList<>();
        for (WxMpFollower f : messageService.listFollowers(tenantId)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", f.getId());
            row.put("nickname", f.getNickname());
            row.put("openidMasked", mask(f.getOpenid()));
            row.put("subscribed", f.getSubscribed());
            row.put("boundAt", f.getBoundAt());
            row.put("lastInteractAt", f.getLastInteractAt());
            // 48 小时窗口是"今晚推得到吗"的唯一依据，直接算好给前端，避免前端再写一套时间逻辑
            row.put("windowActive", f.getLastInteractAt() != null
                    && f.getLastInteractAt().isAfter(windowFrom));
            list.add(row);
        }
        return R.ok(list);
    }

    @Operation(summary = "解除绑定")
    @RequiresPerm(Perm.REPORT_VIEW)
    @Audited(action = "WXMP_UNBIND", targetType = "TENANT")
    @DeleteMapping("/followers/{id}")
    public R<String> unbind(@PathVariable Long id) {
        messageService.unbind(TenantContext.require(), id);
        return R.ok("已解除绑定");
    }

    @Operation(summary = "同步自定义菜单", description = "创建「今日日报」点击菜单；订阅号需已认证才有菜单权限")
    @RequiresPerm(Perm.REPORT_VIEW)
    @PostMapping("/menu")
    public R<String> syncMenu() {
        if (!props.configured()) {
            return R.fail(40001, "公众号 app-id / app-secret 未配置，无法同步菜单");
        }
        try {
            client.createDefaultMenu();
            return R.ok("菜单已同步。若菜单没变化，请在微信里取关后重新关注，或等几分钟缓存刷新");
        } catch (RuntimeException e) {
            return R.fail(50001, e.getMessage());
        }
    }

    @Operation(summary = "日报推送记录", description = "不传日期则查今天")
    @RequiresPerm(Perm.REPORT_VIEW)
    @GetMapping("/push-log")
    public R<List<ReportPushLog>> pushLog(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate day = date == null ? LocalDate.now() : date;
        return R.ok(pushLogMapper.selectList(new LambdaQueryWrapper<ReportPushLog>()
                .eq(ReportPushLog::getTenantId, TenantContext.require())
                .eq(ReportPushLog::getReportDate, day)
                .orderByDesc(ReportPushLog::getCreatedAt)));
    }

    /** 一句话说清"现在到底能做到什么程度"，直接展示在后台，省得运营靠猜 */
    private String note() {
        if (!props.isEnabled()) {
            return "未接入公众号：点「推送今日日报」只会在服务器日志留一份，负责人收不到微信。";
        }
        if (!props.configured()) {
            return "已开启但缺少 AppID/AppSecret：只能生成本地日志，请补齐凭证。";
        }
        return "已接入公众号。负责人发「" + props.getReportKeyword() + "」或点菜单可随时取当天日报；"
                + "每晚定时推送依赖 48 小时互动窗口，过期时会在推送记录里标「需负责人先发一句话」。";
    }

    private static String mask(String openid) {
        if (openid == null || openid.length() <= 8) {
            return "***";
        }
        return openid.substring(0, 4) + "****" + openid.substring(openid.length() - 4);
    }
}
