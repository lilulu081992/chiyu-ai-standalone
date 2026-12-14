package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 病历牙位（FDI 编码）。
 * <p>
 * 一颗牙一行，不是把「36 深龋」写进自由文本：只有结构化之后，
 * 才能回答「36 号牙历次做过什么」「全店有多少颗种植牙」这类问题。
 * 定稿病历的牙位同样锁定，随病历一起只能作废重写。
 */
@Data
@TableName("medical_record_tooth")
public class MedicalRecordTooth {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long recordId;

    /** FDI：恒牙 11-18/21-28/31-38/41-48，乳牙 51-55/61-65/71-75/81-85 */
    private String toothCode;

    /** 龋齿 / 已充填 / 缺失 / 冠修复 / 种植牙 / 待治疗 … 空表示只标记牙位 */
    private String toothCondition;

    private String note;

    private LocalDateTime createdAt;
}
