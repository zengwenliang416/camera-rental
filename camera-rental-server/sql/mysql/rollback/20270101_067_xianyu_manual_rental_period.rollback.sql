-- Rollback for migrations/20270101_067_xianyu_manual_rental_period.sql.
-- Run only after the application version that writes these objects is stopped or rolled back. Dates that staff filled
-- by hand stay on xianyu_order, rental_order, rental_order_item and rental_schedule and keep being fulfilled; the
-- previous version treats them as remark plans, so a later remark with other dates replaces them. The save records in
-- xianyu_order_rental_period_entry are dropped: export them before rolling back production. Safe to re-run.
SET NAMES utf8mb4;

DELETE FROM `system_role_menu` WHERE `menu_id` = 7012;
DELETE FROM `system_menu` WHERE `id` = 7012 AND `permission` = 'rental:xianyu:period:update';

DROP TABLE IF EXISTS `xianyu_order_rental_period_entry`;

SET @rental_period_source_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'xianyu_order' AND column_name = 'rental_period_source');
SET @rental_period_source_ddl = IF(@rental_period_source_exists = 1,
  'ALTER TABLE `xianyu_order` DROP COLUMN `rental_period_source`',
  'SELECT 1');
PREPARE rental_period_source_stmt FROM @rental_period_source_ddl;
EXECUTE rental_period_source_stmt;
DEALLOCATE PREPARE rental_period_source_stmt;
