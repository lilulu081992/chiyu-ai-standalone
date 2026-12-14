package com.chiyu.dialogue;

/**
 * 对话状态。每一状态都有明确出口，不允许无限追问。
 * <p>
 * {@code PHONE_CONFIRM} 是 v2 新增：手机号必须逐位复述确认。
 * 这是电话场景最大的错源——听错一位数，预约就联系不上患者。
 */
public enum DialogueState {

    /** 问候，播报告知语 */
    GREETING,
    /** 识别意图 */
    INTENT_DETECT,
    /** 收集槽位 */
    SLOT_COLLECT,
    /** 手机号复述确认 */
    PHONE_CONFIRM,
    /** 整体复述确认 */
    CONFIRM,
    /** 执行预约 */
    EXECUTE,
    /** 已转人工 */
    TRANSFERRED,
    /** 已结束 */
    ENDED
}
