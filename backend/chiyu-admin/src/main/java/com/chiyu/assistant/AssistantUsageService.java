package com.chiyu.assistant;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.AiAssistantUsage;
import com.chiyu.repository.AiAssistantUsageMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 助理用量查询（v25）。
 * <p>
 * 硬约束：tenantId 只取 {@link TenantContext}，SQL 显式再带一次条件，
 * 与租户插件形成双保险。任何前端传入的 tenantId / userId 一律不接受。
 */
@Service
public class AssistantUsageService {

    private final AiAssistantUsageMapper mapper;

    public AssistantUsageService(AiAssistantUsageMapper mapper) {
        this.mapper = mapper;
    }

    public record DailyUsage(String date, int calls, int success, int promptTokens, int completionTokens) {
    }

    public record UsageSummary(String month, int totalCalls, int successCalls, int failCalls,
                               int promptTokens, int completionTokens, int avgLatencyMs,
                               List<DailyUsage> daily) {
    }

    public UsageSummary summary(String month) {
        return summary(month, null);
    }

    /** scene 为空/ALL 时统计全部场景，否则按 CLASSIFY / DIALOGUE_INTENT 过滤 */
    public UsageSummary summary(String month, String scene) {
        Long tenantId = TenantContext.require();
        YearMonth ym = parseMonth(month);
        LocalDateTime from = ym.atDay(1).atStartOfDay();
        LocalDateTime to = ym.plusMonths(1).atDay(1).atStartOfDay();

        LambdaQueryWrapper<AiAssistantUsage> q = new LambdaQueryWrapper<AiAssistantUsage>()
                .eq(AiAssistantUsage::getTenantId, tenantId)
                .ge(AiAssistantUsage::getCreatedAt, from)
                .lt(AiAssistantUsage::getCreatedAt, to);
        if (scene != null && !scene.isBlank() && !"ALL".equalsIgnoreCase(scene.trim())) {
            q.eq(AiAssistantUsage::getCallType, scene.trim().toUpperCase());
        }
        // 租户插件会自动追加 tenant_id，这里显式再写一次作为第二道防线
        List<AiAssistantUsage> rows = mapper.selectList(q.orderByAsc(AiAssistantUsage::getCreatedAt));

        int total = rows.size();
        int success = 0, prompt = 0, completion = 0, latency = 0;
        Map<LocalDate, int[]> byDay = new LinkedHashMap<>();
        for (AiAssistantUsage r : rows) {
            boolean ok = "SUCCESS".equals(r.getStatus());
            if (ok) success++;
            int p = r.getPromptTokens() == null ? 0 : r.getPromptTokens();
            int c = r.getCompletionTokens() == null ? 0 : r.getCompletionTokens();
            prompt += p;
            completion += c;
            latency += r.getLatencyMs() == null ? 0 : r.getLatencyMs();
            LocalDate day = r.getCreatedAt() == null ? ym.atDay(1) : r.getCreatedAt().toLocalDate();
            int[] bucket = byDay.computeIfAbsent(day, k -> new int[4]);
            bucket[0]++;
            if (ok) bucket[1]++;
            bucket[2] += p;
            bucket[3] += c;
        }
        List<DailyUsage> daily = new ArrayList<>();
        byDay.forEach((day, v) -> daily.add(new DailyUsage(day.toString(), v[0], v[1], v[2], v[3])));

        return new UsageSummary(ym.toString(), total, success, total - success,
                prompt, completion, total == 0 ? 0 : latency / total, daily);
    }

    private YearMonth parseMonth(String month) {
        if (month != null && !month.isBlank()) {
            try {
                return YearMonth.parse(month.trim());
            } catch (DateTimeParseException ignored) {
                // 非法月份回退当月，不抛异常打断页面
            }
        }
        return YearMonth.now();
    }
}
