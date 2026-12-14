package com.chiyu.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.appointment.AppointmentService;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.BizException;
import com.chiyu.common.R;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.Patient;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.BookCommand;
import com.chiyu.dto.PatientRequests;
import com.chiyu.dto.PatientViews;
import com.chiyu.patient.PatientAuthSupport;
import com.chiyu.patient.PatientService;
import com.chiyu.patient.PatientStoreGuard;
import com.chiyu.repository.AppointmentMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * 患者自助预约：下单、查看自己的预约、取消。
 * <p>
 * 归属校验是这组接口的核心：appointment.patient_id 必须与令牌里的患者一致，
 * 否则任何患者都能拿别人的预约 ID 去取消。
 */
@Tag(name = "患者端-预约", description = "自助预约、我的预约、取消")
@RestController
@RequestMapping("/api/v1/public/patient/appointments")
public class PatientAppointmentController {

    private static final Logger log = LoggerFactory.getLogger(PatientAppointmentController.class);

    private final AppointmentService appointmentService;
    private final AppointmentMapper appointmentMapper;
    private final CatalogService catalogService;
    private final PatientService patientService;
    private final PatientAuthSupport authSupport;
    private final PatientStoreGuard storeGuard;

    public PatientAppointmentController(AppointmentService appointmentService,
                                        AppointmentMapper appointmentMapper,
                                        CatalogService catalogService,
                                        PatientService patientService,
                                        PatientAuthSupport authSupport,
                                        PatientStoreGuard storeGuard) {
        this.appointmentService = appointmentService;
        this.appointmentMapper = appointmentMapper;
        this.catalogService = catalogService;
        this.patientService = patientService;
        this.authSupport = authSupport;
        this.storeGuard = storeGuard;
    }

    @Operation(summary = "提交预约", description = "需要已绑定手机号；重复提交按患者+号源幂等")
    @PostMapping
    public R<PatientViews.Appointment> book(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody(required = false) PatientRequests.Book req) {
        Long patientId = authSupport.requirePatientId(authorization);
        if (req == null) {
            throw new BizException("预约信息不能为空");
        }
        Patient patient = patientService.require(patientId);
        if (patient.getPhoneMasked() == null || patient.getPhoneMasked().isBlank()) {
            throw new BizException(40109, "请先绑定手机号再预约");
        }

        String name = req.patientName() == null || req.patientName().isBlank()
                ? (patient.getNickname() == null ? "微信用户" : patient.getNickname())
                : req.patientName().trim();

        return storeGuard.call(req.storeId(), () -> {
            Appointment appt = appointmentService.bookForPatient(patientId, new BookCommand(
                    null, req.doctorId(), req.serviceItemId(), req.date(), req.time(),
                    name, patient.getPhoneMasked(), BookCommand.SOURCE_MINIAPP));
            return R.ok(toView(appt));
        });
    }

    @Operation(summary = "我的预约", description = "按就诊日期倒序，最多 50 条")
    @GetMapping
    public R<List<PatientViews.Appointment>> list(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long patientId = authSupport.requirePatientId(authorization);
        // 患者是跨门店身份，先清上下文再按 patient_id 精确查询；
        // 结果集本身只属于该患者，不存在跨患者串数据
        TenantContext.clear();
        List<Appointment> rows = appointmentMapper.selectList(new LambdaQueryWrapper<Appointment>()
                .eq(Appointment::getPatientId, patientId)
                .orderByDesc(Appointment::getAppointDate)
                .orderByDesc(Appointment::getAppointTime)
                .last("LIMIT 50"));
        return R.ok(rows.stream().map(this::toView).toList());
    }

    @Operation(summary = "取消预约", description = "只能取消自己的预约，取消后号源释放")
    @PostMapping("/{id}/cancel")
    public R<String> cancel(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable Long id) {
        Long patientId = authSupport.requirePatientId(authorization);
        TenantContext.clear();
        Appointment appt = appointmentMapper.selectById(id);
        if (appt == null) {
            throw new BizException(404, "预约不存在");
        }
        return storeGuard.call(appt.getTenantId(), () -> {
            appointmentService.cancelForPatient(patientId, id);
            return R.ok("已取消");
        });
    }

    private PatientViews.Appointment toView(Appointment a) {
        String storeName = null;
        String doctorName = null;
        String serviceName = null;
        try {
            Names names = storeGuard.call(a.getTenantId(), () -> {
                Tenant store = catalogService.currentStore();
                Doctor doctor = a.getDoctorId() == null ? null : catalogService.doctorById(a.getDoctorId());
                String svc = null;
                if (a.getServiceItemId() != null) {
                    svc = catalogService.listServices().stream()
                            .filter(s -> Objects.equals(s.getId(), a.getServiceItemId()))
                            .map(ServiceItem::getName)
                            .findFirst().orElse(null);
                }
                return new Names(store.getName(),
                        doctor == null ? null : doctor.getName(), svc);
            });
            storeName = names.store();
            doctorName = names.doctor();
            serviceName = names.service();
        } catch (RuntimeException e) {
            log.warn("预约 {} 关联门店信息读取失败：{}", a.getId(), e.getMessage());
        }
        return new PatientViews.Appointment(a.getId(), a.getTenantId(), storeName, doctorName,
                serviceName, a.getAppointDate(), a.getAppointTime(), a.getStatus(), a.getCreatedAt());
    }

    private record Names(String store, String doctor, String service) {
    }
}
