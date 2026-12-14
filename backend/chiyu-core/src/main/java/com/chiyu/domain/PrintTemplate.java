package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 打印与票据模板（迁移自「智齿云」receipt_templates / report_templates）。
 * 同一类型只允许一个默认模板，打印时没指定就用默认。
 */
@Data
@TableName("print_template")
public class PrintTemplate {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String name;

    /** receipt / medical_record / treatment / prescription / consent / appointment / imaging_report */
    private String templateType;

    private String clinicName;

    private String taxNo;

    private String address;

    private String phone;

    private String logoUrl;

    private String sealText;

    private String headerNote;

    private String footerText;

    private String paperSize;

    private String fontSize;

    private String accentColor;

    private Integer showQr;

    private Integer showClinicInfo;

    private Integer showPatientInfo;

    private Integer isDefault;

    private Integer enabled;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
