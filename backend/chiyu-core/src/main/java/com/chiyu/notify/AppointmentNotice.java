package com.chiyu.notify;

import java.time.LocalDate;

/**
 * 预约通知内容。字段刻意精简到前台一眼能看完：
 * 谁、什么项目、什么时候、哪位医生、电话多少。
 */
public record AppointmentNotice(
        String storeName,
        String patientName,
        String patientPhoneMasked,
        String itemName,
        String doctorName,
        LocalDate date,
        String time
) {

    /** 拼成一条短信/企微消息 */
    public String toMessage() {
        return String.format("【新预约】%s %s %s 预约 %s %s %s，联系电话 %s。请及时确认并录入系统。",
                storeName,
                date == null ? "" : date.toString(),
                time == null ? "" : time,
                patientName,
                itemName == null ? "到店咨询" : itemName,
                doctorName == null ? "（未指定医生）" : doctorName,
                patientPhoneMasked);
    }
}
