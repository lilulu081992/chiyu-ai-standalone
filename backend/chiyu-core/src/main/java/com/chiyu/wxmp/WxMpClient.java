package com.chiyu.wxmp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 公众号服务端接口的最小封装：凭证、客服消息、自定义菜单、用户昵称、回调验签。
 * <p>
 * 只依赖 JDK 自带 HttpClient，不引微信 SDK；access_token 按「提前 300 秒过期」缓存，
 * 避免边界时刻拿着已过期的凭证调接口。公众号的 token 与小程序 token <b>不通用</b>
 * （appid 不同），所以这里单独一份缓存，不复用 {@code WechatMiniProgramClient}。
 * <p>
 * 只封装订阅号也具备的能力：<b>不</b>封装模板消息（订阅号没有该权限），
 * 也不封装带参二维码（订阅号无此接口）。这样配订阅号不会出现「代码写了但调用必失败」的假功能。
 */
public class WxMpClient {

    private static final Logger log = LoggerFactory.getLogger(WxMpClient.class);

    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String CUSTOM_SEND_URL = "https://api.weixin.qq.com/cgi-bin/message/custom/send";
    private static final String MENU_CREATE_URL = "https://api.weixin.qq.com/cgi-bin/menu/create";
    private static final String USER_INFO_URL = "https://api.weixin.qq.com/cgi-bin/user/info";

    private final WxMpProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final AtomicReference<CachedToken> tokenCache = new AtomicReference<>();

    public WxMpClient(WxMpProperties props) {
        this.props = props;
    }

    /** 是否走本地 mock（不真发、只写日志） */
    public boolean isMock() {
        return props.isMock();
    }

    // ==================== 凭证 ====================

    public String accessToken() {
        if (props.isMock()) {
            return "mock-access-token";
        }
        CachedToken cached = tokenCache.get();
        Instant now = Instant.now();
        if (cached != null && cached.expireAt().isAfter(now)) {
            return cached.value();
        }
        requireConfigured();
        String url = TOKEN_URL
                + "?grant_type=client_credential"
                + "&appid=" + encode(props.getAppId())
                + "&secret=" + encode(props.getAppSecret());
        JsonNode body = getJson(url, "获取公众号 access_token");
        String token = body.path("access_token").asText("");
        if (token.isBlank()) {
            // 40164 = 调用 IP 不在白名单；这是最常见也最容易被误判成"代码有问题"的失败
            int errcode = body.path("errcode").asInt(-1);
            String hint = errcode == 40164
                    ? "。请把服务器出口 IP 加入公众号后台「IP 白名单」"
                    : "";
            throw new IllegalStateException("获取公众号 access_token 失败 errcode="
                    + errcode + " errmsg=" + body.path("errmsg").asText("") + hint);
        }
        // 微信给的有效期一般 7200 秒，提前 300 秒主动失效
        long expiresIn = body.path("expires_in").asLong(7200);
        tokenCache.set(new CachedToken(token, now.plusSeconds(Math.max(60, expiresIn - 300))));
        return token;
    }

    /** 配置变更后清缓存（后台改 appId/secret 时用） */
    public void resetToken() {
        tokenCache.set(null);
    }

    // ==================== 客服消息 ====================

    /**
     * 发送文本客服消息。
     * <p>
     * 硬限制（微信官方规则，无法绕过）：用户必须在最近 48 小时内与公众号有过交互，
     * 且「用户发消息」场景额度为 48 小时内 5 条；仅仅点击菜单只给 1 分钟内 3 条额度，
     * <b>不会</b>产生 48 小时窗口。所以这里的失败要能明确区分"窗口过期"和"真失败"，
     * 前者不该重试、后者才该报警。
     */
    public void sendCustomText(String openid, String content) {
        if (openid == null || openid.isBlank()) {
            throw new IllegalArgumentException("openid 不能为空");
        }
        if (props.isMock()) {
            log.info("[WXMP-MOCK] 向 {} 发送客服消息：\n{}", openid, content);
            return;
        }
        ObjectNode payload = mapper.createObjectNode();
        payload.put("touser", openid);
        payload.put("msgtype", "text");
        payload.putObject("text").put("content", content);
        JsonNode body = postJson(CUSTOM_SEND_URL + "?access_token=" + encode(accessToken()),
                payload.toString(), "发送客服消息");
        int errcode = body.path("errcode").asInt(0);
        if (errcode == 0) {
            return;
        }
        // 43004 = 对方未关注，45015 = 48 小时窗口已过期，45047 = 客服消息条数超限
        if (errcode == 45015 || errcode == 45047 || errcode == 43004) {
            throw new WxWindowExpiredException(errcode, body.path("errmsg").asText(""));
        }
        throw new IllegalStateException("发送客服消息失败 errcode=" + errcode
                + " errmsg=" + body.path("errmsg").asText(""));
    }

