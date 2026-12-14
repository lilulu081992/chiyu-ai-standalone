package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.clinic.BillingService;
import com.chiyu.common.BizException;
import com.chiyu.domain.AccountTxn;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Bill;
import com.chiyu.domain.BillItem;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.ClinicVisit;
import com.chiyu.domain.MedicalRecord;
import com.chiyu.domain.PatientAccount;
import com.chiyu.domain.Payment;
import com.chiyu.dto.AssistantCommands.ChartResult;
import com.chiyu.dto.AssistantCommands.QueryScope;
import com.chiyu.dto.AssistantCommands.Series;
import com.chiyu.dto.ClinicCommands.PayCommand;
import com.chiyu.dto.OpsCommands.BalancePayCommand;
import com.chiyu.dto.OpsCommands.RechargeCommand;
import com.chiyu.repository.AccountTxnMapper;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.BillItemMapper;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.ClinicVisitMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.MedicalRecordMapper;
import com.chiyu.repository.PatientAccountMapper;
import com.chiyu.repository.PaymentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 预交款、日结与经营报表。
 * <p>
 * 口径统一：净收入 = 收款 - 退款；欠费 = 应收 - (已收 - 已退)。
 * 预交款余额只由 account_txn 累加回写；用余额支付会同时调用 BillingService 记一笔账单流水，
 * 两边在同一事务里，任何一边失败都回滚。
 */
@Service
public class FinanceService {

    private final PatientAccountMapper accountMapper;
    private final AccountTxnMapper txnMapper;
    private final ClinicPatientMapper patientMapper;
    private final BillMapper billMapper;
    private final BillItemMapper billItemMapper;
    private final PaymentMapper paymentMapper;
    private final MedicalRecordMapper recordMapper;
    private final AppointmentMapper appointmentMapper;
    private final ClinicVisitMapper visitMapper;
    private final BillingService billingService;

    private final DoctorMapper doctorMapper;

    public FinanceService(PatientAccountMapper accountMapper, AccountTxnMapper txnMapper,
                          ClinicPatientMapper patientMapper, BillMapper billMapper,
                          BillItemMapper billItemMapper, PaymentMapper paymentMapper,
                          MedicalRecordMapper recordMapper, AppointmentMapper appointmentMapper,
                          ClinicVisitMapper visitMapper, BillingService billingService,
                          DoctorMapper doctorMapper) {
        this.accountMapper = accountMapper;
        this.txnMapper = txnMapper;
        this.patientMapper = patientMapper;
        this.billMapper = billMapper;
        this.billItemMapper = billItemMapper;
        this.paymentMapper = paymentMapper;
        this.recordMapper = recordMapper;
        this.appointmentMapper = appointmentMapper;
        this.visitMapper = visitMapper;
        this.billingService = billingService;
        this.doctorMapper = doctorMapper;
    }

