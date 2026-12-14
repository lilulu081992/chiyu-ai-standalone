package com.chiyu.dto;

/** 备份中心请求体。 */
public final class BackupCommands {

    private BackupCommands() {
    }

    /**
     * 备份配置。
     *
     * @param autoBeforeRestore 还原前自动备份（null 表示不修改）
     * @param keepDays          保留天数，0=永久
     * @param dir               自定义目录，null 修改时表示清空回默认
     */
    public record ConfigCommand(Boolean autoBeforeRestore, Integer keepDays, String dir, Boolean autoBackup) {

        /** 兼容旧调用：未指定自动备份开关时保持原值。 */
        public ConfigCommand(Boolean autoBeforeRestore, Integer keepDays, String dir) {
            this(autoBeforeRestore, keepDays, dir, null);
        }
    }
}
