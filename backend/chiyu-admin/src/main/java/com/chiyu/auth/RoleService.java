package com.chiyu.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.SysPermission;
import com.chiyu.domain.SysRole;
import com.chiyu.domain.SysRolePermission;
import com.chiyu.domain.SysUserTenant;
import com.chiyu.dto.MenuNode;
import com.chiyu.dto.MenuSortCommand;
import com.chiyu.dto.RoleView;
import com.chiyu.repository.SysPermissionMapper;
import com.chiyu.repository.SysRoleMapper;
import com.chiyu.repository.SysRolePermissionMapper;
import com.chiyu.repository.SysUserTenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色与菜单。
 * <p>
 * 权限点是一套编码两处用途：前端用它渲染导航（菜单），后端用它鉴权（操作）。
 * 因此"角色授权"本质上就是"这个人能看到哪些菜单、能做哪些操作"。
 * <p>
 * 一条硬边界：<b>PLATFORM_ADMIN 的权限不允许改</b>。
 * 平台管理员是唯一能进商户管理的角色，一旦被误删掉 {@code merchant:manage}，
 * 就再也没有人能把它加回来——这类"把自己锁在门外"的设计必须从代码上堵死。
 */
@Service
public class RoleService {

    private static final Logger log = LoggerFactory.getLogger(RoleService.class);

    private final SysRoleMapper roleMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysUserTenantMapper userTenantMapper;
    private final PermissionRegistry permissionRegistry;

    public RoleService(SysRoleMapper roleMapper,
                       SysRolePermissionMapper rolePermissionMapper,
                       SysPermissionMapper permissionMapper,
                       SysUserTenantMapper userTenantMapper,
                       PermissionRegistry permissionRegistry) {
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.permissionMapper = permissionMapper;
        this.userTenantMapper = userTenantMapper;
        this.permissionRegistry = permissionRegistry;
    }

    public List<RoleView> listRoles() {
        Map<String, Long> userCounts = userTenantMapper.selectList(
                        new LambdaQueryWrapper<SysUserTenant>().eq(SysUserTenant::getStatus, 1))
                .stream().collect(Collectors.groupingBy(SysUserTenant::getRoleCode, Collectors.counting()));
        Map<String, List<String>> permsByRole = rolePermissionMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(SysRolePermission::getRoleCode,
                        Collectors.mapping(SysRolePermission::getPermCode, Collectors.toList())));

