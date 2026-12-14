package com.chiyu.dto;

import java.util.List;

/** 语音热词请求体。 */
public final class VoiceCommands {

    private VoiceCommands() {
    }

    /** 新建/编辑热词。 */
    public record HotwordCommand(String word, String category, Boolean enabled) {
    }

    /** 批量导入：按换行或中英文逗号拆分。 */
    public record ImportCommand(String text, String category) {
    }

    /** 语音转写命中上报。 */
    public record HitCommand(List<String> words) {
    }
}
