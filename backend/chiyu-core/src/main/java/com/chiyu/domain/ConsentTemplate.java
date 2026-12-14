package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知情同意书模板。
 * <p>
 * 内置模板按门店租户初始化（tenant_id 不为空），这样租户插件照常隔离，
 * 门店也能自行增改模板；内置模板只允许关闭，不允许跨店修改。
 */
@Data
@TableName("consent_template")
public class ConsentTemplate {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 内置模板用 BUILTIN_ 前缀，门店自定义模板用 CUSTOM_ 前缀 */
    private String code;

    private String name;

    /** 拔牙 / 种植 / 根管 / 正畸 / 麻醉 / 通用 */
    private String category;

    private String content;

    /** 1 内置 / 0 门店自定义 */
    private Integer builtin;

    private Integer sortNo;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
