-- 秒杀活动：一个 SKU 一场活动
CREATE TABLE IF NOT EXISTS `seckill_activity` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT,
  `shop_id`       BIGINT        NOT NULL,
  `product_id`    BIGINT        NOT NULL,
  `sku_id`        BIGINT        NOT NULL,
  `title`         VARCHAR(120)  NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `total_stock`   INT           NOT NULL,
  `start_at`      DATETIME      NOT NULL,
  `end_at`        DATETIME      NOT NULL,
  `status`        VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / OFFLINE',
  `created_at`    DATETIME      DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_time` (`start_at`, `end_at`),
  KEY `idx_product` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动';

-- 抢购记录：唯一键保证「一人一单」，同时作为异步落单的凭据
CREATE TABLE IF NOT EXISTS `seckill_record` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT,
  `activity_id` BIGINT       NOT NULL,
  `user_id`     BIGINT       NOT NULL,
  `order_no`    VARCHAR(40)  DEFAULT NULL,
  `status`      VARCHAR(20)  NOT NULL COMMENT 'QUEUED / SUCCESS / FAILED / CANCELLED',
  `fail_reason` VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT CURRENT_TIMESTAMP,
  `updated_at`  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activity_user` (`activity_id`, `user_id`),
  KEY `idx_order_no` (`order_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀抢购记录';
