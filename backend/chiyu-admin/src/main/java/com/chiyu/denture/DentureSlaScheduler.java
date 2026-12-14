package com.chiyu.denture;

import com.chiyu.denture.DentureService.OrderView;
import com.chiyu.notify.Notifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 技工单 SLA 超期预警。
 * <p>
 * 每天 09:30 扫一次「已过交期但还没走完生产节点」的加工单，按门店汇总后经
 * {@link Notifier#alert} 推送。为什么按门店汇总而不是逐单推：超期单往往成批出现
 * （同一家加工厂拖期），逐单推会把负责人手机刷爆，反而没人看。
 * <p>
 * 说明：系统目前没有「按医生」的独立触达通道（医生与门店账号不是一对一），
 * 因此预警走门店运营通道，同时把明细留在「技工加工」页的 SLA 清单里，由前台转给医生。
 * 这一点必须在文档中写清，避免运营以为医生会单独收到通知。
 */
@Component
public class DentureSlaScheduler {

    private static final Logger log = LoggerFactory.getLogger(DentureSlaScheduler.class);

    private final DentureService dentureService;
    private final Notifier notifier;
    private final boolean enabled;

    public DentureSlaScheduler(DentureService dentureService, Notifier notifier,
                               @Value("${chiyu.denture.sla-enabled:true}") boolean enabled) {
        this.dentureService = dentureService;
        this.notifier = notifier;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${chiyu.denture.sla-cron:0 30 9 * * ?}")
    public void scheduledRun() {
        if (!enabled) {
            return;
        }
        try {
            log.info("技工单 SLA 巡检完成：{}", run(LocalDate.now()));
        } catch (RuntimeException e) {
            log.error("技工单 SLA 巡检异常：{}", e.getMessage(), e);
        }
    }

    /** 执行一次巡检（测试直接调用） */
    public Map<String, Object> run(LocalDate today) {
        List<OrderView> alerts = dentureService.slaAlerts(today);
        Map<Long, List<OrderView>> byTenant = alerts.stream()
                .filter(v -> v.tenantId() != null)
                .collect(Collectors.groupingBy(OrderView::tenantId, LinkedHashMap::new, Collectors.toList()));

        List<String> pushed = new ArrayList<>();
        for (Map.Entry<Long, List<OrderView>> entry : byTenant.entrySet()) {
            List<OrderView> orders = entry.getValue();
            String sample = orders.stream().limit(5).map(OrderView::orderNo)
                    .collect(Collectors.joining("、"));
            String message = "门店 " + entry.getKey() + " 有 " + orders.size()
                    + " 张技工单已超 SLA 交期，最久的是 " + sample
                    + (orders.size() > 5 ? " 等" : "") + "，请在「技工加工」里跟进回件。";
            try {
                notifier.alert("WARN", message);
                pushed.add(entry.getKey().toString());
            } catch (RuntimeException e) {
                log.warn("SLA 预警推送失败，门店 {}：{}", entry.getKey(), e.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", today.toString());
        result.put("overdue", alerts.size());
        result.put("stores", byTenant.size());
        result.put("pushed", pushed);
        return result;
    }
}
