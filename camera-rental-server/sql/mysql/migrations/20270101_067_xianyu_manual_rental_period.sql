-- Staff can fill a Xianyu order's ship, receive and return dates by hand when the seller remark does not give all
-- three. xianyu_order.rental_period_source says whether the effective plan came from the remark or from a person;
-- every manual save is kept in xianyu_order_rental_period_entry (insert only), with a digest of the seller remark
-- it was made against. The new button permission goes to every role that can already ship Xianyu orders.
-- Additive only and safe to re-run;
-- rollback script: sql/mysql/rollback/20270101_067_xianyu_manual_rental_period.rollback.sql
SET NAMES utf8mb4;

SET @rental_period_source_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'xianyu_order' AND column_name = 'rental_period_source');
SET @rental_period_source_ddl = IF(@rental_period_source_exists = 0,
  'ALTER TABLE `xianyu_order` ADD COLUMN `rental_period_source` varchar(16) NOT NULL DEFAULT ''REMARK'' COMMENT ''生效租期来源：REMARK 卖家备注 / MANUAL 员工手工填写'' AFTER `rental_period_reason_code`',
  'SELECT 1');
PREPARE rental_period_source_stmt FROM @rental_period_source_ddl;
EXECUTE rental_period_source_stmt;
DEALLOCATE PREPARE rental_period_source_stmt;

CREATE TABLE IF NOT EXISTS `xianyu_order_rental_period_entry` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `xianyu_order_id` bigint NOT NULL COMMENT '闲鱼渠道订单 ID（xianyu_order.id）',
  `rental_order_id` bigint NOT NULL COMMENT '内部租赁订单 ID（rental_order.id）',
  `ship_date` date NOT NULL COMMENT '填写的发货日期',
  `receive_date` date NOT NULL COMMENT '填写的收货日期',
  `return_date` date NOT NULL COMMENT '填写的发回日期',
  `billable_start_date` date NOT NULL COMMENT '由此得出的计租开始日期（收货次日）',
  `billable_end_date` date NOT NULL COMMENT '由此得出的计租结束日期（发回日）',
  `change_type` varchar(32) NOT NULL COMMENT '相对保存前生效计划的变化：INITIAL / UNCHANGED / EXTENSION / EARLY_RETURN / RESCHEDULE',
  `seller_remark_sha256` char(64) NOT NULL COMMENT '保存时卖家备注原文的 SHA-256，不存原文；之后备注变了才比对日期和结尾字',
  `creator` varchar(64) NOT NULL DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) NOT NULL DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  KEY `idx_xianyu_rental_period_entry_order` (`tenant_id`, `xianyu_order_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='闲鱼订单手工填写租期的保存记录，只增不改';

INSERT INTO `system_menu` (
  `id`, `name`, `permission`, `type`, `sort`, `parent_id`,
  `path`, `icon`, `component`, `component_name`, `status`,
  `visible`, `keep_alive`, `always_show`, `creator`, `create_time`, `updater`, `update_time`, `deleted`
) SELECT
  7012, '补填租期', 'rental:xianyu:period:update', 3, 4, 7010,
  '', '', NULL, NULL, 0,
  b'1', b'1', b'1', '1', NOW(), '1', NOW(), b'0'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM `system_menu` WHERE `id` = 7012);

INSERT INTO `system_role_menu` (
  `role_id`, `menu_id`, `creator`, `create_time`, `updater`, `update_time`, `deleted`, `tenant_id`
)
SELECT DISTINCT
  ship_role.`role_id`, 7012, '1', NOW(), '1', NOW(), b'0', ship_role.`tenant_id`
FROM `system_role_menu` ship_role
JOIN `system_menu` ship_menu
  ON ship_menu.`id` = ship_role.`menu_id`
 AND ship_menu.`permission` = 'rental:xianyu:ship'
 AND ship_menu.`deleted` = b'0'
WHERE ship_role.`deleted` = b'0'
  AND NOT EXISTS (
    SELECT 1
    FROM `system_role_menu` existing_role_menu
    WHERE existing_role_menu.`role_id` = ship_role.`role_id`
      AND existing_role_menu.`menu_id` = 7012
      AND existing_role_menu.`tenant_id` = ship_role.`tenant_id`
      AND existing_role_menu.`deleted` = b'0'
  );
