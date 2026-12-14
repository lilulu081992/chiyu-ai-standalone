package com.chiyu.auth;

import com.chiyu.common.tenant.PrivateMode;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.module.TenantModuleService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 认证与授权拦截器。替换了 v2 里"明文信任 X-Tenant-Id"的旧实现。
 * <p>
 * 处理顺序（每一步失败都立即返回，不继续往下走）：
 * <ol>
 *   <li>解析 {@code Authorization: Bearer <token>}，验签与过期，得到登录主体</li>
 *   <li>解析门店：平台账号可指定任意门店；商户账号的门店必须在授权表里</li>
 *   <li>按"当前门店下的角色"校验 {@link RequiresPerm} 声明的权限点</li>
 * </ol>
 * <p>
 * {@code chiyu.auth.dev-header-fallback} 是给本地演示与脚本联调留的后门：
 * 打开时允许只带 X-Tenant-Id 不登录，直接当平台管理员使用。
 * <b>生产环境必须为 false</b>（默认已是 false，只有 local profile 打开）。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);
    public static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final AuthService authService;
    private final PermissionRegistry permissionRegistry;
    private final TenantModuleService moduleService;
    private final PrivateMode privateMode;
    private final boolean devHeaderFallback;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicBoolean devWarningLogged = new AtomicBoolean(false);

    public AuthInterceptor(JwtService jwtService,
                           AuthService authService,
                           PermissionRegistry permissionRegistry,
                           TenantModuleService moduleService,
                           PrivateMode privateMode,
                           @Value("${chiyu.auth.dev-header-fallback:false}") boolean devHeaderFallback) {
        this.jwtService = jwtService;
        this.authService = authService;
        this.permissionRegistry = permissionRegistry;
        this.moduleService = moduleService;
        this.privateMode = privateMode;
        this.devHeaderFallback = devHeaderFallback;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // 线程池复用，先清掉上一位请求者可能残留的上下文
        AuthContext.clear();
        TenantContext.clear();

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        Resolved resolved = resolveUser(request);
        if (resolved == null || resolved.user() == null) {
            return deny(response, 401, "未登录或登录已过期，请重新登录");
        }
        AuthUser user = resolved.user();
        AuthContext.set(user);
        // 滑动会话：令牌快过期时顺手续一张，放在响应头里由前端替换。
        // 鉴权已经通过，续期不会绕过任何校验（会话号仍与库里一致）
        rotateTokenIfNeeded(response, resolved.claims());

        Long tenantId;
        try {
            tenantId = resolveTenant(request, user, handlerMethod);
        } catch (TenantNotAllowedException e) {
            return deny(response, 403, e.getMessage());
        }
        if (tenantId != null) {
            TenantContext.set(tenantId);
        }

        String required = requiredPerm(handlerMethod);
        if (required != null) {
            String role = user.roleIn(tenantId);
            Set<String> perms = permissionRegistry.permsOf(role);
            if (!perms.contains(required)) {
                log.warn("越权访问：账号 {} 角色 {} 缺少权限 {}，路径 {}",
                        user.username(), role, required, request.getRequestURI());
                return deny(response, 403, "没有操作权限");
            }
            // 商户侧再校验模块订阅：未付费的模块即使角色有权限也不能调用。
            // 私有化单机无订阅概念，跳过此校验（enabledModules 也已全放行）。
            if (!privateMode.skipBillingGates() && !user.isPlatform() && tenantId != null
                    && !moduleService.permissionAllowed(tenantId, required)) {
                log.warn("模块未订阅：账号 {} 门店 {} 权限 {}，路径 {}",
                        user.username(), tenantId, required, request.getRequestURI());
                return deny(response, 403, "该功能未订阅或已到期，请联系服务商开通");
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        AuthContext.clear();
        TenantContext.clear();
    }

    private Resolved resolveUser(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER)) {
            JwtService.Claims claims = jwtService.parse(header.substring(BEARER.length()).trim());
            if (claims == null) {
                return null;
            }
            AuthUser user = authService.loadAuthUser(claims.userId(), claims.sessionId());
            return user == null ? null : new Resolved(user, claims);
        }
        if (devHeaderFallback) {
            if (devWarningLogged.compareAndSet(false, true)) {
                log.warn("已启用 X-Tenant-Id 直通模式（chiyu.auth.dev-header-fallback=true）。"
                        + "该模式不校验登录，仅可用于本地演示，生产环境必须关闭");
            }
            // 直通模式没有令牌，也就没有可续期的会话
            return new Resolved(new AuthUser(0L, "dev", "开发直通", AuthUser.TYPE_PLATFORM, Map.of(), true), null);
        }
        return null;
    }

    /** 令牌剩余有效期不足阈值时续签一张，前端下次请求即用新令牌 */
    private void rotateTokenIfNeeded(HttpServletResponse response, JwtService.Claims claims) {
        String fresh = jwtService.refreshIfNeeded(claims);
        if (fresh != null) {
            response.setHeader(JwtService.REFRESH_HEADER, fresh);
        }
    }

    private Long resolveTenant(HttpServletRequest request, AuthUser user, HandlerMethod handlerMethod) {
        // 单诊所私有化：租户恒定为配置值，不解析请求头、不查授权表。
        // 登录与角色校验仍在 preHandle 里照常执行，审计主体不受影响。
        if (privateMode.isEnabled()) {
            return privateMode.fixedTenantId();
        }
        String raw = request.getHeader(TENANT_HEADER);
        Long requested = null;
        if (raw != null && !raw.isBlank()) {
            try {
                requested = Long.parseLong(raw.trim());
            } catch (NumberFormatException e) {
                throw new TenantNotAllowedException("门店编号格式不正确");
            }
        }

        if (user.isPlatform()) {
            return requested;
        }
        if (requested != null) {
            if (!user.canAccessTenant(requested)) {
                throw new TenantNotAllowedException("无权访问该门店");
            }
            return requested;
        }
        Set<Long> allowed = user.tenantIds();
        if (allowed.size() == 1) {
            return allowed.iterator().next();
        }
        if (allowed.isEmpty()) {
            throw new TenantNotAllowedException("账号未授权任何门店，请联系管理员");
        }
        // 可管多家门店却没指定门店：门店无关的接口（如 /auth/me）放行，
        // 其余一律拒绝，宁可报错也不猜一个门店去查数据
        if (isTenantOptional(handlerMethod)) {
            return null;
        }
        throw new TenantNotAllowedException("您可管理多家门店，请先选择门店");
    }

    private boolean isTenantOptional(HandlerMethod handlerMethod) {
        return handlerMethod.getMethodAnnotation(TenantOptional.class) != null
                || handlerMethod.getBeanType().getAnnotation(TenantOptional.class) != null;
    }

    private String requiredPerm(HandlerMethod handlerMethod) {
        RequiresPerm onMethod = handlerMethod.getMethodAnnotation(RequiresPerm.class);
        if (onMethod != null) {
            return onMethod.value();
        }
        RequiresPerm onClass = handlerMethod.getBeanType().getAnnotation(RequiresPerm.class);
        return onClass == null ? null : onClass.value();
    }

    private boolean deny(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", status);
        body.put("message", message);
        body.put("data", null);
        response.getWriter().write(objectMapper.writeValueAsString(body));
        return false;
    }

    /** 鉴权结果：登录主体 + 原始令牌载荷（后者用于滑动续期，直通模式下为 null） */
    private record Resolved(AuthUser user, JwtService.Claims claims) {
    }

    /** 门店越权或未选择门店，单独定义异常以便与认证失败区分状态码 */
    static class TenantNotAllowedException extends RuntimeException {
        TenantNotAllowedException(String message) {
            super(message);
        }
    }
}
