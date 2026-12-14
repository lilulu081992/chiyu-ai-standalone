package com.chiyu.callcontrol;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.domain.FallbackEvent;
import com.chiyu.domain.Tenant;
import com.chiyu.repository.FallbackEventMapper;
import com.chiyu.repository.TenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 呼叫转移对账。
 * <p>
 * 为什么必须有这一层：数据库里的 {@code transfer_enabled} 只是"我们以为的状态"，
 * 真实状态在运营商/网关那边。两边一旦不一致，患者电话的去向就和系统认知相反：
 * <ul>
 *   <li>我们以为关了、实际还开着 → 我们停服了患者却仍打到 AI，没人接，直接漏单</li>
 *   <li>我们以为开着、实际已关 → 患者打不到 AI，但系统还在统计"AI 接听"</li>
 * </ul>
 * 对账的原则只有一条：<b>以网关为准，并且优先保证电话能到门店</b>。
 * 所以"以为关了实际还开"的情况会立即强制关闭，而不是把数据库改成开。
 */
@Service
public class TransferReconciler {

    private static final Logger log = LoggerFactory.getLogger(TransferReconciler.class);

    private final TenantMapper tenantMapper;
    private final CallControlProvider callControl;
    private final FallbackEventMapper fallbackEventMapper;

    public TransferReconciler(TenantMapper tenantMapper,
                              CallControlProvider callControl,
                              FallbackEventMapper fallbackEventMapper) {
        this.tenantMapper = tenantMapper;
        this.callControl = callControl;
        this.fallbackEventMapper = fallbackEventMapper;
    }

    /** 单店对账结果 */
    public record ReconcileResult(Long tenantId, String tenantName, Integer dbState,
                                  String remoteState, String action, boolean fixed, String message) {
    }

    public List<ReconcileResult> reconcileAll() {
        List<ReconcileResult> results = new ArrayList<>();
        for (Tenant tenant : tenantMapper.selectList(null)) {
            results.add(reconcile(tenant));
        }
        return results;
    }

    public ReconcileResult reconcile(Long tenantId) {
        Tenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            return new ReconcileResult(tenantId, null, null, "UNKNOWN", "SKIP", false, "门店不存在");
        }
        return reconcile(tenant);
    }

    private ReconcileResult reconcile(Tenant tenant) {
        Integer dbState = tenant.getTransferEnabled();
        CallControlProvider.TransferState remote = callControl.queryState(tenant.getId());
        String remoteText = remote.name();

        // 网关返回 UNKNOWN 时无法判断，不做任何改动——猜测比不动更危险
        if (remote == CallControlProvider.TransferState.UNKNOWN) {
            return new ReconcileResult(tenant.getId(), tenant.getName(), dbState, remoteText,
                    "SKIP", false, "网关状态未知，未做调整");
        }

        boolean dbEnabled = dbState != null && dbState == 1;
        boolean remoteEnabled = remote == CallControlProvider.TransferState.ENABLED;

        if (dbEnabled == remoteEnabled) {
            return new ReconcileResult(tenant.getId(), tenant.getName(), dbState, remoteText,
                    "NONE", false, "状态一致");
        }

        if (!dbEnabled && remoteEnabled) {
            // 我们以为关了，实际还在转：立刻关掉，把电话还给门店
            CallControlProvider.TransferResult r = callControl.disableTransfer(tenant.getId());
            recordEvent(tenant.getId(), "以为已关闭但网关仍在转移，已强制关闭");
            log.warn("对账修复：门店 {} 数据库=关闭 网关=开启，已强制关闭转移", tenant.getId());
            return new ReconcileResult(tenant.getId(), tenant.getName(), dbState, remoteText,
                    "FORCE_DISABLE", r.success(), r.message());
        }

        // 我们以为开着，实际已关：以网关为准，把数据库同步为关闭并提示人工处理
        tenantMapper.update(null, new LambdaUpdateWrapper<Tenant>()
                .eq(Tenant::getId, tenant.getId())
                .set(Tenant::getTransferEnabled, 0));
        recordEvent(tenant.getId(), "数据库显示已开启但网关未转移，已同步为关闭并待人工确认");
        log.warn("对账修复：门店 {} 数据库=开启 网关={}，已同步数据库为关闭", tenant.getId(), remoteText);
        return new ReconcileResult(tenant.getId(), tenant.getName(), dbState, remoteText,
                "SYNC_TO_DB", true, "已按网关状态同步为关闭，来电当前进门店原号码");
    }

    private void recordEvent(Long tenantId, String reason) {
        try {
            FallbackEvent event = new FallbackEvent();
            event.setTenantId(tenantId);
            event.setLevel("L3");
            event.setDependency("CALL");
            event.setReason("转移状态对账不一致");
            event.setAction(reason);
            event.setCreatedAt(LocalDateTime.now());
            fallbackEventMapper.insert(event);
        } catch (RuntimeException e) {
            log.warn("对账事件写入失败，tenantId={}", tenantId, e);
        }
    }
}
