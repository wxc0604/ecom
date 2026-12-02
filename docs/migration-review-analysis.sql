-- AI 评价分析：每条评价一条记录
CREATE TABLE IF NOT EXISTS `review_analysis` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `review_id`       BIGINT       NOT NULL,
  `sentiment`       VARCHAR(20)  NOT NULL COMMENT 'POSITIVE / NEUTRAL / NEGATIVE',
  `risk_level`      VARCHAR(20)  NOT NULL COMMENT 'LOW / MEDIUM / HIGH',
  `tags`            VARCHAR(255) DEFAULT NULL COMMENT '问题标签，逗号分隔',
  `summary`         VARCHAR(500) DEFAULT NULL COMMENT '一句话摘要',
  `suggested_reply` VARCHAR(500) DEFAULT NULL COMMENT 'AI 建议的商家回复',
  `created_at`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_review` (`review_id`),
  KEY `idx_risk` (`risk_level`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 评价情感分析';
