package com.chiyu.patient.config;

import com.chiyu.auth.JwtService;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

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
     * 小程序本身不受浏览器跨域限制；这里放开的是本地 H5 调试与运营页联调。
     * 生产环境请收敛为具体域名。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                // 滑动会话续签的令牌走自定义响应头，跨域时需显式暴露
                .exposedHeaders(JwtService.REFRESH_HEADER)
                .maxAge(3600);
    }
}
