package com.chiyu.miniapp;

import com.chiyu.common.BizException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 微信小程序服务端接口的最小封装：code2session、接口调用凭证、手机号换取。
 * <p>
 * 只依赖 JDK 自带的 HttpClient，不额外引入微信 SDK。逻辑集中在三件事上：
 * <ol>
 *   <li>code → openid（登录）；</li>
 *   <li>access_token 的获取与缓存（提前 60 秒过期，避免边界失败）；</li>
 *   <li>getPhoneNumber 的 code → 明文手机号（调用方立刻脱敏，不落库）。</li>
 * </ol>
 * 任何失败都抛 {@link BizException}，错误信息不包含 app-secret 或微信原始报文。
 */
@Component
public class WechatMiniProgramClient {

    private static final Logger log = LoggerFactory.getLogger(WechatMiniProgramClient.class);
    private static final String JSCODE_URL = "https://api.weixin.qq.com/sns/jscode2session";
    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token";
    private static final String PHONE_URL = "https://api.weixin.qq.com/wxa/business/getuserphonenumber";

    private final MiniAppProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final AtomicReference<CachedToken> tokenCache = new AtomicReference<>();

    public WechatMiniProgramClient(MiniAppProperties properties) {
        this.properties = properties;
    }

    /** 用 wx.login 的 code 换 openid / unionid */
    public Session code2session(String code) {
        if (properties.isMockLogin()) {
            // 本地/测试：code 与 openid 一一对应，便于重复登录命中同一个患者
            return new Session("mock-open-" + code.trim(), null);
        }
        requireConfigured();
        String url = JSCODE_URL
                + "?appid=" + encode(properties.getAppId())
                + "&secret=" + encode(properties.getAppSecret())
                + "&js_code=" + encode(code.trim())
                + "&grant_type=authorization_code";
        JsonNode body = getJson(url, "微信登录");
        int errcode = body.path("errcode").asInt(0);
        if (errcode != 0) {
            log.warn("微信 code2session 失败 errcode={} errmsg={}", errcode, body.path("errmsg").asText(""));
            throw new BizException(40108, "微信登录失败，请重试");
        }
        String openId = body.path("openid").asText("");
        if (openId.isBlank()) {
            throw new BizException(40108, "微信登录失败，请重试");
        }
        return new Session(openId, body.path("unionid").asText(null));
    }

    /** 用 getPhoneNumber 回调里的 code 换手机号 */
    public String getPhoneNumber(String code) {
        if (properties.isMockLogin()) {
            return "13800138000";
        }
        requireConfigured();
        if (code == null || code.isBlank()) {
            throw new BizException("缺少手机号授权凭证");
        }
        String token = accessToken();
        String payload = "{\"code\":\"" + code.trim().replace("\"", "") + "\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(PHONE_URL + "?access_token=" + encode(token)))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                .build();
        JsonNode body = send(request, "获取手机号");
        int errcode = body.path("errcode").asInt(0);
        if (errcode != 0) {
            if (errcode == 40001 || errcode == 42001) {
                tokenCache.set(null);
            }
            log.warn("微信手机号换取失败 errcode={} errmsg={}", errcode, body.path("errmsg").asText(""));
            throw new BizException(40110, "手机号授权失败，请重试");
        }
        String phone = body.path("phone_info").path("purePhoneNumber").asText("");
        if (phone.isBlank()) {
            throw new BizException(40110, "手机号授权失败，请重试");
        }
        return phone;
    }

    private String accessToken() {
        CachedToken cached = tokenCache.get();
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.value();
        }
        String url = TOKEN_URL + "?grant_type=client_credential"
                + "&appid=" + encode(properties.getAppId())
                + "&secret=" + encode(properties.getAppSecret());
        JsonNode body = getJson(url, "获取接口调用凭证");
        String token = body.path("access_token").asText("");
        if (token.isBlank()) {
            log.warn("微信 access_token 获取失败 errcode={}", body.path("errcode").asInt(0));
            throw new BizException(50000, "微信服务暂不可用，请稍后重试");
        }
        long expiresIn = body.path("expires_in").asLong(7200);
        tokenCache.set(new CachedToken(token, Instant.now().plusSeconds(Math.max(60, expiresIn - 60))));
        return token;
    }

    private JsonNode getJson(String url, String action) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return send(request, action);
    }

    private JsonNode send(HttpRequest request, String action) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                log.warn("{} 失败，HTTP {}", action, response.statusCode());
                throw new BizException(50000, "微信服务暂不可用，请稍后重试");
            }
            return mapper.readTree(response.body());
        } catch (BizException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(50000, "微信服务请求被中断");
        } catch (Exception e) {
            log.warn("{} 异常：{}", action, e.getClass().getSimpleName());
            throw new BizException(50000, "微信服务暂不可用，请稍后重试");
        }
    }

    private void requireConfigured() {
        if (isBlank(properties.getAppId()) || isBlank(properties.getAppSecret())) {
            throw new BizException(50001, "小程序登录未配置，请设置 CHIYU_MINIAPP_APP_ID / CHIYU_MINIAPP_APP_SECRET");
        }
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private String encode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private record CachedToken(String value, Instant expiresAt) {
    }

    /** 登录会话：openid 必有，unionid 可能为空 */
    public record Session(String openId, String unionId) {
    }
}
