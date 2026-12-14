package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.auth.AuthUser;
import com.chiyu.auth.RoleCode;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.dto.StoreMonthlyView;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicVisitMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 门店概览的「本月运营」：到店人数、初诊复诊、预约与实收。
 * <p>
 * 与 {@link FinanceService#overview} 的区别：那份是给财务看的报表（医生业绩、项目结构、
 * 来源分布），这份是给店长看的六个数字，口径必须能在前台对得上，所以：
 * <ul>
 *   <li>到店：{@code clinic_visit} 按 visit_date 落在本月，排除 CANCELLED；</li>
 *   <li>初诊：该患者<b>史上第一次</b>到店日期落在本月——不依赖人工填的备注，
 *       备注里的"初诊/复诊"是给前台看的一句话，不是统计依据；</li>
 *   <li>预约：排除 CANCELLED 与 RESCHEDULED（改约的原单，留存给轨迹，不是两次预约）；</li>
 *   <li>收费：与财务报表同一口径，净收入 = 收款 - 退款，作废单不计。</li>
 * </ul>
 * 金额只对店长（TENANT_ADMIN / PLATFORM_ADMIN）返回，门店员工拿到 null：
 * 前台那台电脑不该能看到月费和欠费，但员工仍需要看到"今天来了多少人"。
 */
@Service
public class StoreMonthlyService {

    /** 不占号源的预约状态：取消、改约原单 */
    private static final Set<String> CLOSED_APPOINTMENT = Set.of("CANCELLED", "RESCHEDULED");

    private final ClinicVisitMapper visitMapper;
    private final AppointmentMapper appointmentMapper;
    private final BillMapper billMapper;

    public StoreMonthlyService(ClinicVisitMapper visitMapper,
                               AppointmentMapper appointmentMapper,
                               BillMapper billMapper) {
        this.visitMapper = visitMapper;
        this.appointmentMapper = appointmentMapper;
        this.billMapper = billMapper;
    }

    public StoreMonthlyView monthly(String month) {
        Long tenantId = TenantContext.require();
        YearMonth ym = parseMonth(month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ge(ClinicVisit::getVisitDate, start)
                .le(ClinicVisit::getVisitDate, end)
                .ne(ClinicVisit::getStatus, "CANCELLED"));

        Set<Long> patients = new HashSet<>();
        for (ClinicVisit visit : visits) {
            if (visit.getClinicPatientId() != null) {
                patients.add(visit.getClinicPatientId());
            }
        }
        int firstVisitPatients = countFirstVisit(patients, start, end);
        int visitPatients = patients.size();
        // 复诊 = 本月到店的人里，不是本月第一次来的那部分。本月来两次只算一个复诊人数。
        int revisitPatients = Math.max(0, visitPatients - firstVisitPatients);

        List<Appointment> appointments = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .ge(Appointment::getAppointDate, start)
                .le(Appointment::getAppointDate, end)
                .and(w -> w.isNull(Appointment::getStatus)
                        .or().notIn(Appointment::getStatus, CLOSED_APPOINTMENT)));

        Set<String> appointmentPatients = new HashSet<>();
        Set<Long> appointmentIds = new HashSet<>();
        for (Appointment appointment : appointments) {
            appointmentPatients.add(patientKey(appointment));
            if (appointment.getId() != null) {
                appointmentIds.add(appointment.getId());
            }
        }
        int arrived = countArrived(appointmentIds);

        List<Bill> bills = billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .ge(Bill::getCreatedAt, start.atStartOfDay())
                .lt(Bill::getCreatedAt, end.plusDays(1).atStartOfDay())
                .ne(Bill::getStatus, "VOID"));

        return new StoreMonthlyView(
                ym.toString(),
                visitPatients,
                visits.size(),
                firstVisitPatients,
                revisitPatients,
                appointments.size(),
                appointmentPatients.size(),
                arrived,
                percent(arrived, appointments.size()),
                percent(revisitPatients, visitPatients),
                bills.size(),
                canSeeMoney(tenantId) ? money(bills) : null);
    }

    /**
     * 初诊人数：本月就诊的患者里，史上首次到店落在本月的。
     * <p>
     * 只取 id 与日期两列，患者数是一个月的到店人数（几十到几百），
     * 历史行数有限，比在 SQL 里 group by + 列别名大小写（H2 与 MySQL 不一致）可靠得多。
     */
    private int countFirstVisit(Set<Long> patients, LocalDate start, LocalDate end) {
        if (patients.isEmpty()) {
            return 0;
        }
        List<ClinicVisit> history = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .select(ClinicVisit::getClinicPatientId, ClinicVisit::getVisitDate)
                .in(ClinicVisit::getClinicPatientId, patients)
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        Map<Long, LocalDate> firstDates = new HashMap<>();
        for (ClinicVisit visit : history) {
            if (visit.getClinicPatientId() == null || visit.getVisitDate() == null) {
                continue;
            }
            firstDates.merge(visit.getClinicPatientId(), visit.getVisitDate(),
                    (a, b) -> a.isBefore(b) ? a : b);
        }
        int count = 0;
        for (LocalDate first : firstDates.values()) {
            if (!first.isBefore(start) && !first.isAfter(end)) {
                count++;
            }
        }
        return count;
    }

    /** 预约到诊数：本月的预约里，已经产生到诊记录（且未取消）的条数 */
    private int countArrived(Set<Long> appointmentIds) {
        if (appointmentIds.isEmpty()) {
            return 0;
        }
        List<ClinicVisit> arrived = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .select(ClinicVisit::getAppointmentId)
                .in(ClinicVisit::getAppointmentId, appointmentIds)
                .ne(ClinicVisit::getStatus, "CANCELLED"));
        return (int) arrived.stream()
                .map(ClinicVisit::getAppointmentId)
                .filter(Objects::nonNull)
                .distinct()
                .count();
    }

    private StoreMonthlyView.Money money(List<Bill> bills) {
        BigDecimal receivable = BigDecimal.ZERO;
        BigDecimal received = BigDecimal.ZERO;
        for (Bill bill : bills) {
            receivable = receivable.add(nvl(bill.getReceivable()));
            received = received.add(nvl(bill.getPaidAmount()).subtract(nvl(bill.getRefundedAmount())));
        }
        BigDecimal outstanding = receivable.subtract(received);
        if (outstanding.signum() < 0) {
            // 预交款或退费导致的负数不是"欠费"，按 0 计，避免概览上出现负应收
            outstanding = BigDecimal.ZERO;
        }
        BigDecimal avgTicket = bills.isEmpty() ? BigDecimal.ZERO
                : received.divide(BigDecimal.valueOf(bills.size()), 2, RoundingMode.HALF_UP);
        return new StoreMonthlyView.Money(received, receivable, outstanding, avgTicket);
    }

    /** 预约去重键：优先患者档案 id，其次手机号，最后姓名 */
    private String patientKey(Appointment appointment) {
        if (appointment.getPatientId() != null) {
            return "P:" + appointment.getPatientId();
        }
        if (appointment.getPatientPhoneMasked() != null && !appointment.getPatientPhoneMasked().isBlank()) {
            return "M:" + appointment.getPatientPhoneMasked();
        }
        return "N:" + (appointment.getPatientName() == null ? "" : appointment.getPatientName().trim());
    }

    /**
     * 金额可见性：与前端 {@code currentRole()} 的分叉保持一致。
     * <p>
     * 放在服务端而不只是前端隐藏，是因为静态页面里藏起来的数字，
     * 打开浏览器控制台就能看到——月费与欠费不该给前台那台机器。
     */
    private boolean canSeeMoney(Long tenantId) {
        AuthUser user = AuthContext.get();
        if (user == null) {
            return false;
        }
        String role = user.roleIn(tenantId);
        return RoleCode.PLATFORM_ADMIN.equals(role) || RoleCode.TENANT_ADMIN.equals(role);
    }

    private YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(400, "月份格式应为 YYYY-MM，例如 2026-12");
        }
    }

    private Integer percent(int part, int total) {
        if (total <= 0) {
            return null;
        }
        return Math.min(100, Math.round(part * 100f / total));
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
