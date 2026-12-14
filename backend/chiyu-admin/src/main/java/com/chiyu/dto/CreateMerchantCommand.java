package com.chiyu.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 开通商户（含首店与管理员账号）参数。
 * <p>
 * 这是"给客户开号"的唯一入口：一次提交完成商户建档、首店开通、管理员账号创建，
 * 返回的初始密码只出现这一次（库里只存摘要，无法再查）。
 */
public record CreateMerchantCommand(
        @NotBlank(message = "不能为空") String name,
        String code,
        String contactName,
        String contactPhone,
        /** 服务起始日，为空取今天 */
        LocalDate serviceStart,
        /** 服务到期日；与 serviceMonths 二选一，都不填默认 12 个月 */
        LocalDate serviceEnd,
        Integer serviceMonths,
        Integer storeQuota,
        String remark,
        @NotNull(message = "不能为空") @Valid StoreCommand firstStore,
        /** 管理员登录名，建议填手机号 */
        @NotBlank(message = "不能为空") String adminUsername,
        String adminDisplayName,
        String adminPhone) {

    /** 计算实际到期日：优先显式日期，其次按月份数，最后默认 12 个月 */
    public LocalDate resolveServiceEnd() {
        if (serviceEnd != null) {
            return serviceEnd;
        }
        LocalDate start = serviceStart == null ? LocalDate.now() : serviceStart;
        int months = serviceMonths == null || serviceMonths <= 0 ? 12 : serviceMonths;
        return start.plusMonths(months);
    }

    public LocalDate resolveServiceStart() {
        return serviceStart == null ? LocalDate.now() : serviceStart;
    }
}
