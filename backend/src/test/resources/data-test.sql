-- 测试最小数据集（每个测试方法前执行，先清理再插入）
DELETE FROM order_item WHERE order_id IN (9001, 9002, 9003, 9004);
DELETE FROM orders WHERE id IN (9001, 9002, 9003, 9004);
DELETE FROM seckill_record WHERE activity_id = 9001;
DELETE FROM seckill_activity WHERE id = 9001;
DELETE FROM sku WHERE id = 9001;
DELETE FROM product WHERE id = 9001;
DELETE FROM shop WHERE id = 9001;
DELETE FROM user_address WHERE user_id BETWEEN 9001 AND 9005;
DELETE FROM user WHERE id BETWEEN 9001 AND 9005;

INSERT INTO user (id, phone, nickname, password_hash, level, role, points, balance, status) VALUES
(9001, '19900000001', '测试用户A', 'x', 'NORMAL', 'USER', 0, 0, 1),
(9002, '19900000002', '测试用户B', 'x', 'NORMAL', 'USER', 0, 0, 1),
(9003, '19900000003', '测试商户', 'x', 'NORMAL', 'MERCHANT', 0, 0, 1),
(9004, '19900000004', '测试管理员', 'x', 'NORMAL', 'ADMIN', 0, 0, 1);

INSERT INTO shop (id, owner_user_id, name, description, status)
VALUES (9001, 9003, '测试店铺', '测试店铺', 'OPEN');

INSERT INTO product (id, shop_id, name, category, brand, description, selling_points,
                     price, cover_url, status, audit_status)
VALUES (9001, 9001, '测试商品', '数码', '测试', '【产品亮点】测试商品', '测试',
        100.00, '', 1, 'APPROVED');

INSERT INTO sku (id, product_id, spec, price, stock, status)
VALUES (9001, 9001, '默认', 100.00, 10, 1);

-- A：2 件 DRAFT；B：别人的 PENDING；LOW：100 件，库存不足
INSERT INTO orders (id, order_no, user_id, shop_id, status, total_amount, created_at) VALUES
(9001, 'TEST-DRAFT-A', 9001, 9001, 'DRAFT', 200.00, NOW()),
(9002, 'TEST-PENDING-B', 9002, 9001, 'PENDING', 100.00, NOW()),
(9003, 'TEST-DRAFT-LOW', 9001, 9001, 'DRAFT', 10000.00, NOW()),
(9004, 'TEST-PAID-SALES', 9001, 9001, 'PAID', 300.00, NOW());

INSERT INTO order_item (id, order_id, sku_id, product_name, spec, qty, price) VALUES
(9001, 9001, 9001, '测试商品', '默认', 2, 100.00),
(9002, 9002, 9001, '测试商品', '默认', 1, 100.00),
(9003, 9003, 9001, '测试商品', '默认', 100, 100.00),
(9004, 9004, 9001, '测试商品', '默认', 3, 100.00);

INSERT INTO seckill_activity
(id, shop_id, product_id, sku_id, title, seckill_price, total_stock, start_at, end_at, status)
VALUES (9001, 9001, 9001, 9001, '测试秒杀', 50.00, 5,
        DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_ADD(NOW(), INTERVAL 1 HOUR), 'ACTIVE');