        List<RoleView> views = new ArrayList<>();
        for (SysRole role : roleMapper.selectList(null)) {
            views.add(new RoleView(role.getCode(), role.getName(), role.getScope(),
                    userCounts.getOrDefault(role.getCode(), 0L),
                    RoleCode.PLATFORM_ADMIN.equals(role.getCode()),
                    permsByRole.getOrDefault(role.getCode(), List.of()).stream().sorted().toList()));
        }
        views.sort(Comparator.comparing(RoleView::code));
        return views;
    }

    /** 已启用的权限点（菜单 + 操作），给"角色授权"界面当选项 */
    public List<SysPermission> listPermissions() {
        return permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getStatus, 1)
                .orderByAsc(SysPermission::getSort));
    }

    /**
     * 全部权限点（含已隐藏）。
     * 菜单管理页必须看到隐藏项，否则一旦隐藏就再也点不回来了。
     */
    public List<SysPermission> listAllPermissions() {
        return permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                .orderByAsc(SysPermission::getSort));
    }

    /**
     * 当前角色在前端可见的权限点。
     * 与 {@link PermissionRegistry#permsOf} 的区别：这里会剔除被全局停用的权限点。
     * 停用只影响前端展示（菜单与按钮），后端鉴权仍以角色授权为准，
     * 否则误停用 menu:manage 这类权限会把恢复入口一起锁死。
     */
    public Set<String> visiblePermsOf(String roleCode) {
        Set<String> granted = permissionRegistry.permsOf(roleCode);
        if (granted.isEmpty()) {
            return Set.of();
        }
        return permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                        .in(SysPermission::getCode, granted)
                        .eq(SysPermission::getStatus, 1))
                .stream().map(SysPermission::getCode).collect(Collectors.toSet());
    }

    /**
     * 整体覆盖某个角色的权限点。
     * 用覆盖而不是增量，是因为界面提交的就是最终状态，增量反而容易残留。
     */
    @Transactional
    public RoleView updatePermissions(String roleCode, List<String> permCodes) {
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getCode, roleCode));
        if (role == null) {
            throw new BizException(40440, "角色不存在");
        }
        if (RoleCode.PLATFORM_ADMIN.equals(roleCode)) {
            throw new BizException(40040, "平台管理员权限为内置，不允许修改，避免把唯一的管理入口锁死");
        }
        if (!RoleCode.isTenantRole(roleCode)) {
            throw new BizException(40041, "只能给商户侧角色授权");
        }

        Set<String> wanted = new HashSet<>(permCodes == null ? List.of() : permCodes);
        // 校验权限点真实存在，防止前端传错编码写入脏数据
        Set<String> valid = listPermissions().stream().map(SysPermission::getCode).collect(Collectors.toSet());
        List<String> unknown = wanted.stream().filter(c -> !valid.contains(c)).toList();
        if (!unknown.isEmpty()) {
            throw new BizException(40042, "存在无效权限点：" + String.join(",", unknown));
        }
        // 商户侧角色不能持有平台专属权限（如 merchant:manage），否则授权界面会变成提权入口
        List<String> forbidden = wanted.stream()
                .filter(c -> c.startsWith("merchant:") || c.startsWith("menu:")
                        || c.startsWith("store:manage") || c.startsWith("store:admin")
                        || c.startsWith("feedback:manage"))
                .toList();
        if (!forbidden.isEmpty()) {
            throw new BizException(40043, "商户侧角色不能拥有平台专属权限：" + String.join(",", forbidden));
        }

        rolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>()
                .eq(SysRolePermission::getRoleCode, roleCode));
        long id = System.currentTimeMillis();
        for (String code : wanted) {
            SysRolePermission rp = new SysRolePermission();
            rp.setId(id++);
            rp.setRoleCode(roleCode);
            rp.setPermCode(code);
            rolePermissionMapper.insert(rp);
        }
        // 授权变更必须立即生效：缓存是常驻内存的，不刷新要等重启
        permissionRegistry.reload();
        log.info("角色 {} 授权已更新，共 {} 个权限点", roleCode, wanted.size());
        return listRoles().stream().filter(r -> r.code().equals(roleCode)).findFirst().orElse(null);
    }

    /**
     * 当前登录主体可见的菜单。
     * 过滤依据是"当前门店角色"的权限点，因此同一个人在不同门店看到的菜单可以不同。
     */
    public List<MenuNode> menusFor(String roleCode) {
        Set<String> perms = permissionRegistry.permsOf(roleCode);
        return permissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                        .eq(SysPermission::getStatus, 1)
                        .eq(SysPermission::getType, "MENU")
                        .orderByAsc(SysPermission::getSort))
                .stream()
                .filter(p -> perms.contains(p.getCode()))
                .map(p -> new MenuNode(p.getCode(), p.getName(), p.getPath(), p.getIcon(),
                        p.getSort(), p.getType()))
                .toList();
    }

    /** 新增或更新权限点（菜单管理页用） */
    @Transactional
    public SysPermission savePermission(SysPermission input) {
        if (input.getCode() == null || input.getCode().isBlank()) {
            throw new BizException(40044, "权限点编码不能为空");
        }
        if (input.getName() == null || input.getName().isBlank()) {
            throw new BizException(40045, "名称不能为空");
        }
        // 菜单管理自身的入口不允许停用：停用后前端再也进不来，只能改库恢复
        if (input.getStatus() != null && input.getStatus() == 0
                && ("menu:view".equals(input.getCode()) || "menu:manage".equals(input.getCode()))) {
            throw new BizException(40046, "菜单管理自身的权限点不允许停用，否则将无法恢复");
        }
        SysPermission exists = permissionMapper.selectOne(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getCode, input.getCode()));
        if (exists == null) {
            input.setId(null);
            input.setType(input.getType() == null ? "MENU" : input.getType());
            input.setStatus(input.getStatus() == null ? 1 : input.getStatus());
            input.setSort(input.getSort() == null ? 999 : input.getSort());
            permissionMapper.insert(input);
            permissionRegistry.reload();
            return input;
        }
        // 内置菜单只允许改排序、图标、显隐，不允许改编码——编码是鉴权依据
        exists.setName(input.getName());
        exists.setPath(input.getPath());
        // 未提交图标时保留原值，避免列表里切换显隐把图标清空
        if (input.getIcon() != null) {
            exists.setIcon(input.getIcon());
        }
        exists.setSort(input.getSort() == null ? exists.getSort() : input.getSort());
        exists.setStatus(input.getStatus() == null ? exists.getStatus() : input.getStatus());
        permissionMapper.updateById(exists);
        permissionRegistry.reload();
        return exists;
    }

    /**
     * 批量调整排序。
     * 前端把整张表按新顺序重新编号后一次提交，保证顺序稳定且不会出现并列 sort。
     */
    @Transactional
    public List<SysPermission> sortPermissions(List<MenuSortCommand> items) {
        if (items == null || items.isEmpty()) {
            throw new BizException(40047, "没有需要调整的菜单");
        }
        for (MenuSortCommand item : items) {
            if (item == null || item.code() == null || item.code().isBlank()) {
                throw new BizException(40048, "菜单编码不能为空");
            }
            permissionMapper.update(null, new LambdaUpdateWrapper<SysPermission>()
                    .eq(SysPermission::getCode, item.code())
                    .set(SysPermission::getSort, item.sort() == null ? 999 : item.sort()));
        }
        return listAllPermissions();
    }

    /** 供审计与调试：把菜单变更时间写下来（当前仅日志，后续可入库） */
    public void touchMenuAudit(String operator, String code) {
        log.info("菜单配置变更：{} 操作人 {}", code, operator);
    }

    LocalDateTime now() {
        return LocalDateTime.now();
    }
}
