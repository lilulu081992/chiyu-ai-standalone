package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 门店订阅的模块。模块按门店生效：是否显示菜单、接口是否放行都看这张表。
 */
@Data
@TableName("tenant_module")
public class TenantModule {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String moduleCode;

    /** 1 已订阅 / 0 未订阅 */
    private Integer status;

    private LocalDateTime updatedAt;
}
