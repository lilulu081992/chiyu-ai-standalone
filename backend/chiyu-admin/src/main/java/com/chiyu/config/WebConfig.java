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
                .excludePathPatterns("/api/v1/auth/login", "/api/v1/auth/forgot-password/**",
                        "/api/v1/public/**", "/api/v1/wx/**");
    }

    /**
     * 演示环境放开跨域，便于本地前端直接调用。
     * 生产环境请收敛为具体域名。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                // 滑动会话续签的令牌放在自定义响应头里，跨域时必须显式暴露，否则前端读不到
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
