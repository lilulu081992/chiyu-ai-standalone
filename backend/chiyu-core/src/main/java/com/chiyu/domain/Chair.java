package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 椅位（牙椅）字典。
 * <p>
 * 口腔门诊与通用门诊的关键差别：真正的产能单位是「牙椅」而不是「诊室」。
 * 一间诊室可放多把牙椅，椅位才是排班表与利用率统计的列维度。
 * <p>
 * 表上 (tenant_id, code) 唯一，保证同一门店内编号不重复；
 * {@code status} 停用而不删除，历史排班与预约仍能解析出椅位名称。
 */
@Data
@TableName("chair")
public class Chair {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 椅位编号，如 C1；门店内唯一 */
    private String code;

    /** 显示名，如「一诊室 1 号椅」；留空时前端回退显示编号 */
    private String name;

    /** 所属诊室，仅作文字描述，不参与排班约束 */
    private String room;

    /** 1 启用 / 0 停用 */
    private Integer status;

    /** 排班表列顺序，越小越靠左 */
    private Integer sortNo;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
