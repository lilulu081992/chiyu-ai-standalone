package com.chiyu.ops;

import com.chiyu.domain.ClinicVisit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 复诊率口径：按患者首次到店日期判断，而不是"本月来了两次"。 */
class VisitMetricsTest {

    private ClinicVisit visit(long patientId, LocalDate date) {
        ClinicVisit v = new ClinicVisit();
        v.setClinicPatientId(patientId);
        v.setVisitDate(date);
        v.setStatus("DONE");
        return v;
    }

    @Test
    @DisplayName("本月到店但首次到店在往月 = 复诊；同月来两次仍只算一个复诊人数")
    void revisitIsBasedOnFirstVisitDate() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);
        List<ClinicVisit> period = List.of(
                visit(1L, start.plusDays(1)), visit(1L, start.plusDays(2)), // 老患者来两次
                visit(2L, start.plusDays(3)));                             // 本月首次
        List<ClinicVisit> history = List.of(
                visit(1L, LocalDate.of(2026, 11, 20)),
                visit(1L, start.plusDays(1)), visit(1L, start.plusDays(2)),
                visit(2L, start.plusDays(3)));

        VisitMetrics.Statistics stats = VisitMetrics.of(period, history, start, end);

        assertThat(stats.visitPatients()).isEqualTo(2);
        assertThat(stats.firstVisitPatients()).isEqualTo(1);
        assertThat(stats.revisitPatients()).isEqualTo(1);
        assertThat(stats.revisitRatePercent()).isEqualTo(50);
    }

    @Test
    @DisplayName("没有到店患者时返回 null，由调用方决定显示口径")
    void emptyPeriodHasNoRate() {
        VisitMetrics.Statistics stats = VisitMetrics.of(List.of(), List.of(),
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        assertThat(stats.revisitRatePercent()).isNull();
        assertThat(stats.visitPatients()).isZero();
    }
}
