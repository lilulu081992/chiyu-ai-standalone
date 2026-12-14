package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 诊疗项目与价格。
 * <p>
 * 这是价格的唯一真实来源。AI 回答价格时必须查询此表，不允许由大模型自由生成。
 * {@code alias} 存患者口语说法（种牙、洗牙），用于把口语映射到规范项目。
 */
@Data
@TableName("service_item")
public class ServiceItem {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    /** 机构内项目编码，如 IMP-KR */
    private String code;

    /** 项目名称，如 韩国进口种植牙 */
    private String name;

    /** 种植 / 正畸 / 修复 / 牙周 / 儿童 */
    private String category;

    /** 口语别名，逗号分隔，如 "种牙,种植,缺牙" */
    private String alias;

    private BigDecimal priceMin;

    private BigDecimal priceMax;

    /** 颗 或 次 */
    private String priceUnit;

    private Integer status;
}
