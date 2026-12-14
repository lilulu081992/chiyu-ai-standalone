package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 患者预交款账户；余额是流水汇总的缓存，不信任请求直接写入。 */
@Data
@TableName("patient_account")
public class PatientAccount {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;
    private Long clinicPatientId;
    private BigDecimal balance;
    private LocalDateTime updatedAt;
}
