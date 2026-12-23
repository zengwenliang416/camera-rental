-- Rollback for migrations/20261224_065_rental_carry_trip_concert.sql.
-- Run only after the application version that writes these columns is stopped or rolled back, and before
-- the 064 and 063 rollbacks. Concert dates and names recorded on carry trips are lost; trips and lines stay.
SET NAMES utf8mb4;

ALTER TABLE `rental_carry_trip`
  DROP INDEX `idx_carry_trip_concert`,
  DROP COLUMN `concert_name`,
  DROP COLUMN `concert_date`;
