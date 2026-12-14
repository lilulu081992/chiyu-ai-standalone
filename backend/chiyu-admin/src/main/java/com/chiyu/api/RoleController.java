package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.auth.RoleService;
import com.chiyu.auth.TenantOptional;
import com.chiyu.common.R;
import com.chiyu.domain.SysPermission;
import com.chiyu.dto.MenuSortCommand;
import com.chiyu.dto.RolePermissionCommand;
import com.chiyu.dto.RoleView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 角色权限与菜单配置（平台侧）。
 * <p>
 * 这两个放在一起是有意的：权限点本身就是菜单，分开做会出现
 * "菜单改了但权限没改"的两套配置，最终一定对不上。
 */
@Tag(name = "角色与菜单", description = "角色授权、权限点与菜单配置")
@RestController
@RequestMapping("/api/v1/admin")
@TenantOptional
public class RoleController {

    private final RoleService roleService;

    public RoleController(RoleService roleService) {
        this.roleService = roleService;
    }

    @Operation(summary = "角色列表", description = "含每个角色当前权限点与使用人数")
    @RequiresPerm(Perm.ROLE_VIEW)
    @GetMapping("/roles")
    public R<List<RoleView>> roles() {
        return R.ok(roleService.listRoles());
    }

    @Operation(summary = "全部权限点", description = "菜单与操作权限点，供授权界面勾选")
    @RequiresPerm(Perm.ROLE_VIEW)
    @GetMapping("/permissions")
    public R<List<SysPermission>> permissions() {
        return R.ok(roleService.listPermissions());
    }

    @Operation(summary = "保存角色授权", description = "整体覆盖；平台管理员为内置角色，不允许修改")
    @RequiresPerm(Perm.ROLE_MANAGE)
    @Audited(action = "ROLE_GRANT", targetType = "ROLE", targetIdArg = 0)
    @PutMapping("/roles/permissions")
    public R<RoleView> grant(@Valid @RequestBody RolePermissionCommand cmd) {
        return R.ok(roleService.updatePermissions(cmd.roleCode(), cmd.permCodes()));
    }

    @Operation(summary = "菜单配置列表", description = "含菜单与操作权限点（含已隐藏项），用于菜单管理")
    @RequiresPerm(Perm.MENU_VIEW)
    @GetMapping("/menus")
    public R<List<SysPermission>> menus() {
        return R.ok(roleService.listAllPermissions());
    }

    @Operation(summary = "保存菜单", description = "按编码新增或更新；编码是鉴权依据，不允许修改")
    @RequiresPerm(Perm.MENU_MANAGE)
    @Audited(action = "MENU_SAVE", targetType = "MENU")
    @PostMapping("/menus")
    public R<SysPermission> saveMenu(@RequestBody SysPermission input) {
        return R.ok(roleService.savePermission(input));
    }

    @Operation(summary = "调整菜单排序", description = "批量提交编码与新排序值，前端上移/下移后整表重排")
    @RequiresPerm(Perm.MENU_MANAGE)
    @Audited(action = "MENU_SORT", targetType = "MENU")
    @PutMapping("/menus/sort")
    public R<List<SysPermission>> sortMenus(@Valid @RequestBody List<MenuSortCommand> items) {
        return R.ok(roleService.sortPermissions(items));
    }
}
