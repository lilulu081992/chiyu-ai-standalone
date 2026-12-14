package com.chiyu.fallback;

/**
 * 熔断器。
 * <p>
 * 只有一个人在运维，不可能 7×24 盯监控，所以降级必须自动完成：
 * 同一依赖连续失败 {@code threshold} 次即熔断，触发 {@link FallbackService} 关掉呼叫转移，
 * 让电话回到门店原号码——客户不出事，你才有第二次机会。
 */
public interface FallbackGuard {

    /** 记录一次成功，清零该依赖的失败计数 */
    void recordSuccess(String dependency);

    /** 记录一次失败，返回该依赖是否已熔断 */
    boolean recordFailure(String dependency);

    /** 当前是否处于熔断状态（任一依赖熔断即为 true） */
    boolean isTripped();

    /** 熔断原因，用于告警文案 */
    String tripReason();

    /** 人工确认恢复后重置 */
    void reset();
}
