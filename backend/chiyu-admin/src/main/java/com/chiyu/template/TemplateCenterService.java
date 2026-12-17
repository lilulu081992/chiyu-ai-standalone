package com.chiyu.template;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ChargeCombo;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.PrintTemplate;
import com.chiyu.dto.TemplateCommands.ChargeComboCommand;
import com.chiyu.dto.TemplateCommands.ChargeItemCommand;
import com.chiyu.dto.TemplateCommands.ComboLine;
import com.chiyu.dto.TemplateCommands.PrintTemplateCommand;
import com.chiyu.repository.ChargeComboMapper;
import com.chiyu.repository.ChargeItemMapper;
import com.chiyu.repository.PrintTemplateMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import static com.chiyu.common.Texts.trimToNull;

/**
 * 价目与模板（迁移自「智齿云」tech_items / tech_combos / receipt_templates / report_templates）。
 * <p>
 * 关键约束：
 * <ul>
 *   <li>价目编码门店内唯一，停用不删除，历史收费可追溯；</li>
 *   <li>组合合计一律由服务端按明细重算，前端传的值不采信；</li>
 *   <li>同一类打印模板只保留一个默认，设默认时自动清掉同类型其他默认。</li>
 * </ul>
 */
@Service
public class TemplateCenterService {

    private static final Set<String> TEMPLATE_TYPES = Set.of("receipt", "medical_record", "treatment",
            "prescription", "consent", "appointment", "imaging_report",
            // v41：技工单打印（job slip）。加工单要随件送厂，缺这一档只能拿收费票据顶，
            // 牙位/色号/交期这些字段在票据版式里排不下
            "job_slip");

    private static final int MAX_LIST = 500;

    private final ChargeItemMapper itemMapper;
    private final ChargeComboMapper comboMapper;
    private final PrintTemplateMapper printMapper;
    private final ObjectMapper json;

    public TemplateCenterService(ChargeItemMapper itemMapper, ChargeComboMapper comboMapper,
                                 PrintTemplateMapper printMapper, ObjectMapper json) {
        this.itemMapper = itemMapper;
        this.comboMapper = comboMapper;
        this.printMapper = printMapper;
        this.json = json;
    }

    // ------------------------------------------------------------------ 价目

    public List<ChargeItem> chargeItems(String keyword, String category, String insurance, Boolean enabled) {
        Long tenantId = TenantContext.require();
        String kw = trimToNull(keyword);
        String cat = trimToNull(category);
        String ins = trimToNull(insurance);
        LambdaQueryWrapper<ChargeItem> w = new LambdaQueryWrapper<ChargeItem>()
                .eq(ChargeItem::getTenantId, tenantId)
                .eq(enabled != null, ChargeItem::getEnabled, Boolean.TRUE.equals(enabled) ? 1 : 0);
        if (kw != null) {
            w.and(q -> q.like(ChargeItem::getName, kw)
                    .or().like(ChargeItem::getCode, kw)
                    .or().like(ChargeItem::getCategory, kw));
        }
        w.eq(cat != null, ChargeItem::getCategory, cat)
                .eq(ins != null, ChargeItem::getMedicalInsurance, ins)
                .orderByAsc(ChargeItem::getCategory)
                .orderByAsc(ChargeItem::getCode)
                .last("LIMIT " + MAX_LIST);
        return itemMapper.selectList(w);
    }

    @Transactional
    public ChargeItem createChargeItem(ChargeItemCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少价目信息");
        }
        Long tenantId = TenantContext.require();
        String code = requireText(cmd.code(), "价目编码", 32);
        assertCodeUnique(tenantId, code, null);
        ChargeItem item = new ChargeItem();
        item.setTenantId(tenantId);
        item.setCode(code);
        item.setName(requireText(cmd.name(), "价目名称", 128));
        applyChargeItem(item, cmd);
        item.setEnabled(cmd.enabled() == null || cmd.enabled() ? 1 : 0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        itemMapper.insert(item);
        return item;
    }

