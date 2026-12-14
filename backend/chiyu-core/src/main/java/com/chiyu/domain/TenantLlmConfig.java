package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 门店自带的大模型凭证（BYOK，v25）。
 * <p>
 * 安全约定（不可更改）：
 * <ul>
 *   <li>{@code keyCipher} 存 AES-256-GCM 密文，<b>明文永不入库</b>；</li>
 *   <li>{@code keyMask} 只用于界面回显，形如 {@code sk-****************abcd}；</li>
 *   <li>表带 tenant_id，由 TenantLineInnerInterceptor 自动隔离，Service 层再显式校验一次。</li>
 * </ul>
 * 任何日志、错误提示、接口响应都不允许出现 keyCipher 或解密后的明文。
 */
@Data
@TableName("tenant_llm_config")
public class TenantLlmConfig {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 供应商标识：DEEPSEEK / HUNYUAN / CUSTOM */
    private String provider;

    /** 模型名，如 deepseek-chat / hunyuan / 自定义 */
    private String model;

    /** OpenAI 兼容网关地址 */
    private String baseUrl;

    /** AES-GCM 密文（Base64），绝不明文 */
    private String keyCipher;

    /** 脱敏掩码，仅用于展示 */
    private String keyMask;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private Long createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
