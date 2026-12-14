package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.ToothCodes;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.TreatmentPlan;
import com.chiyu.domain.TreatmentPlanItem;
import com.chiyu.domain.TreatmentPlanPayment;
import com.chiyu.domain.TreatmentPlanStage;
import com.chiyu.dto.TreatmentPlanCommands.BillLinkCommand;
import com.chiyu.dto.TreatmentPlanCommands.ItemCommand;
import com.chiyu.dto.TreatmentPlanCommands.PaymentCommand;
import com.chiyu.dto.TreatmentPlanCommands.PlanCommand;
import com.chiyu.dto.TreatmentPlanCommands.StageCommand;
import com.chiyu.dto.TreatmentPlanCommands.WaiveCommand;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.TreatmentPlanItemMapper;
import com.chiyu.repository.TreatmentPlanMapper;
import com.chiyu.repository.TreatmentPlanPaymentMapper;
import com.chiyu.repository.TreatmentPlanStageMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 治疗计划：种植 / 正畸这类疗程「方案」的单一真相源。
 * <p>
 * 三条硬规则，都是真实业务里会出事故的地方：
 * <ol>
 *   <li>总价只由阶段项目明细算，前端传的汇总一律不采信；</li>
 *   <li>分期合计必须等于总价，否则「每期收多少」对不上账；</li>
 *   <li>每期已收必须核销到真实收费单，且收费单的已收金额足够；退费后可解绑重核。</li>
 * </ol>
 * DRAFT 可整体改写；ACTIVE 后结构锁定，只能推进阶段与核销收款。
 */
