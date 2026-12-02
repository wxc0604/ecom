-- 演示用秒杀活动（可重复执行：先清掉同名前缀的演示活动）
DELETE FROM `seckill_activity` WHERE `title` LIKE '【演示】%';

-- 正在进行：耳机
INSERT INTO `seckill_activity`
  (`shop_id`, `product_id`, `sku_id`, `title`, `seckill_price`, `total_stock`, `start_at`, `end_at`, `status`)
SELECT `shop_id`, `id`, 1, '【演示】轻羽耳机 Pro 限时秒杀', 199.00, 30,
       DATE_SUB(NOW(), INTERVAL 5 MINUTE), DATE_ADD(NOW(), INTERVAL 2 HOUR), 'ACTIVE'
FROM `product` WHERE `id` = 1;

-- 正在进行：榨汁杯
INSERT INTO `seckill_activity`
  (`shop_id`, `product_id`, `sku_id`, `title`, `seckill_price`, `total_stock`, `start_at`, `end_at`, `status`)
SELECT `shop_id`, `id`, 14, '【演示】便携榨汁杯 5 折抢', 49.00, 50,
       DATE_SUB(NOW(), INTERVAL 5 MINUTE), DATE_ADD(NOW(), INTERVAL 3 HOUR), 'ACTIVE'
FROM `product` WHERE `id` = 7;

-- 即将开始：蓝牙音箱
INSERT INTO `seckill_activity`
  (`shop_id`, `product_id`, `sku_id`, `title`, `seckill_price`, `total_stock`, `start_at`, `end_at`, `status`)
SELECT `shop_id`, `id`, 31, '【演示】蓝牙音箱 半价预告', 129.00, 20,
       DATE_ADD(NOW(), INTERVAL 30 MINUTE), DATE_ADD(NOW(), INTERVAL 4 HOUR), 'ACTIVE'
FROM `product` WHERE `id` = 16;
