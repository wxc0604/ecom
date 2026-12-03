USE ecom_ai;

CREATE TABLE IF NOT EXISTS shop (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  owner_user_id BIGINT NOT NULL,
  name VARCHAR(100) NOT NULL,
  logo VARCHAR(500),
  description VARCHAR(500),
  status VARCHAR(20) DEFAULT 'OPEN' COMMENT 'OPEN/FROZEN',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_owner (owner_user_id)
) ENGINE=InnoDB COMMENT='店铺';

-- 商品归属店铺
ALTER TABLE product ADD COLUMN shop_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- 订单归属店铺
ALTER TABLE orders ADD COLUMN shop_id BIGINT NULL AFTER session_id;

-- 演示店铺：店主为演示账号 1001
INSERT INTO shop (id, owner_user_id, name, description, status)
VALUES (1, 1001, '星选优选旗舰店', '专注数码、家居与运动好物', 'OPEN')
ON DUPLICATE KEY UPDATE name = VALUES(name);

UPDATE product SET shop_id = 1 WHERE shop_id IS NULL OR shop_id = 0;
UPDATE orders SET shop_id = 1 WHERE shop_id IS NULL;
