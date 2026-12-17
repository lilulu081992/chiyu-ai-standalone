package com.chiyu.patient.config;

import com.chiyu.auth.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * 患者端 Web 配置。
 * <p>
 * 与管理端的区别：这里不注册员工侧 AuthInterceptor。患者接口挂在
 * {@code /api/v1/public/patient/**} 下，由控制器内的 PatientAuthSupport 自行校验
 * PATIENT 令牌，避免小程序请求被员工鉴权逻辑拦截。
 */
@Configuration
public class PatientWebConfig implements WebMvcConfigurer {

    /**
     * R4-04：患者端 H5 调试跨域收白名单。小程序不受浏览器跨域限制，
     * 但 H5 预览页在正式域名下必须放行；任意 Origin 不再原样反射。
     * 用精确 allowedOrigins 而非通配符，非白名单 Origin 不返回 CORS 头。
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
                .exposedHeaders(JwtService.REFRESH_HEADER)
                .maxAge(3600);
    }
}
