package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 牙科热词（迁移自「智齿云」dental_hotwords）：语音转写联想与命中统计。 */
@Data
@TableName("hotword")
public class Hotword {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String word;

    private String category;

    private Integer sortNo;

    /** 内置词只能停用，不能删除 */
    private Integer builtin;

    private Integer enabled;

    private Integer hitCount;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
