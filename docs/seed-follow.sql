USE ecom_ai;

CREATE TABLE IF NOT EXISTS shop_follow (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  shop_id BIGINT NOT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_shop (user_id, shop_id),
  KEY idx_shop (shop_id)
) ENGINE=InnoDB COMMENT='店铺关注';
