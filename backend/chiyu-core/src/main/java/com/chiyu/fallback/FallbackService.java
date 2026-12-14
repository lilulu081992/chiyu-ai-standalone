package com.chiyu.fallback;

import com.chiyu.callcontrol.CallControlProvider;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.FallbackEvent;
import com.chiyu.domain.Tenant;
import com.chiyu.notify.Notifier;
import com.chiyu.repository.FallbackEventMapper;
import com.chiyu.repository.TenantMapper;
import com.chiyu.speech.SpeechProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 降级服务：健康检查 → 熔断判定 → 执行降级动作 → 留痕 → 告警。
 * <p>
 * 三级降级里它负责 L2 判定与 L3 执行：
 * <ul>
 *   <li>L2：单次依赖失败，对话层改用固定话术直接转人工（由 {@link #shouldUseFixedScript()} 判定）</li>
 *   <li>L3：连续失败触发熔断，关闭所有门店的呼叫转移，电话回到原号码</li>
 * </ul>
 */
@Service
public class FallbackService {

    private static final Logger log = LoggerFactory.getLogger(FallbackService.class);

    private final FallbackGuard guard;
    private final SpeechProvider speechProvider;
    private final CallControlProvider callControl;
    private final TenantMapper tenantMapper;
    private final FallbackEventMapper fallbackEventMapper;
    private final Notifier notifier;

    public FallbackService(FallbackGuard guard,
                           SpeechProvider speechProvider,
                           CallControlProvider callControl,
                           TenantMapper tenantMapper,
                           FallbackEventMapper fallbackEventMapper,
                           Notifier notifier) {
        this.guard = guard;
        this.speechProvider = speechProvider;
        this.callControl = callControl;
        this.tenantMapper = tenantMapper;
        this.fallbackEventMapper = fallbackEventMapper;
        this.notifier = notifier;
    }

    /**
     * 跑一轮健康检查。定时任务每 5 分钟调一次。
     * 返回每个依赖的健康状态，便于运维面板展示。
     */
    public Map<String, Boolean> healthCheckAll() {
        Map<String, Boolean> result = new LinkedHashMap<>();
        boolean asrTtsOk = speechProvider.healthCheck();
        result.put("SPEECH", asrTtsOk);
        if (asrTtsOk) {
            guard.recordSuccess("SPEECH");
        } else {
            boolean trip = guard.recordFailure("SPEECH");
            if (trip) {
                executeL3("SPEECH", "语音服务连续不可用");
            }
        }
        result.put("TRIPPED", guard.isTripped());
        return result;
    }

    /**
     * 单次依赖失败：只做 L2 判定，不关转移。
     * 对话层据此改用固定话术"我帮您转接前台"。
     */
    public boolean shouldUseFixedScript() {
        return guard.isTripped();
    }

    /** 记录一次 L2 降级 */
    public void recordL2(String dependency, String reason) {
        writeEvent("L2", dependency, reason, "FIXED_SCRIPT_TRANSFER");
        log.warn("[FALLBACK-L2] 依赖 {} 失败：{}，改用固定话术转人工", dependency, reason);
    }

    /**
     * L3：关闭所有门店的呼叫转移，电话回到原号码。
     * 这是整套系统的保险丝，调用必须是幂等的——重复调用不应产生副作用。
     */
    public void executeL3(String dependency, String reason) {
        List<Long> tenantIds = new ArrayList<>();
        for (Tenant tenant : tenantMapper.selectList(null)) {
            tenantIds.add(tenant.getId());
        }

        int closed = 0;
        for (Long tenantId : tenantIds) {
            CallControlProvider.TransferResult r = callControl.disableTransfer(tenantId);
            if (r.success()) {
                closed++;
            }
            Tenant update = new Tenant();
            update.setId(tenantId);
            update.setTransferEnabled(0);
            tenantMapper.updateById(update);
            writeEventFor(tenantId, "L3", dependency, reason, "DISABLE_TRANSFER");
        }

        String msg = String.format("【L3 熔断】%s（%s），已关闭 %d 家门店的呼叫转移，来电回到门店原号码。需人工排查后手动恢复。",
                dependency, reason, closed);
        log.error(msg);
        notifier.alert("CRITICAL", msg);
    }

    /** 恢复：人工确认依赖正常后调用，重新开启转移 */
    public int recover() {
        guard.reset();
        int opened = 0;
        for (Tenant tenant : tenantMapper.selectList(null)) {
            CallControlProvider.TransferResult r =
                    callControl.enableTransfer(tenant.getId(), tenant.getPublicPhone(), tenant.getTransferNumber());
            if (r.success()) {
                opened++;
            }
            Tenant update = new Tenant();
            update.setId(tenant.getId());
            update.setTransferEnabled(1);
            tenantMapper.updateById(update);
        }
        notifier.alert("INFO", "已恢复：" + opened + " 家门店的呼叫转移重新开启");
        return opened;
    }

    public boolean isTripped() {
        return guard.isTripped();
    }

    public String tripReason() {
        return guard.tripReason();
    }

    public void trip(String dependency, String reason) {
        guard.recordFailure(dependency);
        guard.recordFailure(dependency);
        guard.recordFailure(dependency);
        executeL3(dependency, reason);
    }

    private void writeEvent(String level, String dependency, String reason, String action) {
        Long tenantId = TenantContext.get();
        writeEventFor(tenantId == null ? 0L : tenantId, level, dependency, reason, action);
    }

    private void writeEventFor(Long tenantId, String level, String dependency, String reason, String action) {
        FallbackEvent event = new FallbackEvent();
        event.setTenantId(tenantId);
        event.setLevel(level);
        event.setDependency(dependency);
        event.setReason(reason);
        event.setAction(action);
        event.setCreatedAt(LocalDateTime.now());
        fallbackEventMapper.insert(event);
    }
}
