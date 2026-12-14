package com.chiyu.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.DoctorShift;
import com.chiyu.domain.Appointment;
import com.chiyu.dto.OpsCommands.DoctorCommand;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.DoctorShiftMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 医生档案维护（门店内）。
 * <p>
 * 为什么需要它：v7 的排班页只让前台手填医生 ID，一旦填错就报"医生不存在或已停用"，
 * 而后台没有任何录入医生的入口，等于医生数据只能靠 SQL 种进来。
 * <p>
 * 门店隔离由 {@code TenantLineInnerInterceptor} 自动追加 {@code tenant_id = ?} 保证，
 * doctor 不在 GLOBAL_TABLES 里，这里不需要（也不应该）再手写租户条件。
 * <p>
 * 停用与删除的差别很重要：医生可能已排班、已产生预约与业绩，
 * 删掉会让历史预约的 doctor_id 变成悬空指针，所以默认只停用；
 * 只有在完全没有排班与预约引用时才允许物理删除。
 */
@Service
public class DoctorAdminService {

    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9_-]{1,20}$");
    private static final Pattern SLOT = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Set<String> ACTIVE_APPOINTMENT = Set.of("CONFIRMED", "ARRIVED");

    private final DoctorMapper doctorMapper;
    private final DoctorShiftMapper shiftMapper;
    private final AppointmentMapper appointmentMapper;

    public DoctorAdminService(DoctorMapper doctorMapper, DoctorShiftMapper shiftMapper,
                              AppointmentMapper appointmentMapper) {
        this.doctorMapper = doctorMapper;
        this.shiftMapper = shiftMapper;
        this.appointmentMapper = appointmentMapper;
    }

    /**
     * 门店内医生列表。默认含停用（前台要能看到"已停用"并选择恢复）。
     *
     * @param keyword 按编号或姓名模糊匹配，可空
     * @param status  1 在职 / 0 停用 / null 全部
     */
    public List<Doctor> list(String keyword, Integer status) {
        String kw = OpsSupport.trimToNull(keyword);
        return doctorMapper.selectList(new LambdaQueryWrapper<Doctor>()
                .eq(status != null, Doctor::getStatus, status)
                .and(kw != null, w -> w.like(Doctor::getCode, kw).or().like(Doctor::getName, kw))
                .orderByAsc(Doctor::getCode, Doctor::getId));
    }

    @Transactional
    public Doctor create(DoctorCommand cmd) {
        Doctor doctor = new Doctor();
        doctor.setTenantId(OpsSupport.tenant());
        doctor.setCode(uniqueCode(OpsSupport.trimToNull(cmd.code()), null));
        applyFields(doctor, cmd);
        doctor.setStatus(cmd.status() == null ? 1 : requireStatus(cmd.status()));
        doctorMapper.insert(doctor);
        return doctor;
    }

    @Transactional
    public Doctor update(Long id, DoctorCommand cmd) {
        Doctor doctor = must(id);
        String code = OpsSupport.trimToNull(cmd.code());
        // 编号留空视为"不改"，避免编辑表单没带 code 时被打成 null 撞唯一索引
        if (code != null && !code.equals(doctor.getCode())) {
            doctor.setCode(uniqueCode(code, id));
        }
        applyFields(doctor, cmd);
        if (cmd.status() != null) {
            Integer target = requireStatus(cmd.status());
            if (target == 0 && !Integer.valueOf(0).equals(doctor.getStatus())) {
                assertNoPendingWork(id, "停用");
            }
            doctor.setStatus(target);
        }
        doctorMapper.updateById(doctor);
        return doctor;
    }

    /** 启用 / 停用。停用前必须确认没有未来排班与未完成预约，否则前台会约到"已停用"的医生。 */
    @Transactional
    public Doctor setStatus(Long id, Integer status) {
        Doctor doctor = must(id);
        Integer target = requireStatus(status);
        if (target == 0) {
            assertNoPendingWork(id, "停用");
        }
        doctor.setStatus(target);
        doctorMapper.updateById(doctor);
        return doctor;
    }

    /**
     * 物理删除。有任何排班或预约引用就拒绝 —— 历史单据必须留得住医生名字。
     * 只想让医生不可约请用 setStatus(0)。
     */
    @Transactional
    public void delete(Long id) {
        Doctor doctor = must(id);
        long shifts = shiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, id));
        long appts = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getDoctorId, id));
        if (shifts > 0 || appts > 0) {
            throw new BizException(40914,
                    "医生「" + doctor.getName() + "」已有 " + shifts + " 条排班、" + appts
                            + " 条预约，不能删除；请改用停用");
        }
        doctorMapper.deleteById(id);
    }

    private Doctor must(Long id) {
        Doctor doctor = id == null ? null : doctorMapper.selectById(id);
        if (doctor == null) {
            throw new BizException(40401, "医生不存在");
        }
        return doctor;
    }

    private void applyFields(Doctor doctor, DoctorCommand cmd) {
        doctor.setName(OpsSupport.requireText(cmd.name(), "医生姓名", 64));
        doctor.setTitle(OpsSupport.trimToNull(cmd.title()));
        if (doctor.getTitle() != null && doctor.getTitle().length() > 64) {
            throw new BizException(400, "职称不能超过 64 字");
        }
        doctor.setSpecialty(OpsSupport.trimToNull(cmd.specialty()));
        if (doctor.getSpecialty() != null && doctor.getSpecialty().length() > 255) {
            throw new BizException(400, "擅长领域不能超过 255 字");
        }
        doctor.setScheduleDays(normalizeDays(cmd.scheduleDays()));
        doctor.setScheduleSlots(normalizeSlots(cmd.scheduleSlots()));
    }

    /** 出诊星期：只收 1..7，去重升序，输出 "1,2,3"。 */
    private String normalizeDays(String raw) {
        String text = OpsSupport.trimToNull(raw);
        if (text == null) {
            return null;
        }
        List<Integer> days = new ArrayList<>();
        for (String part : text.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            int d;
            try {
                d = Integer.parseInt(t);
            } catch (NumberFormatException e) {
                throw new BizException(400, "出诊星期只能是 1-7（1=周一）");
            }
            if (d < 1 || d > 7) {
                throw new BizException(400, "出诊星期只能是 1-7（1=周一）");
            }
            if (!days.contains(d)) {
                days.add(d);
            }
        }
        if (days.isEmpty()) {
            return null;
        }
        days.sort(Integer::compareTo);
        return days.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse(null);
    }

    /** 时段池：只收 HH:mm，去重升序。 */
    private String normalizeSlots(String raw) {
        String text = OpsSupport.trimToNull(raw);
        if (text == null) {
            return null;
        }
        Set<String> slots = new LinkedHashSet<>();
        for (String part : text.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (!SLOT.matcher(t).matches()) {
                throw new BizException(400, "时段格式应为 HH:mm，如 09:00,14:00");
            }
            slots.add(t);
        }
        if (slots.isEmpty()) {
            return null;
        }
        List<String> sorted = new ArrayList<>(slots);
        sorted.sort(String::compareTo);
        return Arrays.stream(sorted.toArray(new String[0])).reduce((a, b) -> a + "," + b).orElse(null);
    }

    private Integer requireStatus(Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(400, "状态只能是 1（在职）或 0（停用）");
        }
        return status;
    }

    /**
     * 编号唯一（门店内）。留空时自动生成 D001、D002……，取现有最大序号 +1，
     * 断号不复用 —— 复用人已离职的编号会让历史排班指向"另一个人"。
     */
    private String uniqueCode(String wanted, Long selfId) {
        List<Doctor> existing = doctorMapper.selectList(new LambdaQueryWrapper<Doctor>()
                .select(Doctor::getId, Doctor::getCode));
        if (wanted == null) {
            int max = 0;
            for (Doctor d : existing) {
                Matcher m = Pattern.compile("^D(\\d+)$").matcher(d.getCode() == null ? "" : d.getCode());
                if (m.matches()) {
                    try {
                        max = Math.max(max, Integer.parseInt(m.group(1)));
                    } catch (NumberFormatException ignore) {
                        // 编号可能被人改成超长数字，忽略即可，不影响生成
                    }
                }
            }
            return String.format("D%03d", max + 1);
        }
        if (!CODE.matcher(wanted).matches()) {
            throw new BizException(400, "医生编号只能用字母、数字、下划线或短横线，最多 20 位");
        }
        for (Doctor d : existing) {
            if (wanted.equalsIgnoreCase(d.getCode()) && !d.getId().equals(selfId)) {
                throw new BizException(40915, "医生编号 " + wanted + " 已存在，请换一个");
            }
        }
        return wanted;
    }

    /** 停用前的守卫：明天及以后的排班、今天及以后未完成的预约，都会让停用变成"约了却没人"的坑。 */
    private void assertNoPendingWork(Long doctorId, String action) {
        LocalDate today = LocalDate.now();
        long shifts = shiftMapper.selectCount(new LambdaQueryWrapper<DoctorShift>()
                .eq(DoctorShift::getDoctorId, doctorId)
                .ge(DoctorShift::getShiftDate, today));
        if (shifts > 0) {
            throw new BizException(40916, "该医生还有 " + shifts + " 条今日及以后的排班，请先处理排班再" + action);
        }
        long appts = appointmentMapper.selectCount(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getDoctorId, doctorId)
                .ge(Appointment::getAppointDate, today)
                .in(Appointment::getStatus, ACTIVE_APPOINTMENT));
        if (appts > 0) {
            throw new BizException(40916, "该医生还有 " + appts + " 条未完成的预约，请先改约或取消再" + action);
        }
    }
}
