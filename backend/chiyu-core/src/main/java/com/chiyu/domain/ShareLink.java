package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 患者分享短链。
 * <p>
 * 一条短链 = 一位推荐人 + 一家门店。短码同时用于：
 * <ul>
 *   <li>分享卡片里的短链 URL（{@code /s/{code}}）；</li>
 *   <li>小程序码 scene（{@code r={code}}）——微信 scene 上限 32 字符，
 *       放不下「雪花门店 ID + 推荐人 ID」，用短码反查最省长度。</li>
 * </ul>
 * 同一推荐人在同一门店只保留一条有效短链，避免码图与链接散落多份。
 */
@Data
@TableName("share_link")
public class ShareLink {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 门店（租户） */
    private Long tenantId;
    /** 推荐人：小程序患者全局身份 */
    private Long patientId;
    /** 短码，字母数字，4-16 位 */
    private String code;
    private String status;
    private Integer visitCount;
    private LocalDateTime expireAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
