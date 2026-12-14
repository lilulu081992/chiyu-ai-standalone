package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 义齿加工预设（产品 / 色号 / 阶段 / 加工厂）。
 * <p>
 * 内置项按门店首次进入时初始化，之后门店可增删改自己的选项；
 * 与同意书模板同一套思路：不建全局表，避免「改一处影响所有门店」。
 */
@Data
@TableName("denture_preset")
public class DenturePreset {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** PRODUCT / SHADE / STAGE / LAB */
    private String presetType;

    /** 预设值；列名避开 H2 / MySQL 的 value 保留字 */
    private String presetValue;

    private Integer sortNo;

    /** 1 内置 / 0 门店自定义 */
    private Integer builtin;

    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
