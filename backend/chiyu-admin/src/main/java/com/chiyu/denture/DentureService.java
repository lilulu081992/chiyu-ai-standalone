package com.chiyu.denture;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ClinicPatient;
import com.chiyu.domain.DentureOrder;
import com.chiyu.domain.DenturePreset;
import com.chiyu.domain.LabVendor;
import com.chiyu.dto.DentureCommands.OrderCommand;
import com.chiyu.dto.DentureCommands.OrderStatusCommand;
import com.chiyu.dto.DentureCommands.PresetCommand;
import com.chiyu.dto.DentureCommands.StageCommand;
import com.chiyu.dto.DentureCommands.VendorCommand;
import com.chiyu.repository.ClinicPatientMapper;
import com.chiyu.repository.DentureOrderMapper;
import com.chiyu.repository.DenturePresetMapper;
import com.chiyu.repository.LabVendorMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 技工加工 / 义齿追踪。
 * <p>
 * 由「智齿云」技加工模块改造：保留加工单全流程与预设体系，
 * 但把状态从「已下发/制作中/质检中/物流中/已完工」细化为可校验的状态机，
 * 并在到货、试戴、完成时落对应日期 —— 报表统计只认日期，不靠状态文本猜。
 */
@Service
public class DentureService {

    /** 状态机：只允许这些流转，避免「已完工」被改回「制作中」这类历史错乱 */
    private static final Map<String, Set<String>> FLOW = new LinkedHashMap<>();

    static {
        FLOW.put("ORDERED", Set.of("PROCESSING", "CANCELLED"));
        FLOW.put("PROCESSING", Set.of("QC", "CANCELLED"));
        FLOW.put("QC", Set.of("SHIPPING", "CANCELLED"));
        FLOW.put("SHIPPING", Set.of("ARRIVED", "CANCELLED"));
        FLOW.put("ARRIVED", Set.of("TRIED", "COMPLETED", "CANCELLED"));
        FLOW.put("TRIED", Set.of("COMPLETED", "CANCELLED"));
        FLOW.put("COMPLETED", Set.of());
        FLOW.put("CANCELLED", Set.of());
    }

    /** 还在流转中的状态（不含已完成与已取消），用于「进行中」「逾期」统计 */
    private static final Set<String> ACTIVE = Set.of("ORDERED", "PROCESSING", "QC", "SHIPPING", "ARRIVED");

    // ---- v41 技工生产节点：只允许按顺序推进，REWORK 后必须重新回件，不允许跳级 ----
    /** 已下单（下发加工厂） */
    public static final String STAGE_ORDER_SENT = "ORDER_SENT";
    /** 已回件（加工厂送回门诊） */
    public static final String STAGE_RETURNED = "RETURNED";
    /** 已试戴 */
    public static final String STAGE_TRY_IN = "TRY_IN";
    /** 返工中 */
    public static final String STAGE_REWORK = "REWORK";
    /** 已戴走/完成 */
    public static final String STAGE_DONE = "DONE";

    /**
     * 节点状态机。注意 {@code REWORK → RETURNED}：返工必须重新回件再试戴，
     * 不允许「返工直接完成」——那正是加工质量问题最容易漏记的地方。
     */
    private static final Map<String, Set<String>> STAGE_FLOW = new LinkedHashMap<>();

    static {
        STAGE_FLOW.put(STAGE_ORDER_SENT, Set.of(STAGE_RETURNED, STAGE_REWORK));
        STAGE_FLOW.put(STAGE_RETURNED, Set.of(STAGE_TRY_IN, STAGE_REWORK));
        STAGE_FLOW.put(STAGE_TRY_IN, Set.of(STAGE_DONE, STAGE_REWORK));
        STAGE_FLOW.put(STAGE_REWORK, Set.of(STAGE_RETURNED));
        STAGE_FLOW.put(STAGE_DONE, Set.of());
    }

