package com.chiyu.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 技工加工厂。
 * <p>
 * 加工单会快照厂名：厂家改名或停用后，历史单据显示的仍是下单时的名字，
 * 否则追溯时会出现「这单到底发给谁了」说不清。
 */
@Data
@TableName("lab_vendor")
public class LabVendor {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long tenantId;

    private String name;

    private String contact;

    private String phone;

    private String address;

    /** 默认加工周期（天），下单时用来推算预计交付日 */
    private Integer cycleDays;

    /** 1 合作中 / 0 停用 */
    private Integer status;

    private String remark;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
