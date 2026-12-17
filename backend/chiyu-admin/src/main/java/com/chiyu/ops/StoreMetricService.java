package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.Series;
import com.chiyu.dto.StoreMonthlyView;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 助理的门店运营指标（v26）。
 * <p>
 * 原有 7 个指标都是"财务/库存报表"视角，门店最常问的「这个月来了多少人」「新进了几个患者」
 * 「约了多少台」反而答不了——模型能听懂问题，但字典里没有对应指标，只能回一句"答不了"。
 * 这里把概览页已经在算的口径接进指标注册表，保证同一个数字在概览卡片和 AI 回答里是一致的。
 * <p>
 * 口径对齐 {@link StoreMonthlyService}：
 * <ul>
 *   <li>到店：{@code clinic_visit} 按 visit_date，排除 CANCELLED；</li>
 *   <li>初诊：该患者<b>史上第一次</b>到店落在该月（不看备注里的"初诊"字样）；</li>
 *   <li>建档：{@code clinic_patient.created_at}，排除回收站与已合并的重复档；</li>
 *   <li>预约：排除 CANCELLED 与 RESCHEDULED（改约的原单不算两次）；</li>
 *   <li>收费：直接复用 {@link StoreMonthlyService}，净收入 = 收款 - 退款，作废单不计。</li>
 * </ul>
 * 医生视角（OWN）：到店、预约按 doctor_id 收窄；初诊要求该月确有该医生的接诊；
 * 建档与门店总览是按门店统计的，医生视角下不加收窄（建档不是某个医生的事）。
 */
@Service
public class StoreMetricService {

    private static final Set<String> CLOSED_APPOINTMENT = Set.of("CANCELLED", "RESCHEDULED");

    private final ClinicVisitMapper visitMapper;
    private final AppointmentMapper appointmentMapper;
    private final ClinicPatientMapper patientMapper;
    private final StoreMonthlyService storeMonthlyService;

    public StoreMetricService(ClinicVisitMapper visitMapper,
                              AppointmentMapper appointmentMapper,
                              ClinicPatientMapper patientMapper,
                              StoreMonthlyService storeMonthlyService) {
        this.visitMapper = visitMapper;
        this.appointmentMapper = appointmentMapper;
        this.patientMapper = patientMapper;
        this.storeMonthlyService = storeMonthlyService;
    }

    /** 每月到店人次：同一患者一个月来两次算两次，取消的就诊不计 */
    public ChartResult visitMonthly(int year, QueryScope scope) {
        List<ClinicVisit> visits = visitsOfYear(year, scope);
        int[] times = new int[12];
        for (ClinicVisit v : visits) {
            if (v.getVisitDate() == null) {
                continue;
            }
            times[v.getVisitDate().getMonthValue() - 1]++;
        }
        int[] patients = new int[12];
        Set<String> seen = new HashSet<>();
        for (ClinicVisit v : visits) {
            if (v.getVisitDate() == null || v.getClinicPatientId() == null) {
                continue;
            }
            int m = v.getVisitDate().getMonthValue() - 1;
            if (seen.add(m + "#" + v.getClinicPatientId())) {
                patients[m]++;
            }
        }
        return line("visit.monthly", year + " 年每月到店人次", "人次",
                new String[]{"到店人次", "就诊人数"},
                new int[][]{times, patients},
                "到店口径：clinic_visit 按就诊日期归月，排除已取消的就诊；"
                        + "就诊人数按患者去重，同一患者当月来两次计 1 人", scope);
    }

    /** 每月初诊人数：患者史上第一次到店落在该月，不看前台手填的初诊/复诊备注 */
    public ChartResult newPatientMonthly(int year, QueryScope scope) {
        // 需要全部历史才能判断"首次"，因此不限年份地取一次，再按月份归集
        List<ClinicVisit> all = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        Map<Long, LocalDate> firstVisit = new HashMap<>();
        for (ClinicVisit v : all) {
            if (v.getClinicPatientId() == null || v.getVisitDate() == null) {
                continue;
            }
            firstVisit.merge(v.getClinicPatientId(), v.getVisitDate(),
                    (a, b) -> a.isBefore(b) ? a : b);
        }
        Set<String> doctorSeen = new HashSet<>();
        if (scope.isOwn()) {
            for (ClinicVisit v : all) {
                if (scope.doctorId().equals(v.getDoctorId())
                        && v.getVisitDate() != null && v.getClinicPatientId() != null) {
                    doctorSeen.add(v.getVisitDate().getMonthValue() + "#" + v.getClinicPatientId());
                }
            }
        }
        int[] counts = new int[12];
        for (Map.Entry<Long, LocalDate> e : firstVisit.entrySet()) {
            LocalDate first = e.getValue();
            if (first.getYear() != year) {
                continue;
            }
            int m = first.getMonthValue();
            if (scope.isOwn() && !doctorSeen.contains(m + "#" + e.getKey())) {
                continue;
            }
            counts[m - 1]++;
        }
        return line("patient.new.monthly", year + " 年每月初诊人数", "人",
                new String[]{"初诊人数"}, new int[][]{counts},
                "初诊口径：该患者在全部历史里第一次到店的日期落在该月，"
                        + "不依赖人工填写的\"初诊/复诊\"备注", scope);
    }

