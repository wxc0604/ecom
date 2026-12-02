USE ecom_ai;

-- 商品审核状态
ALTER TABLE product
  ADD COLUMN audit_status VARCHAR(20) DEFAULT 'APPROVED' COMMENT 'PENDING/APPROVED/REJECTED' AFTER status,
  ADD COLUMN audit_remark VARCHAR(200) NULL AFTER audit_status;

UPDATE product SET audit_status = 'APPROVED' WHERE audit_status IS NULL;

-- 站内消息
CREATE TABLE IF NOT EXISTS message (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(20) NOT NULL COMMENT 'ORDER/SYSTEM/REFUND/SHOP',
  title VARCHAR(100) NOT NULL,
  content VARCHAR(500),
  link VARCHAR(100) COMMENT '跳转标识，如 order:SOxxx',
  read_flag TINYINT DEFAULT 0,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_read (user_id, read_flag)
) ENGINE=InnoDB COMMENT='站内消息';
