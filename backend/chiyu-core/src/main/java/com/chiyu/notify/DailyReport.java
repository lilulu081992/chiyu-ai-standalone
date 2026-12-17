package com.chiyu.notify;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 每日日报。
 * <p>
 * 这是留存的关键：门店老板不看你做了多少技术，只看这几个数——
 * 今天接了多少通、新建了几个预约、其中到店多少、有没有漏掉的。
 * <p>
 * R6-P0-3：{@code appointments} 是「当日新建预约总数」，不随预约状态（到店/完成/取消）回退；
 * 到店转化单独由 {@code arrivedAppointments / notArrivedAppointments / arrivalRate} 表达，
 * 避免到诊后日报把「成功预约」写回 0。
 * <p>
 * {@code tenantId} 只给通知通道用（要按门店找到负责人的公众号绑定关系），
 * 对前端没意义，标 {@link JsonIgnore} 保证接口返回体与改造前完全一致。
 */
public record DailyReport(
        @JsonIgnore
        Long tenantId,
        String storeName,
        String date,
        int totalCalls,
        int aiHandledCalls,
        int appointments,
        int arrivedAppointments,
        int notArrivedAppointments,
        int transfers,
        int fallbackCount,
        List<String> highlights
) {

    /** 接听率 = AI 处理 / 总来电。record 的计算方法需显式标注才会被 Jackson 序列化 */
    @JsonProperty("answerRate")
    public int answerRate() {
        return totalCalls == 0 ? 0 : Math.round(aiHandledCalls * 100f / totalCalls);
    }

    /** 到诊率 = 已到店 / 新建预约数 */
    @JsonProperty("arrivalRate")
    public int arrivalRate() {
        return appointments == 0 ? 0 : Math.round(arrivedAppointments * 100f / appointments);
    }

    /** 推送文本（供页面预览与编辑后再推送） */
    @JsonProperty("text")
    public String text() {
        return toText();
    }

    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append("【").append(storeName).append(" ").append(date).append(" 服务日报】\n");
        sb.append("来电 ").append(totalCalls).append(" 通，AI 接听 ").append(aiHandledCalls)
                .append(" 通（接听率 ").append(answerRate()).append("%）\n");
        sb.append("今日预约 ").append(appointments).append(" 个（已到店 ").append(arrivedAppointments)
                .append(" 个、未到店 ").append(notArrivedAppointments).append(" 个，到诊率 ")
                .append(arrivalRate()).append("%）");
        if (transfers > 0) {
            sb.append("，转人工 ").append(transfers).append(" 通");
        }
        if (fallbackCount > 0) {
            sb.append("，降级 ").append(fallbackCount).append(" 次");
        }
        sb.append("\n");
        if (highlights != null && !highlights.isEmpty()) {
            sb.append("建议关注：\n");
            highlights.forEach(h -> sb.append("- ").append(h).append("\n"));
        }
        return sb.toString();
    }
}
