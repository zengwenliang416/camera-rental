-- Staff offline repair restore: who put a device that was sent to repair at offline check-in back
-- into stock, and when. Additive only and safe to re-run; rollback script:
-- sql/mysql/rollback/20261223_064_rental_offline_handover_restore.rollback.sql
SET NAMES utf8mb4;

SET @restore_request_key_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'rental_offline_handover' AND column_name = 'restore_request_key');
SET @restore_request_key_ddl = IF(@restore_request_key_exists = 0,
  'ALTER TABLE `rental_offline_handover` ADD COLUMN `restore_request_key` varchar(64) DEFAULT NULL COMMENT ''恢复可租请求编号（幂等）'' AFTER `return_note`',
  'SELECT 1');
PREPARE restore_request_key_stmt FROM @restore_request_key_ddl;
EXECUTE restore_request_key_stmt;
DEALLOCATE PREPARE restore_request_key_stmt;

SET @restore_user_id_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'rental_offline_handover' AND column_name = 'restore_user_id');
SET @restore_user_id_ddl = IF(@restore_user_id_exists = 0,
  'ALTER TABLE `rental_offline_handover` ADD COLUMN `restore_user_id` bigint DEFAULT NULL COMMENT ''恢复可租的经手员工'' AFTER `restore_request_key`',
  'SELECT 1');
PREPARE restore_user_id_stmt FROM @restore_user_id_ddl;
EXECUTE restore_user_id_stmt;
DEALLOCATE PREPARE restore_user_id_stmt;

SET @restore_time_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'rental_offline_handover' AND column_name = 'restore_time');
SET @restore_time_ddl = IF(@restore_time_exists = 0,
  'ALTER TABLE `rental_offline_handover` ADD COLUMN `restore_time` datetime DEFAULT NULL COMMENT ''恢复可租时间；为空且 status = MAINTENANCE 表示仍在线下维修中'' AFTER `restore_user_id`',
  'SELECT 1');
PREPARE restore_time_stmt FROM @restore_time_ddl;
EXECUTE restore_time_stmt;
DEALLOCATE PREPARE restore_time_stmt;

SET @restore_key_index_exists = (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'rental_offline_handover' AND index_name = 'uk_offline_handover_restore_key');
SET @restore_key_index_ddl = IF(@restore_key_index_exists = 0,
  'ALTER TABLE `rental_offline_handover` ADD UNIQUE KEY `uk_offline_handover_restore_key` (`tenant_id`, `restore_request_key`)',
  'SELECT 1');
PREPARE restore_key_index_stmt FROM @restore_key_index_ddl;
EXECUTE restore_key_index_stmt;
DEALLOCATE PREPARE restore_key_index_stmt;
