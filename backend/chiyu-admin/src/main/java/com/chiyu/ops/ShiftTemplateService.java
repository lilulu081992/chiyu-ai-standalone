package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.Chair;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.ShiftTemplate;
import com.chiyu.dto.OpsCommands.ShiftTemplateCommand;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.DoctorShiftMapper;
import com.chiyu.repository.ShiftTemplateMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 周期性排班模板：把「每周固定的出诊安排」一次配置、批量生成班次。
 * <p>
 * 三条设计红线：
 * <ol>
 *   <li><b>只 INSERT，不 UPDATE</b>：目标日期已存在同一医生同一开始时间的班次时一律跳过。
 *       这条保证「停诊（OFF）不会被模板覆盖」，也保证重复应用模板不会改写人工调整过的班次；</li>
 *   <li><b>先预演后应用</b>：{@code dryRun=true} 只做计数不落库，前台确认条数后再真正写入；</li>
 *   <li><b>可追溯</b>：生成的班次写入 {@code template_id}，出问题可
 *       {@code DELETE FROM doctor_shift WHERE template_id=?} 精确回退。</li>
 * </ol>
 * 模板本身不是号源：参与号源判断的始终是 {@link DoctorShift}。
 */
@Service
public class ShiftTemplateService {

    private static final Set<Integer> SLOT_MINUTES = Set.of(15, 20, 30, 60);
    private static final Set<String> STATUSES = Set.of("NORMAL", "OFF");
    /** 单次最多生成 92 天（一个季度），防止误填区间把库写爆 */
    private static final int MAX_DAYS = 92;

    private final ShiftTemplateMapper templateMapper;
    private final DoctorShiftMapper shiftMapper;
    private final DoctorMapper doctorMapper;
    private final ChairService chairService;

    public ShiftTemplateService(ShiftTemplateMapper templateMapper, DoctorShiftMapper shiftMapper,
                                DoctorMapper doctorMapper, ChairService chairService) {
        this.templateMapper = templateMapper;
        this.shiftMapper = shiftMapper;
        this.doctorMapper = doctorMapper;
        this.chairService = chairService;
    }

    /** 批量生成结果；dryRun 时 created 是「将生成」，skipped 是「将跳过」 */
    public record ApplyResult(Long templateId, String from, String to, boolean dryRun,
                              int candidates, int created, int skipped, int offSkipped,
                              List<String> generatedDates) {
    }

    public List<ShiftTemplate> list(Long doctorId) {
        return templateMapper.selectList(new LambdaQueryWrapper<ShiftTemplate>()
                .eq(doctorId != null, ShiftTemplate::getDoctorId, doctorId)
                .orderByAsc(ShiftTemplate::getDoctorId)
                .orderByAsc(ShiftTemplate::getWeekday)
                .orderByAsc(ShiftTemplate::getStartTime));
    }

    @Transactional
    public ShiftTemplate save(ShiftTemplateCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少模板内容");
        }
        Doctor doctor = cmd.doctorId() == null ? null : doctorMapper.selectById(cmd.doctorId());
        if (doctor == null) {
            throw new BizException(404, "医生不存在，请先在「医生管理」里添加");
        }
        if (doctor.getStatus() != null && doctor.getStatus() != 1) {
            throw new BizException(400, "医生「" + doctor.getName() + "」已停用，不能设置排班模板");
        }
        if (cmd.weekday() == null || cmd.weekday() < 1 || cmd.weekday() > 7) {
            throw new BizException(400, "星期只能是 1（周一）到 7（周日）");
        }
        String start = OpsSupport.requireTime(cmd.startTime(), "开始时间");
        String end = cmd.endTime() == null ? null : OpsSupport.requireTime(cmd.endTime(), "结束时间");
        if (end != null && !LocalTime.parse(end).isAfter(LocalTime.parse(start))) {
            throw new BizException(400, "结束时间必须晚于开始时间");
        }
        int minutes = cmd.slotMinutes() == null ? 30 : cmd.slotMinutes();
        if (!SLOT_MINUTES.contains(minutes)) {
            throw new BizException(400, "号源粒度只能是 15/20/30/60 分钟");
        }
        String status = cmd.status() == null ? "NORMAL" : cmd.status();
        if (!STATUSES.contains(status)) {
            throw new BizException(400, "模板状态只能是 NORMAL 或 OFF");
        }
        if (cmd.effectiveFrom() != null && cmd.effectiveTo() != null
                && cmd.effectiveTo().isBefore(cmd.effectiveFrom())) {
            throw new BizException(400, "生效结束日期不能早于开始日期");
        }
        if (cmd.chairId() != null) {
            chairService.requireActive(cmd.chairId());
        }

