package com.chiyu.catalog;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.repository.AppointmentMapper;
import com.chiyu.repository.DoctorMapper;
import com.chiyu.repository.ServiceItemMapper;
import com.chiyu.repository.TenantMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 结构化查询服务：价格、医生、排班、门店信息。
 * <p>
 * 这是"不让大模型编造"的执行机构。所有对外说出的数字与名称都出自这里，
 * 对话引擎只负责把结果组织成口语。
 */
@Service
public class CatalogService {

    private final ServiceItemMapper serviceItemMapper;
    private final DoctorMapper doctorMapper;
    private final AppointmentMapper appointmentMapper;
    private final TenantMapper tenantMapper;

    public CatalogService(ServiceItemMapper serviceItemMapper,
                          DoctorMapper doctorMapper,
                          AppointmentMapper appointmentMapper,
                          TenantMapper tenantMapper) {
        this.serviceItemMapper = serviceItemMapper;
        this.doctorMapper = doctorMapper;
        this.appointmentMapper = appointmentMapper;
        this.tenantMapper = tenantMapper;
    }

    /**
     * 当前门店。必须按租户上下文精确取，不能"取第一条"——
     * v3 引入多商户后，tenant 表是全局表不受租户插件过滤，
     * 取第一条会拿到别人的门店，进而把呼叫转移开错号码。
     */
    public Tenant currentStore() {
        Long tenantId = TenantContext.require();
        Tenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) {
            throw new BizException(40401, "门店不存在或已停用");
        }
        return tenant;
    }

    public List<ServiceItem> listServices() {
        return serviceItemMapper.selectList(
                new LambdaQueryWrapper<ServiceItem>().eq(ServiceItem::getStatus, 1));
    }

    public List<Doctor> listDoctors() {
        return doctorMapper.selectList(
                new LambdaQueryWrapper<Doctor>().eq(Doctor::getStatus, 1));
    }

    /**
     * 按口语匹配项目。匹配名称、分类、别名三者之一。
     * 匹配不到时返回 empty —— 调用方必须走"转前台确认"，绝不猜。
     */
    public Optional<ServiceItem> matchService(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        for (ServiceItem item : listServices()) {
            if (text.contains(item.getName())) {
                return Optional.of(item);
            }
            if (item.getCategory() != null && text.contains(item.getCategory())) {
                return Optional.of(item);
            }
            if (item.getAlias() != null) {
                for (String alias : item.getAlias().split(",")) {
                    String a = alias.trim();
                    if (!a.isEmpty() && text.contains(a)) {
                        return Optional.of(item);
                    }
                }
            }
        }
        return Optional.empty();
    }

    public Doctor doctorById(Long id) {
        return id == null ? null : doctorMapper.selectById(id);
    }

    /**
     * 某医生某天的可约时段 = 排班时段 − 已被占用的时段。
     * v2 本地计算，不查 HIS。
     */
    public List<String> availableSlots(Doctor doctor, LocalDate date) {
        if (doctor == null || date == null || !worksOn(doctor, date)) {
            return List.of();
        }
        if (doctor.getScheduleSlots() == null || doctor.getScheduleSlots().isBlank()) {
            return List.of();
        }
        List<String> all = new ArrayList<>();
        Arrays.stream(doctor.getScheduleSlots().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(all::add);

        List<Appointment> booked = appointmentMapper.selectList(
                new LambdaQueryWrapper<Appointment>()
                        .eq(Appointment::getDoctorId, doctor.getId())
                        .eq(Appointment::getAppointDate, date)
                        .eq(Appointment::getStatus, "CONFIRMED"));

        List<String> taken = booked.stream().map(Appointment::getAppointTime).toList();
        return all.stream().filter(s -> !taken.contains(s)).toList();
    }

    /** 该医生当天是否出诊 */
    public boolean worksOn(Doctor doctor, LocalDate date) {
        if (doctor.getScheduleDays() == null || doctor.getScheduleDays().isBlank()) {
            return true;
        }
        int iso = date.getDayOfWeek().getValue();
        return Arrays.stream(doctor.getScheduleDays().split(","))
                .map(String::trim)
                .anyMatch(d -> d.equals(String.valueOf(iso)));
    }

    /** 按项目推荐医生：擅长领域命中优先，否则取第一位 */
    public Doctor pickDoctorFor(ServiceItem item) {
        List<Doctor> doctors = listDoctors();
        if (doctors.isEmpty()) {
            return null;
        }
        if (item == null) {
            return doctors.get(0);
        }
        return doctors.stream()
                .filter(d -> d.getSpecialty() != null && item.getCategory() != null
                        && d.getSpecialty().contains(item.getCategory()))
                .findFirst()
                .orElse(doctors.get(0));
    }

    /** 该时段是否仍然可约（下单前的最终校验） */
    public boolean slotFree(Long doctorId, LocalDate date, String time) {
        Doctor doctor = doctorById(doctorId);
        return availableSlots(doctor, date).contains(time);
    }
}
