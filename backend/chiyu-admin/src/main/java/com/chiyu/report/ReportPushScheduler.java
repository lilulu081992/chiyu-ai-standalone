package com.chiyu.report;

import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Tenant;
import com.chiyu.notify.Notifier;
import com.chiyu.notify.WxMpNotifier;
import com.chiyu.repository.TenantMapper;
import com.chiyu.wxmp.WxMpProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 每晚把日报推给各门店负责人（公众号）。
 * <p>
 * 三个必须踩准的点：
 * <ol>
 *   <li><b>租户上下文</b>：日报的统计依赖 MyBatis 租户插件按 {@code tenant_id} 过滤，
 *       定时任务没有登录态，必须逐店设置/清理，否则要么查不到数据、要么串店；</li>
 *   <li><b>幂等</b>：重启、补跑、运营白天手动点过推送，都不能让负责人晚上再收一条；</li>
 *   <li><b>单店失败不影响全局</b>：一家店发不出去，其余店必须照常收到。</li>
 * </ol>
 * 另外要清楚：订阅号的主动推送受 48 小时互动窗口限制，这里推不出去不等于系统故障，
 * 流水里会记 NEED_INTERACT，负责人下次发一句话就能取到。
 */
@Component
public class ReportPushScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReportPushScheduler.class);

    private final WxMpProperties props;
    private final Notifier notifier;
    private final TenantMapper tenantMapper;
    private final DailyReportService dailyReportService;

    public ReportPushScheduler(WxMpProperties props,
                               Notifier notifier,
                               TenantMapper tenantMapper,
                               DailyReportService dailyReportService) {
        this.props = props;
        this.notifier = notifier;
        this.tenantMapper = tenantMapper;
        this.dailyReportService = dailyReportService;
    }

    @Scheduled(cron = "${chiyu.wx-mp.report-cron:0 30 20 * * *}")
    public void pushDailyReports() {
        if (!props.pushReady()) {
            return;
        }
        WxMpNotifier wx = notifier instanceof WxMpNotifier w ? w : null;
        LocalDate today = LocalDate.now();
        List<Tenant> tenants = tenantMapper.selectList(null);
        int pushed = 0;
        int skipped = 0;
        int failed = 0;

        for (Tenant tenant : tenants) {
            if (tenant.getStatus() == null || tenant.getStatus() != 1) {
                continue;
            }
            if (wx != null && wx.deliveredToday(tenant.getId(), today)) {
                skipped++;
                continue;
            }
            try {
                TenantContext.set(tenant.getId());
                dailyReportService.send(today);
                pushed++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("门店 {} 日报推送失败：{}", tenant.getId(), e.getMessage());
            } finally {
                TenantContext.clear();
            }
        }
        log.info("[日报定时推送] 日期 {}，成功 {} 家，已推过跳过 {} 家，失败 {} 家", today, pushed, skipped, failed);
    }
}
