-- One row per channel order: the latest seller-remark question sent to the AI and how it was answered.
-- The sync, push and backfill paths reuse a recorded answer while the remark, reference date, parse version
-- and model are unchanged; failed calls are retried after a growing delay counted from when the call returned. Additive only and safe to re-run;
-- rollback script: sql/mysql/rollback/20261225_066_xianyu_order_remark_ai_attempt.rollback.sql
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `xianyu_order_remark_ai_attempt` (
  `xianyu_order_id` bigint NOT NULL COMMENT '闲鱼渠道订单 ID（xianyu_order.id）',
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `remark_sha256` char(64) NOT NULL COMMENT '提问时卖家备注原文的 SHA-256，不存原文',
  `reference_date` date NOT NULL COMMENT '提问时的订单参考日期（上海自然日）',
  `parse_version` varchar(64) NOT NULL COMMENT '提问时的备注解析版本',
  `model` varchar(255) NOT NULL COMMENT '提问时的 AI 模型标识',
  `outcome` varchar(16) NOT NULL COMMENT 'ACCEPTED 认出租期 / REJECTED 答了但信息不足或不可接受 / FAILED 调用失败或返回内容无法解析',
  `consecutive_failures` int NOT NULL DEFAULT 0 COMMENT '同一问题连续调用失败次数；只有 FAILED 大于 0',
  `attempted_at` datetime NOT NULL COMMENT '最近一次调用结束（拿到答复或报错）的时间（上海时间）；重试间隔从这里算起',
  `billable_start_date` date DEFAULT NULL COMMENT 'ACCEPTED 时 AI 给出的计租开始日期',
  `billable_end_date` date DEFAULT NULL COMMENT 'ACCEPTED 时 AI 给出的计租结束日期',
  `ship_date` date DEFAULT NULL COMMENT 'ACCEPTED 时 AI 给出的发货日期',
  `receive_date` date DEFAULT NULL COMMENT 'ACCEPTED 时 AI 给出的收货日期',
  `return_date` date DEFAULT NULL COMMENT 'ACCEPTED 时 AI 给出的发回日期',
  `confidence` decimal(5,4) DEFAULT NULL COMMENT 'ACCEPTED 时 AI 置信度',
  `evidence_json` text COMMENT 'ACCEPTED 时不含原文的证据字段 JSON',
  `creator` varchar(64) NOT NULL DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) NOT NULL DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`xianyu_order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='闲鱼订单卖家备注最近一次 AI 识别记录';
