package com.chiyu.infection;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.auth.AuthContext;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.DisinfectionRecord;
import com.chiyu.domain.Equipment;
import com.chiyu.domain.EquipmentMaintenance;
import com.chiyu.domain.MedicalWasteRecord;
import com.chiyu.dto.InfectionCommands.DisinfectionCommand;
import com.chiyu.dto.InfectionCommands.EquipmentCommand;
import com.chiyu.dto.InfectionCommands.MaintenanceCommand;
import com.chiyu.dto.InfectionCommands.MonitorCommand;
import com.chiyu.dto.InfectionCommands.WasteCommand;
import com.chiyu.repository.DisinfectionRecordMapper;
import com.chiyu.repository.EquipmentMaintenanceMapper;
import com.chiyu.repository.EquipmentMapper;
import com.chiyu.repository.MedicalWasteRecordMapper;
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
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 感控与设备：设备台账、维护、消毒灭菌、医疗废物。
 * <p>
 * 由「智齿云」对应模块改造。源系统把「灭菌完成」和「监测合格」混在一起，
 * 这里拆成两步：登记即 PENDING，判读后才 PASS/FAIL，FAIL 的批次会被统计出来，
 * 避免把未判读的器械当成可用。
 */
@Service
public class InfectionService {

    private static final Set<String> EQUIP_STATUS = Set.of("NORMAL", "REPAIR", "OFFLINE", "SCRAPPED");
    private static final Set<String> MAINT_TYPES = Set.of("MAINTENANCE", "REPAIR", "CALIBRATION");
    private static final Set<String> METHODS = Set.of("STEAM", "PLASMA", "CHEMICAL", "UV");
    private static final Set<String> MONITOR = Set.of("PENDING", "PASS", "FAIL");
    private static final Set<String> WASTE_CATS = Set.of("INFECTIOUS", "INJURIOUS", "PATHOLOGICAL",
            "PHARMACEUTICAL", "CHEMICAL");

    private static final int MAX_LIST = 300;
    private static final DateTimeFormatter BATCH_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final EquipmentMapper equipmentMapper;
    private final EquipmentMaintenanceMapper maintenanceMapper;
    private final DisinfectionRecordMapper disinfectionMapper;
    private final MedicalWasteRecordMapper wasteMapper;

    public InfectionService(EquipmentMapper equipmentMapper,
                            EquipmentMaintenanceMapper maintenanceMapper,
                            DisinfectionRecordMapper disinfectionMapper,
                            MedicalWasteRecordMapper wasteMapper) {
        this.equipmentMapper = equipmentMapper;
        this.maintenanceMapper = maintenanceMapper;
        this.disinfectionMapper = disinfectionMapper;
        this.wasteMapper = wasteMapper;
    }

    public record EquipmentView(Long id, String name, String category, String brand, String model,
                                String serialNo, String location, String owner,
                                LocalDate purchaseDate, LocalDate warrantyUntil, String status,
                                String remark, LocalDate nextDueDate, boolean warrantySoon,
                                boolean maintenanceDue) {
    }

    public record MaintenanceView(Long id, Long equipmentId, String equipmentName, String maintType,
                                  LocalDate doneDate, LocalDate nextDueDate, BigDecimal cost,
                                  String vendor, String content, String result, String operator) {
    }

    public record InfectionStats(long equipmentTotal, long maintenanceDue, long warrantyDue,
                                 long repairCount, long monthBatches, long monthFail,
                                 BigDecimal monthWasteKg) {
    }

    // ---------------------------------------------------------------- 设备台账