@Service
public class TreatmentPlanService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final int MAX_STAGES = 30;
    private static final int MAX_ITEMS_PER_STAGE = 50;
    private static final int MAX_PAYMENTS = 24;

    private static final Set<String> PLAN_STATUSES = Set.of("DRAFT", "ACTIVE", "COMPLETED", "CANCELLED");
    private static final Set<String> STAGE_STATUSES = Set.of("PENDING", "IN_PROGRESS", "DONE", "SKIPPED");

    private final TreatmentPlanMapper planMapper;
    private final TreatmentPlanStageMapper stageMapper;
    private final TreatmentPlanItemMapper itemMapper;
    private final TreatmentPlanPaymentMapper paymentMapper;
    private final ClinicPatientMapper patientMapper;
    private final BillMapper billMapper;

    public TreatmentPlanService(TreatmentPlanMapper planMapper,
                                TreatmentPlanStageMapper stageMapper,
                                TreatmentPlanItemMapper itemMapper,
                                TreatmentPlanPaymentMapper paymentMapper,
                                ClinicPatientMapper patientMapper,
                                BillMapper billMapper) {
        this.planMapper = planMapper;
        this.stageMapper = stageMapper;
        this.itemMapper = itemMapper;
        this.paymentMapper = paymentMapper;
        this.patientMapper = patientMapper;
        this.billMapper = billMapper;
    }

    public record PlanDetail(TreatmentPlan plan, List<TreatmentPlanStage> stages,
                             List<TreatmentPlanItem> items, List<TreatmentPlanPayment> payments) {
    }

    /** 阶段与其项目一起构建，避免先落阶段再发现项目不合法留下半截数据。 */
    private record StageBundle(TreatmentPlanStage stage, List<TreatmentPlanItem> items) {
    }

    public List<TreatmentPlan> list(Long clinicPatientId, String status) {
        return planMapper.selectList(new LambdaQueryWrapper<TreatmentPlan>()
                .eq(clinicPatientId != null, TreatmentPlan::getClinicPatientId, clinicPatientId)
                .eq(status != null && !status.isBlank(), TreatmentPlan::getStatus, status)
                .orderByDesc(TreatmentPlan::getCreatedAt));
    }

    public PlanDetail detail(Long id) {
        TreatmentPlan plan = mustExist(id);
        return new PlanDetail(plan, stagesOf(id), itemsOf(id), paymentsOf(id));
    }

    @Transactional
    public PlanDetail create(PlanCommand cmd) {
        Long patientId = cmd.clinicPatientId();
        requirePatient(patientId);

        List<StageBundle> bundles = buildStages(cmd.stages());
        List<TreatmentPlanPayment> payments = buildPayments(cmd.payments());
        BigDecimal total = totalOf(bundles);
        assertInstallments(total, payments);

        TreatmentPlan plan = new TreatmentPlan();
        plan.setTenantId(TenantContext.require());
        plan.setClinicPatientId(patientId);
        plan.setPlanNo(nextPlanNo());
        plan.setStatus("DRAFT");
        plan.setTotalAmount(total);
        plan.setPaidAmount(BigDecimal.ZERO.setScale(2));
        plan.setToothPositions(toothPositionsOf(bundles));
        LocalDateTime now = LocalDateTime.now();
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        plan.setCreatedBy(ClinicSupport.currentOperator());
        applyHeader(plan, cmd);

        planMapper.insert(plan);
        persistChildren(plan.getId(), plan.getTenantId(), bundles, payments, now);
        return detail(plan.getId());
    }

    @Transactional
    public PlanDetail update(Long id, PlanCommand cmd) {
        TreatmentPlan plan = mustExist(id);
        assertDraft(plan);
        requirePatient(cmd.clinicPatientId());

        List<StageBundle> bundles = buildStages(cmd.stages());
        List<TreatmentPlanPayment> payments = buildPayments(cmd.payments());
        BigDecimal total = totalOf(bundles);
        assertInstallments(total, payments);

        applyHeader(plan, cmd);
        plan.setClinicPatientId(cmd.clinicPatientId());
        plan.setTotalAmount(total);
        plan.setToothPositions(toothPositionsOf(bundles));
        plan.setUpdatedAt(LocalDateTime.now());
        planMapper.updateById(plan);

        replaceChildren(plan.getId(), plan.getTenantId(), bundles, payments);
        return detail(id);
    }

    /** 状态流转：草稿启用、启用后完成或取消；完成/取消为终态。 */
    @Transactional
    public TreatmentPlan changeStatus(Long id, String rawStatus) {
        TreatmentPlan plan = mustExist(id);
        String status = rawStatus == null ? "" : rawStatus.trim().toUpperCase();
        if (!PLAN_STATUSES.contains(status)) {
            throw new BizException(400, "方案状态不合法：" + status);
        }
        String from = plan.getStatus();
        if ("DRAFT".equals(from)) {
            if (!"ACTIVE".equals(status) && !"CANCELLED".equals(status)) {
                throw new BizException(400, "草稿只能启用或取消");
            }
            if ("ACTIVE".equals(status)) {
                List<TreatmentPlanStage> stages = stagesOf(id);
                List<TreatmentPlanItem> items = itemsOf(id);
                List<TreatmentPlanPayment> payments = paymentsOf(id);
                if (stages.isEmpty() || items.isEmpty()) {
                    throw new BizException(400, "方案至少要有阶段和处置项目才能启用");
                }
                if (payments.isEmpty()) {
                    throw new BizException(400, "方案至少要有收款计划才能启用");
                }
            }
        } else if ("ACTIVE".equals(from)) {
            if (!"COMPLETED".equals(status) && !"CANCELLED".equals(status)) {
                throw new BizException(400, "已启用的方案只能完成或取消");
            }
            if ("COMPLETED".equals(status)) {
                List<TreatmentPlanStage> stages = stagesOf(id);
                List<TreatmentPlanPayment> payments = paymentsOf(id);
                if (stages.stream().anyMatch(s -> !"DONE".equals(s.getStatus())
                        && !"SKIPPED".equals(s.getStatus()))) {
                    throw new BizException(400, "还有阶段未完成，不能结束方案");
                }
                if (payments.stream().anyMatch(p -> !"PAID".equals(p.getStatus())
                        && !"WAIVED".equals(p.getStatus()))) {
                    throw new BizException(400, "还有收款未核销或豁免，不能结束方案");
                }
            }
        } else {
            throw new BizException(400, "方案已" + ("COMPLETED".equals(from) ? "完成" : "取消") + "，不能再次变更状态");
        }
        plan.setStatus(status);
        plan.setUpdatedAt(LocalDateTime.now());
        planMapper.updateById(plan);
        return plan;
    }

    @Transactional
    public TreatmentPlanStage setStageStatus(Long planId, Long stageId, String rawStatus) {
        TreatmentPlan plan = mustExist(planId);
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new BizException(400, "只有已启用的方案才能推进阶段");
        }
        String status = rawStatus == null ? "" : rawStatus.trim().toUpperCase();
        if (!STAGE_STATUSES.contains(status)) {
            throw new BizException(400, "阶段状态不合法：" + status);
        }
        TreatmentPlanStage stage = stageMapper.selectById(stageId);
        if (stage == null || !planId.equals(stage.getPlanId())) {
            throw new BizException(404, "阶段不存在或不属于该方案");
        }
        stage.setStatus(status);
        stage.setCompletedAt("DONE".equals(status) || "SKIPPED".equals(status) ? LocalDateTime.now() : null);
        stageMapper.updateById(stage);
        touch(plan);
        return stage;
    }

    /**
     * 分期核销：必须指向同一患者的收费单，且该收费单的已收金额覆盖本方案
     * 所有已核销到它的分期之和。退费后可用 unpay 解绑，再核销到新的收费单。
     */
    @Transactional
    public TreatmentPlanPayment markPaid(Long planId, Long paymentId, Long billId) {
        TreatmentPlan plan = mustExist(planId);
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new BizException(400, "只有已启用的方案才能核销收款");
        }
        TreatmentPlanPayment payment = mustPayment(planId, paymentId);
        if (!"PENDING".equals(payment.getStatus())) {
            throw new BizException(400, "该期已核销或已豁免，请先撤销");
        }
        if (billId == null) {
            throw new BizException(400, "请选择要核销的收费单");
        }
        Bill bill = billMapper.selectById(billId);
        if (bill == null) {
            throw new BizException(404, "收费单不存在");
        }
        if ("VOID".equals(bill.getStatus())) {
            throw new BizException(400, "已作废的收费单不能核销");
        }
        if (!plan.getClinicPatientId().equals(bill.getClinicPatientId())) {
            throw new BizException(400, "收费单不属于本方案的患者");
        }
        BigDecimal billPaid = bill.getPaidAmount() == null ? BigDecimal.ZERO : bill.getPaidAmount();
        BigDecimal alreadyLinked = paymentMapper.selectList(new LambdaQueryWrapper<TreatmentPlanPayment>()
                        .eq(TreatmentPlanPayment::getBillId, billId)
                        .eq(TreatmentPlanPayment::getStatus, "PAID"))
                .stream()
                .map(TreatmentPlanPayment::getPaidAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (alreadyLinked.add(payment.getAmount()).compareTo(billPaid) > 0) {
            throw new BizException(400, "收费单已收金额不足，请先收款或换一张收费单");
        }
        payment.setStatus("PAID");
        payment.setPaidAmount(payment.getAmount());
        payment.setPaidAt(LocalDateTime.now());
        payment.setBillId(billId);
        paymentMapper.updateById(payment);
        recomputePaid(plan);
        return payment;
    }

    @Transactional
    public TreatmentPlanPayment unpay(Long planId, Long paymentId) {
        TreatmentPlan plan = mustExist(planId);
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new BizException(400, "只有已启用的方案才能撤销核销");
        }
        TreatmentPlanPayment payment = mustPayment(planId, paymentId);
        if (!"PAID".equals(payment.getStatus())) {
            throw new BizException(400, "该期尚未核销");
        }
        payment.setStatus("PENDING");
        payment.setPaidAmount(BigDecimal.ZERO.setScale(2));
        payment.setPaidAt(null);
        payment.setBillId(null);
        paymentMapper.updateById(payment);
        recomputePaid(plan);
        return payment;
    }

    @Transactional
    public TreatmentPlanPayment waive(Long planId, Long paymentId, WaiveCommand cmd) {
        TreatmentPlan plan = mustExist(planId);
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new BizException(400, "只有已启用的方案才能豁免收款");
        }
        TreatmentPlanPayment payment = mustPayment(planId, paymentId);
        if (!"PENDING".equals(payment.getStatus())) {
            throw new BizException(400, "该期已核销或已豁免，请先撤销");
        }
        String reason = ClinicSupport.requireText(cmd == null ? null : cmd.reason(), "豁免原因", 255);
        payment.setStatus("WAIVED");
        payment.setRemark(reason);
        paymentMapper.updateById(payment);
        touch(plan);
        return payment;
    }

    // ------------------------------------------------------------------ 构建与校验

    private void applyHeader(TreatmentPlan plan, PlanCommand cmd) {
        plan.setTitle(ClinicSupport.requireText(cmd.title(), "方案名称", 128));
        plan.setDiagnosis(ClinicSupport.trimToNull(cmd.diagnosis()));
        if (plan.getDiagnosis() != null && plan.getDiagnosis().length() > 500) {
            throw new BizException(400, "方案说明不能超过 500 字");
        }
        plan.setDoctorId(cmd.doctorId());
        plan.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        plan.setStartDate(cmd.startDate());
        plan.setEndDate(cmd.endDate());
        if (plan.getStartDate() != null && plan.getEndDate() != null
                && plan.getEndDate().isBefore(plan.getStartDate())) {
            throw new BizException(400, "预计完成日期不能早于开始日期");
        }
        String remark = ClinicSupport.trimToNull(cmd.remark());
        if (remark != null && remark.length() > 500) {
            throw new BizException(400, "备注不能超过 500 字");
        }
        plan.setRemark(remark);
    }

    private List<StageBundle> buildStages(List<StageCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            throw new BizException(400, "方案至少要有一个治疗阶段");
        }
        if (commands.size() > MAX_STAGES) {
            throw new BizException(400, "方案最多 " + MAX_STAGES + " 个阶段");
        }
        LocalDateTime now = LocalDateTime.now();
        List<StageBundle> bundles = new ArrayList<>();
        int seq = 0;
        for (StageCommand c : commands) {
            if (c == null) {
                throw new BizException(400, "阶段内容不能为空");
            }
            TreatmentPlanStage stage = new TreatmentPlanStage();
            stage.setSeq(++seq);
            stage.setName(ClinicSupport.requireText(c.name(), "阶段名称", 128));
            stage.setPlannedDate(c.plannedDate());
            stage.setStatus("PENDING");
            stage.setRemark(checkText(c.remark(), "阶段备注", 255));
            stage.setCreatedAt(now);

            List<ItemCommand> itemCommands = c.items();
            if (itemCommands == null || itemCommands.isEmpty()) {
                throw new BizException(400, "阶段「" + stage.getName() + "」至少要有一个处置项目");
            }
            if (itemCommands.size() > MAX_ITEMS_PER_STAGE) {
                throw new BizException(400, "单个阶段最多 " + MAX_ITEMS_PER_STAGE + " 个处置项目");
            }
            List<TreatmentPlanItem> items = new ArrayList<>();
            for (ItemCommand ic : itemCommands) {
                if (ic == null) {
                    throw new BizException(400, "处置项目不能为空");
                }
                TreatmentPlanItem item = new TreatmentPlanItem();
                item.setItemName(ClinicSupport.requireText(ic.itemName(), "项目名称", 128));
                item.setToothCode(ToothCodes.normalizeOrNull(ic.toothCode()));
                BigDecimal qty = ClinicSupport.money(ic.quantity(), "数量");
                if (qty.signum() <= 0) {
                    throw new BizException(400, "数量必须大于 0");
                }
                BigDecimal price = ClinicSupport.money(ic.unitPrice(), "单价");
                item.setQuantity(qty);
                item.setUnitPrice(price);
                item.setAmount(qty.multiply(price).setScale(2, RoundingMode.HALF_UP));
                item.setRemark(checkText(ic.remark(), "项目备注", 255));
                item.setCreatedAt(now);
                items.add(item);
            }
            bundles.add(new StageBundle(stage, items));
        }
        return bundles;
    }

    private List<TreatmentPlanPayment> buildPayments(List<PaymentCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            throw new BizException(400, "请至少填写一期收款计划");
        }
        if (commands.size() > MAX_PAYMENTS) {
            throw new BizException(400, "收款计划最多 " + MAX_PAYMENTS + " 期");
        }
        LocalDateTime now = LocalDateTime.now();
        List<TreatmentPlanPayment> payments = new ArrayList<>();
        int seq = 0;
        for (PaymentCommand c : commands) {
            if (c == null) {
                throw new BizException(400, "收款计划内容不能为空");
            }
            TreatmentPlanPayment p = new TreatmentPlanPayment();
            p.setSeq(++seq);
            p.setName(ClinicSupport.requireText(c.name(), "收款期名称", 128));
            p.setDueDate(c.dueDate());
            p.setAmount(ClinicSupport.positiveMoney(c.amount(), "收款金额"));
            p.setStatus("PENDING");
            p.setPaidAmount(BigDecimal.ZERO.setScale(2));
            p.setRemark(checkText(c.remark(), "收款备注", 255));
            p.setCreatedAt(now);
            payments.add(p);
        }
        return payments;
    }

    /** 分期之和必须与方案总价一致，否则「每期收多少」无法对账。 */
    private void assertInstallments(BigDecimal total, List<TreatmentPlanPayment> payments) {
        BigDecimal installmentTotal = payments.stream()
                .map(TreatmentPlanPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        if (installmentTotal.compareTo(total.setScale(2, RoundingMode.HALF_UP)) != 0) {
            throw new BizException(400, "收款计划合计 " + installmentTotal + " 必须等于方案总价 " + total);
        }
    }

    private BigDecimal totalOf(List<StageBundle> bundles) {
        return bundles.stream()
                .flatMap(b -> b.items().stream())
                .map(TreatmentPlanItem::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** 牙位从项目明细派生：项目上标了 36/37，方案列表就显示 36,37。 */
    private String toothPositionsOf(List<StageBundle> bundles) {
        Set<String> teeth = bundles.stream()
                .flatMap(b -> b.items().stream())
                .map(TreatmentPlanItem::getToothCode)
                .filter(code -> code != null && !code.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (teeth.isEmpty()) {
            return null;
        }
        List<String> sorted = new ArrayList<>(teeth);
        sorted.sort(Comparator.comparingInt(Integer::parseInt));
        String joined = String.join(",", sorted);
        return joined.length() > 200 ? joined.substring(0, 200) : joined;
    }

    private void persistChildren(Long planId, Long tenantId, List<StageBundle> bundles,
                                 List<TreatmentPlanPayment> payments, LocalDateTime now) {
        for (StageBundle bundle : bundles) {
            TreatmentPlanStage stage = bundle.stage();
            stage.setPlanId(planId);
            stage.setTenantId(tenantId);
            stageMapper.insert(stage);
            for (TreatmentPlanItem item : bundle.items()) {
                item.setPlanId(planId);
                item.setStageId(stage.getId());
                item.setTenantId(tenantId);
                itemMapper.insert(item);
            }
        }
        for (TreatmentPlanPayment payment : payments) {
            payment.setPlanId(planId);
            payment.setTenantId(tenantId);
            paymentMapper.insert(payment);
        }
    }

    /** 草稿整体替换：先删后插，避免「改了一期却留着旧金额」。 */
    private void replaceChildren(Long planId, Long tenantId, List<StageBundle> bundles,
                                 List<TreatmentPlanPayment> payments) {
        itemMapper.delete(new LambdaQueryWrapper<TreatmentPlanItem>()
                .eq(TreatmentPlanItem::getPlanId, planId));
        stageMapper.delete(new LambdaQueryWrapper<TreatmentPlanStage>()
                .eq(TreatmentPlanStage::getPlanId, planId));
        paymentMapper.delete(new LambdaQueryWrapper<TreatmentPlanPayment>()
                .eq(TreatmentPlanPayment::getPlanId, planId));
        persistChildren(planId, tenantId, bundles, payments, LocalDateTime.now());
    }

    private List<TreatmentPlanStage> stagesOf(Long planId) {
        return stageMapper.selectList(new LambdaQueryWrapper<TreatmentPlanStage>()
                .eq(TreatmentPlanStage::getPlanId, planId)
                .orderByAsc(TreatmentPlanStage::getSeq));
    }

    private List<TreatmentPlanItem> itemsOf(Long planId) {
        return itemMapper.selectList(new LambdaQueryWrapper<TreatmentPlanItem>()
                .eq(TreatmentPlanItem::getPlanId, planId)
                .orderByAsc(TreatmentPlanItem::getId));
    }

    private List<TreatmentPlanPayment> paymentsOf(Long planId) {
        return paymentMapper.selectList(new LambdaQueryWrapper<TreatmentPlanPayment>()
                .eq(TreatmentPlanPayment::getPlanId, planId)
                .orderByAsc(TreatmentPlanPayment::getSeq));
    }

    private TreatmentPlanPayment mustPayment(Long planId, Long paymentId) {
        if (paymentId == null) {
            throw new BizException(400, "缺少收款期 ID");
        }
        TreatmentPlanPayment payment = paymentMapper.selectById(paymentId);
        if (payment == null || !planId.equals(payment.getPlanId())) {
            throw new BizException(404, "收款期不存在或不属于该方案");
        }
        return payment;
    }

    /** 已收金额从收款期汇总，不累加、不手工改；退款后 unpay 会同步回落。 */
    private void recomputePaid(TreatmentPlan plan) {
        BigDecimal paid = paymentsOf(plan.getId()).stream()
                .filter(p -> "PAID".equals(p.getStatus()))
                .map(TreatmentPlanPayment::getPaidAmount)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        plan.setPaidAmount(paid);
        plan.setUpdatedAt(LocalDateTime.now());
        planMapper.updateById(plan);
    }

    private void touch(TreatmentPlan plan) {
        plan.setUpdatedAt(LocalDateTime.now());
        planMapper.updateById(plan);
    }

    private void requirePatient(Long patientId) {
        if (patientId == null) {
            throw new BizException(400, "缺少患者档案");
        }
        ClinicPatient p = patientMapper.selectById(patientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
    }

    private TreatmentPlan mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少方案 ID");
        }
        TreatmentPlan plan = planMapper.selectById(id);
        if (plan == null) {
            throw new BizException(404, "治疗计划不存在");
        }
        return plan;
    }

    private void assertDraft(TreatmentPlan plan) {
        if (!"DRAFT".equals(plan.getStatus())) {
            throw new BizException(400, "只有草稿方案可以修改，已启用请走取消流程");
        }
    }

    private static String checkText(String value, String label, int maxLen) {
        String text = ClinicSupport.trimToNull(value);
        if (text != null && text.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return text;
    }

    private String nextPlanNo() {
        String prefix = "TP" + LocalDate.now().format(NO_DATE);
        for (int i = 0; i < 20; i++) {
            String no = prefix + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Long exists = planMapper.selectCount(new LambdaQueryWrapper<TreatmentPlan>()
                    .eq(TreatmentPlan::getPlanNo, no));
            if (exists == 0) {
                return no;
            }
        }
        throw new BizException(500, "方案编号生成失败，请重试");
    }
}
