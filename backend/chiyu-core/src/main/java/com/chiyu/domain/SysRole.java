package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 角色。当前固定三种（PLATFORM_ADMIN / TENANT_ADMIN / STAFF），
 * 权限点走 sys_role_permission 表，新增角色不必改代码。
 */
@Data
@TableName("sys_role")
public class SysRole {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String code;

    private String name;

    /** PLATFORM / TENANT */
    private String scope;
}
