USE ecom_ai;

CREATE TABLE IF NOT EXISTS user_favorite (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_product (user_id, product_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB COMMENT='商品收藏';

CREATE TABLE IF NOT EXISTS browse_history (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  viewed_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_product (user_id, product_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB COMMENT='浏览足迹';

ALTER TABLE orders
  ADD COLUMN points_used INT DEFAULT 0 COMMENT '使用积分数' AFTER discount_amount,
  ADD COLUMN points_discount DECIMAL(10,2) DEFAULT 0 COMMENT '积分抵扣金额' AFTER points_used;
