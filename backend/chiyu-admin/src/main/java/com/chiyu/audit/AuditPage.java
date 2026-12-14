package com.chiyu.audit;

import com.chiyu.domain.AuditLog;

import java.util.List;

/**
 * 操作日志的分页结果。
 * <p>
 * 为什么不直接把 {@code List<AuditLog>} 返回给前端：列表页必须知道"一共多少条"，
 * 才能显示"第 3 / 12 页"和禁用"下一页"。只给当前页数据，前端只能靠"这一页满了"
 * 猜后面还有没有，最后一页必然出现"点下一页是空的"。
 * <p>
 * {@code pages} 由后端算：四舍五入的方式各端写一遍最容易差一页，例如
 * 总量 41、每页 20 → 3 页（前端用 Math.round(41/20)=2 就少了一页）。
 *
 * @param items 当前页数据（已按时间倒序 + id 倒序，保证翻页不重不漏）
 * @param total 满足筛选条件的总条数
 * @param page  当前页码，从 1 开始
 * @param size  每页条数
 * @param pages 总页数；无数据时为 0
 */
public record AuditPage(List<AuditLog> items, long total, int page, int size, int pages) {

    public static AuditPage of(List<AuditLog> items, long total, int page, int size) {
        int pages = size <= 0 ? 0 : (int) ((total + size - 1) / size);
        return new AuditPage(items, total, page, size, pages);
    }
}
