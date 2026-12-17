package com.chiyu.dto;

import java.math.BigDecimal;
import java.util.List;

/** 价目与模板请求体。 */
public final class TemplateCommands {

    private TemplateCommands() {
    }

    /**
     * 医保价目新建/编辑。
     * <p>
     * v42 起支持技耗拆分：{@code techFee + materialFee} 应等于门诊价，两个都为 0 表示
     * 不分拆（开单时全额计入技术费）。拆分与门诊价不一致会在开处置单时被拒绝。
     */
    public record ChargeItemCommand(String code, String name, String category, String techFlag,
                                    String feeGroup, String medicalInsurance, String billingUnit,
                                    BigDecimal outpatientPrice, BigDecimal insurancePrice1,
                                    BigDecimal insurancePrice2, BigDecimal insurancePrice3,
                                    BigDecimal limitPrice, String pricingMethod, String calcMethod,
                                    String pricingNote, String serviceContent, String chargeItemType,
                                    String chargeLevel, String approvalFlag, Boolean enabled,
                                    BigDecimal techFee, BigDecimal materialFee, String itemKind) {
    }

    /** 组合明细行。 */
    public record ComboLine(String name, String code, String category, String unit,
                            BigDecimal price, Integer quantity, String note) {
    }

    /** 收费组合新建/编辑。 */
    public record ChargeComboCommand(String code, String name, String category, String remark,
                                     List<ComboLine> items, Boolean enabled) {
    }

    /** 打印模板新建/编辑。 */
    public record PrintTemplateCommand(String name, String templateType, String clinicName,
                                       String taxNo, String address, String phone, String logoUrl,
                                       String sealText, String headerNote, String footerText,
                                       String paperSize, String fontSize, String accentColor,
                                       Boolean showQr, Boolean showClinicInfo,
                                       Boolean showPatientInfo, Boolean isDefault, Boolean enabled) {
    }
}
