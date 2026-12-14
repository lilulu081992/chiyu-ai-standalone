package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 账号与门店的授权关系：某人能管哪家门店、在其中是什么角色。
 * <p>
 * 这张表是"一个账号管多家门店"（连锁场景）的落点，也是租户越权校验的依据：
 * 登录后每个请求的 X-Tenant-Id 必须能在这张表里查到这个 (user_id, tenant_id)。
 */
@Data
@TableName("sys_user_tenant")
public class SysUserTenant {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    private Long tenantId;

    /** TENANT_ADMIN / STAFF */
    private String roleCode;

    /**
     * 本门店内绑定的医生 ID（v23 AI 报表助理）。
     * <p>
     * 必须放在本表而不是全局表 sys_user：账号跨门店共享，医生是门店内的，
     * 放在账号上会导致多店账号串医生。STAFF 未绑定时报表按 DENY 处理。
     */
    private Long doctorId;

    private Integer status;

    private LocalDateTime createdAt;
}
