USE ecom_ai;

-- 再补 180 笔订单，集中在热销 SKU 上，数量 2~6 件
INSERT INTO orders (order_no, user_id, shop_id, receiver, receiver_phone, address,
                    status, total_amount, pay_channel, created_at, pay_at, ship_at, finish_at)
WITH RECURSIVE seq AS (
  SELECT 1 AS n
  UNION ALL
  SELECT n + 1 FROM seq WHERE n < 180
)
SELECT
  CONCAT('SX', LPAD(n, 4, '0')),
  1000 + (n MOD 6),
  1,
  ELT(1 + (n MOD 5), '张三', '李四', '王五', '赵六', '孙七'),
  CONCAT('139', LPAD(20000000 + n * 271, 8, '0')),
  ELT(1 + (n MOD 3),
      '重庆市渝北区龙溪街道 88 号',
      '成都市武侯区天府大道 100 号',
      '杭州市西湖区文三路 200 号'),
  ELT(1 + (n MOD 4), 'DELIVERED', 'DELIVERED', 'SHIPPED', 'PAID'),
  0,
  ELT(1 + (n MOD 3), 'WECHAT', 'ALIPAY', 'BALANCE'),
  DATE_SUB(NOW(), INTERVAL (n * 11 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 11 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 11 MOD 30) DAY),
  DATE_SUB(NOW(), INTERVAL (n * 11 MOD 30) DAY)
FROM seq
WHERE NOT EXISTS (
  SELECT 1 FROM orders o WHERE o.order_no = CONCAT('SX', LPAD(seq.n, 4, '0'))
);

-- 明细：只在前 20 个 SKU 里轮询（这些是主推款），数量 2~6
INSERT INTO order_item (order_id, sku_id, product_name, spec, qty, price)
WITH sk AS (
  SELECT id, product_id, spec, price,
         ROW_NUMBER() OVER (ORDER BY id) - 1 AS rn
  FROM sku
  ORDER BY id
  LIMIT 20
)
SELECT o.id, s.id, p.name, s.spec, 2 + (o.id MOD 5), s.price
FROM orders o
JOIN (SELECT id, product_id, spec, price, ROW_NUMBER() OVER (ORDER BY id) - 1 AS rn
      FROM (SELECT * FROM sku ORDER BY id LIMIT 20) t) s
  ON s.rn = (o.id * 7) MOD 20
JOIN product p ON p.id = s.product_id
WHERE o.order_no LIKE 'SX%'
  AND NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.id);

-- 重算金额
UPDATE orders o
JOIN (
  SELECT order_id, SUM(price * qty) AS t
  FROM order_item
  GROUP BY order_id
) x ON x.order_id = o.id
SET o.total_amount = x.t
WHERE o.order_no LIKE 'SX%';

-- 时间线
UPDATE orders SET ship_at = DATE_ADD(created_at, INTERVAL 1 DAY),
                  finish_at = DATE_ADD(created_at, INTERVAL 3 DAY)
WHERE order_no LIKE 'SX%' AND status = 'DELIVERED';
UPDATE orders SET ship_at = DATE_ADD(created_at, INTERVAL 1 DAY), finish_at = NULL
WHERE order_no LIKE 'SX%' AND status = 'SHIPPED';
UPDATE orders SET ship_at = NULL, finish_at = NULL
WHERE order_no LIKE 'SX%' AND status = 'PAID';
