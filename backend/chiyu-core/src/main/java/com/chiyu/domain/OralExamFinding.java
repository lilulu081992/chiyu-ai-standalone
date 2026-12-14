package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 口腔检查的逐牙发现（一颗牙一行）。
 * <p>
 * 表中的唯一键 (exam_id, tooth_code) 保证同一次检查里同一牙位只记一条，
 * 服务端在写入前先做去重校验，避免直接把唯一键冲突抛给前端。
 */
@Data
@TableName("oral_exam_finding")
public class OralExamFinding {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long examId;

    /** FDI 牙位，如 36 */
    private String toothCode;

    /** 检查所见，如「深龋近髓」 */
    private String symptom;

    /** 较轻 / 中等 / 严重 */
    private String severity;

    /** 建议处置时间 */
    private String suggestTime;

    private String note;

    private LocalDateTime createdAt;
}