    @Transactional
    public ChargeItem updateChargeItem(Long id, ChargeItemCommand cmd) {
        ChargeItem item = requireItem(id);
        if (cmd == null) {
            throw new BizException(400, "缺少价目信息");
        }
        if (cmd.code() != null && !cmd.code().isBlank()) {
            String code = requireText(cmd.code(), "价目编码", 32);
            assertCodeUnique(item.getTenantId(), code, item.getId());
            item.setCode(code);
        }
        if (cmd.name() != null && !cmd.name().isBlank()) {
            item.setName(requireText(cmd.name(), "价目名称", 128));
        }
        applyChargeItem(item, cmd);
        if (cmd.enabled() != null) {
            item.setEnabled(cmd.enabled() ? 1 : 0);
        }
        item.setUpdatedAt(LocalDateTime.now());
        itemMapper.updateById(item);
        return item;
    }

    private void applyChargeItem(ChargeItem item, ChargeItemCommand cmd) {
        if (cmd.category() != null) item.setCategory(trimToNull(cmd.category()));
        if (cmd.techFlag() != null) item.setTechFlag(trimToNull(cmd.techFlag()));
        if (cmd.feeGroup() != null) item.setFeeGroup(trimToNull(cmd.feeGroup()));
        if (cmd.medicalInsurance() != null) item.setMedicalInsurance(trimToNull(cmd.medicalInsurance()));
        if (cmd.billingUnit() != null) item.setBillingUnit(trimToNull(cmd.billingUnit()));
        if (cmd.outpatientPrice() != null) item.setOutpatientPrice(money(cmd.outpatientPrice(), "门诊价"));
        if (cmd.insurancePrice1() != null) item.setInsurancePrice1(money(cmd.insurancePrice1(), "医保价1"));
        if (cmd.insurancePrice2() != null) item.setInsurancePrice2(money(cmd.insurancePrice2(), "医保价2"));
        if (cmd.insurancePrice3() != null) item.setInsurancePrice3(money(cmd.insurancePrice3(), "医保价3"));
        if (cmd.limitPrice() != null) item.setLimitPrice(money(cmd.limitPrice(), "限价"));
        if (cmd.pricingMethod() != null) item.setPricingMethod(trimToNull(cmd.pricingMethod()));
        if (cmd.calcMethod() != null) item.setCalcMethod(trimToNull(cmd.calcMethod()));
        if (cmd.pricingNote() != null) item.setPricingNote(limit(cmd.pricingNote(), 1000));
        if (cmd.serviceContent() != null) item.setServiceContent(limit(cmd.serviceContent(), 1000));
        if (cmd.chargeItemType() != null) item.setChargeItemType(trimToNull(cmd.chargeItemType()));
        if (cmd.chargeLevel() != null) item.setChargeLevel(trimToNull(cmd.chargeLevel()));
        if (cmd.approvalFlag() != null) item.setApprovalFlag(trimToNull(cmd.approvalFlag()));
        if (cmd.techFee() != null) item.setTechFee(money(cmd.techFee(), "单位技术费"));
        if (cmd.materialFee() != null) item.setMaterialFee(money(cmd.materialFee(), "单位材料费"));
        if (cmd.itemKind() != null) item.setItemKind(trimToNull(cmd.itemKind()));
    }

    private void assertCodeUnique(Long tenantId, String code, Long excludeId) {
        Long dup = itemMapper.selectCount(new LambdaQueryWrapper<ChargeItem>()
                .eq(ChargeItem::getTenantId, tenantId)
                .eq(ChargeItem::getCode, code)
                .ne(excludeId != null, ChargeItem::getId, excludeId));
        if (dup != null && dup > 0) {
            throw new BizException(400, "价目编码 " + code + " 已存在");
        }
    }

