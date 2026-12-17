package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 影像 AI 模型登记。
 * <p>
 * 这里只登记「用哪个模型、什么版本、调边车哪个路径」，模型文件与密钥都不入库；
 * {@code configJson} 只允许阈值、语言等非敏感参数，避免把凭证写进业务库。
 */
@Data
@TableName("imaging_model")
public class ImagingModel {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 模型编码，门店内唯一，如 PANO_CARIES */
    private String modelCode;

    private String modelName;

    private String version;

    /** PANORAMIC / CEPH / INTRAORAL / PERIAPICAL / CBCT / OTHER */
    private String modality;

    /** 边车相对路径，空则用 /v1/infer */
    private String endpointPath;

    /** 阈值等非敏感参数（JSON） */
    private String configJson;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
