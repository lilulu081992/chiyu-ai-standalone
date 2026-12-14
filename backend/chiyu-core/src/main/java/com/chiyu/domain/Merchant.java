package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 商户：合同主体。
 * <p>
 * 一个商户签一份合同，持有服务期（{@code serviceStart/serviceEnd}）与门店数上限
 * （{@code storeQuota}），下面挂 1..N 家门店（{@link Tenant}）。
 * <p>
 * 服务期与状态决定该商户所有门店能否接听来电：到期或停用后
 * {@code ServiceGuard} 会拒绝新建通话会话，并把呼叫转移关掉，
 * 让患者直接打到门店原号码——**任何情况下不能把诊所的电话弄丢**。
 */
@Data
@TableName("merchant")
public class Merchant {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 商户编号，如 MY-0001，用于对账与合同引用 */
    private String code;

    private String name;

    private String contactName;

    private String contactPhone;

    /** 1 服务中 / 0 已停用 */
    private Integer status;

    private LocalDate serviceStart;

    private LocalDate serviceEnd;

    /** 允许开通的门店数上限，开通门店时校验 */
    private Integer storeQuota;

    /** 订阅套餐编码：BASIC / STANDARD / PRO / CUSTOM */
    private String planCode;

    private String remark;

    private LocalDateTime createdAt;
}
