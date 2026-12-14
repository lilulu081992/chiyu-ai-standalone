package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 影像阅片标注（迁移自「智齿云」image_annotations）。
 * <p>
 * 坐标一律归一化到 0~1，前端按百分比渲染：同一份标注在缩略图、阅片器、
 * 打印报告里位置一致，也不会因为图片原始分辨率不同而错位。
 */
@Data
@TableName("imaging_annotation")
public class ImagingAnnotation {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long studyId;

    /** TEXT 文字 / DISTANCE 测距 / RECT 矩形 */
    private String annoType;

    private String label;

    /** 归一化坐标 JSON，如 {"points":[{"x":0.32,"y":0.41}]} */
    private String dataJson;

    private String color;

    private String createdBy;

    private LocalDateTime createdAt;
}
