package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 病历影像资料（根尖片 / 全景片 / CBCT / 口内照）。
 * <p>
 * 片子本身存文件系统（storage_key 是相对路径），库里只留索引。
 * 医疗影像属于病历的组成部分，删除一律软删，文件不物理删除。
 */
@Data
@TableName("record_attachment")
public class RecordAttachment {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long clinicPatientId;

    /** 关联病历；为空表示只挂在患者档案上（比如建档时拍的片子） */
    private Long recordId;

    /** XRAY 根尖片 / PANORAMIC 全景片 / CBCT / PHOTO 口内照 / OTHER */
    private String category;

    private String fileName;

    /** 服务端按文件头判定，不采信客户端 Content-Type */
    private String contentType;

    private Long sizeBytes;

    private String storageKey;

    private String sha256;

    private String uploadedBy;

    private LocalDateTime uploadedAt;

    private Integer deleted;
}
