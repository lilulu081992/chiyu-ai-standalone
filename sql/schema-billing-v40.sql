-- -----------------------------------------------------------------------------
-- v40 收费强关联价目表：明细引用 charge_item 并保存价格快照
-- 说明：存量数据不回溯关联，item_name / unit_price 已是当时的名称与价格快照，
--       manual=0 的历史行保持原值即可继续查询与退费。
-- -----------------------------------------------------------------------------
ALTER TABLE `bill_item`
  ADD COLUMN `charge_item_id` BIGINT        DEFAULT NULL COMMENT '价目 ID，价格快照来源' AFTER `bill_id`,
  ADD COLUMN `item_code`      VARCHAR(32)   DEFAULT NULL COMMENT '价目编码快照' AFTER `charge_item_id`,
  ADD COLUMN `category`       VARCHAR(64)   DEFAULT NULL COMMENT '项目分类快照' AFTER `item_code`,
  ADD COLUMN `billing_unit`   VARCHAR(16)   DEFAULT NULL COMMENT '计价单位快照' AFTER `category`,
  ADD COLUMN `insurance_type` VARCHAR(16)   DEFAULT NULL COMMENT '医保类别快照' AFTER `billing_unit`,
  ADD COLUMN `standard_price` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '价目标准价快照' AFTER `insurance_type`,
  ADD COLUMN `manual_item`    TINYINT       NOT NULL DEFAULT 0 COMMENT '1=手工项，未引用价目' AFTER `standard_price`;

ALTER TABLE `medical_record_item`
  ADD COLUMN `charge_item_id` BIGINT        DEFAULT NULL COMMENT '价目 ID，价格快照来源' AFTER `service_item_id`,
  ADD COLUMN `item_code`      VARCHAR(32)   DEFAULT NULL COMMENT '价目编码快照' AFTER `charge_item_id`,
  ADD COLUMN `billing_unit`   VARCHAR(16)   DEFAULT NULL COMMENT '计价单位快照' AFTER `item_code`,
  ADD COLUMN `insurance_type` VARCHAR(16)   DEFAULT NULL COMMENT '医保类别快照' AFTER `billing_unit`,
  ADD COLUMN `standard_price` DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '价目标准价快照' AFTER `insurance_type`;

CREATE INDEX `idx_bi_charge` ON `bill_item` (`tenant_id`, `charge_item_id`);
