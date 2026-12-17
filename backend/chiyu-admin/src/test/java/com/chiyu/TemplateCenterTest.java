package com.chiyu;

import com.chiyu.common.BizException;
import com.chiyu.common.tenant.TenantContext;
import com.chiyu.domain.ChargeCombo;
import com.chiyu.domain.ChargeItem;
import com.chiyu.domain.PrintTemplate;
import com.chiyu.dto.TemplateCommands.ChargeComboCommand;
import com.chiyu.dto.TemplateCommands.ChargeItemCommand;
import com.chiyu.dto.TemplateCommands.ComboLine;
import com.chiyu.dto.TemplateCommands.PrintTemplateCommand;
import com.chiyu.template.TemplateCenterService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * v37 价目与模板回归测试。
 * 重点：价目编码唯一、组合合计由服务端算、同类型默认模板互斥。
 */
@SpringBootTest
@ActiveProfiles("local")
@Transactional
class TemplateCenterTest {

    @Autowired private TemplateCenterService service;

    @BeforeEach
    void setUp() {
        TenantContext.set(1001L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ChargeItem item(String code, String name, String insurance, String price) {
        return service.createChargeItem(new ChargeItemCommand(code, name, "修复", "技术", null,
                insurance, "牙", new BigDecimal(price), new BigDecimal("80"), BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("300"), null, null, null, null, null, null, null, true,
                null, null, null));
    }

    @Test
    @DisplayName("价目：编码唯一，停用后不出现在启用筛选里")
    void chargeItemRules() {
        item("C1001", "树脂充填", "甲类", "200");
        assertThatThrownBy(() -> item("C1001", "重复编码", "自费", "100"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已存在");

        ChargeItem first = service.chargeItems("树脂", null, null, true).get(0);
        service.updateChargeItem(first.getId(), new ChargeItemCommand(null, null, null, null,
                null, "乙类", null, new BigDecimal("260"), null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null));
        ChargeItem updated = service.chargeItems("树脂", null, "乙类", true).get(0);
        assertThat(updated.getOutpatientPrice()).isEqualByComparingTo("260.00");

        service.updateChargeItem(first.getId(), new ChargeItemCommand(null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, false, null, null, null));
        assertThat(service.chargeItems("树脂", null, null, true)).isEmpty();
        assertThat(service.chargeItems("树脂", null, null, false)).hasSize(1);
    }

    @Test
    @DisplayName("组合：合计按明细重算，空明细被拒")
    void comboRules() {
        ChargeCombo combo = service.createCombo(new ChargeComboCommand("CB01", "树脂修复套餐", "修复",
                null, List.of(new ComboLine("树脂充填", "C1001", "修复", "牙",
                                new BigDecimal("300.00"), 1, null),
                        new ComboLine("抛光", "C1002", "修复", "次",
                                new BigDecimal("50.50"), 2, null)), true));
        assertThat(combo.getTotalFee()).isEqualByComparingTo("401.00");
        assertThat(combo.getItemsJson()).contains("树脂充填");

        ChargeCombo updated = service.updateCombo(combo.getId(),
                new ChargeComboCommand(null, null, null, null,
                        List.of(new ComboLine("树脂充填", "C1001", "修复", "牙",
                                new BigDecimal("300.00"), 1, null),
                                new ComboLine("抛光", "C1002", "修复", "次",
                                        new BigDecimal("50.50"), 3, null)), null));
        assertThat(updated.getTotalFee()).isEqualByComparingTo("451.50");

        assertThatThrownBy(() -> service.createCombo(new ChargeComboCommand(null, "空组合", null,
                null, List.of(), true)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("至少");

        service.updateCombo(combo.getId(), new ChargeComboCommand(null, null, null, null, null, false));
        assertThat(service.combos("树脂修复", null, true)).isEmpty();
        assertThat(service.combos("树脂修复", null, false)).hasSize(1);
    }

    @Test
    @DisplayName("打印模板：同类型默认互斥，类型非法被拒")
    void printTemplateRules() {
        PrintTemplate a = service.createTemplate(new PrintTemplateCommand("收费票据A", "receipt",
                "齿语口腔", null, null, null, null, "收费专用章", "收费票据", "谢谢惠顾",
                "80mm", null, null, false, true, true, true, true));
        PrintTemplate b = service.createTemplate(new PrintTemplateCommand("收费票据B", "receipt",
                "齿语口腔", null, null, null, null, null, null, null,
                "80mm", null, null, false, true, true, true, true));

        List<PrintTemplate> receipt = service.templates("receipt", true);
        assertThat(receipt).hasSize(2);
        PrintTemplate reloadA = receipt.stream().filter(x -> x.getId().equals(a.getId())).findFirst().orElseThrow();
        assertThat(reloadA.getIsDefault()).isZero();
        PrintTemplate reloadB = receipt.stream().filter(x -> x.getId().equals(b.getId())).findFirst().orElseThrow();
        assertThat(reloadB.getIsDefault()).isEqualTo(1);

        service.setDefault(a.getId());
        int defaults = 0;
        for (PrintTemplate t : service.templates("receipt", true)) {
            if (t.getIsDefault() != null && t.getIsDefault() == 1) {
                defaults++;
                assertThat(t.getId()).isEqualTo(a.getId());
            }
        }
        assertThat(defaults).isEqualTo(1);

        assertThatThrownBy(() -> service.createTemplate(new PrintTemplateCommand("非法", "unknown",
                null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, false, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("模板类型");
    }
}
