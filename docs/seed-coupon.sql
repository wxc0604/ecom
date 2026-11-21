USE ecom_ai;

CREATE TABLE IF NOT EXISTS coupon_template (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  shop_id BIGINT NULL COMMENT 'NULL=平台券',
  name VARCHAR(100) NOT NULL,
  type VARCHAR(20) NOT NULL COMMENT 'AMOUNT 满减 / DISCOUNT 折扣',
  threshold DECIMAL(10,2) DEFAULT 0 COMMENT '使用门槛',
  amount DECIMAL(10,2) NULL COMMENT '减免金额',
  discount DECIMAL(4,2) NULL COMMENT '折扣率，如 0.90',
  total INT DEFAULT 0 COMMENT '发行量',
  received INT DEFAULT 0 COMMENT '已领取',
  start_at DATETIME NULL,
  end_at DATETIME NULL,
  status TINYINT DEFAULT 1,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB COMMENT='优惠券模板';

CREATE TABLE IF NOT EXISTS user_coupon (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  template_id BIGINT NOT NULL,
  status VARCHAR(20) DEFAULT 'UNUSED' COMMENT 'UNUSED/USED/EXPIRED',
  order_no VARCHAR(32) NULL,
  received_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  used_at DATETIME NULL,
  UNIQUE KEY uk_user_tpl (user_id, template_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB COMMENT='用户优惠券';

ALTER TABLE orders ADD COLUMN discount_amount DECIMAL(10,2) DEFAULT 0 AFTER total_amount;

-- 演示券
INSERT INTO coupon_template (shop_id,name,type,threshold,amount,discount,total,start_at,end_at,status) VALUES
(NULL,'新人专享券 · 满100减20','AMOUNT',100,20,NULL,1000,'2026-01-01 00:00:00','2027-12-31 23:59:59',1),
(NULL,'平台通用券 · 满300减50','AMOUNT',300,50,NULL,500,'2026-01-01 00:00:00','2027-12-31 23:59:59',1),
(NULL,'全场9折券 · 满200可用','DISCOUNT',200,NULL,0.90,300,'2026-01-01 00:00:00','2027-12-31 23:59:59',1),
(1,'店铺券 · 满500减80','AMOUNT',500,80,NULL,200,'2026-01-01 00:00:00','2027-12-31 23:59:59',1)
ON DUPLICATE KEY UPDATE name = VALUES(name);
