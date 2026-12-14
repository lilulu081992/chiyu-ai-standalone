package com.chiyu.patient;

import com.chiyu.auth.JwtService;
import com.chiyu.common.BizException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 患者令牌校验。
 * <p>
 * 患者接口全部挂在 {@code /api/v1/public/**} 白名单下，AuthInterceptor 不会处理，
 * 因此必须在这里自行验签并确认 userType=PATIENT。校验失败统一抛 40101，
 * 小程序端据此清空本地令牌并重新 wx.login。
 * <p>
 * 与管理端一致支持滑动会话：令牌快过期时续签一张写进响应头 {@code X-Refresh-Token}，
 * 小程序请求封装读到后替换本地令牌。
 */
@Component
public class PatientAuthSupport {

    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;
    private final PatientService patientService;

    public PatientAuthSupport(JwtService jwtService, PatientService patientService) {
        this.jwtService = jwtService;
        this.patientService = patientService;
    }

    public Long requirePatientId(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER)) {
            throw new BizException(40101, "请先登录");
        }
        JwtService.Claims claims = jwtService.parse(authorization.substring(BEARER.length()).trim());
        if (claims == null || !"PATIENT".equals(claims.userType())) {
            throw new BizException(40101, "登录已过期，请重新登录");
        }
        Long patientId = patientService.require(claims.userId()).getId();
        rotateTokenIfNeeded(claims);
        return patientId;
    }

    /**
     * 续签令牌并写入响应头。
     * <p>
     * 这里没有把 HttpServletResponse 参数一路传下来（会改动所有控制器签名），
     * 而是从当前请求上下文中取；取不到就静默跳过——续期失败顶多是下次要重新登录，
     * 不该影响本次业务请求。
     */
    private void rotateTokenIfNeeded(JwtService.Claims claims) {
        String fresh = jwtService.refreshIfNeeded(claims);
        if (fresh == null) {
            return;
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletResponse response = attrs.getResponse();
            if (response != null) {
                response.setHeader(JwtService.REFRESH_HEADER, fresh);
            }
        }
    }
}
