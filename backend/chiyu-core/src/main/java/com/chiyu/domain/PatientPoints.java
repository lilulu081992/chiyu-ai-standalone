package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 门店积分账户。
 * <p>
 * 按「门店 + 小程序患者」维度记账：积分由门店发放，也只能在本门店抵扣，
 * 避免不同门店积分互相串用；余额是 {@code points_txn} 流水汇总的缓存，
 * 不允许请求直接写入。
 */
@Data
@TableName("patient_points")
public class PatientPoints {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long patientId;
    private Integer balance;
    private LocalDateTime updatedAt;
}
