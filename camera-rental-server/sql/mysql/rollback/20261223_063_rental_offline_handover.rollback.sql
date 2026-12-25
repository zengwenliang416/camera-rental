-- Rollback for migrations/20261223_063_rental_offline_handover.sql.
-- Run only after the application version that writes these tables is stopped or rolled back.
-- Devices still out offline (rental_offline_handover.status = 'OUT') keep rental_device.status = 'RENTED';
-- check them in or reset them deliberately before dropping, otherwise their customer link is lost.
SET NAMES utf8mb4;

DROP TABLE IF EXISTS `rental_carry_trip_line`;
DROP TABLE IF EXISTS `rental_carry_trip`;
DROP TABLE IF EXISTS `rental_offline_handover`;
