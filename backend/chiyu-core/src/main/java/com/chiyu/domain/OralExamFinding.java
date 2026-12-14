package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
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

    // ---- v41 牙周专科指标（均可空，旧记录不回溯） ----
    /** 牙周袋深度 mm，0–15 */
    private Integer pocketDepth;
    /** 松动度 0–3 */
    private Integer mobility;
    /** 探诊出血 0 无 / 1 有 */
    private Integer bleeding;
    /** 临床附着丧失 mm，0–15 */
    private Integer attachmentLoss;
    /** 根分叉病变 0–3 */
    private Integer furcation;

    /**
     * 牙周风险指数（0–100），<b>不落库</b>。
     * <p>
     * 口径写在 {@code PerioRisk} 里并对外文档化：改口径只需重新读一次，
     * 不会出现「库里存的是旧算法的分」这种无法追溯的历史包袱。
     */
    @TableField(exist = false)
    private Integer perioRisk;

    private LocalDateTime createdAt;
}