    /** 每月新建档人数：按 clinic_patient.created_at 归月，排除回收站与已合并的重复档 */
    public ChartResult createdMonthly(int year, QueryScope scope) {
        LocalDateTime start = LocalDate.of(year, 1, 1).atStartOfDay();
        LocalDateTime end = LocalDate.of(year + 1, 1, 1).atStartOfDay();
        List<ClinicPatient> rows = patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                .eq(ClinicPatient::getDeleted, 0)
                .isNull(ClinicPatient::getMergedInto)
                .ge(ClinicPatient::getCreatedAt, start)
                .lt(ClinicPatient::getCreatedAt, end));
        int[] counts = new int[12];
        for (ClinicPatient p : rows) {
            if (p.getCreatedAt() != null) {
                counts[p.getCreatedAt().getMonthValue() - 1]++;
            }
        }
        return line("patient.created.monthly", year + " 年每月新建档人数", "人",
                new String[]{"建档人数"}, new int[][]{counts},
                "建档口径：clinic_patient.created_at 归月，排除回收站与已合并的重复档案；"
                        + "建档不等于到店——建了档没来的患者也计入", scope);
    }

    /** 每月预约数：排除已取消与改约原单 */
    public ChartResult appointmentMonthly(int year, QueryScope scope) {
        List<Appointment> rows = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .ge(Appointment::getAppointDate, LocalDate.of(year, 1, 1))
                .le(Appointment::getAppointDate, LocalDate.of(year, 12, 31))
                .notIn(Appointment::getStatus, CLOSED_APPOINTMENT)
                .eq(scope.isOwn(), Appointment::getDoctorId, scope.doctorId()));
        int[] counts = new int[12];
        for (Appointment a : rows) {
            if (a.getAppointDate() != null) {
                counts[a.getAppointDate().getMonthValue() - 1]++;
            }
        }
        return line("appointment.monthly", year + " 年每月预约数", "个",
                new String[]{"预约数"}, new int[][]{counts},
                "预约口径：按预约日期归月，排除已取消与已改约的原单"
                        + "（改约留下的原单只是轨迹，不算两次预约）", scope);
    }

    /** 本月经营总览：一次给出到店、初诊、复诊、预约与收费，和概览卡片同一口径 */
    public ChartResult storeOverview(QueryScope scope) {
        StoreMonthlyView v = storeMonthlyService.monthly(null);
        List<Map<String, Object>> rows = new ArrayList<>();
        row(rows, "到店人次", v.visitTimes());
        row(rows, "就诊人数", v.visitPatients());
        row(rows, "初诊人数", v.firstVisitPatients());
        row(rows, "复诊人数", v.revisitPatients());
        row(rows, "预约数", v.appointmentCount());
        row(rows, "预约到诊", v.arrivedAppointments());
        if (v.revisitRate() != null) {
            row(rows, "复诊率（%）", v.revisitRate());
        }
        if (v.money() != null) {
            row(rows, "账单笔数", v.billCount());
            row(rows, "实收（元）", v.money().received());
            row(rows, "应收（元）", v.money().receivable());
            row(rows, "欠费（元）", v.money().outstanding());
            row(rows, "客单价（元）", v.money().avgTicket());
        }
        return new ChartResult("store.monthly", v.month() + " 本月经营总览", "",
                "table", List.of(), List.of(), rows,
                "与门店概览、对账报表同一口径（同一数据源 overview-metrics）：到店按就诊日期、"
                        + "初诊按史上首次到店、预约排除取消与改约原单、实收 = 收款 - 退款（作废单不计）；"
                        + "数据更新于 " + LocalDateTime.now().withNano(0),
                scope.scope(), LocalDateTime.now(), List.of());
    }

    // ---------------- 内部 ----------------

    private List<ClinicVisit> visitsOfYear(int year, QueryScope scope) {
        return visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ge(ClinicVisit::getVisitDate, LocalDate.of(year, 1, 1))
                .le(ClinicVisit::getVisitDate, LocalDate.of(year, 12, 31))
                .ne(ClinicVisit::getStatus, "CANCELLED")
                .eq(scope.isOwn(), ClinicVisit::getDoctorId, scope.doctorId()));
    }

    private ChartResult line(String metric, String title, String unit, String[] names,
                             int[][] values, String caliber, QueryScope scope) {
        List<String> labels = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            labels.add((i + 1) + "月");
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("label", (i + 1) + "月");
            for (int s = 0; s < names.length; s++) {
                r.put(s == 0 ? "value" : "value" + (s + 1), BigDecimal.valueOf(values[s][i]));
            }
            rows.add(r);
        }
        List<Series> series = new ArrayList<>();
        for (int s = 0; s < names.length; s++) {
            List<BigDecimal> points = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                points.add(BigDecimal.valueOf(values[s][i]));
            }
            series.add(new Series(names[s], points));
        }
        return new ChartResult(metric, title, unit, "line", labels, series, rows,
                caliber, scope.scope(), LocalDateTime.now(), List.of());
    }

    private void row(List<Map<String, Object>> rows, String label, Object value) {
        if (value == null) {
            return;
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("label", label);
        r.put("value", value instanceof BigDecimal b ? b : BigDecimal.valueOf(((Number) value).longValue()));
        rows.add(r);
    }
}
