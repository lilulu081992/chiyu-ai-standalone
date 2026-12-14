package com.chiyu.api;

import com.chiyu.audit.Audited;
import com.chiyu.auth.Perm;
import com.chiyu.auth.RequiresPerm;
import com.chiyu.common.R;
import com.chiyu.domain.ChargeCombo;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.PrintTemplate;
import com.chiyu.dto.TemplateCommands.ChargeComboCommand;
import com.chiyu.dto.TemplateCommands.ChargeItemCommand;
import com.chiyu.dto.TemplateCommands.PrintTemplateCommand;
import com.chiyu.template.TemplateCenterService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 价目与模板：医保价目、收费组合、打印票据模板。 */
@Tag(name = "价目与模板")
@RestController
@RequestMapping("/api/v1/clinic/template")
public class TemplateCenterController {

    private final TemplateCenterService service;

    public TemplateCenterController(TemplateCenterService service) {
        this.service = service;
    }

    @RequiresPerm(Perm.TEMPLATE_VIEW)
    @GetMapping("/charges")
    public R<List<ChargeItem>> charges(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String category,
                                       @RequestParam(required = false) String insurance,
                                       @RequestParam(required = false) Boolean enabled) {
        return R.ok(service.chargeItems(keyword, category, insurance, enabled));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_CHARGE_ITEM_CREATE", targetType = "CHARGE_ITEM")
    @PostMapping("/charges")
    public R<ChargeItem> createCharge(@RequestBody ChargeItemCommand cmd) {
        return R.ok(service.createChargeItem(cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_CHARGE_ITEM_UPDATE", targetType = "CHARGE_ITEM", targetIdArg = 0)
    @PutMapping("/charges/{id}")
    public R<ChargeItem> updateCharge(@PathVariable Long id, @RequestBody ChargeItemCommand cmd) {
        return R.ok(service.updateChargeItem(id, cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_VIEW)
    @GetMapping("/combos")
    public R<List<ChargeCombo>> combos(@RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String category,
                                       @RequestParam(required = false) Boolean enabled) {
        return R.ok(service.combos(keyword, category, enabled));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_CHARGE_COMBO_CREATE", targetType = "CHARGE_COMBO")
    @PostMapping("/combos")
    public R<ChargeCombo> createCombo(@RequestBody ChargeComboCommand cmd) {
        return R.ok(service.createCombo(cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_CHARGE_COMBO_UPDATE", targetType = "CHARGE_COMBO", targetIdArg = 0)
    @PutMapping("/combos/{id}")
    public R<ChargeCombo> updateCombo(@PathVariable Long id, @RequestBody ChargeComboCommand cmd) {
        return R.ok(service.updateCombo(id, cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_VIEW)
    @GetMapping("/prints")
    public R<List<PrintTemplate>> prints(@RequestParam(required = false) String type,
                                         @RequestParam(required = false) Boolean enabled) {
        return R.ok(service.templates(type, enabled));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_PRINT_TEMPLATE_CREATE", targetType = "PRINT_TEMPLATE")
    @PostMapping("/prints")
    public R<PrintTemplate> createPrint(@RequestBody PrintTemplateCommand cmd) {
        return R.ok(service.createTemplate(cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_PRINT_TEMPLATE_UPDATE", targetType = "PRINT_TEMPLATE", targetIdArg = 0)
    @PutMapping("/prints/{id}")
    public R<PrintTemplate> updatePrint(@PathVariable Long id, @RequestBody PrintTemplateCommand cmd) {
        return R.ok(service.updateTemplate(id, cmd));
    }

    @RequiresPerm(Perm.TEMPLATE_MANAGE)
    @Audited(action = "CLINIC_PRINT_TEMPLATE_DEFAULT", targetType = "PRINT_TEMPLATE", targetIdArg = 0)
    @PostMapping("/prints/{id}/default")
    public R<PrintTemplate> setDefault(@PathVariable Long id) {
        return R.ok(service.setDefault(id));
    }
}
