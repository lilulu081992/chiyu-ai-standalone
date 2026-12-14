package com.chiyu.api;

import com.chiyu.catalog.CatalogService;
import com.chiyu.common.R;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基础资料接口：门店、价格、医生、可约时段。
 * <p>
 * 这是"AI 只能说这里的数据"的对外证明：所有数字都能在此查到出处。
 */
@Tag(name = "基础资料", description = "门店信息、诊疗项目价格、医生排班与可约时段")
@RestController
@RequestMapping("/api/v1")
public class CatalogController {

    private final CatalogService catalogService;

    public CatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @Operation(summary = "当前门店信息", description = "营业时间、地址、停车、呼叫转移状态")
    @GetMapping("/store")
    public R<Tenant> store() {
        return R.ok(catalogService.currentStore());
    }

    @Operation(summary = "诊疗项目与价格", description = "AI 回答价格的唯一数据来源")
    @GetMapping("/services")
    public R<List<ServiceItem>> services() {
        return R.ok(catalogService.listServices());
    }

    @Operation(summary = "医生列表", description = "含出诊日与可约时段")
    @GetMapping("/doctors")
    public R<List<Doctor>> doctors() {
        return R.ok(catalogService.listDoctors());
    }

    @Operation(summary = "某医生某天的可约时段", description = "已扣除被占用的时段")
    @GetMapping("/doctors/{doctorId}/slots")
    public R<List<String>> slots(
            @PathVariable Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Doctor doctor = catalogService.doctorById(doctorId);
        return R.ok(catalogService.availableSlots(doctor, date));
    }

    @Operation(summary = "未来几天的排班总览", description = "给前台和运营看的排期视图")
    @GetMapping("/schedule")
    public R<List<Map<String, Object>>> schedule(
            @RequestParam(defaultValue = "7") int days) {
        List<Map<String, Object>> rows = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int i = 0; i < Math.min(Math.max(days, 1), 30); i++) {
            LocalDate date = today.plusDays(i);
            for (Doctor doctor : catalogService.listDoctors()) {
                List<String> free = catalogService.availableSlots(doctor, date);
                if (free.isEmpty()) {
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("date", date.toString());
                row.put("doctorId", doctor.getId());
                row.put("doctorName", doctor.getName());
                row.put("freeSlots", free);
                rows.add(row);
            }
        }
        return R.ok(rows);
    }
}
