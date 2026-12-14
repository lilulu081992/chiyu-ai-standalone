package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.FollowUpTask;
import com.chiyu.repository.ClinicVisitMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 随访（复诊召回）定时生成。
 * <p>
 * v7 的回访规则生成是「手工点一下」：前台忘了点，规则等于不存在，复诊召回全靠人记。
 * 这里每天 07:00 把近 30 天已完成就诊按规则补生成一遍，规则才真正生效。
 * <p>
 * 复用 {@link FollowUpService#generate(Long)} 而不是另写一套匹配逻辑：
 * 它已用 {@code sourceKey = VISIT-{visitId}-RULE-{ruleId}} 做幂等，
 * 因此「定时补生成」与「手工生成」不会产生重复任务，也不会因为两边口径不同而分叉。
 * <p>
 * 多租户：定时线程没有租户上下文，先按全门店捞就诊，再逐条设置
 * {@link TenantContext} 生成任务——任务落库必须带正确门店，否则会串店。
 */
@Component
public class FollowUpScheduler {

    private static final Logger log = LoggerFactory.getLogger(FollowUpScheduler.class);

    /** 回补窗口：只处理近 30 天就诊，避免首次上线把几年历史一次性生成成任务 */
    private static final int LOOKBACK_DAYS = 30;
    /** 单次最多处理的就诊数，防止异常数据把一次任务拖成小时级 */
    private static final int MAX_VISITS = 500;

    private final ClinicVisitMapper visitMapper;
    private final FollowUpService followUpService;
    private final boolean enabled;

    public FollowUpScheduler(ClinicVisitMapper visitMapper, FollowUpService followUpService,
                             @Value("${chiyu.followup.enabled:true}") boolean enabled) {
        this.visitMapper = visitMapper;
        this.followUpService = followUpService;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${chiyu.followup.cron:0 0 7 * * ?}")
    public void scheduledRun() {
        if (!enabled) {
            return;
        }
        try {
            log.info("随访定时生成完成：{}", run(LocalDate.now()));
        } catch (RuntimeException e) {
            log.error("随访定时生成异常：{}", e.getMessage(), e);
        }
    }

    /** 执行一次补生成（测试直接调用） */
    public Map<String, Object> run(LocalDate today) {
        LocalDate from = today.minusDays(LOOKBACK_DAYS);
        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getStatus, "DONE")
                .ge(ClinicVisit::getVisitDate, from)
                .le(ClinicVisit::getVisitDate, today)
                .orderByAsc(ClinicVisit::getVisitDate)
                .last("LIMIT " + MAX_VISITS));

        int created = 0, visitsTouched = 0, failed = 0;
        Map<Long, Integer> perTenant = new TreeMap<>();
        for (ClinicVisit visit : visits) {
            if (visit.getTenantId() == null) {
                continue;
            }
            Long previous = TenantContext.get();
            try {
                TenantContext.set(visit.getTenantId());
                List<FollowUpTask> tasks = followUpService.generate(visit.getId());
                if (!tasks.isEmpty()) {
                    visitsTouched++;
                    created += tasks.size();
                    perTenant.merge(visit.getTenantId(), tasks.size(), Integer::sum);
                }
            } catch (RuntimeException e) {
                // 单条就诊生成失败（档案缺失、数据异常）不能中断整批
                failed++;
                log.warn("就诊 {} 随访生成失败：{}", visit.getId(), e.getMessage());
            } finally {
                // ThreadLocal 必须还原：定时线程会被复用，残留租户会导致后续查询串店
                if (previous == null) {
                    TenantContext.clear();
                } else {
                    TenantContext.set(previous);
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", today.toString());
        result.put("scanned", visits.size());
        result.put("visitsTouched", visitsTouched);
        result.put("created", created);
        result.put("failed", failed);
        result.put("perTenant", perTenant);
        return result;
    }
}
