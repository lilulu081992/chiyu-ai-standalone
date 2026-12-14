package com.chiyu.api;

import com.chiyu.audit.AuditPage;
import com.chiyu.audit.AuditService;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.domain.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 操作审计日志查询。
 * <p>
 * 可见范围按登录主体收窄：平台管理员看全部，商户管理员只能看自己门店范围内的操作。
 * 这条限制是必须的——日志里带着操作人、IP 与目标对象，跨商户可见等于泄露客户名单。
 */
@Tag(name = "操作日志", description = "谁在什么时候对谁做了什么")
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@TenantOptional
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @Operation(summary = "查询操作日志（分页）",
            description = "平台看全部；商户只看自己门店范围。返回 {items,total,page,size,pages}")
    @RequiresPerm(Perm.AUDIT_VIEW)
    @GetMapping
    public R<AuditPage> query(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            // 兼容旧调用（limit=200 一次拉一屏）：没传 size 时按 limit 当页大小
            @RequestParam(required = false) Integer limit) {

        AuthUser me = AuthContext.require();
        List<Long> scope = null;
        if (!me.isPlatform()) {
            scope = new ArrayList<>(me.tenantIds());
            if (scope.isEmpty()) {
                return R.ok(AuditPage.of(List.of(), 0, 1, size <= 0 ? 20 : size));
            }
        }
        int effectiveSize = (limit != null && limit > 0 && size == 20) ? limit : size;
        return R.ok(auditService.queryPage(scope, action, keyword, from, to, page, effectiveSize));
    }
}
