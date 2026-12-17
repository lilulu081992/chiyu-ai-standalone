package com.chiyu.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chiyu.catalog.CatalogService;
import com.chiyu.common.R;
import com.chiyu.domain.Doctor;
import com.chiyu.domain.ServiceItem;
import com.chiyu.domain.Tenant;
import com.chiyu.dto.PatientViews;
import com.chiyu.module.ModuleCatalog;
import com.chiyu.module.TenantModuleService;
import com.chiyu.patient.PatientStoreGuard;
import com.chiyu.repository.TenantMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 患者端门店目录：门店列表、门店详情（项目 + 医生）、某医生可约时段。
 * <p>
 * 只暴露患者需要看的字段；transferNumber、monthlyFee 等运营字段不下发。
 */
@Tag(name = "患者端-目录", description = "门店、价格、医生与可约时段")
@RestController
@RequestMapping("/api/v1/public/patient/stores")
public class PatientCatalogController {

    private final TenantMapper tenantMapper;
    private final CatalogService catalogService;
    private final PatientStoreGuard storeGuard;
    private final TenantModuleService moduleService;

    public PatientCatalogController(TenantMapper tenantMapper, CatalogService catalogService,
                                    PatientStoreGuard storeGuard, TenantModuleService moduleService) {
        this.tenantMapper = tenantMapper;
        this.catalogService = catalogService;
        this.storeGuard = storeGuard;
        this.moduleService = moduleService;
    }

    @Operation(summary = "营业中且已开通小程序的门店列表", description = "患者选择就诊门店")
    @GetMapping
    public R<List<PatientViews.Store>> stores() {
        // R4-13/L-12：公开接口只返回营业中且已订阅 MINIAPP 模块的门店。
        // 旧实现只按 status=1 过滤，未开通小程序的测试门店（33333/哈哈拔牙等）也对外暴露，
        // 患者扫码即可看到，损害品牌。这里按真实模块订阅过滤，未开通的一律不展示。
        List<PatientViews.Store> stores = tenantMapper.selectList(
                        new LambdaQueryWrapper<Tenant>().eq(Tenant::getStatus, 1))
                .stream()
                .filter(t -> moduleService.isEnabled(t.getId(), ModuleCatalog.MINIAPP))
                .map(this::toStore)
                .toList();
        return R.ok(stores);
    }

    @Operation(summary = "门店详情", description = "门店信息 + 诊疗项目价格 + 医生排班")
    @GetMapping("/{storeId}/overview")
    public R<PatientViews.StoreOverview> overview(@PathVariable Long storeId) {
        return R.ok(storeGuard.call(storeId, () -> new PatientViews.StoreOverview(
                toStore(catalogService.currentStore()),
                catalogService.listServices().stream().map(this::toService).toList(),
                catalogService.listDoctors().stream().map(this::toDoctor).toList())));
    }

    @Operation(summary = "门店小程序能力开关", description = "未开通小程序时展示未开通与门店电话")
    @GetMapping("/{storeId}/features")
    public R<PatientViews.StoreFeatures> features(@PathVariable Long storeId) {
        Tenant store = tenantMapper.selectById(storeId);
        if (store == null) {
            return R.fail(404, "门店不存在");
        }
        var enabled = moduleService.enabledModules(storeId);
        return R.ok(new PatientViews.StoreFeatures(storeId, store.getName(), store.getPublicPhone(),
                enabled.contains(ModuleCatalog.MINIAPP),
                enabled.contains(ModuleCatalog.MARKETING),
                enabled.contains(ModuleCatalog.AI_INBOUND)));
    }

    @Operation(summary = "某医生某天的可约时段", description = "已扣除被占用的时段")
    @GetMapping("/{storeId}/doctors/{doctorId}/slots")
    public R<List<String>> slots(
            @PathVariable Long storeId,
            @PathVariable Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(storeGuard.call(storeId,
                () -> catalogService.availableSlots(catalogService.doctorById(doctorId), date)));
    }

    private PatientViews.Store toStore(Tenant t) {
        return new PatientViews.Store(t.getId(), t.getName(), t.getAddress(),
                t.getBusinessHours(), t.getParking(), t.getPublicPhone(),
                moduleService.isEnabled(t.getId(), ModuleCatalog.MINIAPP));
    }

    private PatientViews.Service toService(ServiceItem s) {
        return new PatientViews.Service(s.getId(), s.getName(), s.getCategory(),
                s.getPriceMin(), s.getPriceMax(), s.getPriceUnit());
    }

    private PatientViews.Doctor toDoctor(Doctor d) {
        return new PatientViews.Doctor(d.getId(), d.getName(), d.getTitle(), d.getSpecialty(),
                d.getScheduleDays(), d.getScheduleSlots());
    }
}
