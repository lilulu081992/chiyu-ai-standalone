package com.chiyu.dialogue;

/**
 * 意图。
 * <p>
 * v2 刻意收窄到 5 个业务意图（价格 / 门店信息 / 医生排班 / 预约 / 急诊），
 * 其余只是流程控制。收窄的理由：每多一个意图，话术分支与失败路径都成倍增加，
 * 而客户只为这 5 件事付钱。
 */
public enum Intent {

    /** 问候与开场 */
    GREETING("问候"),
    /** 营业时间 / 地址 / 停车（合并，患者往往一次问完） */
    HOURS_ADDRESS("门店信息"),
    /** 价格咨询 */
    PRICE("价格咨询"),
    /** 医生与出诊时间 */
    SCHEDULE("医生排班"),
    /** 预约 */
    BOOK("预约"),
    /** 急诊：牙疼、出血、外伤，必须立刻转人工 */
    EMERGENCY("急诊"),
    /** 用户主动要求转人工 */
    TRANSFER("转人工"),
    /** 未识别 */
    UNKNOWN("未识别");

    private final String label;

    Intent(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 是否为 5 个核心业务意图之一 */
    public boolean isCore() {
        return this == PRICE || this == HOURS_ADDRESS || this == SCHEDULE
                || this == BOOK || this == EMERGENCY;
    }
}
