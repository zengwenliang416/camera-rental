-- Staff offline handover without an order: one row per device checkout, plus the carry list
-- (带货清单) a staff member scans before leaving. Additive only; rollback script:
-- sql/mysql/rollback/20261223_063_rental_offline_handover.rollback.sql
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `rental_offline_handover` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `device_id` bigint NOT NULL COMMENT '设备 ID（rental_device.id）',
  `open_device_id` bigint DEFAULT NULL COMMENT '未入库时等于 device_id，入库或转维修后置空；唯一约束保证同一设备只有一条未入库记录',
  `customer_id` bigint NOT NULL COMMENT '线下客户主档 ID（rental_customer.id）',
  `status` varchar(16) NOT NULL COMMENT 'OUT 已出库 / RETURNED 已入库 / MAINTENANCE 已转维修',
  `expected_return_date` date DEFAULT NULL COMMENT '预计归还日期（Asia/Shanghai 业务日期，含当天）',
  `checkout_request_key` varchar(64) NOT NULL COMMENT '出库请求编号，重复提交幂等',
  `checkout_user_id` bigint NOT NULL COMMENT '出库经手员工',
  `checkout_time` datetime NOT NULL COMMENT '出库时间',
  `return_request_key` varchar(64) DEFAULT NULL COMMENT '入库请求编号，重复提交幂等',
  `return_user_id` bigint DEFAULT NULL COMMENT '入库经手员工',
  `return_time` datetime DEFAULT NULL COMMENT '入库或转维修时间',
  `return_note` varchar(255) DEFAULT NULL COMMENT '转维修说明',
  `creator` varchar(64) NOT NULL DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) NOT NULL DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_offline_handover_checkout_key` (`tenant_id`, `checkout_request_key`),
  UNIQUE KEY `uk_offline_handover_return_key` (`tenant_id`, `return_request_key`),
  UNIQUE KEY `uk_offline_handover_open_device` (`tenant_id`, `open_device_id`),
  KEY `idx_offline_handover_device` (`tenant_id`, `device_id`, `id`),
  KEY `idx_offline_handover_checkout_time` (`tenant_id`, `checkout_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工线下交付出入库记录';

CREATE TABLE IF NOT EXISTS `rental_carry_trip` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `owner_user_id` bigint NOT NULL COMMENT '带货员工',
  `open_owner_id` bigint DEFAULT NULL COMMENT '进行中时等于 owner_user_id，结束后置空；唯一约束保证每人只有一张进行中的清单',
  `status` varchar(16) NOT NULL COMMENT 'OPEN 进行中 / CLOSED 已结束',
  `started_at` datetime NOT NULL COMMENT '开始时间',
  `closed_at` datetime DEFAULT NULL COMMENT '结束时间',
  `creator` varchar(64) NOT NULL DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) NOT NULL DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_carry_trip_open_owner` (`tenant_id`, `open_owner_id`),
  KEY `idx_carry_trip_started` (`tenant_id`, `started_at`),
  KEY `idx_carry_trip_owner_started` (`tenant_id`, `owner_user_id`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工带货清单';

CREATE TABLE IF NOT EXISTS `rental_carry_trip_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `trip_id` bigint NOT NULL COMMENT '带货清单 ID（rental_carry_trip.id）',
  `device_id` bigint NOT NULL COMMENT '设备 ID（rental_device.id）',
  `removed` bit(1) NOT NULL DEFAULT b'0' COMMENT '员工从清单移除；重新扫码恢复',
  `creator` varchar(64) NOT NULL DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) NOT NULL DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_carry_trip_line_device` (`tenant_id`, `trip_id`, `device_id`),
  KEY `idx_carry_trip_line_device` (`tenant_id`, `device_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工带货清单设备';
