DROP TABLE IF EXISTS rental_device_assignment;
DROP TABLE IF EXISTS xianyu_order;

CREATE TABLE xianyu_order (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    xianyu_item_id VARCHAR(64),
    xgj_product_id VARCHAR(64),
    xgj_sku_id VARCHAR(64),
    rental_order_id BIGINT,
    conversion_status VARCHAR(32),
    seller_remark VARCHAR(1024),
    remark_parse_version VARCHAR(64),
    remark_parse_status VARCHAR(32),
    remark_parse_source VARCHAR(16),
    rental_period_source VARCHAR(16) NOT NULL DEFAULT 'REMARK',
    order_time TIMESTAMP,
    source_created_at TIMESTAMP,
    source_updated_at TIMESTAMP,
    deleted BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE rental_device_assignment (
    id BIGINT PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    rental_order_id BIGINT NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE
);