    public Map<String, Object> account(Long clinicPatientId) {
        PatientAccount account = accountMapper.selectOne(new LambdaQueryWrapper<PatientAccount>()
                .eq(PatientAccount::getClinicPatientId, clinicPatientId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("balance", account == null || account.getBalance() == null
                ? BigDecimal.ZERO : account.getBalance());
        result.put("txns", account == null ? List.of() : txnMapper.selectList(
                new LambdaQueryWrapper<AccountTxn>()
                        .eq(AccountTxn::getAccountId, account.getId())
                        .orderByDesc(AccountTxn::getId).last("LIMIT 20")));
        return result;
    }

    @Transactional
    public AccountTxn recharge(Long clinicPatientId, RechargeCommand cmd) {
        mustPatient(clinicPatientId);
        BigDecimal amount = OpsSupport.positiveMoney(cmd.amount(), "充值金额");
        PatientAccount account = accountMapper.selectOne(new LambdaQueryWrapper<PatientAccount>()
                .eq(PatientAccount::getClinicPatientId, clinicPatientId));
        if (account == null) {
            account = new PatientAccount();
            account.setTenantId(OpsSupport.tenant());
            account.setClinicPatientId(clinicPatientId);
            account.setBalance(BigDecimal.ZERO);
            accountMapper.insert(account);
        }
        BigDecimal after = account.getBalance().add(amount);
        account.setBalance(after);
        account.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(account);
        return writeTxn(account, "RECHARGE", amount, after, null, cmd.method(), cmd.remark());
    }

    @Transactional
    public AccountTxn payByBalance(Long clinicPatientId, BalancePayCommand cmd) {
        PatientAccount account = accountMapper.selectOne(new LambdaQueryWrapper<PatientAccount>()
                .eq(PatientAccount::getClinicPatientId, clinicPatientId));
        if (account == null || account.getBalance() == null) {
            throw new BizException(40930, "该患者没有预交款余额");
        }
        BigDecimal amount = OpsSupport.positiveMoney(cmd.amount(), "消费金额");
        if (amount.compareTo(account.getBalance()) > 0) {
            throw new BizException(40931, "预交款余额不足");
        }
        // 先校验账单归属，再动余额；失败时整个事务回滚
        Bill bill = billMapper.selectById(cmd.billId());
        if (bill == null || !clinicPatientId.equals(bill.getClinicPatientId())) {
            throw new BizException(40401, "账单不存在或不属于该患者");
        }
        BigDecimal after = account.getBalance().subtract(amount);
        account.setBalance(after);
        account.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(account);
        AccountTxn txn = writeTxn(account, "PAY", amount, after, bill.getId(), "BALANCE", cmd.remark());
        billingService.pay(bill.getId(), new PayCommand(amount, "BALANCE",
                "BALANCE-" + txn.getId(), cmd.remark()));
        return txn;
    }

    /** 日结：收款、退款、按支付方式、欠费、预交、预约与到诊数。 */
    public Map<String, Object> daily(LocalDate date) {
        LocalDate day = date == null ? LocalDate.now() : date;
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal refund = BigDecimal.ZERO;
        Map<String, BigDecimal> methods = new LinkedHashMap<>();
        for (Payment payment : paymentMapper.selectList(new LambdaQueryWrapper<Payment>())) {
            if (payment.getOccurredAt() == null || !day.equals(payment.getOccurredAt().toLocalDate())
                    || payment.getAmount() == null) {
                continue;
            }
            if ("IN".equals(payment.getDirection())) {
                income = income.add(payment.getAmount());
            } else {
                refund = refund.add(payment.getAmount());
            }
            methods.merge(payment.getMethod() == null ? "OTHER" : payment.getMethod(),
                    payment.getAmount(), BigDecimal::add);
        }
        BigDecimal recharge = BigDecimal.ZERO;
        for (AccountTxn txn : txnMapper.selectList(new LambdaQueryWrapper<AccountTxn>())) {
            if (txn.getCreatedAt() != null && day.equals(txn.getCreatedAt().toLocalDate())
                    && "RECHARGE".equals(txn.getType()) && txn.getAmount() != null) {
                recharge = recharge.add(txn.getAmount());
            }
        }
        long bills = billMapper.selectList(new LambdaQueryWrapper<Bill>())
                .stream().filter(b -> b.getCreatedAt() != null && day.equals(b.getCreatedAt().toLocalDate())).count();
        long appointments = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getAppointDate, day));
        long visits = visitMapper.selectCount(new LambdaQueryWrapper<ClinicVisit>()
                .eq(ClinicVisit::getVisitDate, day));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", day);
        result.put("income", income);
        result.put("refund", refund);
        result.put("net", income.subtract(refund));
        result.put("methods", methods);
        result.put("recharge", recharge);
        result.put("bills", bills);
        result.put("appointments", appointments);
        result.put("visits", visits);
        result.put("outstanding", outstandingTotal());
        return result;
    }

