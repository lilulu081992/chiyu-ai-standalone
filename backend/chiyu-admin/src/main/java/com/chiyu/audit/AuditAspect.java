package com.chiyu.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 审计切面：拦截 {@link Audited} 标注的方法，成功与失败都留痕。
 * <p>
 * 三条实现约束：
 * <ol>
 *   <li><b>不落密码</b>：入参序列化后剔除名字里含 password/token/secret 的字段。
 *       审计日志是给运营看的，不是给人拿密码的。</li>
 *   <li><b>不影响业务</b>：记录过程中任何异常都吞掉，只打应用日志。</li>
 *   <li><b>失败也要记</b>：异常先记录再抛出，保证"操作失败"这件事也有据可查。</li>
 * </ol>
 */
@Aspect
@Component
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);

    private final AuditService auditService;

    /**
     * 必须用 Spring 容器里的 ObjectMapper，不能自己 new。
     * <p>
     * 裸的 ObjectMapper 没有注册 JavaTimeModule，一旦审计对象里带
     * {@code LocalDateTime}（审计日志、知识库条目都有），序列化就会抛
     * InvalidDefinitionException，把一条正常的成功操作记成异常路径。
     * Spring Boot 自动装配的那个已包含 JSR-310 模块。
     */
    private final ObjectMapper mapper;

    public AuditAspect(AuditService auditService, ObjectMapper mapper) {
        this.auditService = auditService;
        this.mapper = mapper;
    }

    @Around("@annotation(audited)")
    public Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        long began = System.currentTimeMillis();
        String targetId = safeTargetId(pjp, audited);
        String detail = safeDetail(pjp, audited);
        try {
            Object result = pjp.proceed();
            if (targetId == null) {
                targetId = idFromResult(result);
            }
            auditService.record(audited.action(), audited.targetType(), targetId, detail,
                    "SUCCESS", null, clientIp(), (int) (System.currentTimeMillis() - began));
            return result;
        } catch (Throwable t) {
            auditService.record(audited.action(), audited.targetType(), targetId, detail,
                    "FAIL", t.getMessage(), clientIp(), (int) (System.currentTimeMillis() - began));
            throw t;
        }
    }

    /** 取指定参数作为目标 ID */
    private String safeTargetId(ProceedingJoinPoint pjp, Audited audited) {
        try {
            if (audited.targetIdArg() >= 0 && audited.targetIdArg() < pjp.getArgs().length) {
                Object arg = pjp.getArgs()[audited.targetIdArg()];
                return arg == null ? null : String.valueOf(arg);
            }
        } catch (RuntimeException e) {
            log.debug("审计目标 ID 解析失败", e);
        }
        return null;
    }

    /** 返回对象里若有 id 字段，用作目标 ID（如开通商户返回的 result.merchant.id） */
    private String idFromResult(Object result) {
        if (result == null) {
            return null;
        }
        try {
            JsonNode node = mapper.valueToTree(result);
            JsonNode data = node.has("data") ? node.get("data") : node;
            if (data != null && data.hasNonNull("id")) {
                return data.get("id").asText();
            }
            if (data != null && data.has("merchant") && data.get("merchant").hasNonNull("id")) {
                return data.get("merchant").get("id").asText();
            }
        } catch (RuntimeException e) {
            log.debug("审计目标 ID 从返回值解析失败", e);
        }
        return null;
    }

    /** 入参摘要：序列化后剔除敏感键，再截断 */
    private String safeDetail(ProceedingJoinPoint pjp, Audited audited) {
        List<String> parts = new ArrayList<>();
        if (!audited.note().isEmpty()) {
            parts.add(audited.note());
        }
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        String[] names = signature.getParameterNames();
        Object[] args = pjp.getArgs();
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg == null) {
                continue;
            }
            String name = names != null && i < names.length ? names[i] : ("arg" + i);
            if (isSensitive(name)) {
                continue;
            }
            parts.add(name + "=" + summarize(arg));
        }
        String text = String.join(", ", parts);
        return text.length() <= 900 ? text : text.substring(0, 900) + "...";
    }

    private String summarize(Object arg) {
        if (arg instanceof String || arg instanceof Number || arg instanceof Boolean) {
            return String.valueOf(arg);
        }
        try {
            JsonNode node = mapper.valueToTree(arg);
            if (node instanceof ObjectNode obj) {
                stripSensitive(obj);
                String text = obj.toString();
                return text.length() <= 300 ? text : text.substring(0, 300) + "...";
            }
            return node.toString();
        } catch (RuntimeException e) {
            return arg.getClass().getSimpleName();
        }
    }

    private void stripSensitive(ObjectNode node) {
        List<String> toRemove = new ArrayList<>();
        node.fieldNames().forEachRemaining(field -> {
            if (isSensitive(field)) {
                toRemove.add(field);
            }
        });
        toRemove.forEach(node::remove);
    }

    private boolean isSensitive(String name) {
        if (name == null) {
            return true;
        }
        String lower = name.toLowerCase(Locale.ROOT).replace("_", "");
        return lower.contains("password") || lower.contains("passwd")
                || lower.contains("token") || lower.contains("secret")
                || lower.contains("credential")
                // v25：门店大模型凭证必须全局防泄漏，任何字段名变体都不允许进审计日志
                || lower.contains("apikey") || lower.contains("keycipher")
                || lower.contains("privatekey");
    }

    private String clientIp() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return null;
            }
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
