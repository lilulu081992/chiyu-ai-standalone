package com.chiyu.clinic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.ToothCodes;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Bill;
import com.chiyu.domain.BillItem;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.TreatmentOrder;
import com.chiyu.domain.TreatmentRecord;
import com.chiyu.dto.TreatmentOrderCommands.ChargeCommand;
import com.chiyu.dto.TreatmentOrderCommands.ItemCommand;
import com.chiyu.dto.TreatmentOrderCommands.OrderCommand;
import com.chiyu.dto.TreatmentOrderCommands.QuoteCommand;
import com.chiyu.repository.BillMapper;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.TreatmentOrderMapper;
import com.chiyu.repository.TreatmentRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 处置单：把「病历写了什么」「医生做了什么」「这单该收多少钱」三件事连起来。
 * <p>
 * 四条硬规则，都是诊所真实会出事故的地方：
 * <ol>
 *   <li>金额只由明细算：单价取价目快照，技耗拆分由价目带出，前端传来的汇总不采信；</li>
 *   <li>技耗分离可对账：每行 techFee + materialFee = amount，单头再汇总成 techAmount / materialAmount；</li>
 *   <li>已收费不可改结构：只能退费或作废收费单后重收，医疗与资金数据都不物理删除；</li>
 *   <li>收费只走 BillingService：处置单不自己算应收，避免与手工开单出现两套金额口径。</li>
 * </ol>
 * 状态机 DRAFT → CONFIRMED → IN_PROGRESS → COMPLETED → CHARGED，未收费前可 VOID。
 */
@Service
public class TreatmentOrderService {

    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final Set<String> KINDS = Set.of("SERVICE", "TECH", "MATERIAL");
    private static final int MAX_ITEMS = 100;

    private final TreatmentOrderMapper orderMapper;
    private final TreatmentRecordMapper recordMapper;
    private final ClinicPatientMapper patientMapper;
    private final BillMapper billMapper;
    private final BillingService billingService;
    private final ChargeItemCatalog chargeCatalog;

    public TreatmentOrderService(TreatmentOrderMapper orderMapper,
                                 TreatmentRecordMapper recordMapper,
                                 ClinicPatientMapper patientMapper,
                                 BillMapper billMapper,
                                 BillingService billingService,
                                 ChargeItemCatalog chargeCatalog) {
        this.orderMapper = orderMapper;
        this.recordMapper = recordMapper;
        this.patientMapper = patientMapper;
        this.billMapper = billMapper;
        this.billingService = billingService;
        this.chargeCatalog = chargeCatalog;
    }

    public record OrderDetail(TreatmentOrder order, List<TreatmentRecord> records, Bill bill) {
    }

    /** 报价行：与处置明细同构，只少了 ID 与执行信息，便于前端直接渲染。 */
    public record QuoteRow(String toothCode, Long chargeItemId, String itemCode, String itemName,
                           String itemKind, BigDecimal quantity, BigDecimal unitPrice,
                           BigDecimal techFee, BigDecimal materialFee, BigDecimal amount) {
    }

    public record Quote(BigDecimal totalAmount, BigDecimal techAmount, BigDecimal materialAmount,
                        BigDecimal discountAmount, BigDecimal receivable, List<QuoteRow> rows) {
    }

    private record BuiltRows(List<TreatmentRecord> rows, BigDecimal total,
                             BigDecimal techTotal, BigDecimal materialTotal) {
    }

    public List<TreatmentOrder> list(Long clinicPatientId, String status, LocalDate from, LocalDate to) {
        LambdaQueryWrapper<TreatmentOrder> q = new LambdaQueryWrapper<TreatmentOrder>()
                .eq(clinicPatientId != null, TreatmentOrder::getClinicPatientId, clinicPatientId)
                .eq(status != null && !status.isBlank(), TreatmentOrder::getStatus, status)
                .orderByDesc(TreatmentOrder::getCreatedAt);
        if (from != null) {
            q.ge(TreatmentOrder::getCreatedAt, from.atStartOfDay());
        }
        if (to != null) {
            q.lt(TreatmentOrder::getCreatedAt, to.plusDays(1).atStartOfDay());
        }
        return orderMapper.selectList(q);
    }

