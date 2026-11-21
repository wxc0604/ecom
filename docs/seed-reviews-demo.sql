USE ecom_ai;

-- 演示评价（order_id 用 9000+ 区分，仅为展示数据）
DELETE FROM review WHERE order_no LIKE 'DEMO-%';

INSERT INTO review (order_id, order_no, user_id, user_nickname, product_id, sku_id, spec, score, content, images) VALUES
(9001,'DEMO-001',1002,'无相草',1,2,'月光白',5,
 '降噪效果比预期好，地铁上几乎听不到报站声。续航也够用，通勤一周充一次。',
 'https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=300&h=300&fit=crop'),
(9002,'DEMO-002',1003,'新用户测试',1,1,'曜石黑',4,
 '音质不错，就是耳塞稍微有点硬，换了小号才舒服。总体满意。',NULL),
(9003,'DEMO-003',1002,'无相草',2,4,'曜石黑',5,
 '青春版性价比真高，降噪和 Pro 没区别，就是不能无线充。',NULL),
(9004,'DEMO-004',1003,'新用户测试',4,7,'哑光黑 500ml',5,
 '保温效果实测过了，早上装的热水下午还是烫的。杯盖不漏。',NULL),
(9005,'DEMO-005',1002,'无相草',4,8,'雾霾蓝 500ml',4,
 '颜色很好看，就是杯身略重。密封性没问题。',NULL),
(9006,'DEMO-006',1003,'新用户测试',6,16,'曜石黑',5,
 '续航是真的顶，充一次用了半个月。睡眠监测挺准。',NULL),
(9007,'DEMO-007',1002,'无相草',6,17,'星河银',3,
 '功能都挺好，就是表带戴着有点闷，夏天出汗不舒服。',NULL),
(9008,'DEMO-008',1003,'新用户测试',16,42,'曜石黑',5,
 '户外露营带出去放歌，声音够大，防水也不怕下雨。',NULL),
(9009,'DEMO-009',1002,'无相草',29,86,'30 包装',4,
 '坚果挺新鲜的，就是蔓越莓有点少。办公室下午茶刚好。',NULL),
(9010,'DEMO-010',1003,'新用户测试',33,109,'24 寸 深空灰',5,
 '轮子很静音，箱体也耐摔，出差飞了三次没划痕。',NULL);

-- 商家回复示例
UPDATE review SET merchant_reply='感谢支持！耳塞套有 S/M/L 三种尺寸，客服可免费补发。', replied_at=NOW()
WHERE order_no='DEMO-002';
UPDATE review SET merchant_reply='谢谢反馈！我们已经把杯身重量问题反馈给产品团队～', replied_at=NOW()
WHERE order_no='DEMO-005';
