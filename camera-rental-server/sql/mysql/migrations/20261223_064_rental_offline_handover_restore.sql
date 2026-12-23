-- Staff offline repair restore: who put a device that was sent to repair at offline check-in back
-- into stock, and when. Additive only; rollback script:
-- sql/mysql/rollback/20261223_064_rental_offline_handover_restore.rollback.sql
SET NAMES utf8mb4;

ALTER TABLE `rental_offline_handover`
  ADD COLUMN `restore_request_key` varchar(64) DEFAULT NULL COMMENT '恢复可租请求编号（幂等）' AFTER `return_note`,
  ADD COLUMN `restore_user_id` bigint DEFAULT NULL COMMENT '恢复可租的经手员工' AFTER `restore_request_key`,
  ADD COLUMN `restore_time` datetime DEFAULT NULL COMMENT '恢复可租时间；为空且 status = MAINTENANCE 表示仍在线下维修中' AFTER `restore_user_id`,
  ADD UNIQUE KEY `uk_offline_handover_restore_key` (`tenant_id`, `restore_request_key`);
