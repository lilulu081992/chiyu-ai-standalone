package com.chiyu.dto;

import java.math.BigDecimal;

/**
 * 门店概览「本月运营」：到店、预约与收费。
 * <p>
 * 与 {@link StoreFinanceView} 分开：那份回答"我要交多少钱"（套餐与结算），
 * 这份回答"这个月生意怎么样"（到店人次、初诊复诊、预约与实收）。
 * 两张卡并排出现，数字必须能互相对上，所以收费部分与
 * {@code FinanceService.overview} 用同一口径：净收入 = 收款 - 退款，排除作废单。
 *
 * @param month             统计月份 YYYY-MM
 * @param visitPatients     就诊人数（按患者去重）
 * @param visitTimes        就诊人次（同一患者一个月来两次算两次）
 * @param firstVisitPatients 初诊人数：首次到店日期落在本月的患者
 * @param revisitPatients   复诊人数 = 就诊人数 - 初诊人数（当前月内，含本月第二次及以后）
 * @param appointmentCount  预约数（排除已取消与已改约的原单）
 * @param appointmentPatients 预约人数（按患者去重）
 * @param arrivedAppointments 预约到诊数：这些预约已经产生到诊记录
 * @param arrivalRate       预约到诊率（%），无预约时为空
 * @param revisitRate       复诊率（%）= 复诊人数 / 就诊人数，无就诊时为空
 * @param billCount         本期账单笔数
 * @param money             收费信息；非店长（STAFF）角色为 {@code null}，前端不展示
 */
public record StoreMonthlyView(
        String month,
        int visitPatients,
        int visitTimes,
        int firstVisitPatients,
        int revisitPatients,
        int appointmentCount,
        int appointmentPatients,
        int arrivedAppointments,
        Integer arrivalRate,
        Integer revisitRate,
        int billCount,
        Money money) {

    /**
     * 收费口径。
     * <p>
     * {@code received} 是实收（收款 - 退款），{@code receivable} 是应收，
     * {@code outstanding} 是欠费（应收 - 实收，负数按 0 计：预交款多收不算欠费）。
     */
    public record Money(
            BigDecimal received,
            BigDecimal receivable,
            BigDecimal outstanding,
            BigDecimal avgTicket,
            int paidBillCount) {
    }
}