    private ChargeItem requireItem(Long id) {
        ChargeItem item = itemMapper.selectById(id);
        if (item == null || !TenantContext.require().equals(item.getTenantId())) {
            throw new BizException(404, "价目不存在");
        }
        return item;
    }

    // ------------------------------------------------------------------ 组合

    public List<ChargeCombo> combos(String keyword, String category, Boolean enabled) {
        Long tenantId = TenantContext.require();
        String kw = trimToNull(keyword);
        String cat = trimToNull(category);
        LambdaQueryWrapper<ChargeCombo> w = new LambdaQueryWrapper<ChargeCombo>()
                .eq(ChargeCombo::getTenantId, tenantId)
                .eq(enabled != null, ChargeCombo::getEnabled, Boolean.TRUE.equals(enabled) ? 1 : 0);
        if (kw != null) {
            w.and(q -> q.like(ChargeCombo::getName, kw)
                    .or().like(ChargeCombo::getCategory, kw)
                    .or().like(ChargeCombo::getCode, kw));
        }
        w.eq(cat != null, ChargeCombo::getCategory, cat)
                .orderByAsc(ChargeCombo::getCategory)
                .orderByDesc(ChargeCombo::getTotalFee)
                .last("LIMIT " + MAX_LIST);
        return comboMapper.selectList(w);
    }

