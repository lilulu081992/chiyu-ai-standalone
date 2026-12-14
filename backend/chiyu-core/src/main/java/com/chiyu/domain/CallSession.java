package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通话会话。一次来电对应一条记录。
 * <p>
 * {@code fallbackLevel} 记录这通电话走了哪级降级（L1 正常 / L2 固定话术 / L3 回退原号），
 * 是质量分析与事故追溯的关键字段。
 */
@Data
@TableName("call_session")
public class CallSession {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 云厂商通话 ID */
    private String callId;

    /** 脱敏主叫号，如 139****5678 */
    private String callerMasked;

    /** 主叫号 HMAC，用于识别老客，不存明文 */
    private String callerHmac;

    /** 1 呼入 / 2 回拨 */
    private Integer direction;

    /** GREETING / INTENT_DETECT / SLOT_COLLECT / PHONE_CONFIRM / CONFIRM / EXECUTE / TRANSFERRED / ENDED */
    private String status;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer durationSec;

    /** 主意图 */
    private String intentPrimary;

    private Long appointmentId;

    private String transferReason;

    /** L1 / L2 / L3 */
    private String fallbackLevel;

    /** 转人工时给前台的摘要 */
    private String summary;

    private LocalDateTime createdAt;
}
