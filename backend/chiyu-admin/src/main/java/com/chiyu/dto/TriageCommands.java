package com.chiyu.dto;

/** 分诊叫号的写入命令。 */
public final class TriageCommands {

    private TriageCommands() {
    }

    /** 目标状态：CALLED / IN_TREATMENT / SKIPPED / DONE / CANCELLED */
    public record StatusCommand(String status) {
    }

    /** 优先级：NORMAL / URGENT / VIP */
    public record PriorityCommand(String priority) {
    }
}
