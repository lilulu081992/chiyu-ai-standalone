package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.denture.DentureService;
import com.chiyu.denture.DentureService.DentureStats;
import com.chiyu.denture.DentureService.OrderView;
import com.chiyu.domain.DenturePreset;
import com.chiyu.domain.LabVendor;
import com.chiyu.dto.DentureCommands.OrderCommand;
import com.chiyu.dto.DentureCommands.OrderStatusCommand;
import com.chiyu.dto.DentureCommands.PresetCommand;
import com.chiyu.dto.DentureCommands.StageCommand;
import com.chiyu.dto.DentureCommands.VendorCommand;
import com.chiyu.dto.DentureCommands.VendorStatusCommand;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** 技工加工 / 义齿追踪。 */
@Tag(name = "技工加工")
@RestController
@RequestMapping("/api/v1/clinic/denture")
public class DentureController {

    private final DentureService service;

    public DentureController(DentureService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/orders")
    public R<List<OrderView>> list(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long vendorId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(service.list(patientId, status, vendorId, keyword, from, to));
    }

    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/stats")
    public R<DentureStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/orders/{id}")
    public R<OrderView> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_CREATE", targetType = "DENTURE_ORDER")
    @PostMapping("/orders")
    public R<OrderView> create(@RequestBody OrderCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_STATUS", targetType = "DENTURE_ORDER", targetIdArg = 0)
    @PutMapping("/orders/{id}/status")
    public R<OrderView> changeStatus(@PathVariable Long id, @RequestBody OrderStatusCommand cmd) {
        return R.ok(service.changeStatus(id, cmd));
    }

    /**
     * 推进技工生产节点（v41）：下单 → 回件 → 试戴 → 完成，返工必须重新回件。
     * 与 {@code /status} 是两条线：status 是物流交付状态，stage 是加工厂生产节点。
     */
    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_STAGE", targetType = "DENTURE_ORDER", targetIdArg = 0)
    @PutMapping("/orders/{id}/stage")
    public R<OrderView> changeStage(@PathVariable Long id, @RequestBody StageCommand cmd) {
        return R.ok(service.changeStage(id, cmd));
    }

    /** SLA 超期清单：已过交期且未走完生产节点的单 */
    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/sla")
    public R<List<OrderView>> sla() {
        return R.ok(service.slaAlerts(null));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_DELETE", targetType = "DENTURE_ORDER", targetIdArg = 0)
    @DeleteMapping("/orders/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/vendors")
    public R<List<LabVendor>> vendors() {
        return R.ok(service.vendors());
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_VENDOR", targetType = "LAB_VENDOR")
    @PostMapping("/vendors")
    public R<LabVendor> createVendor(@RequestBody VendorCommand cmd) {
        return R.ok(service.saveVendor(null, cmd));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_VENDOR_UPDATE", targetType = "LAB_VENDOR", targetIdArg = 0)
    @PutMapping("/vendors/{id}")
    public R<LabVendor> updateVendor(@PathVariable Long id, @RequestBody VendorCommand cmd) {
        return R.ok(service.saveVendor(id, cmd));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_VENDOR_STATUS", targetType = "LAB_VENDOR", targetIdArg = 0)
    @PutMapping("/vendors/{id}/status")
    public R<Void> vendorStatus(@PathVariable Long id, @RequestBody VendorStatusCommand cmd) {
        service.setVendorStatus(id, cmd == null ? null : cmd.status());
        return R.ok();
    }

    @RequiresPerm(Perm.DENTURE_VIEW)
    @GetMapping("/presets")
    public R<List<DenturePreset>> presets() {
        return R.ok(service.presets());
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_PRESET", targetType = "DENTURE_PRESET")
    @PostMapping("/presets")
    public R<DenturePreset> addPreset(@RequestBody PresetCommand cmd) {
        return R.ok(service.addPreset(cmd));
    }

    @RequiresPerm(Perm.DENTURE_MANAGE)
    @Audited(action = "CLINIC_DENTURE_PRESET_DISABLE", targetType = "DENTURE_PRESET", targetIdArg = 0)
    @DeleteMapping("/presets/{id}")
    public R<Void> disablePreset(@PathVariable Long id) {
        service.disablePreset(id);
        return R.ok();
    }
}
