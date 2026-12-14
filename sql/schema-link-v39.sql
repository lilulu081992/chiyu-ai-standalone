-- -----------------------------------------------------------------------------
-- v39 收尾：定时备份开关 + 考勤排班与医生出诊联动
-- -----------------------------------------------------------------------------
ALTER TABLE `backup_config` ADD COLUMN `auto_backup` TINYINT NOT NULL DEFAULT 1
  COMMENT '每日定时自动备份，1=开启' AFTER `auto_before_restore`;

ALTER TABLE `employee` ADD COLUMN `doctor_id` BIGINT DEFAULT NULL
  COMMENT '关联医生档案，排班同步医生出诊' AFTER `department`;
