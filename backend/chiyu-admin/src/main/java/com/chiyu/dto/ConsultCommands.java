package com.chiyu.dto;

/**
 * 咨询与转介请求体。
 * <p>
 * 字段全部可选/可空，校验放在 Service：只有把「新建咨询」「接待回复」「转介推进」
 * 三条链路的约束集中在一处，前端各个入口才不会出现不同口径。
 */
public final class ConsultCommands {

    private ConsultCommands() {
    }

    /** 新建咨询会话（员工代录或患者端提交）。 */
    public record SessionCommand(Long patientId, String patientName, String phone,
                                 String channel, String source, String intentItem,
                                 String content, String remark) {
    }

    /** 员工回复。 */
    public record ReplyCommand(String content) {
    }

    /** 转化：不传 patientId 时按手机号自动匹配/建档。 */
    public record ConvertCommand(Long patientId, String remark) {
    }

    /** 新建转介。 */
    public record ReferralCommand(Long referrerPatientId, String referrerName, String referrerPhone,
                                 String referredName, String referredPhone, String referralType,
                                 Integer rewardPoints, String remark) {
    }

    /** 推进转介状态。 */
    public record ReferralStatusCommand(String status, Long referredPatientId,
                                       Integer rewardPoints, String remark) {
    }
}