    // ==================== 自定义菜单 ====================

    /**
     * 创建默认菜单：一个「今日日报」点击按钮。
     * <p>
     * 菜单只在认证号可用；它同时解决两件事——负责人点一下就能拿到日报，
     * 以及让「被动回复」成为不依赖任何推送额度的保底通道。
     */
    public void createDefaultMenu() {
        String json = "{\"button\":[{\"type\":\"click\",\"name\":\"今日日报\",\"key\":\"DAILY_REPORT\"}]}";
        if (props.isMock()) {
            log.info("[WXMP-MOCK] 创建菜单：{}", json);
            return;
        }
        JsonNode body = postJson(MENU_CREATE_URL + "?access_token=" + encode(accessToken()),
                json, "创建自定义菜单");
        int errcode = body.path("errcode").asInt(0);
        if (errcode != 0) {
            throw new IllegalStateException("创建菜单失败 errcode=" + errcode
                    + " errmsg=" + body.path("errmsg").asText("")
                    + (errcode == 48001 ? "（该公众号没有自定义菜单权限）" : ""));
        }
    }

    // ==================== 用户信息 ====================

    /** 取昵称仅用于后台展示，失败返回 null，不影响绑定 */
    public String nickname(String openid) {
        if (props.isMock()) {
            return "mock-" + (openid == null ? "user" : openid);
        }
        try {
            String url = USER_INFO_URL + "?access_token=" + encode(accessToken())
                    + "&openid=" + encode(openid) + "&lang=zh_CN";
            JsonNode body = getJson(url, "获取用户信息", 2);
            if (body.path("errcode").asInt(0) != 0) {
                return null;
            }
            return body.path("nickname").asText(null);
        } catch (RuntimeException e) {
            log.warn("获取公众号用户昵称失败，忽略：{}", e.getMessage());
            return null;
        }
    }

    // ==================== 验签 ====================

    /**
     * 校验微信回调签名：sha1(sort(token, timestamp, nonce))。
     * 明文模式直接用；安全模式还需要 AES 解密，本项目默认引导用户配置明文模式。
     */
    public static boolean verifySignature(String token, String timestamp, String nonce, String signature) {
        if (token == null || token.isBlank() || signature == null) {
            return false;
        }
        try {
            String[] arr = {token, timestamp == null ? "" : timestamp, nonce == null ? "" : nonce};
            java.util.Arrays.sort(arr);
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest(String.join("", arr).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString().equalsIgnoreCase(signature);
        } catch (Exception e) {
            log.warn("回调签名校验异常：{}", e.getMessage());
            return false;
        }
    }

    // ==================== 内部 ====================

    private void requireConfigured() {
        if (!props.configured()) {
            throw new IllegalStateException("公众号 app-id / app-secret 未配置");
        }
    }

    private JsonNode getJson(String url, String action) {
        return getJson(url, action, 8);
    }

    /**
     * 明确给超时：微信被动回复必须在 5 秒内返回，绑定流程里顺带取昵称的那次请求
     * 必须显著小于 5 秒，否则微信判超时→重试→负责人收到重复的"绑定成功"。
     */
    private JsonNode getJson(String url, String action, int timeoutSeconds) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return mapper.readTree(response.body());
        } catch (Exception e) {
            throw new IllegalStateException(action + "请求失败：" + e.getMessage(), e);
        }
    }

    private JsonNode postJson(String url, String payload, String action) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return mapper.readTree(response.body());
        } catch (Exception e) {
            throw new IllegalStateException(action + "请求失败：" + e.getMessage(), e);
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private record CachedToken(String value, Instant expireAt) {
    }

    /** 48 小时窗口过期/对方未关注：属于"推不出去但现在也做不了什么"，不该当故障重试 */
    public static class WxWindowExpiredException extends IllegalStateException {
        public WxWindowExpiredException(int errcode, String errmsg) {
            super("客服消息窗口不可用 errcode=" + errcode + " errmsg=" + errmsg);
        }
    }
}
