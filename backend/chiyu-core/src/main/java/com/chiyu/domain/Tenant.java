package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 门店。v2 中 tenant 语义即为"一家门店"，全局表不带 tenant_id。
 * <p>
 * {@code transferNumber} 与 {@code transferEnabled} 是服务模式的核心字段：
 * 患者拨打 {@code publicPhone}，运营商把遇忙/无应答转到 {@code transferNumber}；
 * 触发 L3 兜底时把 {@code transferEnabled} 置 0，电话立刻回到门店原号码。
 */
@Data
@TableName("tenant")
public class Tenant {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 归属商户（合同主体）。一家商户可挂多家门店，服务期与门店数上限记在 merchant 上 */
    private Long merchantId;

    private String name;

    /** 1 启用 / 0 停用 */
    private Integer status;

    private String contactName;

    private String contactPhone;

    /** 对外公布号码，患者拨打的号码 */
    private String publicPhone;

    /** 呼叫转移落地号码，本系统接入号 */
    private String transferNumber;

    /** 1 已开启转移 / 0 已回退到原号码 */
    private Integer transferEnabled;

    private String businessHours;

    private String address;

    private String parking;

    /** 月度服务费，用于账单 */
    private BigDecimal monthlyFee;

    /** 积分兑换比例：多少积分抵 1 元，门店可自定义 */
    private Integer pointsPerYuan;

    /** 好友通过分享首次进入时，给推荐人发放的积分数；为空按默认值 100 */
    private Integer shareRewardPoints;
}
