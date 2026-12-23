-- Concert on a staff carry trip: the show date (Asia/Shanghai) and the show name, both optional and set
-- together. Additive only and safe to re-run; rollback script:
-- sql/mysql/rollback/20261224_065_rental_carry_trip_concert.rollback.sql
SET NAMES utf8mb4;

SET @concert_date_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'rental_carry_trip' AND column_name = 'concert_date');
SET @concert_date_ddl = IF(@concert_date_exists = 0,
  'ALTER TABLE `rental_carry_trip` ADD COLUMN `concert_date` date DEFAULT NULL COMMENT ''演出日期（上海自然日）；与 concert_name 同时有值或同时为空'' AFTER `closed_at`',
  'SELECT 1');
PREPARE concert_date_stmt FROM @concert_date_ddl;
EXECUTE concert_date_stmt;
DEALLOCATE PREPARE concert_date_stmt;

SET @concert_name_exists = (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'rental_carry_trip' AND column_name = 'concert_name');
SET @concert_name_ddl = IF(@concert_name_exists = 0,
  'ALTER TABLE `rental_carry_trip` ADD COLUMN `concert_name` varchar(64) DEFAULT NULL COMMENT ''演出名称，服务端已去首尾空白、合并连续空白；同一场的判断不分大小写，由服务端统一规则完成'' AFTER `concert_date`',
  'SELECT 1');
PREPARE concert_name_stmt FROM @concert_name_ddl;
EXECUTE concert_name_stmt;
DEALLOCATE PREPARE concert_name_stmt;

SET @concert_index_exists = (SELECT COUNT(*) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'rental_carry_trip' AND index_name = 'idx_carry_trip_concert');
SET @concert_index_ddl = IF(@concert_index_exists = 0,
  'ALTER TABLE `rental_carry_trip` ADD INDEX `idx_carry_trip_concert` (`tenant_id`, `concert_date`)',
  'SELECT 1');
PREPARE concert_index_stmt FROM @concert_index_ddl;
EXECUTE concert_index_stmt;
DEALLOCATE PREPARE concert_index_stmt;