    public List<EquipmentView> equipmentList(String keyword, String status) {
        String statusValue = status == null ? null : normalize(EQUIP_STATUS, status, "设备状态");
        String kw = trimToNull(keyword);
        List<Equipment> rows = equipmentMapper.selectList(new LambdaQueryWrapper<Equipment>()
                .eq(Equipment::getDeleted, 0)
                .eq(statusValue != null, Equipment::getStatus, statusValue)
                .and(kw != null, q -> q.like(Equipment::getName, kw)
                        .or().like(Equipment::getModel, kw)
                        .or().like(Equipment::getSerialNo, kw))
                .orderByAsc(Equipment::getStatus)
                .orderByAsc(Equipment::getName)
                .last("LIMIT " + MAX_LIST));
        Map<Long, LocalDate> nextDue = latestNextDue();
        LocalDate today = LocalDate.now();
        List<EquipmentView> out = new ArrayList<>(rows.size());
        for (Equipment e : rows) {
            LocalDate due = nextDue.get(e.getId());
            out.add(new EquipmentView(e.getId(), e.getName(), e.getCategory(), e.getBrand(),
                    e.getModel(), e.getSerialNo(), e.getLocation(), e.getOwner(),
                    e.getPurchaseDate(), e.getWarrantyUntil(), e.getStatus(), e.getRemark(),
                    due, e.getWarrantyUntil() != null
                    && !e.getWarrantyUntil().isAfter(today.plusDays(30)),
                    due != null && !due.isAfter(today.plusDays(30))));
        }
        return out;
    }

    private Map<Long, LocalDate> latestNextDue() {
        List<EquipmentMaintenance> all = maintenanceMapper.selectList(
                new LambdaQueryWrapper<EquipmentMaintenance>()
                        .isNotNull(EquipmentMaintenance::getNextDueDate)
                        .orderByDesc(EquipmentMaintenance::getDoneDate));
        return all.stream().collect(Collectors.toMap(EquipmentMaintenance::getEquipmentId,
                EquipmentMaintenance::getNextDueDate, (a, b) -> a));
    }

    @Transactional
    public Equipment createEquipment(EquipmentCommand cmd) {
        Equipment e = new Equipment();
        e.setTenantId(TenantContext.require());
        apply(e, cmd);
        e.setStatus("NORMAL");
        e.setDeleted(0);
        e.setCreatedBy(currentOperator());
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(e.getCreatedAt());
        equipmentMapper.insert(e);
        return e;
    }

    @Transactional
    public Equipment updateEquipment(Long id, EquipmentCommand cmd) {
        Equipment e = mustEquipment(id);
        apply(e, cmd);
        e.setUpdatedAt(LocalDateTime.now());
        equipmentMapper.updateById(e);
        return e;
    }

    @Transactional
    public void setEquipmentStatus(Long id, String status) {
        Equipment e = mustEquipment(id);
        e.setStatus(normalize(EQUIP_STATUS, status, "设备状态"));
        e.setUpdatedAt(LocalDateTime.now());
        equipmentMapper.updateById(e);
    }

    @Transactional
    public void deleteEquipment(Long id) {
        Equipment e = mustEquipment(id);
        e.setDeleted(1);
        e.setUpdatedAt(LocalDateTime.now());
        equipmentMapper.updateById(e);
    }

