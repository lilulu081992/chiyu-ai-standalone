package com.chiyu.fallback;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 连续失败计数版熔断器。
 * <p>
 * 语义刻意做成"连续"而不是"累计"：偶发一次超时不该熔断，
 * 连续三次失败才说明依赖真的挂了。
 */
public class SimpleFallbackGuard implements FallbackGuard {

    /** 连续失败多少次触发熔断 */
    public static final int DEFAULT_THRESHOLD = 3;

    private final int threshold;

    private final Map<String, AtomicInteger> failures = new ConcurrentHashMap<>();

    private volatile boolean tripped = false;

    private volatile String tripReason = "";

    public SimpleFallbackGuard() {
        this(DEFAULT_THRESHOLD);
    }

    public SimpleFallbackGuard(int threshold) {
        this.threshold = threshold;
    }

    @Override
    public void recordSuccess(String dependency) {
        AtomicInteger counter = failures.get(dependency);
        if (counter != null) {
            counter.set(0);
        }
    }

    @Override
    public boolean recordFailure(String dependency) {
        int count = failures
                .computeIfAbsent(dependency, k -> new AtomicInteger())
                .incrementAndGet();

        if (count >= threshold && !tripped) {
            tripped = true;
            tripReason = dependency + " 连续失败 " + count + " 次";
        }
        return tripped;
    }

    @Override
    public boolean isTripped() {
        return tripped;
    }

    @Override
    public String tripReason() {
        return tripReason;
    }

    @Override
    public void reset() {
        failures.clear();
        tripped = false;
        tripReason = "";
    }
}
