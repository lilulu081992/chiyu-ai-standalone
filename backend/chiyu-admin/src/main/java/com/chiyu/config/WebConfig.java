package com.chiyu.config;

import com.chiyu.auth.AuthInterceptor;
import com.chiyu.auth.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.util.Arrays;
import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    @Value("${app.frontend-dir:}")
    private String frontendDir;

    public WebConfig(AuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 登录接口本身不能要求登录；public 前缀留给回调类接口（如语音平台事件推送）；
        // /api/v1/wx/** 是微信公众号服务器回调，微信不可能带我们的令牌，必须放行，
        // 鉴权改由 sha1 签名校验（chiyu.wx-mp.token）承担。
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/v1/auth/login", "/api/v1/auth/demo-login", "/api/v1/auth/forgot-password/**",
                        "/api/v1/public/**", "/api/v1/wx/**");
    }

    /**
     * R4-04：CORS 白名单化，杜绝任意 Origin 反射。
     * 用精确 allowedOrigins（非 allowedOriginPatterns("*")）：非白名单 Origin 不返回
     * Access-Control-Allow-Origin，合法域名才回显，令牌/租户头也只对白名单放开。
     * 白名单可用 chiyu.cors.allowed-origins 覆盖，生产默认为正式域名。
     */
    @Value("${chiyu.cors.allowed-origins:https://chiyuai.online,http://localhost:8080,http://localhost:5173,http://127.0.0.1:8080}")
    private String allowedOrigins;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "Authorization", "X-Tenant-Id",
                        "X-Refresh-Token", "Accept", "Origin")
                // 只在白名单场景暴露续签令牌头，不再暴露给任意来源（R4-04）
                .exposedHeaders(JwtService.REFRESH_HEADER)
                .maxAge(3600);
    }

    /**
     * 前端静态文件托管。
     *
     * 标准做法：Maven resources 阶段把 frontend/ 复制到 classpath:/static/，
     * Spring Boot 自动托管，无需任何配置。
     *
     * 兜底：若 classpath 里没有 static/（比如 IDEA 直接运行，没走 Maven），
     * 这里再从文件系统手动加载 frontend/ 目录。
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 如果 classpath:/static/ 已经有 console.html，说明 Maven 已经复制过了，Spring Boot 会自动托管
        if (Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("static/console.html") != null) {
            System.out.println("[WebConfig] 前端文件已在 classpath:/static/ 中，由 Spring Boot 自动托管");
            return;
        }

        // IDEA 直接运行的兜底方案：从文件系统加载 frontend/
        String dir = frontendDir;
        if (dir == null || dir.isBlank()) {
            dir = findDefaultFrontendDir();
        }
        if (dir != null && new File(dir).isDirectory()) {
            registry.addResourceHandler("/**")
                    .addResourceLocations("file:" + dir.replace('\\', '/') + "/")
                    .resourceChain(false);
            System.out.println("[WebConfig] 前端静态文件（IDE 兜底）已托管: " + dir);
        }
    }

    private static String findDefaultFrontendDir() {
        File cwd = new File(System.getProperty("user.dir"));
        // 当前就在 frontend/ 或 backend/ 的父目录
        File candidate = new File(cwd, "frontend");
        if (candidate.isDirectory()) return candidate.getAbsolutePath();
        // 在 backend/ 子目录下往上一级找
        candidate = new File(cwd.getParentFile(), "frontend");
        if (candidate.isDirectory()) return candidate.getAbsolutePath();
        return null;
    }
}
