package com.chiyu.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.SysUser;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.LoginRequest;
import com.chiyu.dto.LoginResponse;
import com.chiyu.dto.MeResponse;
import com.chiyu.dto.MenuNode;
import com.chiyu.dto.TenantBrief;
import com.chiyu.dto.UserBrief;
import com.chiyu.merchant.ServiceGuard;
import com.chiyu.module.TenantModuleService;
import com.chiyu.repository.SysUserMapper;
import com.chiyu.repository.SysUserTenantMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 认证与账号自助服务。
 * <p>
 * 登录失败一律返回同一句"用户名或密码不正确"，不区分账号不存在与密码错误，
 * 避免被用来枚举客户账号（这类系统里账号常常就是手机号，被枚举出去就是客户名单泄露）。
 * 连续 5 次失败锁定 15 分钟。
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final int MAX_FAIL = 5;
    private static final int LOCK_MINUTES = 15;

    private final SysUserMapper userMapper;
    private final SysUserTenantMapper userTenantMapper;
    private final TenantMapper tenantMapper;
    private final JwtService jwtService;
    private final PermissionRegistry permissionRegistry;
    private final ServiceGuard serviceGuard;
    private final RoleService roleService;
    private final TenantModuleService moduleService;
    /**
     * 是否开启单点登录（会话号校验）。
     * <p>
     * 生产必须为 true：同一账号在别处登录后旧令牌立即失效。
     * 本地开发可以关掉——local profile 用 H2 内存库，每次重启都会重灌 data.sql，
     * {@code sys_user.session_id} 随之丢失，重启前拿到的令牌全部被判无效，
     * 表现就是"页面放几分钟，刷新一下就被踢回登录页"，跟有效期无关。
     */
    private final boolean singleSession;

    public AuthService(SysUserMapper userMapper,
                       SysUserTenantMapper userTenantMapper,
                       TenantMapper tenantMapper,
                       JwtService jwtService,
                       PermissionRegistry permissionRegistry,
                       ServiceGuard serviceGuard,
                       RoleService roleService,
                       TenantModuleService moduleService,
                       @Value("${chiyu.auth.single-session:true}") boolean singleSession) {
        this.userMapper = userMapper;
        this.userTenantMapper = userTenantMapper;
        this.tenantMapper = tenantMapper;
        this.jwtService = jwtService;
        this.permissionRegistry = permissionRegistry;
        this.serviceGuard = serviceGuard;
        this.roleService = roleService;
        this.moduleService = moduleService;
        this.singleSession = singleSession;
    }

    public LoginResponse login(LoginRequest req) {
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, req.username().trim()));

        if (user == null) {
            log.warn("登录失败：账号不存在 {}", req.username());
            throw new BizException(40101, "用户名或密码不正确");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new BizException(40102, "连续登录失败次数过多，账号已锁定，请 "
                    + LOCK_MINUTES + " 分钟后再试");
        }
        if (!PasswordEncoder.matches(req.password(), user.getPasswordHash())) {
            int fails = (user.getFailCount() == null ? 0 : user.getFailCount()) + 1;
            LambdaUpdateWrapper<SysUser> update = new LambdaUpdateWrapper<SysUser>()
                    .eq(SysUser::getId, user.getId())
                    .set(SysUser::getFailCount, fails);
            if (fails >= MAX_FAIL) {
                update.set(SysUser::getLockedUntil, LocalDateTime.now().plusMinutes(LOCK_MINUTES));
                log.warn("账号 {} 连续失败 {} 次，已锁定 {} 分钟", user.getUsername(), fails, LOCK_MINUTES);
            }
            userMapper.update(null, update);
            throw new BizException(40101, "用户名或密码不正确");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(40103, "账号已停用，请联系管理员");
        }

        // 单点登录：每次登录生成新会话号写回账号，其他电脑上的旧令牌随即失效
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getFailCount, 0)
                .set(SysUser::getLockedUntil, null)
                .set(SysUser::getLastLoginAt, LocalDateTime.now())
                .set(SysUser::getSessionId, sessionId));

        String token = jwtService.issue(user.getId(), user.getUsername(), user.getUserType(), sessionId);
        log.info("登录成功：{}（{}）", user.getUsername(), user.getUserType());
        return new LoginResponse(token, jwtService.ttlSeconds(), brief(user),
                tenantBriefs(user), user.getMustChangePassword() != null && user.getMustChangePassword() == 1);
    }

    /**
     * 从令牌载荷还原登录主体。每次请求都查库，保证停用账号与权限调整即时生效。
     * 同时校验会话号：同一账号在别处重新登录后，旧令牌立即失效（单点登录）。
     * 会话号校验可用 {@code chiyu.auth.single-session=false} 关闭，仅用于本地开发。
     */
    public AuthUser loadAuthUser(long userId, String tokenSessionId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 0)) {
            return null;
        }
        if (singleSession && (tokenSessionId == null || tokenSessionId.isBlank()
                || !tokenSessionId.equals(user.getSessionId()))) {
            return null;
        }
        return new AuthUser(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getUserType(), tenantRoles(userId), false);
    }

    public MeResponse me(Long currentTenantId) {
        AuthUser auth = AuthContext.require();
        SysUser user = userMapper.selectById(auth.userId());
        String role = auth.roleIn(currentTenantId);
        // 只下发未被全局停用的权限点：停用 = 前端的菜单与按钮隐藏，后端鉴权仍按角色授权
        Set<String> perms = roleService.visiblePermsOf(role);
        List<MenuNode> menus = roleService.menusFor(role);
        // 商户侧再叠加"已订阅模块"：未付费的模块不下发菜单与按钮；平台管理员不受限
        if (!auth.isPlatform() && currentTenantId != null) {
            perms = moduleService.filterPermissions(currentTenantId, perms);
            menus = menus.stream()
                    .filter(m -> moduleService.menuAllowed(currentTenantId, m.code()))
                    .toList();
        }
        return new MeResponse(brief(user), tenantBriefs(user), perms, currentTenantId,
                user != null && user.getMustChangePassword() != null && user.getMustChangePassword() == 1,
                menus);
    }

    public void changePassword(String oldPassword, String newPassword) {
        AuthUser auth = AuthContext.require();
        SysUser user = userMapper.selectById(auth.userId());
        if (user == null) {
            throw new BizException(40104, "账号不存在");
        }
        if (!PasswordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new BizException(40105, "原密码不正确");
        }
        String policyError = PasswordEncoder.validatePolicy(newPassword);
        if (policyError != null) {
            throw new BizException(40106, policyError);
        }
        if (oldPassword.equals(newPassword)) {
            throw new BizException(40107, "新密码不能与原密码相同");
        }
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getPasswordHash, PasswordEncoder.encode(newPassword))
                .set(SysUser::getMustChangePassword, 0));
        log.info("账号 {} 已修改密码", user.getUsername());
    }

    /** 退出登录：清空当前会话号，令牌立即失效 */
    public void logout() {
        AuthUser auth = AuthContext.require();
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, auth.userId())
                .set(SysUser::getSessionId, null));
        log.info("账号 {} 已退出登录", auth.username());
    }

    /** 该账号被授权的门店 → 角色 */
    public Map<Long, String> tenantRoles(long userId) {
        Map<Long, String> map = new LinkedHashMap<>();
        for (SysUserTenant ut : userTenantMapper.selectList(new LambdaQueryWrapper<SysUserTenant>()
                .eq(SysUserTenant::getUserId, userId)
                .eq(SysUserTenant::getStatus, 1))) {
            map.put(ut.getTenantId(), ut.getRoleCode());
        }
        return map;
    }

    private UserBrief brief(SysUser user) {
        if (user == null) {
            return null;
        }
        return new UserBrief(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getPhone(), user.getUserType());
    }

    /**
     * 可选门店列表。平台账号列出全部门店（用于"以某门店视角查看"），
     * 商户账号只列被授权的门店。
     */
    private List<TenantBrief> tenantBriefs(SysUser user) {
        List<Tenant> stores;
        Map<Long, String> roles;
        if (AuthUser.TYPE_PLATFORM.equals(user.getUserType())) {
            stores = tenantMapper.selectList(new LambdaQueryWrapper<Tenant>().eq(Tenant::getStatus, 1));
            roles = Map.of();
        } else {
            roles = tenantRoles(user.getId());
            if (roles.isEmpty()) {
                return List.of();
            }
            stores = tenantMapper.selectBatchIds(roles.keySet()).stream()
                    .filter(t -> t.getStatus() != null && t.getStatus() == 1)
                    .toList();
        }

        List<TenantBrief> result = new ArrayList<>();
        for (Tenant t : stores) {
            String roleCode = AuthUser.TYPE_PLATFORM.equals(user.getUserType())
                    ? RoleCode.PLATFORM_ADMIN : roles.get(t.getId());
            ServiceGuard.ServiceState state = serviceGuard.state(t.getId());
            result.add(new TenantBrief(t.getId(), t.getName(), roleCode, roleName(roleCode),
                    state.usable(), statusText(state), 
                    state.serviceEnd() == null ? null : state.serviceEnd().toString()));
        }
        return result;
    }

    private String roleName(String roleCode) {
        if (RoleCode.PLATFORM_ADMIN.equals(roleCode)) {
            return "平台管理员";
        }
        if (RoleCode.TENANT_ADMIN.equals(roleCode)) {
            return "商户管理员";
        }
        if (RoleCode.STAFF.equals(roleCode)) {
            return "门店员工";
        }
        return "未知角色";
    }

    private String statusText(ServiceGuard.ServiceState state) {
        return switch (state.status()) {
            case VALID -> "服务中";
            case EXPIRING -> "即将到期（" + state.serviceEnd() + "）";
            case EXPIRED -> "已到期（" + state.serviceEnd() + "）";
            case DISABLED -> "已停用";
            case AI_DISABLED -> "AI 接听未订阅";
            case AI_QUOTA_EXCEEDED -> "AI 分钟已达封顶";
            case AI_OVERDUE -> "账单逾期，AI 已暂停";
            case UNKNOWN -> "未配置服务期";
        };
    }
}