    private static final Set<String> PRESET_TYPES = Set.of("PRODUCT", "SHADE", "STAGE", "LAB");

    private static final Set<String> ORDER_STATUSES = FLOW.keySet();

    private static final int MAX_LIST = 300;

    /** 内置预设，取自源系统 denture_presets 的 22 条数据 */
    private static final List<String[]> BUILTINS = List.of(
            new String[]{"LAB", "A加工厂"},
            new String[]{"LAB", "B加工厂"},
            new String[]{"LAB", "C加工厂"},
            new String[]{"PRODUCT", "全口义齿"},
            new String[]{"PRODUCT", "局部义齿"},
            new String[]{"PRODUCT", "烤瓷冠"},
            new String[]{"PRODUCT", "全瓷冠"},
            new String[]{"PRODUCT", "种植牙冠"},
            new String[]{"PRODUCT", "贴面"},
            new String[]{"PRODUCT", "保持器"},
            new String[]{"PRODUCT", "其他"},
            new String[]{"SHADE", "A1"},
            new String[]{"SHADE", "A2"},
            new String[]{"SHADE", "A3"},
            new String[]{"SHADE", "B1"},
            new String[]{"SHADE", "B2"},
            new String[]{"SHADE", "C1"},
            new String[]{"STAGE", "已下发"},
            new String[]{"STAGE", "制作中"},
            new String[]{"STAGE", "质检中"},
            new String[]{"STAGE", "物流中"},
            new String[]{"STAGE", "已完工"});

    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final DentureOrderMapper orderMapper;
    private final DenturePresetMapper presetMapper;
    private final LabVendorMapper vendorMapper;
    private final ClinicPatientMapper patientMapper;

    public DentureService(DentureOrderMapper orderMapper,
                          DenturePresetMapper presetMapper,
                          LabVendorMapper vendorMapper,
                          ClinicPatientMapper patientMapper) {
        this.orderMapper = orderMapper;
        this.presetMapper = presetMapper;
        this.vendorMapper = vendorMapper;
        this.patientMapper = patientMapper;
    }

    /**
     * 列表行：单据 + 患者 + 是否逾期 + v41 的 SLA/节点/成本/毛利。
     * <p>
     * {@code margin = amount − costMaterial − costLabor}；三个金额都是整单口径。
     * 毛利在这里算而不是让前端算：金额必须只有一个真相源，前端改价无效。
     */
    public record OrderView(Long id, String orderNo, Long clinicPatientId, String patientName,
                            String chartNo, String productType, String toothCodes, String shade,
                            Integer quantity, BigDecimal unitPrice, BigDecimal amount,
                            String vendorName, LocalDate orderDate, LocalDate expectedDate,
                            LocalDate receivedDate, LocalDate tryInDate, LocalDate completedDate,
                            String status, boolean overdue, String note, String createdBy,
                            LocalDate slaDue, String stage, BigDecimal costMaterial,
                            BigDecimal costLabor, BigDecimal margin, boolean slaOverdue,
                            Long tenantId) {
    }

    public record DentureStats(long processing, long arrived, long overdue, long monthCompleted,
                              BigDecimal monthAmount) {
    }

