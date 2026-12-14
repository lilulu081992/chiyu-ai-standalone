package com.chiyu.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.appointment.AppointmentService;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.R;
import com.chiyu.domain.Appointment;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.dto.StaffAppointmentView;
import com.chiyu.repository.AppointmentMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 预约接口。
 * <p>
 * v2 的预约落在本系统库中，靠通知推给前台，因此这里同时提供"补推"入口：
 * {@code notified=0} 的预约需要人工补推，这是服务交付闭环的关键一环。
 * <p>
 * v5 增加 {@code /board}：小程序员工工作台专用，返回带名称的看板行；
 * 原来的列表接口保持不变，管理后台无需改动。
 */
@Tag(name = "预约", description = "预约查询、取消与补推前台")
@RestController
@RequestMapping("/api/v1/appointments")
public class AppointmentController {

    private final AppointmentMapper appointmentMapper;
    private final AppointmentService appointmentService;
    private final CatalogService catalogService;

    public AppointmentController(AppointmentMapper appointmentMapper,
                                 AppointmentService appointmentService,
                                 CatalogService catalogService) {
        this.appointmentMapper = appointmentMapper;
        this.appointmentService = appointmentService;
        this.catalogService = catalogService;
    }

    @Operation(summary = "按日期查询预约", description = "不传日期则返回最近 50 条")
    @GetMapping
    public R<List<Appointment>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(appointmentMapper.selectList(buildQuery(date)));
    }

    @Operation(summary = "员工预约看板", description = "带医生与项目名称，供小程序工作台使用")
    @GetMapping("/board")
    public R<List<StaffAppointmentView>> board(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        List<Appointment> rows = appointmentMapper.selectList(buildQuery(date));

        Map<Long, String> doctorNames = catalogService.listDoctors().stream()
                .collect(Collectors.toMap(Doctor::getId, Doctor::getName, (a, b) -> a));
        Map<Long, String> serviceNames = catalogService.listServices().stream()
                .collect(Collectors.toMap(ServiceItem::getId, ServiceItem::getName, (a, b) -> a));

        return R.ok(rows.stream()
                .map(row -> new StaffAppointmentView(
                        row.getId(),
                        row.getPatientName(),
                        row.getPatientPhoneMasked(),
                        row.getDoctorId(),
                        nameOf(doctorNames, row.getDoctorId()),
                        row.getServiceItemId(),
                        nameOf(serviceNames, row.getServiceItemId()),
                        row.getAppointDate(),
                        row.getAppointTime(),
                        row.getStatus(),
                        row.getNotified()))
                .toList());
    }

    @Operation(summary = "取消预约", description = "释放号源")
    @PostMapping("/{id}/cancel")
    public R<String> cancel(@PathVariable Long id) {
        appointmentService.cancel(id);
        return R.ok("已取消");
    }

    private LambdaQueryWrapper<Appointment> buildQuery(LocalDate date) {
        LambdaQueryWrapper<Appointment> query = new LambdaQueryWrapper<>();
        if (date != null) {
            query.eq(Appointment::getAppointDate, date);
        }
        query.orderByDesc(Appointment::getCreatedAt).last("LIMIT 50");
        return query;
    }

    private String nameOf(Map<Long, String> names, Long id) {
        return id == null ? null : names.get(id);
    }
}
