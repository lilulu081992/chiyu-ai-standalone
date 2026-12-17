package com.chiyu.ops;

import com.chiyu.domain.ClinicVisit;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 到店类指标的统一口径工具。
 * <p>
 * 复诊不是"本月来了两次的人"，而是"本月到过店、但史上第一次到店不在本月的人"。
 * 这样门店概览、财务对账报表、AI 复诊率趋势三处才能给出同一个百分比。
 * <p>
 * 调用方负责按自己的统计范围过滤就诊记录（门店由租户插件收窄，医生视角需自行按 doctor_id 收窄），
 * 并且都要排除 CANCELLED；本工具只负责从「本期就诊 + 全量历史」算出人数与百分比。
 */
public final class VisitMetrics {

    private VisitMetrics() {
    }

    public record Statistics(int visitPatients, int firstVisitPatients,
                             int revisitPatients, Integer revisitRatePercent) {
    }

    /**
     * @param periodVisits  本期到店记录（已按月份/医生范围过滤、已排除取消）
     * @param historyVisits 用于判断首次到店的全量历史记录（至少覆盖 periodVisits 的患者，已排除取消）
     * @param start         本期起始日期（含）
     * @param end           本期结束日期（含）
     */
    public static Statistics of(Collection<ClinicVisit> periodVisits,
                                Collection<ClinicVisit> historyVisits,
                                LocalDate start, LocalDate end) {
        Set<Long> patients = new HashSet<>();
        for (ClinicVisit visit : periodVisits) {
            if (visit != null && visit.getClinicPatientId() != null) {
                patients.add(visit.getClinicPatientId());
            }
        }
        if (patients.isEmpty()) {
            return new Statistics(0, 0, 0, null);
        }
        Map<Long, LocalDate> firstDates = new HashMap<>();
        for (ClinicVisit visit : historyVisits) {
            if (visit == null || visit.getClinicPatientId() == null || visit.getVisitDate() == null) {
                continue;
            }
            if (!patients.contains(visit.getClinicPatientId())) {
                continue;
            }
            firstDates.merge(visit.getClinicPatientId(), visit.getVisitDate(),
                    (a, b) -> a.isBefore(b) ? a : b);
        }
        int first = 0;
        for (LocalDate firstDate : firstDates.values()) {
            if (firstDate != null && !firstDate.isBefore(start) && !firstDate.isAfter(end)) {
                first++;
            }
        }
        // 历史里查不到就诊日期的脏数据按"非本期首次"处理，避免虚高初诊人数。
        int revisit = Math.max(0, patients.size() - first);
        return new Statistics(patients.size(), first, revisit, percent(revisit, patients.size()));
    }

    /** 百分比取整，分母为 0 时返回 null，由调用方决定显示"暂无数据"还是 0。 */
    public static Integer percent(int part, int total) {
        if (total <= 0) {
            return null;
        }
        return Math.min(100, Math.max(0, Math.round(part * 100f / total)));
    }
}
