package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.DisinfectionRecord;
import com.chiyu.domain.Equipment;
import com.chiyu.domain.MedicalWasteRecord;
import com.chiyu.dto.InfectionCommands.DisinfectionCommand;
import com.chiyu.dto.InfectionCommands.EquipmentCommand;
import com.chiyu.dto.InfectionCommands.EquipmentStatusCommand;
import com.chiyu.dto.InfectionCommands.MaintenanceCommand;
import com.chiyu.dto.InfectionCommands.MonitorCommand;
import com.chiyu.dto.InfectionCommands.WasteCommand;
import com.chiyu.infection.InfectionService;
import com.chiyu.infection.InfectionService.EquipmentView;
import com.chiyu.infection.InfectionService.InfectionStats;
import com.chiyu.infection.InfectionService.MaintenanceView;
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

/** 感控与设备：设备台账、维护、消毒灭菌、医疗废物。 */
@Tag(name = "感控与设备")
@RestController
@RequestMapping("/api/v1/clinic/infection")
public class InfectionController {

    private final InfectionService service;

    public InfectionController(InfectionService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.INFECTION_VIEW)
    @GetMapping("/stats")
    public R<InfectionStats> stats() {
        return R.ok(service.stats());
    }

    @RequiresPerm(Perm.INFECTION_VIEW)
    @GetMapping("/equipment")
    public R<List<EquipmentView>> equipment(@RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String status) {
        return R.ok(service.equipmentList(keyword, status));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_EQUIPMENT_CREATE", targetType = "EQUIPMENT")
    @PostMapping("/equipment")
    public R<Equipment> createEquipment(@RequestBody EquipmentCommand cmd) {
        return R.ok(service.createEquipment(cmd));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_EQUIPMENT_UPDATE", targetType = "EQUIPMENT", targetIdArg = 0)
    @PutMapping("/equipment/{id}")
    public R<Equipment> updateEquipment(@PathVariable Long id, @RequestBody EquipmentCommand cmd) {
        return R.ok(service.updateEquipment(id, cmd));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_EQUIPMENT_STATUS", targetType = "EQUIPMENT", targetIdArg = 0)
    @PutMapping("/equipment/{id}/status")
    public R<Void> equipmentStatus(@PathVariable Long id, @RequestBody EquipmentStatusCommand cmd) {
        service.setEquipmentStatus(id, cmd == null ? null : cmd.status());
        return R.ok();
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_EQUIPMENT_DELETE", targetType = "EQUIPMENT", targetIdArg = 0)
    @DeleteMapping("/equipment/{id}")
    public R<Void> deleteEquipment(@PathVariable Long id) {
        service.deleteEquipment(id);
        return R.ok();
    }

    @RequiresPerm(Perm.INFECTION_VIEW)
    @GetMapping("/maintenance")
    public R<List<MaintenanceView>> maintenance(@RequestParam(required = false) Long equipmentId) {
        return R.ok(service.maintenanceList(equipmentId));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_EQUIPMENT_MAINTENANCE", targetType = "EQUIPMENT")
    @PostMapping("/maintenance")
    public R<MaintenanceView> createMaintenance(@RequestBody MaintenanceCommand cmd) {
        return R.ok(service.createMaintenance(cmd));
    }

    @RequiresPerm(Perm.INFECTION_VIEW)
    @GetMapping("/disinfection")
    public R<List<DisinfectionRecord>> disinfection(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String monitor,
            @RequestParam(required = false) String method) {
        return R.ok(service.disinfectionList(from, to, monitor, method));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_DISINFECTION_CREATE", targetType = "DISINFECTION")
    @PostMapping("/disinfection")
    public R<DisinfectionRecord> createDisinfection(@RequestBody DisinfectionCommand cmd) {
        return R.ok(service.createDisinfection(cmd));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_DISINFECTION_MONITOR", targetType = "DISINFECTION", targetIdArg = 0)
    @PutMapping("/disinfection/{id}/monitor")
    public R<DisinfectionRecord> judgeMonitor(@PathVariable Long id, @RequestBody MonitorCommand cmd) {
        return R.ok(service.judgeMonitor(id, cmd));
    }

    @RequiresPerm(Perm.INFECTION_VIEW)
    @GetMapping("/waste")
    public R<List<MedicalWasteRecord>> waste(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String category) {
        return R.ok(service.wasteList(from, to, category));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_WASTE_CREATE", targetType = "MEDICAL_WASTE")
    @PostMapping("/waste")
    public R<MedicalWasteRecord> createWaste(@RequestBody WasteCommand cmd) {
        return R.ok(service.createWaste(cmd));
    }

    @RequiresPerm(Perm.INFECTION_MANAGE)
    @Audited(action = "CLINIC_WASTE_DELETE", targetType = "MEDICAL_WASTE", targetIdArg = 0)
    @DeleteMapping("/waste/{id}")
    public R<Void> deleteWaste(@PathVariable Long id) {
        service.deleteWaste(id);
        return R.ok();
    }
}