    private void apply(Equipment e, EquipmentCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少设备信息");
        }
        e.setName(requireText(cmd.name(), "设备名称", 64));
        e.setCategory(text(cmd.category(), "设备分类", 32));
        e.setBrand(text(cmd.brand(), "品牌", 64));
        e.setModel(text(cmd.model(), "型号", 64));
        e.setSerialNo(text(cmd.serialNo(), "机身编号", 64));
        e.setLocation(text(cmd.location(), "存放位置", 64));
        e.setOwner(text(cmd.owner(), "责任人", 32));
        e.setPurchaseDate(cmd.purchaseDate());
        e.setWarrantyUntil(cmd.warrantyUntil());
        e.setRemark(text(cmd.remark(), "备注", 255));
    }

    // ---------------------------------------------------------------- 维护记录

    public List<MaintenanceView> maintenanceList(Long equipmentId) {
        List<EquipmentMaintenance> rows = maintenanceMapper.selectList(
                new LambdaQueryWrapper<EquipmentMaintenance>()
                        .eq(equipmentId != null, EquipmentMaintenance::getEquipmentId, equipmentId)
                        .orderByDesc(EquipmentMaintenance::getDoneDate)
                        .last("LIMIT " + MAX_LIST));
        Map<Long, String> names = equipmentNames(rows.stream()
                .map(EquipmentMaintenance::getEquipmentId).distinct().collect(Collectors.toList()));
        return rows.stream().map(m -> new MaintenanceView(m.getId(), m.getEquipmentId(),
                names.get(m.getEquipmentId()), m.getMaintType(), m.getDoneDate(), m.getNextDueDate(),
                m.getCost(), m.getVendor(), m.getContent(), m.getResult(), m.getOperator()))
                .collect(Collectors.toList());
    }

    @Transactional
    public MaintenanceView createMaintenance(MaintenanceCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少维护记录");
        }
        Equipment e = mustEquipment(cmd.equipmentId());
        String type = normalize(MAINT_TYPES, cmd.maintType(), "维护类型");
        LocalDate done = cmd.doneDate() == null ? LocalDate.now() : cmd.doneDate();
        if (cmd.nextDueDate() != null && cmd.nextDueDate().isBefore(done)) {
            throw new BizException(400, "下次到期不能早于本次维护日期");
        }
        BigDecimal cost = cmd.cost() == null ? BigDecimal.ZERO : cmd.cost();
        if (cost.signum() < 0) {
            throw new BizException(400, "费用不能为负数");
        }
        EquipmentMaintenance m = new EquipmentMaintenance();
        m.setTenantId(TenantContext.require());
        m.setEquipmentId(e.getId());
        m.setMaintType(type);
        m.setDoneDate(done);
        m.setNextDueDate(cmd.nextDueDate());
        m.setCost(cost.setScale(2, RoundingMode.HALF_UP));
        m.setVendor(text(cmd.vendor(), "服务商", 64));
        m.setContent(text(cmd.content(), "维护内容", 500));
        m.setResult("NG".equalsIgnoreCase(trimToNull(cmd.result())) ? "NG" : "OK");
        m.setOperator(trimToNull(cmd.operator()) != null ? cmd.operator().trim() : currentOperator());
        m.setCreatedAt(LocalDateTime.now());
        maintenanceMapper.insert(m);

        // 维修记录把设备置为维修中；修好（OK）后自动恢复为正常
        if ("REPAIR".equals(type)) {
            e.setStatus("OK".equals(m.getResult()) ? "NORMAL" : "REPAIR");
            e.setUpdatedAt(LocalDateTime.now());
            equipmentMapper.updateById(e);
        }
        return maintenanceList(e.getId()).get(0);
    }

    // ---------------------------------------------------------------- 消毒灭菌

    public List<DisinfectionRecord> disinfectionList(LocalDate from, LocalDate to, String monitor,
                                                     String method) {
        String monitorValue = monitor == null ? null : normalize(MONITOR, monitor, "监测结果");
        String methodValue = method == null ? null : normalize(METHODS, method, "灭菌方式");
        return disinfectionMapper.selectList(new LambdaQueryWrapper<DisinfectionRecord>()
                .ge(from != null, DisinfectionRecord::getStartedAt, from == null ? null : from.atStartOfDay())
                .lt(to != null, DisinfectionRecord::getStartedAt, to == null ? null : to.plusDays(1).atStartOfDay())
                .eq(monitorValue != null, DisinfectionRecord::getMonitorResult, monitorValue)
                .eq(methodValue != null, DisinfectionRecord::getMethod, methodValue)
                .orderByDesc(DisinfectionRecord::getStartedAt)
                .last("LIMIT " + MAX_LIST));
    }

    @Transactional
    public DisinfectionRecord createDisinfection(DisinfectionCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少消毒记录");
        }
        String method = normalize(METHODS, cmd.method(), "灭菌方式");
        LocalDateTime started = cmd.startedAt() == null ? LocalDateTime.now() : cmd.startedAt();
        if (cmd.endedAt() != null && cmd.endedAt().isBefore(started)) {
            throw new BizException(400, "结束时间不能早于开始时间");
        }
        int packs = cmd.packCount() == null ? 0 : cmd.packCount();
        if (packs < 0) {
            throw new BizException(400, "灭菌包数不能为负数");
        }
        DisinfectionRecord r = new DisinfectionRecord();
        r.setTenantId(TenantContext.require());
        r.setBatchNo(batchNo(cmd.batchNo()));
        r.setMethod(method);
        r.setEquipmentName(text(cmd.equipmentName(), "灭菌设备", 64));
        r.setStartedAt(started);
        r.setEndedAt(cmd.endedAt());
        r.setTemperature(cmd.temperature());
        r.setDurationMin(cmd.durationMin());
        r.setPackCount(packs);
        r.setMonitorResult("PENDING");
        r.setOperator(trimToNull(cmd.operator()) != null ? cmd.operator().trim() : currentOperator());
        r.setRemark(text(cmd.remark(), "备注", 255));
        r.setCreatedBy(currentOperator());
        r.setCreatedAt(LocalDateTime.now());
        try {
            disinfectionMapper.insert(r);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "批次号「" + r.getBatchNo() + "」已存在");
        }
        return r;
    }

    @Transactional
    public DisinfectionRecord judgeMonitor(Long id, MonitorCommand cmd) {
        DisinfectionRecord r = disinfectionMapper.selectById(id);
        if (r == null) {
            throw new BizException(404, "消毒记录不存在");
        }
        String result = normalize(MONITOR, cmd == null ? null : cmd.monitorResult(), "监测结果");
        if ("PENDING".equals(result)) {
            throw new BizException(400, "判读结果只能是 PASS 或 FAIL");
        }
        if (!"PENDING".equals(r.getMonitorResult())) {
            throw new BizException(400, "该批次已判读为「" + r.getMonitorResult() + "」，不能重复判读");
        }
        r.setMonitorResult(result);
        r.setReviewer(trimToNull(cmd.reviewer()) != null ? cmd.reviewer().trim() : currentOperator());
        if (trimToNull(cmd.remark()) != null) {
            r.setRemark(text(cmd.remark(), "备注", 255));
        }
        disinfectionMapper.updateById(r);
        return r;
    }

    private String batchNo(String given) {
        String g = trimToNull(given);
        if (g != null) {
            if (g.length() > 32) {
                throw new BizException(400, "批次号不能超过 32 字符");
            }
            return g;
        }
        return "XD" + LocalDate.now().format(BATCH_FMT)
                + String.format("%03d", (int) (Math.random() * 900 + 100));
    }

    // ---------------------------------------------------------------- 医疗废物

    public List<MedicalWasteRecord> wasteList(LocalDate from, LocalDate to, String category) {
        String cat = category == null ? null : normalize(WASTE_CATS, category, "医废类别");
        return wasteMapper.selectList(new LambdaQueryWrapper<MedicalWasteRecord>()
                .ge(from != null, MedicalWasteRecord::getRecordDate, from)
                .le(to != null, MedicalWasteRecord::getRecordDate, to)
                .eq(cat != null, MedicalWasteRecord::getCategory, cat)
                .orderByDesc(MedicalWasteRecord::getRecordDate)
                .last("LIMIT " + MAX_LIST));
    }

    @Transactional
    public MedicalWasteRecord createWaste(WasteCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少医废记录");
        }
        BigDecimal weight = cmd.weightKg() == null ? BigDecimal.ZERO : cmd.weightKg();
        if (weight.signum() < 0) {
            throw new BizException(400, "重量不能为负数");
        }
        MedicalWasteRecord w = new MedicalWasteRecord();
        w.setTenantId(TenantContext.require());
        w.setRecordDate(cmd.recordDate() == null ? LocalDate.now() : cmd.recordDate());
        w.setCategory(normalize(WASTE_CATS, cmd.category(), "医废类别"));
        w.setWeightKg(weight.setScale(2, RoundingMode.HALF_UP));
        w.setBagCount(cmd.bagCount() == null ? 0 : Math.max(0, cmd.bagCount()));
        w.setBoxCount(cmd.boxCount() == null ? 0 : Math.max(0, cmd.boxCount()));
        w.setHandoverPerson(text(cmd.handoverPerson(), "交接人", 32));
        w.setReceiverOrg(text(cmd.receiverOrg(), "回收单位", 64));
        w.setManifestNo(text(cmd.manifestNo(), "联单号", 64));
        w.setDisposalMethod(text(cmd.disposalMethod(), "处理方式", 32));
        w.setRemark(text(cmd.remark(), "备注", 255));
        w.setCreatedBy(currentOperator());
        w.setCreatedAt(LocalDateTime.now());
        wasteMapper.insert(w);
        return w;
    }

    @Transactional
    public void deleteWaste(Long id) {
        MedicalWasteRecord w = wasteMapper.selectById(id);
        if (w == null) {
            throw new BizException(404, "医废记录不存在");
        }
        wasteMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 统计

    public InfectionStats stats() {
        List<Equipment> equipment = equipmentMapper.selectList(new LambdaQueryWrapper<Equipment>()
                .eq(Equipment::getDeleted, 0));
        LocalDate today = LocalDate.now();
        LocalDate deadline = today.plusDays(30);
        Map<Long, LocalDate> nextDue = latestNextDue();
        long maintDue = nextDue.values().stream().filter(d -> !d.isAfter(deadline)).count();
        long warrantyDue = equipment.stream().filter(e -> e.getWarrantyUntil() != null
                && !e.getWarrantyUntil().isAfter(deadline)).count();
        long repair = equipment.stream().filter(e -> "REPAIR".equals(e.getStatus())).count();

        YearMonth month = YearMonth.now();
        List<DisinfectionRecord> batches = disinfectionMapper.selectList(
                new LambdaQueryWrapper<DisinfectionRecord>()
                        .ge(DisinfectionRecord::getStartedAt, month.atDay(1).atStartOfDay()));
        long fail = batches.stream().filter(r -> "FAIL".equals(r.getMonitorResult())).count();

        List<MedicalWasteRecord> wastes = wasteMapper.selectList(
                new LambdaQueryWrapper<MedicalWasteRecord>()
                        .ge(MedicalWasteRecord::getRecordDate, month.atDay(1)));
        BigDecimal wasteKg = wastes.stream()
                .map(w -> w.getWeightKg() == null ? BigDecimal.ZERO : w.getWeightKg())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new InfectionStats(equipment.size(), maintDue, warrantyDue, repair,
                batches.size(), fail, wasteKg);
    }

    // ---------------------------------------------------------------- 内部工具

    private Equipment mustEquipment(Long id) {
        if (id == null) {
            throw new BizException(400, "缺少设备 ID");
        }
        Equipment e = equipmentMapper.selectById(id);
        if (e == null || (e.getDeleted() != null && e.getDeleted() == 1)) {
            throw new BizException(404, "设备不存在或已删除");
        }
        return e;
    }

    private Map<Long, String> equipmentNames(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return equipmentMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Equipment::getId, Equipment::getName, (a, b) -> a));
    }

    private static String normalize(Set<String> allowed, String raw, String label) {
        String t = trimToNull(raw);
        String v = t == null ? null : t.toUpperCase(Locale.ROOT);
        if (v == null || !allowed.contains(v)) {
            throw new BizException(400, label + "不合法");
        }
        return v;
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
