package com.chiyu.dto;

import java.util.List;

/** 消息触达的写入命令。 */
public final class MessageCommands {

    private MessageCommands() {
    }

    public record TemplateCommand(String scene, String channel, String title, String content) {
    }

    /**
     * 发送消息。
     * <p>
     * patientIds 支持多选群发，同一次群发共用 batchNo，记录页可按批次筛选；
     * 传 templateId 时后端用模板内容并按患者替换变量，未传则用请求里的 title/content。
     */
    public record SendCommand(List<Long> patientIds, String channel, String scene, Long templateId,
                              String title, String content) {
    }
}
