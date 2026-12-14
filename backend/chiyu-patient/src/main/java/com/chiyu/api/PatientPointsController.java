package com.chiyu.api;

import com.chiyu.common.R;
import com.chiyu.patient.PatientAuthSupport;
import com.chiyu.patient.PatientPointsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 患者端积分：各门店可用积分余额。 */
@Tag(name = "患者端-积分", description = "我的福利中的门店积分")
@RestController
@RequestMapping("/api/v1/public/patient/points")
public class PatientPointsController {

    private final PatientPointsService pointsService;
    private final PatientAuthSupport authSupport;

    public PatientPointsController(PatientPointsService pointsService,
                                   PatientAuthSupport authSupport) {
        this.pointsService = pointsService;
        this.authSupport = authSupport;
    }

    @Operation(summary = "我的门店积分", description = "返回余额大于 0 的门店及兑换比例")
    @GetMapping
    public R<List<PatientPointsService.StorePoints>> list(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(pointsService.list(patientId));
    }

    @Operation(summary = "我的积分变动明细", description = "按门店展示最近 100 条，只分增加与减少两类；不传 storeId 则返回全部门店")
    @GetMapping("/txns")
    public R<List<PatientPointsService.PointsTxnView>> txns(
            @RequestParam(required = false) Long storeId,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long patientId = authSupport.requirePatientId(authorization);
        return R.ok(pointsService.txns(patientId, storeId));
    }
}