    public List<OrderView> list(Long patientId, String status, Long vendorId, String keyword,
                                LocalDate from, LocalDate to) {
        // 先归一化再拼条件：eq 的第三个参数是即时求值的，条件为 false 时 normalizeStatus(null) 照样会抛错
        String statusValue = status == null ? null : normalizeStatus(status);
        LambdaQueryWrapper<DentureOrder> w = new LambdaQueryWrapper<DentureOrder>()
                .eq(DentureOrder::getDeleted, 0)
                .eq(patientId != null, DentureOrder::getClinicPatientId, patientId)
                .eq(statusValue != null, DentureOrder::getStatus, statusValue)
                .eq(vendorId != null, DentureOrder::getVendorId, vendorId)
                .ge(from != null, DentureOrder::getOrderDate, from)
                .le(to != null, DentureOrder::getOrderDate, to)
                .orderByDesc(DentureOrder::getOrderDate)
                .orderByDesc(DentureOrder::getCreatedAt)
                .last("LIMIT " + MAX_LIST);

        String kw = trimToNull(keyword);
        if (kw != null) {
            List<Long> ids = patientMapper.selectList(new LambdaQueryWrapper<ClinicPatient>()
                            .eq(ClinicPatient::getDeleted, 0)
                            .and(q -> q.like(ClinicPatient::getName, kw)
                                    .or().like(ClinicPatient::getChartNo, kw)
                                    .or().like(ClinicPatient::getPhone, kw))
                            .last("LIMIT 200"))
                    .stream().map(ClinicPatient::getId).collect(Collectors.toList());
            if (ids.isEmpty()) {
                return List.of();
            }
            w.in(DentureOrder::getClinicPatientId, ids);
        }
        return toViews(orderMapper.selectList(w));
    }

    public DentureStats stats() {
        List<DentureOrder> all = orderMapper.selectList(new LambdaQueryWrapper<DentureOrder>()
                .eq(DentureOrder::getDeleted, 0));
        LocalDate today = LocalDate.now();
        YearMonth month = YearMonth.now();
        long processing = all.stream().filter(o -> ACTIVE.contains(o.getStatus())
                && !"ARRIVED".equals(o.getStatus())).count();
        long arrived = all.stream().filter(o -> "ARRIVED".equals(o.getStatus())).count();
        long overdue = all.stream().filter(o -> ACTIVE.contains(o.getStatus())
                && o.getExpectedDate() != null && o.getExpectedDate().isBefore(today)).count();
        List<DentureOrder> done = all.stream().filter(o -> "COMPLETED".equals(o.getStatus())
                && o.getCompletedDate() != null
                && YearMonth.from(o.getCompletedDate()).equals(month)).collect(Collectors.toList());
        BigDecimal amount = done.stream().map(o -> o.getAmount() == null ? BigDecimal.ZERO : o.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DentureStats(processing, arrived, overdue, done.size(), amount);
    }

    public OrderView detail(Long id) {
        return toViews(List.of(mustExist(id))).get(0);
    }

    @Transactional
    public OrderView create(OrderCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少加工单内容");
        }
        ClinicPatient patient = requirePatient(cmd.clinicPatientId());
        LabVendor vendor = cmd.vendorId() == null ? null : vendorMapper.selectById(cmd.vendorId());
        if (cmd.vendorId() != null && vendor == null) {
            throw new BizException(404, "加工厂不存在或已停用");
        }
        String vendorName = vendor != null ? vendor.getName() : text(cmd.vendorName(), "加工厂", 64);
        if (vendorName == null) {
            throw new BizException(400, "请选择或填写加工厂");
        }
        int quantity = cmd.quantity() == null ? 1 : cmd.quantity();
        if (quantity < 1 || quantity > 999) {
            throw new BizException(400, "数量必须在 1~999 之间");
        }
        BigDecimal unitPrice = money(cmd.unitPrice(), "单价");
        LocalDate orderDate = cmd.orderDate() == null ? LocalDate.now() : cmd.orderDate();
        LocalDate expected = cmd.expectedDate();
        if (expected == null && vendor != null && vendor.getCycleDays() != null) {
            expected = orderDate.plusDays(vendor.getCycleDays());
        }
        if (expected != null && expected.isBefore(orderDate)) {
            throw new BizException(400, "预计交付不能早于下单日期");
        }
        // SLA 交期默认沿用预计交付：运营少填一个字段，也不能因此统计不到超期单
        LocalDate slaDue = cmd.slaDue() == null ? expected : cmd.slaDue();
        if (slaDue != null && slaDue.isBefore(orderDate)) {
            throw new BizException(400, "SLA 交期不能早于下单日期");
        }

        DentureOrder o = new DentureOrder();
        o.setTenantId(TenantContext.require());
        o.setClinicPatientId(patient.getId());
        o.setRecordId(cmd.recordId());
        o.setVendorId(vendor == null ? null : vendor.getId());
        o.setVendorName(vendorName);
        o.setProductType(requireText(cmd.productType(), "产品类型", 64));
        o.setToothCodes(toothCodes(cmd.toothCodes()));
        o.setShade(text(cmd.shade(), "色号", 32));
        o.setMaterial(text(cmd.material(), "材料", 64));
        o.setQuantity(quantity);
        o.setUnitPrice(unitPrice);
        o.setAmount(unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP));
        o.setOrderDate(orderDate);
        o.setExpectedDate(expected);
        o.setStatus("ORDERED");
        o.setSlaDue(slaDue);
        o.setStage(STAGE_ORDER_SENT);
        o.setCostMaterial(money(cmd.costMaterial(), "材料成本"));
        o.setCostLabor(money(cmd.costLabor(), "人工成本"));
        o.setDeleted(0);
        o.setNote(text(cmd.note(), "备注", 500));
        o.setCreatedBy(currentOperator());
        o.setCreatedAt(LocalDateTime.now());
        o.setUpdatedAt(o.getCreatedAt());

