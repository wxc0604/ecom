-- AI 客服会话质检结果
CREATE TABLE IF NOT EXISTS `chat_quality` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `session_id`    VARCHAR(64)  NOT NULL,
  `user_id`       BIGINT       DEFAULT NULL,
  `score`         INT          NOT NULL COMMENT '综合分 0-100',
  `accuracy`      INT          DEFAULT NULL COMMENT '准确性 0-100',
  `resolution`    INT          DEFAULT NULL COMMENT '解决率 0-100',
  `attitude`      INT          DEFAULT NULL COMMENT '服务态度 0-100',
  `efficiency`    INT          DEFAULT NULL COMMENT '效率 0-100',
  `tags`          VARCHAR(255) DEFAULT NULL COMMENT '问题/亮点标签，逗号分隔',
  `summary`       VARCHAR(500) DEFAULT NULL,
  `suggestion`    VARCHAR(500) DEFAULT NULL,
  `message_count` INT          DEFAULT 0,
  `created_at`    DATETIME     DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_session` (`session_id`),
  KEY `idx_score` (`score`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 客服质检结果';
