-- Add optional SKU images without changing existing products or SKU data.
USE ecom_ai;

SET @add_sku_cover = IF(
  EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sku' AND COLUMN_NAME = 'cover_url'
  ),
  'DO 0',
  'ALTER TABLE sku ADD COLUMN cover_url VARCHAR(500) DEFAULT NULL COMMENT ''规格图片，未设置时使用商品主图'' AFTER spec'
);
PREPARE add_sku_cover_stmt FROM @add_sku_cover;
EXECUTE add_sku_cover_stmt;
DEALLOCATE PREPARE add_sku_cover_stmt;
