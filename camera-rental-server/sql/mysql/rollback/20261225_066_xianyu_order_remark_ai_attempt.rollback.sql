-- Rollback for migrations/20261225_066_xianyu_order_remark_ai_attempt.sql.
-- Run only after the application version that writes this table is stopped or rolled back. Orders keep their
-- parsed rental periods; the previous version asks the AI again on every sync for remarks it could not read.
SET NAMES utf8mb4;

DROP TABLE IF EXISTS `xianyu_order_remark_ai_attempt`;
