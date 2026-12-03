-- 性能索引（执行一次即可）
-- 商品列表：WHERE status = 1 [AND category = ?]
CREATE INDEX idx_product_status_category ON product (status, category);
-- 我的订单 / 商户订单：WHERE user_id = ? AND status = ?
CREATE INDEX idx_orders_user_status ON orders (user_id, status);
-- 超时关单 / 销量统计：WHERE status IN (...) AND created_at < ?
CREATE INDEX idx_orders_status_created ON orders (status, created_at);
-- 销量聚合 join sku
CREATE INDEX idx_order_item_sku ON order_item (sku_id);
-- 秒杀预热与重复检查：WHERE activity_id = ? AND status IN (...)
CREATE INDEX idx_seckill_record_activity_status ON seckill_record (activity_id, status);
