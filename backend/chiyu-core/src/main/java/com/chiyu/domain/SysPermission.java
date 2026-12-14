package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 菜单 / 权限点。
 * <p>
 * 一个权限点既可能是菜单（前端渲染导航），也可能是操作（按钮与接口鉴权）。
 * 这样"导航显示什么"与"接口允许什么"用的是同一套编码，不会出现
 * 菜单看得见但接口 403 的割裂。
 * <p>
 * {@code code} 与 {@code sys_role_permission.perm_code} 是同一个命名空间，
 * 所以给角色配权限 = 决定这个人能看到哪些菜单、能做哪些操作。
 */
@Data
@TableName("sys_permission")
public class SysPermission {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 权限点编码，如 merchant:view */
    private String code;

    private String name;

    /** MENU 菜单 / ACTION 操作 */
    private String type;

    /** 父级编码，为空表示顶级菜单 */
    private String parentCode;

    /** 前端路由标识，如 merchants */
    private String path;

    /** 图标标识，前端映射为 SVG */
    private String icon;

    private Integer sort;

    private Integer status;
}
