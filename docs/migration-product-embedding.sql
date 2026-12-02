-- 商品语义搜索：每个上架商品一条 1024 维向量
-- 执行一次即可（幂等）
CREATE TABLE IF NOT EXISTS `product_embedding` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `product_id`   BIGINT       NOT NULL,
  `content_hash` CHAR(32)     NOT NULL COMMENT '商品文本的 MD5，用来判断是否需要重新向量化',
  `embedding`    MEDIUMTEXT   NOT NULL COMMENT 'JSON 数组，1024 维（BAAI/bge-m3）',
  `updated_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_product` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品向量索引（语义搜索用）';
