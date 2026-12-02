USE ecom_ai;

-- 1) 生成 60 笔历史订单（近 30 天，状态混合）
INSERT INTO orders (order_no, user_id, shop_id, receiver, receiver_phone, address,
                    status, total_amount, pay_channel, created_at, pay_at, ship_at, finish_at)
WITH RECURSIVE seq AS (
  SELECT 1 AS n
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 60
)
SELECT
  CONCAT('SD', LPAD(n, 4, '0')),
  1000 + (n MOD 5),
  1,
  ELT(1 + (n MOD 4), '张三', '李四', '王五', '赵六'),
  CONCAT('138', LPAD(10000000 + n * 137, 8, '0')),
  ELT(1 + (n MOD 3),
      '重庆市渝北区龙溪街道 88 号',
      '成都市武侯区天府大道 100 号',
      '上海市浦东新区张江路 66 号'),
  ELT(1 + (n MOD 3), 'DELIVERED', 'SHIPPED', 'PAID'),
  0,
  ELT(1 + (n MOD 3), 'WECHAT', 'ALIPAY', 'BALANCE'),
  DATE_SUB(NOW(), INTERVAL (n * 7 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 7 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 7 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 7 MOD 30) DAY)
FROM seq
WHERE NOT EXISTS (
  SELECT 1 FROM orders o WHERE o.order_no = CONCAT('SD', LPAD(seq.n, 4, '0'))
);

-- 2) 给这些订单写商品明细（按序号轮询 SKU）
INSERT INTO order_item (order_id, sku_id, product_name, spec, qty, price)
WITH sk AS (
  SELECT id, product_id, spec, price,
         ROW_NUMBER() OVER (ORDER BY id) - 1 AS rn,
         COUNT(*) OVER () AS total
  FROM sku
)
SELECT o.id, sk.id, p.name, sk.spec, 1 + (o.id MOD 2), sk.price
FROM orders o
JOIN sk ON sk.rn = (o.id * 13) MOD sk.total
JOIN product p ON p.id = sk.product_id
WHERE o.order_no LIKE 'SD%'
  AND NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.id);

-- 3) 部分订单再加一件商品，让客单价更真实
INSERT INTO order_item (order_id, sku_id, product_name, spec, qty, price)
WITH sk2 AS (
  SELECT id, product_id, spec, price,
         ROW_NUMBER() OVER (ORDER BY id) - 1 AS rn,
         COUNT(*) OVER () AS total
  FROM sku
)
SELECT o.id, sk2.id, p.name, sk2.spec, 1, sk2.price
FROM orders o
JOIN sk2 ON sk2.rn = (o.id * 7 + 5) MOD sk2.total
JOIN product p ON p.id = sk2.product_id
WHERE o.order_no LIKE 'SD%'
  AND (o.id MOD 3) = 0
  AND (SELECT COUNT(*) FROM order_item oi WHERE oi.order_id = o.id) = 1;

-- 4) 按明细重算订单金额
UPDATE orders o
JOIN (
  SELECT order_id, SUM(price * qty) AS t
  FROM order_item
  GROUP BY order_id
) x ON x.order_id = o.id
SET o.total_amount = x.t
WHERE o.order_no LIKE 'SD%';

-- 5) 按状态补齐时间线
UPDATE orders SET ship_at = DATE_ADD(created_at, INTERVAL 1 DAY),
                  finish_at = DATE_ADD(created_at, INTERVAL 3 DAY)
WHERE order_no LIKE 'SD%' AND status = 'DELIVERED';

UPDATE orders SET ship_at = DATE_ADD(created_at, INTERVAL 1 DAY), finish_at = NULL
WHERE order_no LIKE 'SD%' AND status = 'SHIPPED';

UPDATE orders SET ship_at = NULL, finish_at = NULL
WHERE order_no LIKE 'SD%' AND status = 'PAID';
