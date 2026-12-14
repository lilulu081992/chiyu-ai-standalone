package com.chiyu.dto;

/**
 * 新建通话会话请求。
 *
 * @param callerNumber 主叫号码明文，仅在入口处使用一次，落库前即转脱敏值与哈希
 * @param direction    1 呼入 / 2 回拨，缺省 1
 */
public record CreateSessionRequest(String callerNumber, Integer direction) {
}