        for (int attempt = 0; attempt < 3; attempt++) {
            o.setOrderNo(nextOrderNo());
            try {
                orderMapper.insert(o);
                return detail(o.getId());
            } catch (DuplicateKeyException e) {
                // 单号撞车极小概率，重试一次即可；三次都撞说明环境异常，交给上层报错
                o.setId(null);
            }
        }
        throw new BizException(500, "生成加工单号失败，请重试");
    }

    /**
     * 状态推进。
     * <p>
     * 只允许状态机里定义的流转；到货/试戴/完成同时补日期，
     * 这样「本月完成量」「逾期单」都能按日期直接统计。
     */
    @Transactional
    public OrderView changeStatus(Long id, OrderStatusCommand cmd) {
        DentureOrder o = mustExist(id);
        String target = normalizeStatus(cmd == null ? null : cmd.status());
        String current = o.getStatus();
        Set<String> allowed = FLOW.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new BizException(400, "加工单当前是「" + statusLabel(current) + "」，不能直接改为「"
                    + statusLabel(target) + "」");
        }
        LocalDate today = LocalDate.now();
        switch (target) {
            case "ARRIVED":
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                break;
            case "TRIED":
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                o.setTryInDate(cmd.tryInDate() == null ? today : cmd.tryInDate());
                break;
            case "COMPLETED":
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                if (o.getCompletedDate() == null) {
                    o.setCompletedDate(today);
                }
                o.setAmount(o.getUnitPrice() == null ? BigDecimal.ZERO
                        : o.getUnitPrice().multiply(BigDecimal.valueOf(o.getQuantity() == null ? 1 : o.getQuantity()))
                        .setScale(2, RoundingMode.HALF_UP));
                break;
            default:
                break;
        }
        o.setStatus(target);
        if (cmd != null && trimToNull(cmd.note()) != null) {
            o.setNote(text(cmd.note(), "备注", 500));
        }
        o.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(o);
        return detail(o.getId());
    }

    /**
     * 推进技工生产节点（v41）。
     * <p>
     * 与 {@link #changeStatus} 的关系：status 是物流/交付状态（历史语义不改），
     * stage 是加工厂内的生产节点。两者必须同时反映现实，否则报表会自相矛盾，
     * 因此这里推进节点时同步把 status 推到对应的交付状态：
     * 回件 → ARRIVED、试戴 → TRIED、完成 → COMPLETED。
     * <p>
     * 「不可跳级」由 {@link #STAGE_FLOW} 保证：下单不能直接试戴，返工必须重新回件。
     */
    @Transactional
    public OrderView changeStage(Long id, StageCommand cmd) {
        DentureOrder o = mustExist(id);
        if (cmd == null || trimToNull(cmd.stage()) == null) {
            throw new BizException(400, "请选择要推进到的生产节点");
        }
        if ("CANCELLED".equals(o.getStatus())) {
            throw new BizException(400, "已取消的加工单不能推进生产节点");
        }
        String current = o.getStage() == null ? STAGE_ORDER_SENT : o.getStage();
        String target = normalizeStage(cmd.stage());
        Set<String> allowed = STAGE_FLOW.getOrDefault(current, Set.of());
        if (target.equals(current)) {
            throw new BizException(400, "加工单已处于「" + stageLabel(current) + "」节点");
        }
        if (!allowed.contains(target)) {
            throw new BizException(400, "生产节点必须按「下单 → 回件 → 试戴 → 完成」顺序推进，当前「"
                    + stageLabel(current) + "」不能直接改为「" + stageLabel(target) + "」");
        }
        LocalDate today = LocalDate.now();
        switch (target) {
            case STAGE_RETURNED -> {
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                // 回件即到货：物流状态还没走到 ARRIVED 的直接补齐，避免两个维度互相矛盾
                if (Set.of("ORDERED", "PROCESSING", "QC", "SHIPPING").contains(o.getStatus())) {
                    o.setStatus("ARRIVED");
                }
            }
            case STAGE_TRY_IN -> {
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                if (o.getTryInDate() == null) {
                    o.setTryInDate(today);
                }
                if (Set.of("ORDERED", "PROCESSING", "QC", "SHIPPING", "ARRIVED").contains(o.getStatus())) {
                    o.setStatus("TRIED");
                }
            }
            case STAGE_DONE -> {
                if (o.getCompletedDate() == null) {
                    o.setCompletedDate(today);
                }
                if (o.getReceivedDate() == null) {
                    o.setReceivedDate(today);
                }
                o.setStatus("COMPLETED");
            }
            default -> {
                // REWORK：仅记录节点，不改交付状态，等下次回件再推进
            }
        }
        o.setStage(target);
        if (cmd.slaDue() != null) {
            if (o.getOrderDate() != null && cmd.slaDue().isBefore(o.getOrderDate())) {
                throw new BizException(400, "SLA 交期不能早于下单日期");
            }
            o.setSlaDue(cmd.slaDue());
        }
        if (cmd.costMaterial() != null) {
            o.setCostMaterial(money(cmd.costMaterial(), "材料成本"));
        }
        if (cmd.costLabor() != null) {
            o.setCostLabor(money(cmd.costLabor(), "人工成本"));
        }
        if (trimToNull(cmd.note()) != null) {
            o.setNote(text(cmd.note(), "备注", 500));
        }
        o.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(o);
        return detail(o.getId());
    }

    /**
     * SLA 超期清单：已过 SLA 交期且尚未走完生产节点的单。
     * <p>
     * 无租户上下文时（定时任务）返回全部门店，由调用方按门店分组推送预警；
     * 有上下文时（接口）只返回当前门店，两侧共用同一份判定口径。
     */
    public List<OrderView> slaAlerts(LocalDate today) {
        LocalDate day = today == null ? LocalDate.now() : today;
        return toViews(orderMapper.selectList(new LambdaQueryWrapper<DentureOrder>()
                        .eq(DentureOrder::getDeleted, 0)
                        .ne(DentureOrder::getStatus, "CANCELLED")
                        .isNotNull(DentureOrder::getSlaDue)
                        .lt(DentureOrder::getSlaDue, day)
                        .orderByAsc(DentureOrder::getSlaDue))).stream()
                .filter(v -> !STAGE_DONE.equals(v.stage()))
                .toList();
    }

    @Transactional
    public void delete(Long id) {        DentureOrder o = mustExist(id);
        o.setDeleted(1);
        o.setUpdatedAt(LocalDateTime.now());
        orderMapper.updateById(o);
    }

    // ---------------------------------------------------------------- 加工厂

    public List<LabVendor> vendors() {
        return vendorMapper.selectList(new LambdaQueryWrapper<LabVendor>()
                .orderByAsc(LabVendor::getStatus).orderByAsc(LabVendor::getName));
    }

    @Transactional
    public LabVendor saveVendor(Long id, VendorCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少加工厂信息");
        }
        String name = requireText(cmd.name(), "加工厂名称", 64);
        LambdaQueryWrapper<LabVendor> dup = new LambdaQueryWrapper<LabVendor>()
                .eq(LabVendor::getName, name);
        if (id != null) {
            dup.ne(LabVendor::getId, id);
        }
        if (vendorMapper.selectCount(dup) > 0) {
            throw new BizException(400, "加工厂「" + name + "」已存在");
        }
        LabVendor v = id == null ? new LabVendor() : vendorMapper.selectById(id);
        if (v == null) {
            throw new BizException(404, "加工厂不存在");
        }
        if (id == null) {
            v.setTenantId(TenantContext.require());
            v.setStatus(1);
            v.setCreatedBy(currentOperator());
            v.setCreatedAt(LocalDateTime.now());
        }
        v.setName(name);
        v.setContact(text(cmd.contact(), "联系人", 32));
        v.setPhone(text(cmd.phone(), "电话", 32));
        v.setAddress(text(cmd.address(), "地址", 255));
        v.setCycleDays(cmd.cycleDays() == null ? 7 : Math.max(1, Math.min(365, cmd.cycleDays())));
        v.setRemark(text(cmd.remark(), "备注", 255));
        v.setUpdatedAt(LocalDateTime.now());
        if (id == null) {
            vendorMapper.insert(v);
        } else {
            vendorMapper.updateById(v);
        }
        return v;
    }

    @Transactional
    public void setVendorStatus(Long id, Integer status) {
        LabVendor v = vendorMapper.selectById(id);
        if (v == null) {
            throw new BizException(404, "加工厂不存在");
        }
        v.setStatus(status != null && status == 0 ? 0 : 1);
        v.setUpdatedAt(LocalDateTime.now());
        vendorMapper.updateById(v);
    }

    // ---------------------------------------------------------------- 预设

    /** 首次进入时按门店初始化内置预设；重复调用不会重写门店已有选项 */
    public List<DenturePreset> presets() {
        ensurePresets();
        return presetMapper.selectList(new LambdaQueryWrapper<DenturePreset>()
                .eq(DenturePreset::getStatus, 1)
                .orderByAsc(DenturePreset::getPresetType)
                .orderByAsc(DenturePreset::getSortNo));
    }

    private void ensurePresets() {
        List<DenturePreset> existing = presetMapper.selectList(new LambdaQueryWrapper<DenturePreset>());
        Set<String> keys = existing.stream()
                .map(p -> p.getPresetType() + "|" + p.getPresetValue())
                .collect(Collectors.toSet());
        Long tenantId = TenantContext.require();
        LocalDateTime now = LocalDateTime.now();
        for (String[] row : BUILTINS) {
            if (keys.contains(row[0] + "|" + row[1])) {
                continue;
            }
            DenturePreset p = new DenturePreset();
            p.setTenantId(tenantId);
            p.setPresetType(row[0]);
            p.setPresetValue(row[1]);
            p.setSortNo(BUILTINS.indexOf(row) + 1);
            p.setBuiltin(1);
            p.setStatus(1);
            p.setCreatedAt(now);
            p.setUpdatedAt(now);
            try {
                presetMapper.insert(p);
            } catch (DuplicateKeyException ignore) {
                // 并发进入页面时另一个请求已经插过，忽略即可
            }
        }
    }

    @Transactional
    public DenturePreset addPreset(PresetCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少预设内容");
        }
        String type = normalizePresetType(cmd.type());
        String value = requireText(cmd.value(), "预设值", 64);
        if ("LAB".equals(type)) {
            // 加工厂走独立表，预设里只保留历史兼容项，不再新增
            throw new BizException(400, "加工厂请在「加工厂管理」里维护");
        }
        if (presetMapper.selectCount(new LambdaQueryWrapper<DenturePreset>()
                .eq(DenturePreset::getPresetType, type).eq(DenturePreset::getPresetValue, value)) > 0) {
            throw new BizException(400, "该选项已存在");
        }
        DenturePreset p = new DenturePreset();
        p.setTenantId(TenantContext.require());
        p.setPresetType(type);
        p.setPresetValue(value);
        Integer max = presetMapper.selectList(new LambdaQueryWrapper<DenturePreset>()
                        .eq(DenturePreset::getPresetType, type)).stream()
                .map(x -> x.getSortNo() == null ? 0 : x.getSortNo())
                .max(Integer::compareTo).orElse(0);
        p.setSortNo(max + 1);
        p.setBuiltin(0);
        p.setStatus(1);
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(p.getCreatedAt());
        presetMapper.insert(p);
        return p;
    }

    @Transactional
    public void disablePreset(Long id) {
        DenturePreset p = presetMapper.selectById(id);
        if (p == null) {
            throw new BizException(404, "预设不存在");
        }
        if (p.getBuiltin() != null && p.getBuiltin() == 1) {
            throw new BizException(400, "内置预设不能删除，可在加工单里直接手填其他值");
        }
        p.setStatus(0);
        p.setUpdatedAt(LocalDateTime.now());
        presetMapper.updateById(p);
    }

    // ---------------------------------------------------------------- 内部工具

    private List<OrderView> toViews(List<DentureOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> patientIds = orders.stream().map(DentureOrder::getClinicPatientId)
                .distinct().collect(Collectors.toList());
        Map<Long, ClinicPatient> patients = patientMapper.selectBatchIds(patientIds).stream()
                .collect(Collectors.toMap(ClinicPatient::getId, Function.identity(), (a, b) -> a));
        LocalDate today = LocalDate.now();
        List<OrderView> out = new ArrayList<>(orders.size());
        for (DentureOrder o : orders) {
            ClinicPatient p = patients.get(o.getClinicPatientId());
            boolean overdue = ACTIVE.contains(o.getStatus()) && o.getExpectedDate() != null
                    && o.getExpectedDate().isBefore(today);
            BigDecimal material = o.getCostMaterial() == null ? BigDecimal.ZERO : o.getCostMaterial();
            BigDecimal labor = o.getCostLabor() == null ? BigDecimal.ZERO : o.getCostLabor();
            BigDecimal amount = o.getAmount() == null ? BigDecimal.ZERO : o.getAmount();
            BigDecimal margin = amount.subtract(material).subtract(labor).setScale(2, RoundingMode.HALF_UP);
            // SLA 超期只看「交期已过且还没走完生产节点」，已完成/已取消的单不再预警
            boolean slaOverdue = o.getSlaDue() != null && o.getSlaDue().isBefore(today)
                    && !STAGE_DONE.equals(o.getStage()) && !"CANCELLED".equals(o.getStatus())
                    && !"COMPLETED".equals(o.getStatus());
            out.add(new OrderView(o.getId(), o.getOrderNo(), o.getClinicPatientId(),
                    p == null ? null : p.getName(), p == null ? null : p.getChartNo(),
                    o.getProductType(), o.getToothCodes(), o.getShade(), o.getQuantity(),
                    o.getUnitPrice(), o.getAmount(), o.getVendorName(), o.getOrderDate(),
                    o.getExpectedDate(), o.getReceivedDate(), o.getTryInDate(), o.getCompletedDate(),
                    o.getStatus(), overdue, o.getNote(), o.getCreatedBy(),
                    o.getSlaDue(), o.getStage(), material, labor, margin, slaOverdue, o.getTenantId()));
        }
        return out;
    }

    private DentureOrder mustExist(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少加工单 ID");
        }
        DentureOrder o = orderMapper.selectById(id);
        if (o == null || (o.getDeleted() != null && o.getDeleted() == 1)) {
            throw new BizException(404, "加工单不存在或已删除");
        }
        return o;
    }

    private ClinicPatient requirePatient(Long patientId) {
        if (patientId == null) {
            throw new BizException(400, "请选择患者");
        }
        ClinicPatient p = patientMapper.selectById(patientId);
        if (p == null || (p.getDeleted() != null && p.getDeleted() == 1)) {
            throw new BizException(404, "患者档案不存在或已在回收站");
        }
        return p;
    }

    private static String nextOrderNo() {
        int rnd = (int) (Math.random() * 900 + 100);
        return "JG" + LocalDateTime.now().format(NO_FMT) + rnd;
    }

    private static String normalizeStatus(String raw) {
        String s = trimToNull(raw);
        String v = s == null ? null : s.toUpperCase(Locale.ROOT);
        if (v == null || !ORDER_STATUSES.contains(v)) {
            throw new BizException(400, "加工单状态不合法");
        }
        return v;
    }

    private static String normalizeStage(String raw) {
        String s = trimToNull(raw);
        String v = s == null ? null : s.toUpperCase(Locale.ROOT);
        if (v == null || !STAGE_FLOW.containsKey(v)) {
            throw new BizException(400, "生产节点只能是 ORDER_SENT / RETURNED / TRY_IN / REWORK / DONE");
        }
        return v;
    }

    private static String stageLabel(String stage) {
        return switch (stage == null ? "" : stage) {
            case STAGE_ORDER_SENT -> "已下单";
            case STAGE_RETURNED -> "已回件";
            case STAGE_TRY_IN -> "已试戴";
            case STAGE_REWORK -> "返工中";
            case STAGE_DONE -> "已完成";
            default -> "—";
        };
    }

    private static String normalizePresetType(String raw) {
        String t = trimToNull(raw);
        String v = t == null ? null : t.toUpperCase(Locale.ROOT);
        if (v == null || !PRESET_TYPES.contains(v)) {
            throw new BizException(400, "预设类型只支持 PRODUCT / SHADE / STAGE / LAB");
        }
        return v;
    }

    private static String statusLabel(String status) {
        switch (status == null ? "" : status) {
            case "ORDERED":
                return "已下单";
            case "PROCESSING":
                return "制作中";
            case "QC":
                return "质检中";
            case "SHIPPING":
                return "物流中";
            case "ARRIVED":
                return "已到货";
            case "TRIED":
                return "已试戴";
            case "COMPLETED":
                return "已完成";
            case "CANCELLED":
                return "已取消";
            default:
                return status == null ? "—" : status;
        }
    }

    private static String toothCodes(String raw) {
        String t = trimToNull(raw);
        if (t == null) {
            return null;
        }
        if (t.length() > 255) {
            throw new BizException(400, "牙位不能超过 255 字符");
        }
        String clean = t.replaceAll("\\s+", "");
        if (!clean.matches("^[0-9,，]+$")) {
            throw new BizException(400, "牙位只能是 FDI 编号，如 36,37");
        }
        return clean.replace('，', ',');
    }

    private static BigDecimal money(BigDecimal value, String label) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        if (v.signum() < 0) {
            throw new BizException(400, label + "不能为负数");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String requireText(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t == null) {
            throw new BizException(400, label + "不能为空");
        }
        if (t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private static String text(String value, String label, int maxLen) {
        String t = trimToNull(value);
        if (t != null && t.length() > maxLen) {
            throw new BizException(400, label + "不能超过 " + maxLen + " 字");
        }
        return t;
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String currentOperator() {
        try {
            return AuthContext.require().username();
        } catch (RuntimeException e) {
            return "system";
        }
    }
}
