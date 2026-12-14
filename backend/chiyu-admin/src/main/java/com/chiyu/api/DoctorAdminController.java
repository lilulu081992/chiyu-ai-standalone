package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.Doctor;
import com.chiyu.dto.OpsCommands.DoctorCommand;
import com.chiyu.ops.DoctorAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 医生档案维护。
 * <p>
 * 作用域是单门店（doctor 带 tenant_id，由租户插件自动隔离）；
 * 权限复用排班能力 {@link Perm#OPS_SCHEDULE_MANAGE}：能排班的人就该能加医生，
 * 单独再造一个权限点只会让门店管理员在授权页多勾一次。
 */
@Tag(name = "医生管理", description = "门店内医生档案的查询、新增、编辑、停用与删除")
@RestController
@RequestMapping("/api/v1/ops/doctors")
public class DoctorAdminController {

    private final DoctorAdminService service;

    public DoctorAdminController(DoctorAdminService service) {
        this.service = service;
    }

    @Operation(summary = "医生列表", description = "门店内全量医生；keyword 按编号或姓名模糊匹配，status 不传表示含停用")
    @RequiresPerm(Perm.OPS_SCHEDULE_VIEW)
    @GetMapping
    public R<List<Doctor>> list(@RequestParam(required = false) String keyword,
                                @RequestParam(required = false) Integer status) {
        return R.ok(service.list(keyword, status));
    }

    @Operation(summary = "新增医生", description = "编号留空自动生成 D001 起的流水号")
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_DOCTOR_CREATE", targetType = "DOCTOR")
    @PostMapping
    public R<Doctor> create(@RequestBody DoctorCommand cmd) {
        return R.ok(service.create(cmd));
    }

    @Operation(summary = "编辑医生", description = "编号留空表示不修改")
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_DOCTOR_UPDATE", targetType = "DOCTOR", targetIdArg = 0)
    @PutMapping("/{id}")
    public R<Doctor> update(@PathVariable Long id, @RequestBody DoctorCommand cmd) {
        return R.ok(service.update(id, cmd));
    }

    @Operation(summary = "启用/停用医生", description = "停用前会检查未来排班与未完成预约")
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_DOCTOR_STATUS", targetType = "DOCTOR", targetIdArg = 0)
    @PutMapping("/{id}/status")
    public R<Doctor> setStatus(@PathVariable Long id, @RequestParam Integer status) {
        return R.ok(service.setStatus(id, status));
    }

    @Operation(summary = "删除医生", description = "仅在没有排班与预约引用时可用，否则请停用")
    @RequiresPerm(Perm.OPS_SCHEDULE_MANAGE)
    @Audited(action = "OPS_DOCTOR_DELETE", targetType = "DOCTOR", targetIdArg = 0)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok(null);
    }
}
