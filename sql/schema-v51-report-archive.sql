-- v51 R6-P0-3 日报推送历史归档
CREATE TABLE IF NOT EXISTS `daily_report_archive` (
  `id` bigint NOT NULL,
  `tenant_id` bigint NOT NULL,
  `report_date` date NOT NULL,
  `built_text` text,
  `final_text` text,
  `edited` int DEFAULT 0,
  `push_status` varchar(32) DEFAULT NULL,
  `push_detail` varchar(255) DEFAULT NULL,
  `pushed_at` datetime DEFAULT NULL,
  `created_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_dra_tenant_date` (`tenant_id`, `report_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
