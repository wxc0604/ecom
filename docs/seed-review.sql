USE ecom_ai;

CREATE TABLE IF NOT EXISTS review (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  order_no VARCHAR(32) NOT NULL,
  user_id BIGINT NOT NULL,
  user_nickname VARCHAR(50),
  product_id BIGINT NOT NULL,
  sku_id BIGINT,
  spec VARCHAR(100),
  score TINYINT NOT NULL COMMENT '1-5 星',
  content VARCHAR(1000),
  images VARCHAR(2000) COMMENT '图片URL，逗号分隔',
  merchant_reply VARCHAR(500),
  replied_at DATETIME,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_order_product (order_id, product_id),
  KEY idx_product (product_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB COMMENT='商品评价';