    @Transactional
    public ChargeCombo createCombo(ChargeComboCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少组合信息");
        }
        ChargeCombo combo = new ChargeCombo();
        combo.setTenantId(TenantContext.require());
        combo.setName(requireText(cmd.name(), "组合名称", 128));
        applyCombo(combo, cmd);
        combo.setEnabled(cmd.enabled() == null || cmd.enabled() ? 1 : 0);
        combo.setCreatedAt(LocalDateTime.now());
        combo.setUpdatedAt(LocalDateTime.now());
        comboMapper.insert(combo);
        return combo;
    }

    @Transactional
    public ChargeCombo updateCombo(Long id, ChargeComboCommand cmd) {
        ChargeCombo combo = requireCombo(id);
        if (cmd == null) {
            throw new BizException(400, "缺少组合信息");
        }
        if (cmd.name() != null && !cmd.name().isBlank()) {
            combo.setName(requireText(cmd.name(), "组合名称", 128));
        }
        applyCombo(combo, cmd);
        if (cmd.enabled() != null) {
            combo.setEnabled(cmd.enabled() ? 1 : 0);
        }
        combo.setUpdatedAt(LocalDateTime.now());
        comboMapper.updateById(combo);
        return combo;
    }

    private void applyCombo(ChargeCombo combo, ChargeComboCommand cmd) {
        if (cmd.code() != null) {
            combo.setCode(trimToNull(cmd.code()));
        }
        if (cmd.category() != null) {
            combo.setCategory(trimToNull(cmd.category()));
        }
        if (cmd.remark() != null) {
            combo.setRemark(limit(cmd.remark(), 255));
        }
        if (cmd.items() != null) {
            if (cmd.items().isEmpty()) {
                throw new BizException(400, "收费组合至少要有 1 个明细项目");
            }
            BigDecimal total = BigDecimal.ZERO;
            List<ComboLine> clean = new ArrayList<>();
            for (ComboLine line : cmd.items()) {
                if (line == null || trimToNull(line.name()) == null) {
                    throw new BizException(400, "组合明细缺少项目名称");
                }
                BigDecimal price = line.price() == null ? BigDecimal.ZERO : money(line.price(), "明细单价");
                int qty = line.quantity() == null ? 0 : line.quantity();
                if (qty < 0 || qty > 999) {
                    throw new BizException(400, "明细数量需在 0~999 之间");
                }
                total = total.add(price.multiply(BigDecimal.valueOf(qty)));
                clean.add(new ComboLine(trimToNull(line.name()), trimToNull(line.code()),
                        trimToNull(line.category()), trimToNull(line.unit()), price, qty,
                        limit(line.note(), 500)));
            }
            try {
                combo.setItemsJson(json.writeValueAsString(clean));
            } catch (JsonProcessingException e) {
                throw new BizException(500, "组合明细保存失败");
            }
            BigDecimal fee = total.setScale(2, RoundingMode.HALF_UP);
            combo.setTotalTechFee(fee);
            combo.setTotalConsumableFee(BigDecimal.ZERO.setScale(2));
            combo.setTotalFee(fee);
        }
    }

    private ChargeCombo requireCombo(Long id) {
        ChargeCombo combo = comboMapper.selectById(id);
        if (combo == null || !TenantContext.require().equals(combo.getTenantId())) {
            throw new BizException(404, "收费组合不存在");
        }
        return combo;
    }

    // ------------------------------------------------------------------ 打印模板

    public List<PrintTemplate> templates(String type, Boolean enabled) {
        Long tenantId = TenantContext.require();
        String t = trimToNull(type);
        if (t != null && !TEMPLATE_TYPES.contains(t)) {
            throw new BizException(400, "模板类型不合法");
        }
        return printMapper.selectList(new LambdaQueryWrapper<PrintTemplate>()
                .eq(PrintTemplate::getTenantId, tenantId)
                .eq(enabled != null, PrintTemplate::getEnabled, Boolean.TRUE.equals(enabled) ? 1 : 0)
                .eq(t != null, PrintTemplate::getTemplateType, t)
                .orderByAsc(PrintTemplate::getTemplateType)
                .orderByDesc(PrintTemplate::getIsDefault)
                .orderByAsc(PrintTemplate::getName));
    }

    @Transactional
    public PrintTemplate createTemplate(PrintTemplateCommand cmd) {
        if (cmd == null) {
            throw new BizException(400, "缺少模板信息");
        }
        Long tenantId = TenantContext.require();
        String type = requireText(cmd.templateType(), "模板类型", 24).toLowerCase(Locale.ROOT);
        if (!TEMPLATE_TYPES.contains(type)) {
            throw new BizException(400, "模板类型不合法");
        }
        PrintTemplate t = new PrintTemplate();
        t.setTenantId(tenantId);
        t.setName(requireText(cmd.name(), "模板名称", 64));
        t.setTemplateType(type);
        applyTemplate(t, cmd);
        t.setEnabled(cmd.enabled() == null || cmd.enabled() ? 1 : 0);
        t.setIsDefault(cmd.isDefault() != null && cmd.isDefault() ? 1 : 0);
        t.setCreatedAt(LocalDateTime.now());
        t.setUpdatedAt(LocalDateTime.now());
        if (Boolean.TRUE.equals(cmd.isDefault())) {
            clearDefault(tenantId, type, null);
        }
        printMapper.insert(t);
        return t;
    }

    @Transactional
    public PrintTemplate updateTemplate(Long id, PrintTemplateCommand cmd) {
        PrintTemplate t = requireTemplate(id);
        if (cmd == null) {
            throw new BizException(400, "缺少模板信息");
        }
        if (cmd.name() != null && !cmd.name().isBlank()) {
            t.setName(requireText(cmd.name(), "模板名称", 64));
        }
        applyTemplate(t, cmd);
        if (cmd.enabled() != null) {
            t.setEnabled(cmd.enabled() ? 1 : 0);
        }
        if (cmd.isDefault() != null) {
            if (cmd.isDefault()) {
                clearDefault(t.getTenantId(), t.getTemplateType(), t.getId());
                t.setIsDefault(1);
            } else {
                t.setIsDefault(0);
            }
        }
        t.setUpdatedAt(LocalDateTime.now());
        printMapper.updateById(t);
        return t;
    }

    /** 设为默认：同类型其他模板的默认标记一并清掉。 */
    @Transactional
    public PrintTemplate setDefault(Long id) {
        PrintTemplate t = requireTemplate(id);
        clearDefault(t.getTenantId(), t.getTemplateType(), t.getId());
        t.setIsDefault(1);
        t.setEnabled(1);
        t.setUpdatedAt(LocalDateTime.now());
        printMapper.updateById(t);
        return t;
    }

    private void clearDefault(Long tenantId, String type, Long keepId) {
        printMapper.update(null, new LambdaUpdateWrapper<PrintTemplate>()
                .eq(PrintTemplate::getTenantId, tenantId)
                .eq(PrintTemplate::getTemplateType, type)
                .ne(keepId != null, PrintTemplate::getId, keepId)
                .set(PrintTemplate::getIsDefault, 0));
    }

    private void applyTemplate(PrintTemplate t, PrintTemplateCommand cmd) {
        if (cmd.clinicName() != null) t.setClinicName(limit(cmd.clinicName(), 128));
        if (cmd.taxNo() != null) t.setTaxNo(limit(cmd.taxNo(), 32));
        if (cmd.address() != null) t.setAddress(limit(cmd.address(), 255));
        if (cmd.phone() != null) t.setPhone(limit(cmd.phone(), 32));
        if (cmd.logoUrl() != null) {
            // P1-5：拒绝 localhost / 内网地址作为 logo——打印时外网不可达，会显示成破图。
            String logo = limit(cmd.logoUrl(), 500);
            if (logo != null && isLocalUrl(logo)) {
                throw new BizException(400, "logo 地址不能使用 localhost 或内网地址，请上传到公网可访问的地址");
            }
            t.setLogoUrl(logo);
        }
        if (cmd.sealText() != null) t.setSealText(limit(cmd.sealText(), 64));
        if (cmd.headerNote() != null) t.setHeaderNote(limit(cmd.headerNote(), 255));
        if (cmd.footerText() != null) t.setFooterText(limit(cmd.footerText(), 255));
        if (cmd.paperSize() != null) t.setPaperSize(limit(cmd.paperSize(), 16));
        if (cmd.fontSize() != null) t.setFontSize(limit(cmd.fontSize(), 16));
        if (cmd.accentColor() != null) t.setAccentColor(limit(cmd.accentColor(), 16));
        if (cmd.showQr() != null) t.setShowQr(cmd.showQr() ? 1 : 0);
        if (cmd.showClinicInfo() != null) t.setShowClinicInfo(cmd.showClinicInfo() ? 1 : 0);
        if (cmd.showPatientInfo() != null) t.setShowPatientInfo(cmd.showPatientInfo() ? 1 : 0);
    }

    private PrintTemplate requireTemplate(Long id) {
        PrintTemplate t = printMapper.selectById(id);
        if (t == null || !TenantContext.require().equals(t.getTenantId())) {
            throw new BizException(404, "打印模板不存在");
        }
        return t;
    }

    // ------------------------------------------------------------------ 公共

    private BigDecimal money(BigDecimal value, String label) {
        if (value.signum() < 0) {
            throw new BizException(400, label + "不能为负数");
        }
        if (value.compareTo(new BigDecimal("9999999")) > 0) {
            throw new BizException(400, label + "过大");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private String requireText(String value, String label, int max) {
        String v = trimToNull(value);
        if (v == null) {
            throw new BizException(400, "请填写" + label);
        }
        if (v.length() > max) {
            throw new BizException(400, label + "不能超过 " + max + " 字");
        }
        return v;
    }

    private String limit(String value, int max) {
        String v = trimToNull(value);
        if (v == null) {
            return null;
        }
        return v.length() > max ? v.substring(0, max) : v;
    }

    /** P1-5：识别 localhost / 内网 / 环回地址，避免写进打印模板导致外网破图。 */
    private boolean isLocalUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://localhost") || lower.startsWith("https://localhost")
                || lower.contains("://127.") || lower.contains("://192.168.")
                || lower.contains("://10.") || lower.matches(".*://172\\.(1[6-9]|2\\d|3[01])\\..*")) {
            return true;
        }
        return lower.startsWith("//localhost") || lower.startsWith("//127.");
    }

}