    public OrderDetail detail(Long id) {
        TreatmentOrder order = mustExist(id);
        Bill bill = order.getBillId() == null ? null : billMapper.selectById(order.getBillId());
        return new OrderDetail(order, recordsOf(id), bill);
    }

    @Transactional
    public OrderDetail create(OrderCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "处置单内容不能为空");
        }
        Long patientId = cmd.clinicPatientId();
        requirePatient(patientId);

        BuiltRows built = buildRows(cmd.items(), cmd.doctorId(), cmd.doctorName());
        BigDecimal discount = ClinicSupport.money(cmd.discountAmount(), "优惠金额");
        assertDiscount(discount, built.total());

        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        TreatmentOrder order = new TreatmentOrder();
        order.setTenantId(tenantId);
        order.setClinicPatientId(patientId);
        order.setVisitId(cmd.visitId());
        order.setOrderNo(nextOrderNo());
        order.setTitle(titleOf(cmd.title(), built.rows()));
        order.setDoctorId(cmd.doctorId());
        order.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        order.setStatus("DRAFT");
        order.setSource(sourceOf(cmd.source()));
        order.setDiscountAmount(discount);
        applyAmounts(order, built);
        order.setReceivable(built.total().subtract(discount).setScale(2, RoundingMode.HALF_UP));
        order.setRemark(checkText(cmd.remark(), "备注", 500));
        order.setCreatedBy(ClinicSupport.currentOperator());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        orderMapper.insert(order);

        persistRows(order.getId(), tenantId, built.rows(), now);
        return detail(order.getId());
    }

    /** 改单：只在未完成且未收费时允许整体替换明细，避免「改了明细但账单还是旧的」。 */
    @Transactional
    public OrderDetail update(Long id, OrderCommand cmd) {
        TreatmentOrder order = mustExist(id);
        assertEditable(order);
        if (cmd == null) {
            throw new BizException(400, "处置单内容不能为空");
        }
        requirePatient(cmd.clinicPatientId());

        BuiltRows built = buildRows(cmd.items(), cmd.doctorId(), cmd.doctorName());
        BigDecimal discount = ClinicSupport.money(cmd.discountAmount(), "优惠金额");
        assertDiscount(discount, built.total());

        order.setClinicPatientId(cmd.clinicPatientId());
        order.setVisitId(cmd.visitId());
        order.setTitle(titleOf(cmd.title(), built.rows()));
        order.setDoctorId(cmd.doctorId());
        order.setDoctorName(ClinicSupport.trimToNull(cmd.doctorName()));
        order.setSource(sourceOf(cmd.source()));
        order.setDiscountAmount(discount);
        applyAmounts(order, built);
        order.setReceivable(built.total().subtract(discount).setScale(2, RoundingMode.HALF_UP));
        order.setRemark(checkText(cmd.remark(), "备注", 500));
        order.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(order);

        recordMapper.delete(new LambdaQueryWrapper<TreatmentRecord>()
                .eq(TreatmentRecord::getOrderId, order.getId()));
        persistRows(order.getId(), order.getTenantId(), built.rows(), LocalDateTime.now());
        return detail(id);
    }

    /**
     * 状态流转：确认 → 开始 → 完成；未收费前可作废。
     * CHARGED 不在此入口，只能由 {@link #charge} 产生，避免「把状态改成已收费但没有收费单」。
     */
    @Transactional
    public TreatmentOrder changeStatus(Long id, String rawStatus) {
        TreatmentOrder order = mustExist(id);
        String status = rawStatus == null ? "" : rawStatus.trim().toUpperCase();
        String from = order.getStatus();
        switch (status) {
            case "CONFIRMED" -> {
                requireFrom(from, "DRAFT", "只有草稿处置单可以确认");
            }
            case "IN_PROGRESS" -> {
                requireFrom(from, "CONFIRMED", "只有已确认的处置单可以开始处置");
            }
            case "COMPLETED" -> {
                requireFrom(from, "IN_PROGRESS", "只有处置中的单据可以完成");
            }
            case "VOID" -> {
                if (!Set.of("DRAFT", "CONFIRMED", "IN_PROGRESS", "COMPLETED", "CHARGED").contains(from)) {
                    throw new BizException(400, "当前状态（" + from + "）不能作废");
                }
                Bill bill = order.getBillId() == null ? null : billMapper.selectById(order.getBillId());
                if (bill != null && !"VOID".equals(bill.getStatus())) {
                    throw new BizException(400, "已收费的处置单不能作废，请先退款并作废收费单");
                }
            }
            default -> throw new BizException(400,
                    "状态不合法：" + status + "（可用 CONFIRMED / IN_PROGRESS / COMPLETED / VOID）");
        }

        LocalDateTime now = LocalDateTime.now();
        if ("COMPLETED".equals(status)) {
            markExecuted(order, now);
        }
        order.setStatus(status);
        order.setUpdatedAt(now);
        orderMapper.updateById(order);
        return order;
    }

    /**
     * 收费：处置单 → 收费单。
     * <p>
     * 幂等靠「单据上已有的 bill_id + 该账单状态」判断：已收费且账单有效时重复点击直接拒绝；
     * 账单作废后可重收，新账单会替换 bill_id，旧账单仍留痕在库里可追溯。
     */
    @Transactional
    public BillingService.BillDetail charge(Long id, ChargeCommand cmd) {
        TreatmentOrder order = mustExist(id);
        Bill existing = order.getBillId() == null ? null : billMapper.selectById(order.getBillId());
        if (existing != null && !"VOID".equals(existing.getStatus())) {
            throw new BizException(400, "该处置单已收费，如需调整请先退款并作废收费单");
        }
        // 账单作废后允许重收：此时单据停在 CHARGED，但资金已被冲回，重收不是重复收费
        boolean reCharge = existing != null && "VOID".equals(existing.getStatus());
        if (!"COMPLETED".equals(order.getStatus())
                && !("CHARGED".equals(order.getStatus()) && reCharge)) {
            throw new BizException(400, "只有已完成的处置单才能收费，请先完成处置");
        }
        List<TreatmentRecord> rows = recordsOf(id);
        if (rows.isEmpty()) {
            throw new BizException(400, "处置单没有明细，无法收费");
        }
        BigDecimal total = order.getTotalAmount() == null ? BigDecimal.ZERO : order.getTotalAmount();
        BigDecimal discount = cmd == null || cmd.discountAmount() == null
                ? (order.getDiscountAmount() == null ? BigDecimal.ZERO : order.getDiscountAmount())
                : ClinicSupport.money(cmd.discountAmount(), "优惠金额");
        assertDiscount(discount, total);

        BillingService.BillDetail detail = billingService.createFromOrder(order.getId(),
                order.getClinicPatientId(), discount,
                cmd == null ? null : cmd.couponCode(), cmd == null ? null : cmd.pointsUsed(),
                toBillItems(rows), cmd == null || ClinicSupport.trimToNull(cmd.remark()) == null
                        ? "由处置单 " + order.getOrderNo() + " 生成"
                        : ClinicSupport.trimToNull(cmd.remark()));

        order.setDiscountAmount(discount);
        order.setReceivable(total.subtract(discount).setScale(2, RoundingMode.HALF_UP));
        order.setBillId(detail.bill().getId());
        order.setStatus("CHARGED");
        order.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(order);
        return detail;
    }

    /** 报价：不落库，只做金额与技耗拆分的服务端重算，避免前端算错价直接收错钱。 */
    public Quote quote(QuoteCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "报价内容不能为空");
        }
        BuiltRows built = buildRows(cmd.items(), null, null);
        BigDecimal discount = ClinicSupport.money(cmd.discountAmount(), "优惠金额");
        assertDiscount(discount, built.total());
        List<QuoteRow> rows = new ArrayList<>();
        for (TreatmentRecord r : built.rows()) {
            rows.add(new QuoteRow(r.getToothCode(), r.getChargeItemId(), r.getItemCode(), r.getItemName(),
                    r.getItemKind(), r.getQuantity(), r.getUnitPrice(),
                    r.getTechFee(), r.getMaterialFee(), r.getAmount()));
        }
        return new Quote(built.total(), built.techTotal(), built.materialTotal(),
                discount, built.total().subtract(discount).setScale(2, RoundingMode.HALF_UP), rows);
    }

    // ------------------------------------------------------------------ 明细构建

    private BuiltRows buildRows(List<ItemCommand> commands, Long doctorId, String doctorName) {
        if (commands == null || commands.isEmpty()) {
            throw new BizException(400, "处置单至少要有一条明细");
        }
        if (commands.size() > MAX_ITEMS) {
            throw new BizException(400, "单张处置单最多 " + MAX_ITEMS + " 条明细");
        }
        LocalDateTime now = LocalDateTime.now();
        List<TreatmentRecord> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal techTotal = BigDecimal.ZERO;
        BigDecimal materialTotal = BigDecimal.ZERO;
        int seq = 0;
        for (ItemCommand c : commands) {
            if (c == null) {
                throw new BizException(400, "处置明细不能为空");
            }
            TreatmentRecord row = new TreatmentRecord();
            row.setSeq(++seq);
            row.setToothCode(ToothCodes.normalizeOrNull(c.toothCode()));
            BigDecimal qty = ClinicSupport.money(c.quantity(), "数量");
            if (qty.signum() <= 0) {
                throw new BizException(400, "数量必须大于 0");
            }
            row.setQuantity(qty);

            String kind;
            if (c.chargeItemId() != null) {
                ChargeItem ci = chargeCatalog.require(c.chargeItemId());
                BigDecimal price = ClinicSupport.money(ci.getOutpatientPrice(), "价目单价");
                BigDecimal[] split = splitOf(ci, price);
                row.setChargeItemId(ci.getId());
                row.setItemCode(ci.getCode());
                row.setItemName(ci.getName());
                row.setCategory(ClinicSupport.trimToNull(ci.getCategory()));
                row.setBillingUnit(ClinicSupport.trimToNull(ci.getBillingUnit()));
                row.setInsuranceType(ClinicSupport.trimToNull(ci.getMedicalInsurance()));
                row.setStandardPrice(price);
                row.setUnitPrice(price);
                kind = kindOf(ci.getItemKind() != null ? ci.getItemKind() : c.itemKind());
                BigDecimal tech = split[0].multiply(qty).setScale(2, RoundingMode.HALF_UP);
                BigDecimal material = split[1].multiply(qty).setScale(2, RoundingMode.HALF_UP);
                row.setTechFee(tech);
                row.setMaterialFee(material);
                row.setAmount(tech.add(material).setScale(2, RoundingMode.HALF_UP));
            } else {
                row.setItemName(ClinicSupport.requireText(c.itemName(), "项目名称", 128));
                row.setUnitPrice(ClinicSupport.money(c.unitPrice(), "单价"));
                row.setStandardPrice(BigDecimal.ZERO);
                kind = kindOf(c.itemKind());
                BigDecimal amount = qty.multiply(row.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
                BigDecimal tech = ClinicSupport.money(c.techFee(), "技术费");
                BigDecimal material = ClinicSupport.money(c.materialFee(), "材料费");
                if (tech.signum() == 0 && material.signum() == 0) {
                    tech = amount;
                }
                if (tech.add(material).setScale(2, RoundingMode.HALF_UP).compareTo(amount) != 0) {
                    throw new BizException(400, "手工项「" + row.getItemName() + "」的技术费与材料费合计 "
                            + tech.add(material).setScale(2, RoundingMode.HALF_UP).toPlainString()
                            + " 必须等于金额 " + amount.toPlainString());
                }
                row.setTechFee(tech);
                row.setMaterialFee(material);
                row.setAmount(amount);
            }
            row.setItemKind(kind);
            row.setExecutorId(c.executorId() != null ? c.executorId() : doctorId);
            row.setExecutorName(ClinicSupport.trimToNull(c.executorName() != null
                    ? c.executorName() : doctorName));
            row.setRemark(checkText(c.remark(), "明细备注", 255));
            row.setCreatedAt(now);
            rows.add(row);

            total = total.add(row.getAmount());
            techTotal = techTotal.add(row.getTechFee());
            materialTotal = materialTotal.add(row.getMaterialFee());
        }
        return new BuiltRows(rows,
                total.setScale(2, RoundingMode.HALF_UP),
                techTotal.setScale(2, RoundingMode.HALF_UP),
                materialTotal.setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * 价目技耗拆分：两个都为 0 视为「全额技术费」；只填一个就必须与门诊价对得上，
     * 对不上说明价目配错，宁可拒绝开单，也不能让账单里出现凭空多出的钱。
     */
    private BigDecimal[] splitOf(ChargeItem ci, BigDecimal price) {
        BigDecimal tech = ClinicSupport.money(ci.getTechFee(), "技术费");
        BigDecimal material = ClinicSupport.money(ci.getMaterialFee(), "材料费");
        if (tech.signum() == 0 && material.signum() == 0) {
            return new BigDecimal[]{price, BigDecimal.ZERO.setScale(2)};
        }
        BigDecimal sum = tech.add(material).setScale(2, RoundingMode.HALF_UP);
        if (sum.compareTo(price) != 0) {
            throw new BizException(400, "价目「" + ci.getName() + "」的技耗拆分合计 " + sum.toPlainString()
                    + " 与门诊价 " + price.toPlainString() + " 不一致，请先修正价目");
        }
        return new BigDecimal[]{tech, material};
    }

    private String kindOf(String raw) {
        String kind = raw == null ? "" : raw.trim().toUpperCase();
        if (kind.isEmpty()) {
            return "SERVICE";
        }
        if (!KINDS.contains(kind)) {
            throw new BizException(400, "项目类型不合法：" + raw + "（可用 SERVICE / TECH / MATERIAL）");
        }
        return kind;
    }

    private void applyAmounts(TreatmentOrder order, BuiltRows built) {
        order.setTotalAmount(built.total());
        order.setTechAmount(built.techTotal());
        order.setMaterialAmount(built.materialTotal());
    }

    private String titleOf(String raw, List<TreatmentRecord> rows) {
        String title = ClinicSupport.trimToNull(raw);
        if (title != null) {
            return title.length() > 128 ? title.substring(0, 128) : title;
        }
        StringBuilder sb = new StringBuilder();
        for (TreatmentRecord row : rows) {
            if (sb.length() > 0) {
                sb.append(" / ");
            }
            sb.append(row.getItemName());
            if (sb.length() > 96) {
                break;
            }
        }
        String derived = sb.toString();
        return derived.length() > 128 ? derived.substring(0, 128) : derived;
    }

    private String sourceOf(String raw) {
        String source = raw == null ? "" : raw.trim().toUpperCase();
        if (source.isEmpty()) {
            return "MANUAL";
        }
        if (!Set.of("MANUAL", "RECORD", "PLAN").contains(source)) {
            throw new BizException(400, "单据来源不合法：" + raw);
        }
        return source;
    }

    private void persistRows(Long orderId, Long tenantId, List<TreatmentRecord> rows, LocalDateTime now) {
        for (TreatmentRecord row : rows) {
            row.setOrderId(orderId);
            row.setTenantId(tenantId);
            row.setCreatedAt(now);
            recordMapper.insert(row);
        }
    }

    /** 完成时回填执行时间：没单独记执行人的行，执行人取单头医生。 */
    private void markExecuted(TreatmentOrder order, LocalDateTime now) {
        List<TreatmentRecord> rows = recordsOf(order.getId());
        for (TreatmentRecord row : rows) {
            boolean dirty = false;
            if (row.getExecutedAt() == null) {
                row.setExecutedAt(now);
                dirty = true;
            }
            if (row.getExecutorId() == null && order.getDoctorId() != null) {
                row.setExecutorId(order.getDoctorId());
                row.setExecutorName(order.getDoctorName());
                dirty = true;
            }
            if (dirty) {
                recordMapper.updateById(row);
            }
        }
    }

    private List<TreatmentRecord> recordsOf(Long orderId) {
        return recordMapper.selectList(new LambdaQueryWrapper<TreatmentRecord>()
                .eq(TreatmentRecord::getOrderId, orderId)
                .orderByAsc(TreatmentRecord::getSeq));
    }

    private List<BillItem> toBillItems(List<TreatmentRecord> rows) {
        List<BillItem> items = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (TreatmentRecord r : rows) {
            BillItem item = new BillItem();
            item.setTenantId(r.getTenantId());
            item.setChargeItemId(r.getChargeItemId());
            item.setItemCode(r.getItemCode());
            item.setCategory(r.getCategory());
            item.setBillingUnit(r.getBillingUnit());
            item.setInsuranceType(r.getInsuranceType());
            item.setStandardPrice(r.getStandardPrice() == null ? BigDecimal.ZERO : r.getStandardPrice());
            item.setManualItem(r.getChargeItemId() == null ? 1 : 0);
            item.setItemName(r.getItemName());
            item.setQuantity(r.getQuantity());
            item.setUnitPrice(r.getUnitPrice());
            item.setAmount(r.getAmount());
            item.setItemKind(r.getItemKind());
            item.setTechFee(r.getTechFee());
            item.setMaterialFee(r.getMaterialFee());
            item.setSource("ORDER");
            item.setCreatedAt(now);
            items.add(item);
        }
        return items;
    }

    // ------------------------------------------------------------------ 校验

    private void assertDiscount(BigDecimal discount, BigDecimal total) {
        if (discount.signum() < 0) {
            throw new BizException(400, "优惠金额不能为负数");
        }
        if (discount.compareTo(total) >= 0) {
            throw new BizException(400, "优惠金额必须小于处置合计 " + total.toPlainString() + " 元");
        }
    }

    private void assertEditable(TreatmentOrder order) {
        Bill bill = order.getBillId() == null ? null : billMapper.selectById(order.getBillId());
        if (bill != null && !"VOID".equals(bill.getStatus())) {
            throw new BizException(400, "该处置单已收费，不能修改明细");
        }
        String status = order.getStatus();
        if (!Set.of("DRAFT", "CONFIRMED", "IN_PROGRESS", "CHARGED").contains(status)) {
            throw new BizException(400, "当前状态（" + status + "）不能修改明细，请走作废或退费流程");
        }
    }

    private void requireFrom(String from, String expected, String message) {
        if (!Objects.equals(expected, from)) {
            throw new BizException(400, message + "（当前状态：" + from + "）");
        }
    }

    private void requirePatient(Long patientId) {
        ClinicSupport.requirePatient(patientMapper, patientId);
    }

    private TreatmentOrder mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少处置单 ID");
        }
        TreatmentOrder order = orderMapper.selectById(id);
        if (order == null) {
            throw new BizException(404, "处置单不存在");
        }
        return order;
    }

    private static String checkText(String value, String label, int maxLen) {
        String text = ClinicSupport.trimToNull(value);
        if (text != null && text.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return text;
    }

    private String nextOrderNo() {
        String prefix = "TO" + LocalDate.now().format(NO_DATE);
        for (int i = 0; i < 20; i++) {
            String no = prefix + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
            Long exists = orderMapper.selectCount(new LambdaQueryWrapper<TreatmentOrder>()
                    .eq(TreatmentOrder::getOrderNo, no));
            if (exists == 0) {
                return no;
            }
        }
        throw new BizException(500, "处置单号生成失败，请重试");
    }
}