    /** 经营概览：医生业绩、项目结构、患者来源、复诊率，全部从业务流水聚合。 */
    public Map<String, Object> overview(LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().minusMonths(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        List<Bill> bills = billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .ge(Bill::getCreatedAt, start.atStartOfDay())
                .le(Bill::getCreatedAt, end.plusDays(1).atStartOfDay())
                .ne(Bill::getStatus, "VOID"));
        BigDecimal receivable = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        for (Bill bill : bills) {
            receivable = receivable.add(nvl(bill.getReceivable()));
            net = net.add(nvl(bill.getPaidAmount()).subtract(nvl(bill.getRefundedAmount())));
        }

        Map<String, BigDecimal> doctorPerformance = new LinkedHashMap<>();
        Map<String, BigDecimal> itemMix = new LinkedHashMap<>();
        for (Bill bill : bills) {
            String doctor = "未分配";
            if (bill.getRecordId() != null) {
                MedicalRecord record = recordMapper.selectById(bill.getRecordId());
                if (record != null && record.getDoctorName() != null) {
                    doctor = record.getDoctorName();
                }
            }
            doctorPerformance.merge(doctor, nvl(bill.getReceivable()), BigDecimal::add);
        }
        if (!bills.isEmpty()) {
            List<Long> billIds = bills.stream().map(Bill::getId).toList();
            for (BillItem item : billItemMapper.selectList(new LambdaQueryWrapper<BillItem>()
                    .in(BillItem::getBillId, billIds))) {
                itemMix.merge(item.getItemName(), nvl(item.getAmount()), BigDecimal::add);
            }
        }

        Map<String, Integer> sourceCounts = new LinkedHashMap<>();
        Map<String, BigDecimal> sourceRevenue = new LinkedHashMap<>();
        Map<Long, String> patientSource = new LinkedHashMap<>();
        for (ClinicPatient patient : patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>())) {
            patientSource.put(patient.getId(), patient.getSource() == null ? "未标注" : patient.getSource());
            sourceCounts.merge(patientSource.get(patient.getId()), 1, Integer::sum);
        }
        for (Bill bill : bills) {
            String source = patientSource.getOrDefault(bill.getClinicPatientId(), "未标注");
            sourceRevenue.merge(source, nvl(bill.getReceivable()), BigDecimal::add);
        }

        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ge(ClinicVisit::getVisitDate, start).le(ClinicVisit::getVisitDate, end));
        long distinctPatients = visits.stream().map(ClinicVisit::getClinicPatientId).distinct().count();
        BigDecimal revisitRate = distinctPatients == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(visits.size() - distinctPatients)
                        .divide(BigDecimal.valueOf(distinctPatients), 2, RoundingMode.HALF_UP);
        BigDecimal avgTicket = bills.isEmpty() ? BigDecimal.ZERO
                : net.divide(BigDecimal.valueOf(bills.size()), 2, RoundingMode.HALF_UP);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("from", start);
        result.put("to", end);
        result.put("billCount", bills.size());
        result.put("receivable", receivable);
        result.put("net", net);
        result.put("avgTicket", avgTicket);
        result.put("doctorPerformance", sorted(doctorPerformance));
        result.put("itemMix", sorted(itemMix));
        result.put("sourceCounts", sourceCounts);
        result.put("sourceRevenue", sourceRevenue);
        result.put("visitCount", visits.size());
        result.put("revisitRate", revisitRate);
        return result;
    }

    /**
     * AI 报表：月度实收趋势（v23）。
     * <p>
     * 口径与 daily() 一致：实收 = 收款 − 退款，只认 Payment 流水，不含预交款充值。
     * OWN 范围在查询阶段用 billIds 收窄：先取该医生名下病历 ID，再取其账单 ID，
     * 最后只统计这些账单的流水——过滤发生在 SQL 条件里，不是在结果里裁表格。
     */
    public ChartResult monthlyNet(int year, QueryScope scope) {
        List<Long> allowedBillIds = null;
        if (scope.isOwn()) {
            List<Long> recordIds = recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                            .eq(MedicalRecord::getDoctorId, scope.doctorId()))
                    .stream().map(MedicalRecord::getId).toList();
            allowedBillIds = recordIds.isEmpty() ? List.of() : billMapper.selectList(
                    new LambdaQueryWrapper<Bill>().in(Bill::getRecordId, recordIds))
                    .stream().map(Bill::getId).toList();
        }
        final Set<Long> billIds = allowedBillIds == null ? null : new HashSet<>(allowedBillIds);

        BigDecimal[] income = new BigDecimal[12];
        BigDecimal[] refund = new BigDecimal[12];
        long[] billCount = new long[12];
        for (int i = 0; i < 12; i++) {
            income[i] = BigDecimal.ZERO;
            refund[i] = BigDecimal.ZERO;
        }

        List<Payment> payments = billIds == null
                ? paymentMapper.selectList(new LambdaQueryWrapper<>())
                : (billIds.isEmpty() ? List.of() : paymentMapper.selectList(
                        new LambdaQueryWrapper<Payment>().in(Payment::getBillId, billIds)));
        for (Payment p : payments) {
            if (p.getOccurredAt() == null || p.getOccurredAt().getYear() != year) {
                continue;
            }
            int month = p.getOccurredAt().getMonthValue() - 1;
            BigDecimal amount = nvl(p.getAmount());
            if ("IN".equals(p.getDirection())) {
                income[month] = income[month].add(amount);
            } else if ("OUT".equals(p.getDirection())) {
                // 修复 v23：只有明确的 OUT 才算退款。原来用 else 兜底，
                // 一旦出现未知 direction（转账/手续费/调账）会被静默冲减收入。
                refund[month] = refund[month].add(amount);
            }
        }
        if (billIds == null || !billIds.isEmpty()) {
            for (Bill b : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                    .ge(Bill::getCreatedAt, java.time.LocalDateTime.of(year, 1, 1, 0, 0))
                    .lt(Bill::getCreatedAt, java.time.LocalDateTime.of(year + 1, 1, 1, 0, 0)))) {
                if (billIds != null && !billIds.contains(b.getId())) {
                    continue;
                }
                int month = b.getCreatedAt().getMonthValue() - 1;
                billCount[month]++;
            }
        }

        List<String> labels = new ArrayList<>();
        List<BigDecimal> netValues = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            labels.add((i + 1) + "月");
            BigDecimal net = income[i].subtract(refund[i]).setScale(2, RoundingMode.HALF_UP);
            netValues.add(net);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", (i + 1) + "月");
            row.put("value", net);
            row.put("income", income[i].setScale(2, RoundingMode.HALF_UP));
            row.put("refund", refund[i].setScale(2, RoundingMode.HALF_UP));
            row.put("billCount", billCount[i]);
            rows.add(row);
        }
        String caliber = "实收 = 收款 − 退款，按 Payment 流水统计，不含预交款充值；"
                + year + " 年 1–12 月" + (scope.isOwn() ? "，仅本人名下账单" : "，全部门店账单")
                + "；账单数按开单月、金额按收款月，跨月收付款时两者可能错位";
        return ChartResult.of("income.monthly", year + " 年每月实收趋势", "元", "line",
                labels, List.of(new Series("实收", netValues)), rows, caliber, scope);
    }

    /**
     * AI 报表：患者来源分布（v23）。
     * <p>
     * 修复 overview() 的历史问题：只统计期间内到店过的患者，不把全部历史患者算进来。
     * OWN 范围只取该医生名下的就诊患者。
     */
    public ChartResult sourceMix(int year, QueryScope scope, String valueMode) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ge(ClinicVisit::getVisitDate, from)
                .le(ClinicVisit::getVisitDate, to)
                .eq(scope.isOwn(), ClinicVisit::getDoctorId, scope.doctorId()));
        Set<Long> patientIds = visits.stream().map(ClinicVisit::getClinicPatientId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());

        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        if (!patientIds.isEmpty()) {
            Map<Long, String> sourceOf = new LinkedHashMap<>();
            for (ClinicPatient p : patientMapper.selectList(
                    new LambdaQueryWrapper<ClinicPatient>().in(ClinicPatient::getId, patientIds))) {
                sourceOf.put(p.getId(), p.getSource() == null ? "未标注" : p.getSource());
            }
            for (Long pid : patientIds) {
                counts.merge(sourceOf.getOrDefault(pid, "未标注"), 1, Integer::sum);
            }
            // 修复 v23 跨年串数据：账单必须限定在统计年份内，且只认实收流水口径，
            // 否则一个往年到店过的患者会把历史应收全算进本年来源占比。
            // 金额统一走 Payment（资金唯一真相源）：IN 加、OUT 退，与 monthlyNet 口径一致。
            Map<Long, Long> sourceBillOwner = new LinkedHashMap<>();
            for (Bill b : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                    .in(Bill::getClinicPatientId, patientIds)
                    .ge(Bill::getCreatedAt, from.atStartOfDay())
                    .lt(Bill::getCreatedAt, to.plusDays(1).atStartOfDay())
                    .ne(Bill::getStatus, "VOID"))) {
                sourceBillOwner.put(b.getId(), b.getClinicPatientId());
            }
            Set<Long> sourceBillIds = sourceBillOwner.keySet();
            if (!sourceBillIds.isEmpty()) {
                for (Payment p : paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                        .in(Payment::getBillId, sourceBillIds)
                        .ge(Payment::getOccurredAt, from.atStartOfDay())
                        .lt(Payment::getOccurredAt, to.plusDays(1).atStartOfDay()))) {
                    if ("IN".equals(p.getDirection())) {
                        amounts.merge(sourceOf.getOrDefault(
                                        sourceBillOwner.getOrDefault(p.getBillId(), null), "未标注"),
                                nvl(p.getAmount()), BigDecimal::add);
                    } else if ("OUT".equals(p.getDirection())) {
                        amounts.merge(sourceOf.getOrDefault(
                                        sourceBillOwner.getOrDefault(p.getBillId(), null), "未标注"),
                                nvl(p.getAmount()).negate(), BigDecimal::add);
                    }
                }
            }
        }

        boolean byAmount = "amount".equals(valueMode);
        Map<String, BigDecimal> weight = new LinkedHashMap<>();
        counts.forEach((k, v) -> weight.put(k, BigDecimal.valueOf(v)));
        if (byAmount) {
            weight.clear();
            amounts.forEach((k, v) -> weight.merge(k, v, BigDecimal::add));
            counts.keySet().forEach(k -> weight.putIfAbsent(k, BigDecimal.ZERO));
        }
        Map<String, BigDecimal> ordered = weight.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue(Comparator.reverseOrder()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));

        List<String> labels = new ArrayList<>(ordered.keySet());
        List<BigDecimal> values = new ArrayList<>(ordered.values());
        List<Map<String, Object>> rows = new ArrayList<>();
        ordered.forEach((k, v) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", k);
            row.put("value", v.setScale(2, RoundingMode.HALF_UP));
            row.put("patients", counts.getOrDefault(k, 0));
            row.put("amount", nvl(amounts.get(k)).setScale(2, RoundingMode.HALF_UP));
            rows.add(row);
        });
        String caliber = "只统计 " + year + " 年到店过的患者，来源取患者档案登记值，未标注归入\"未标注\"；"
                + "口径为" + (byAmount ? "实收金额（收款−退款，与实收趋势同源，仅本年账单）" : "患者人数")
                + (scope.isOwn() ? "，仅本人接诊患者" : "，全部门店患者");
        return ChartResult.of("patient.source", year + " 年患者来源分布",
                byAmount ? "元" : "人", "pie", labels,
                List.of(new Series("来源", values)), rows, caliber, scope);
    }

    // ==================== v24：AI 报表助理扩充指标 ====================

    /**
     * v24 医生业绩排行：按医生汇总当年实收（收款−退款）与接诊人次。
     * <p>
     * 链路：medical_record(doctorId) → bill(recordId) → payment(billId)。
     * OWN 范围只返回该医生一行，杜绝医生看到同事业绩。
     */
    public ChartResult doctorPerformance(int year, QueryScope scope) {
        LocalDateTime from = LocalDateTime.of(year, 1, 1, 0, 0);
        LocalDateTime to = LocalDateTime.of(year + 1, 1, 1, 0, 0);

        // 医生主表兜底：病历里 doctorName 可能为空，但 id 有效时应显示医生真名而非"未分配"
        Map<Long, String> doctorNames = new LinkedHashMap<>();
        for (com.chiyu.domain.Doctor d : doctorMapper.selectList(null)) {
            doctorNames.put(d.getId(), d.getName());
        }
        // 患者 → 最近病历缓存（账单缺 recordId 时兜底，避免重复查库）
        Map<Long, MedicalRecord> patientDoctorCache = new LinkedHashMap<>();
        // 医生 → 账单集合
        Map<Long, Set<Long>> billsOfDoctor = new LinkedHashMap<>();
        Map<Long, Integer> visitsOfDoctor = new LinkedHashMap<>();
        for (MedicalRecord rec : recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                .ge(MedicalRecord::getVisitDate, LocalDate.of(year, 1, 1))
                .le(MedicalRecord::getVisitDate, LocalDate.of(year, 12, 31))
                .isNotNull(MedicalRecord::getDoctorId))) {
            if (scope.isOwn() && !scope.doctorId().equals(rec.getDoctorId())) {
                continue;
            }
            Long did = rec.getDoctorId();
            doctorNames.putIfAbsent(did, rec.getDoctorName() == null ? "医生#" + did : rec.getDoctorName());
            visitsOfDoctor.merge(did, 1, Integer::sum);
        }
        for (Bill b : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .ge(Bill::getCreatedAt, from).lt(Bill::getCreatedAt, to)
                .ne(Bill::getStatus, "VOID"))) {
            // 通过 record 关联医生；账单没关联病历时，回退到该患者当年最近一条有医生的病历
            MedicalRecord rec = b.getRecordId() == null ? null : recordMapper.selectById(b.getRecordId());
            if (rec == null || rec.getDoctorId() == null) {
                rec = patientDoctorCache.computeIfAbsent(b.getClinicPatientId(), pid ->
                        recordMapper.selectList(new LambdaQueryWrapper<MedicalRecord>()
                                .eq(MedicalRecord::getClinicPatientId, pid)
                                .isNotNull(MedicalRecord::getDoctorId)
                                .between(MedicalRecord::getVisitDate,
                                        LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                                .orderByDesc(MedicalRecord::getVisitDate)
                                .last("LIMIT 1"))
                                .stream().findFirst().orElse(null));
            }
            if (rec == null || rec.getDoctorId() == null) {
                continue;
            }
            if (scope.isOwn() && !scope.doctorId().equals(rec.getDoctorId())) {
                continue;
            }
            Long did = rec.getDoctorId();
            doctorNames.putIfAbsent(did, rec.getDoctorName() == null ? "医生#" + did : rec.getDoctorName());
            billsOfDoctor.computeIfAbsent(did, k -> new HashSet<>()).add(b.getId());
        }

        Map<Long, BigDecimal> incomeOf = new LinkedHashMap<>();
        Map<Long, BigDecimal> refundOf = new LinkedHashMap<>();
        if (!billsOfDoctor.isEmpty()) {
            Map<Long, Long> billOwner = new LinkedHashMap<>();
            billsOfDoctor.forEach((did, ids) -> ids.forEach(id -> billOwner.put(id, did)));
            for (Payment p : paymentMapper.selectList(new LambdaQueryWrapper<Payment>()
                    .in(Payment::getBillId, billOwner.keySet())
                    .ge(Payment::getOccurredAt, from).lt(Payment::getOccurredAt, to))) {
                Long did = billOwner.get(p.getBillId());
                if ("IN".equals(p.getDirection())) {
                    incomeOf.merge(did, nvl(p.getAmount()), BigDecimal::add);
                } else if ("OUT".equals(p.getDirection())) {
                    refundOf.merge(did, nvl(p.getAmount()), BigDecimal::add);
                }
            }
        }

        record BRow(Long doctorId, String name, BigDecimal net, int visits) { }
        java.util.List<BRow> ranked = doctorNames.keySet().stream()
                .map(did -> new BRow(did, doctorNames.get(did),
                        nvl(incomeOf.get(did)).subtract(nvl(refundOf.get(did)))
                                .setScale(2, RoundingMode.HALF_UP),
                        visitsOfDoctor.getOrDefault(did, 0)))
                .sorted(Comparator.comparing(BRow::net).reversed())
                .toList();

        List<String> labels = ranked.stream().map(BRow::name).toList();
        List<BigDecimal> values = ranked.stream().map(BRow::net).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (BRow r : ranked) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", r.name());
            row.put("value", r.net());
            row.put("visits", r.visits());
            row.put("avgPerVisit", r.visits() == 0 ? BigDecimal.ZERO.setScale(2)
                    : r.net().divide(BigDecimal.valueOf(r.visits()), 2, RoundingMode.HALF_UP));
            rows.add(row);
        }
        String caliber = "按医生汇总 " + year + " 年实收（收款−退款），接诊人次取自当年病历；"
                + (scope.isOwn() ? "仅本人" : "全部门店医生")
                + "；业绩以收款归属计，跨月收付款可能错位";
        return ChartResult.of("doctor.performance", year + " 年医生业绩排行", "元", "bar",
                labels, List.of(new Series("实收", values)), rows, caliber, scope);
    }

    /**
     * v24 客单价：当年实收 / 账单数，按月给出趋势。
     */
    public ChartResult customerPrice(int year, QueryScope scope) {
        // 复用 monthlyNet 的分月结果，避免两套口径
        ChartResult monthly = monthlyNet(year, scope);
        List<String> labels = monthly.labels();
        List<BigDecimal> values = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            BigDecimal net = monthly.series().get(0).values().get(i);
            int bills = (Integer) monthly.rows().get(i).get("billCount");
            BigDecimal avg = bills == 0 ? BigDecimal.ZERO.setScale(2)
                    : net.divide(BigDecimal.valueOf(bills), 2, RoundingMode.HALF_UP);
            values.add(avg);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", labels.get(i));
            row.put("value", avg);
            row.put("income", net);
            row.put("billCount", bills);
            rows.add(row);
        }
        String caliber = "客单价 = 当月实收 ÷ 当月账单数，实收口径同月度趋势（收款−退款）；"
                + year + " 年 1–12 月，账单数按开单月、金额按收款月，跨月可能错位；"
                + (scope.isOwn() ? "仅本人名下账单" : "全部门店账单");
        return ChartResult.of("customer.price", year + " 年客单价趋势", "元/单", "line",
                labels, List.of(new Series("客单价", values)), rows, caliber, scope);
    }

    /**
     * v24 复诊率：当年到店过的患者中，有 2 次及以上到店记录的比例（按月）。
     */
    public ChartResult revisitRate(int year, QueryScope scope) {
        List<ClinicVisit> visits = visitMapper.selectList(new LambdaQueryWrapper<ClinicVisit>()
                .ge(ClinicVisit::getVisitDate, LocalDate.of(year, 1, 1))
                .le(ClinicVisit::getVisitDate, LocalDate.of(year, 12, 31))
                .eq(scope.isOwn(), ClinicVisit::getDoctorId, scope.doctorId()));
        Map<Integer, Set<Long>> patientsByMonth = new LinkedHashMap<>();
        Map<Integer, Map<Long, Integer>> timesByMonth = new LinkedHashMap<>();
        for (int m = 1; m <= 12; m++) {
            patientsByMonth.put(m, new HashSet<>());
            timesByMonth.put(m, new LinkedHashMap<>());
        }
        for (ClinicVisit v : visits) {
            if (v.getClinicPatientId() == null || v.getVisitDate() == null) {
                continue;
            }
            int m = v.getVisitDate().getMonthValue();
            patientsByMonth.get(m).add(v.getClinicPatientId());
            timesByMonth.get(m).merge(v.getClinicPatientId(), 1, Integer::sum);
        }
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            int total = patientsByMonth.get(m).size();
            int revisit = 0;
            for (Long pid : patientsByMonth.get(m)) {
                if (timesByMonth.get(m).getOrDefault(pid, 0) >= 2) {
                    revisit++;
                }
            }
            BigDecimal rate = total == 0 ? BigDecimal.ZERO.setScale(2)
                    : BigDecimal.valueOf(revisit).multiply(BigDecimal.valueOf(100))
                            .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
            labels.add(m + "月");
            values.add(rate);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", m + "月");
            row.put("value", rate);
            row.put("patients", total);
            row.put("revisits", revisit);
            rows.add(row);
        }
        String caliber = "复诊率 = 当月到店≥2次的患者 ÷ 当月到店患者，按就诊记录统计；"
                + year + " 年 1–12 月，" + (scope.isOwn() ? "仅本人接诊患者" : "全部门店患者");
        return ChartResult.of("revisit.rate", year + " 年复诊率趋势", "%", "line",
                labels, List.of(new Series("复诊率", values)), rows, caliber, scope);
    }

    /**
     * v24 欠费欠款：沿用 outstanding 口径，套用 OWN 范围，转成 ChartResult。
     */
    public ChartResult receivableOutstanding(QueryScope scope) {
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Bill bill : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .ne(Bill::getStatus, "VOID").orderByDesc(Bill::getCreatedAt))) {
            BigDecimal remain = nvl(bill.getReceivable()).subtract(
                    nvl(bill.getPaidAmount()).subtract(nvl(bill.getRefundedAmount())));
            if (remain.signum() <= 0) {
                continue;
            }
            if (scope.isOwn()) {
                MedicalRecord rec = bill.getRecordId() == null ? null : recordMapper.selectById(bill.getRecordId());
                if (rec == null || !scope.doctorId().equals(rec.getDoctorId())) {
                    continue;
                }
            }
            ClinicPatient patient = patientMapper.selectById(bill.getClinicPatientId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("label", patient == null ? bill.getBillNo() : patient.getName());
            row.put("value", remain.setScale(2, RoundingMode.HALF_UP));
            row.put("billNo", bill.getBillNo());
            row.put("outstanding", remain.setScale(2, RoundingMode.HALF_UP));
            rows.add(row);
            total = total.add(remain);
        }
        List<String> labels = rows.stream().map(r -> String.valueOf(r.get("label"))).toList();
        List<BigDecimal> values = rows.stream().map(r -> (BigDecimal) r.get("value")).toList();
        String caliber = "欠费 = 应收 −（已收 − 已退），仅列仍有余额的账单，按金额降序；"
                + (scope.isOwn() ? "仅本人名下账单" : "全部门店账单");
        return ChartResult.of("receivable.outstanding", "欠费欠款明细", "元", "table",
                labels, List.of(new Series("欠费", values)), rows, caliber, scope);
    }

    public Map<String, Object> outstanding() {
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Bill bill : billMapper.selectList(new LambdaQueryWrapper<Bill>()
                .ne(Bill::getStatus, "VOID").orderByDesc(Bill::getCreatedAt))) {
            BigDecimal remain = nvl(bill.getReceivable()).subtract(
                    nvl(bill.getPaidAmount()).subtract(nvl(bill.getRefundedAmount())));
            if (remain.signum() <= 0) {
                continue;
            }
            ClinicPatient patient = patientMapper.selectById(bill.getClinicPatientId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("billId", bill.getId());
            row.put("billNo", bill.getBillNo());
            row.put("patientName", patient == null ? null : patient.getName());
            row.put("receivable", bill.getReceivable());
            row.put("paid", bill.getPaidAmount());
            row.put("outstanding", remain);
            row.put("createdAt", bill.getCreatedAt());
            rows.add(row);
            total = total.add(remain);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("total", total);
        return result;
    }

    private AccountTxn writeTxn(PatientAccount account, String type, BigDecimal amount,
                                BigDecimal after, Long billId, String method, String remark) {
        AccountTxn txn = new AccountTxn();
        txn.setTenantId(OpsSupport.tenant());
        txn.setAccountId(account.getId());
        txn.setClinicPatientId(account.getClinicPatientId());
        txn.setType(type);
        txn.setAmount(amount);
        txn.setBalanceAfter(after);
        txn.setBillId(billId);
        txn.setMethod(method);
        txn.setOperator(OpsSupport.operator());
        txn.setRemark(OpsSupport.trimToNull(remark));
        txn.setCreatedAt(LocalDateTime.now());
        txnMapper.insert(txn);
        return txn;
    }

    private BigDecimal outstandingTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (Bill bill : billMapper.selectList(new LambdaQueryWrapper<Bill>().ne(Bill::getStatus, "VOID"))) {
            BigDecimal remain = nvl(bill.getReceivable()).subtract(
                    nvl(bill.getPaidAmount()).subtract(nvl(bill.getRefundedAmount())));
            if (remain.signum() > 0) {
                total = total.add(remain);
            }
        }
        return total;
    }

    private void mustPatient(Long id) {
        ClinicPatient patient = patientMapper.selectById(id);
        if (patient == null || (patient.getDeleted() != null && patient.getDeleted() == 1)) {
            throw new BizException(40401, "患者档案不存在或已在回收站");
        }
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static Map<String, BigDecimal> sorted(Map<String, BigDecimal> source) {
        return source.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue(Comparator.reverseOrder()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                        (a, b) -> a, LinkedHashMap::new));
    }
}
