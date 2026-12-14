package com.chiyu.callcontrol;

/**
 * 呼叫控制抽象。v2 最重要的一组能力。
 * <p>
 * 服务模式靠"诊所原号码遇忙转移到本系统"接入，不新办号码。这带来三个好处：
 * 免呼叫中心资质、客户零改造、天然降级路径。代价是必须能可靠地开关转移——
 * 所以 {@link #disableTransfer(Long)} 是整套系统的保险丝。
 */
public interface CallControlProvider {

    /**
     * 开启呼叫转移：把门店公布号码的遇忙/无应答转到本系统接入号。
     *
     * @param tenantId        门店 ID
     * @param publicNumber    门店对外公布号码
     * @param transferNumber  本系统接入号
     */
    TransferResult enableTransfer(Long tenantId, String publicNumber, String transferNumber);

    /**
     * 关闭转移，电话回到门店原号码。L3 兜底与客户解约时调用。
     */
    TransferResult disableTransfer(Long tenantId);

    /**
     * 挂机后回拨（未接回拨场景）。
     */
    CallbackResult callback(Long tenantId, String patientNumber, String reason);

    /**
     * 转人工：转接到门店前台坐席，并携带已收集信息摘要。
     */
    TransferResult transferToHuman(Long sessionId, String summary);

    /**
     * 查询当前转移状态。健康检查与运维面板依赖它。
     */
    TransferState queryState(Long tenantId);

    /** 转移状态 */
    enum TransferState {
        /** 已开启，患者来电进入本系统 */
        ENABLED,
        /** 已关闭，患者来电直接进门店 */
        DISABLED,
        /** 状态未知，需人工确认 */
        UNKNOWN
    }

    /** 转移/转接结果 */
    record TransferResult(boolean success, TransferState state, String message) {
    }

    /** 回拨结果 */
    record CallbackResult(boolean success, String callbackId, String message) {
    }
}
