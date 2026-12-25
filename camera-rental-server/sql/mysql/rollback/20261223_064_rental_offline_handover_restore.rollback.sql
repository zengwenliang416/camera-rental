-- Rollback for migrations/20261223_064_rental_offline_handover_restore.sql.
-- Run only after the application version that writes these columns is stopped or rolled back, and
-- before rollback/20261223_063_rental_offline_handover.rollback.sql. Restore history is lost; device
-- status is not touched.
SET NAMES utf8mb4;

ALTER TABLE `rental_offline_handover`
  DROP INDEX `uk_offline_handover_restore_key`,
  DROP COLUMN `restore_time`,
  DROP COLUMN `restore_user_id`,
  DROP COLUMN `restore_request_key`;
