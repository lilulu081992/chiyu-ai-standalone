package com.chiyu.assistant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.SysUserTenantMapper;
import org.springframework.stereotype.Component;

/**
 * 数据范围解析（v23）。
 * <p>
 * 租户与医生一律从登录态推导：tenantId 取 {@link TenantContext}（拦截器已校验授权），
 * doctorId 取当前门店下的 {@code sys_user_tenant.doctor_id}。<b>不接收任何前端入参</b>，
 * 从机制上杜绝伪造越权。
 * <ul>
 *   <li>平台管理员 / 门店管理员 → ALL（本门店全量）</li>
 *   <li>STAFF 且绑定 doctor_id → OWN（仅该医生名下），且校验医生属于当前门店</li>
 *   <li>STAFF 未绑定 → DENY（明确拒绝，不静默返回空数据）</li>
 * </ul>
 */
@Component
public class DataScopeResolver {

    private final SysUserTenantMapper userTenantMapper;
    private final DoctorMapper doctorMapper;

    public DataScopeResolver(SysUserTenantMapper userTenantMapper, DoctorMapper doctorMapper) {
        this.userTenantMapper = userTenantMapper;
        this.doctorMapper = doctorMapper;
    }

    public QueryScope resolve() {
        Long tenantId = TenantContext.require();
        AuthUser user = AuthContext.require();
        String role = user.roleIn(tenantId);

        if (RoleCode.PLATFORM_ADMIN.equals(role) || RoleCode.TENANT_ADMIN.equals(role)) {
            return new QueryScope(tenantId, "ALL", null);
        }

        SysUserTenant grant = userTenantMapper.selectOne(new LambdaQueryWrapper<SysUserTenant>()
                .eq(SysUserTenant::getUserId, user.userId())
                .eq(SysUserTenant::getTenantId, tenantId)
                .eq(SysUserTenant::getStatus, 1));
        Long doctorId = grant == null ? null : grant.getDoctorId();
        if (doctorId == null) {
            throw new BizException(40301, "您的账号未绑定医生身份，请联系管理员绑定后再使用报表");
        }
        Doctor doctor = doctorMapper.selectById(doctorId);
        if (doctor == null || !tenantId.equals(doctor.getTenantId())) {
            throw new BizException(40302, "绑定的医生不属于当前门店，请联系管理员核对");
        }
        return new QueryScope(tenantId, "OWN", doctorId);
    }
}