        // 同一医生 × 星期 × 开始时间视为同一条模板：保存即更新，避免堆出重复模板
        ShiftTemplate template = cmd.id() != null ? templateMapper.selectById(cmd.id()) : null;
        if (cmd.id() != null && template == null) {
            throw new BizException(404, "排班模板不存在");
        }
        if (template == null) {
            template = templateMapper.selectOne(new LambdaQueryWrapper<ShiftTemplate>()
                    .eq(ShiftTemplate::getDoctorId, doctor.getId())
                    .eq(ShiftTemplate::getWeekday, cmd.weekday())
                    .eq(ShiftTemplate::getStartTime, start));
        }
        boolean create = template == null;
        if (create) {
            template = new ShiftTemplate();
            // 模板归属门店 = 医生归属门店（与 saveShift 同口径，支持连锁跨店排班）
            template.setTenantId(doctor.getTenantId());
            template.setCreatedAt(LocalDateTime.now());
        }
        template.setDoctorId(doctor.getId());
        template.setDoctorName(doctor.getName());
        template.setWeekday(cmd.weekday());
        template.setStartTime(start);
        template.setEndTime(end);
        template.setSlotMinutes(minutes);
        template.setChairId(cmd.chairId());
        template.setStatus(status);
        template.setEffectiveFrom(cmd.effectiveFrom());
        template.setEffectiveTo(cmd.effectiveTo());
        template.setRemark(OpsSupport.trimToNull(cmd.remark()));
        template.setCreatedBy(OpsSupport.operator());
        template.setUpdatedAt(LocalDateTime.now());
        try {
            if (create) {
                templateMapper.insert(template);
            } else {
                templateMapper.updateById(template);
            }
        } catch (DuplicateKeyException e) {
            throw new BizException(40921, "该医生在这一天的这个时段已有排班模板，请直接编辑原模板");
        }
        return template;
    }

    @Transactional
    public void delete(Long id) {
        ShiftTemplate template = templateMapper.selectById(id);
        if (template == null) {
            throw new BizException(404, "排班模板不存在");
        }
        templateMapper.deleteById(id);
    }

    /**
     * 批量生成班次。
     *
     * @param dryRun true 只预演计数、不落库；前端「预览冲突」用的就是这一档
     */
    @Transactional
    public ApplyResult apply(Long id, LocalDate from, LocalDate to, boolean dryRun) {
        ShiftTemplate template = id == null ? null : templateMapper.selectById(id);
        if (template == null) {
            throw new BizException(404, "排班模板不存在");
        }
        if (from == null || to == null) {
            throw new BizException(400, "请填写生成区间（开始与结束日期）");
        }
        if (to.isBefore(from)) {
            throw new BizException(400, "结束日期不能早于开始日期");
        }
        LocalDate start = from;
        LocalDate end = to;
        if (template.getEffectiveFrom() != null && start.isBefore(template.getEffectiveFrom())) {
            start = template.getEffectiveFrom();
        }
        if (template.getEffectiveTo() != null && end.isAfter(template.getEffectiveTo())) {
            end = template.getEffectiveTo();
        }
        if (end.isBefore(start)) {
            throw new BizException(400, "所选区间不在模板生效期内（生效期 "
                    + (template.getEffectiveFrom() == null ? "不限" : template.getEffectiveFrom())
                    + " ~ " + (template.getEffectiveTo() == null ? "不限" : template.getEffectiveTo()) + "）");
        }
        if (start.plusDays(MAX_DAYS).isBefore(end)) {
            throw new BizException(400, "单次最多生成 " + MAX_DAYS + " 天，请缩短区间后分批生成");
        }

        Chair chair = template.getChairId() == null ? null : chairService.requireActive(template.getChairId());
        List<String> dates = new ArrayList<>();
        int candidates = 0, created = 0, skipped = 0, offSkipped = 0;
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            if (day.getDayOfWeek().getValue() != template.getWeekday()) {
                continue;
            }
            candidates++;
            DoctorShift exists = shiftMapper.selectOne(new LambdaQueryWrapper<DoctorShift>()
                    .eq(DoctorShift::getDoctorId, template.getDoctorId())
                    .eq(DoctorShift::getShiftDate, day)
                    .eq(DoctorShift::getStartTime, template.getStartTime()));
            if (exists != null) {
                // 已存在就跳过：这一条同时覆盖「人工改过班次」与「停诊日」两种情况
                skipped++;
                if ("OFF".equals(exists.getStatus())) {
                    offSkipped++;
                }
                continue;
            }
            if (!dryRun) {
                DoctorShift shift = new DoctorShift();
                shift.setTenantId(template.getTenantId());
                shift.setDoctorId(template.getDoctorId());
                shift.setDoctorName(template.getDoctorName());
                shift.setShiftDate(day);
                shift.setStartTime(template.getStartTime());
                shift.setEndTime(template.getEndTime());
                shift.setSlotMinutes(template.getSlotMinutes());
                shift.setStatus(template.getStatus());
                shift.setReason(chair == null ? "模板批量生成" : "模板批量生成 · " + ChairService.label(chair));
                shift.setChairId(template.getChairId());
                shift.setTemplateId(template.getId());
                shift.setCreatedBy(OpsSupport.operator());
                shift.setCreatedAt(LocalDateTime.now());
                shift.setUpdatedAt(LocalDateTime.now());
                shiftMapper.insert(shift);
            }
            created++;
            dates.add(day.toString());
        }
        return new ApplyResult(template.getId(), start.toString(), end.toString(), dryRun,
                candidates, created, skipped, offSkipped, dates);
    }
}
