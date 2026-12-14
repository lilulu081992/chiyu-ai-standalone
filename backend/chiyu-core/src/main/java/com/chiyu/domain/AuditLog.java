package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 操作审计日志。
 * <p>
 * 记录"谁在什么时候对谁做了什么、成功与否、耗时、来源 IP"。
 * 这类日志的价值不在于事后追责，而在于服务模式下的信任基础——
 * 客户问"我账号怎么被改了"，你能当场答出是哪个运营、什么时候、从哪个 IP 改的。
 * <p>
 * {@code tenantId} 可为空（平台级动作，如开通商户），所以本表不参与租户插件过滤，
 * 查询时按当前登录主体显式加条件。
 */
@Data
@TableName("audit_log")
public class AuditLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private Long operatorId;

    /** 操作人登录名，冗余存储：账号改名后日志仍可读 */
    private String operatorName;

    /** 动作编码，如 ACCOUNT_CREATE / TRANSFER_ENABLE / KB_UPDATE */
    private String action;

    /** 目标类型：ACCOUNT / MERCHANT / TENANT / KB / ROLE / CALL */
    private String targetType;

    private String targetId;

    /** 关键参数摘要，敏感字段（密码）绝不写入 */
    private String detail;

    /** SUCCESS / FAIL */
    private String result;

    private String errorMsg;

    private String ip;

    private Integer durationMs;

    private LocalDateTime createdAt;
}
