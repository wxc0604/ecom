USE ecom_ai;

-- 给每个商品补第 1 条评价（5 星）
INSERT INTO review (order_id, order_no, user_id, user_nickname, product_id, sku_id, spec,
                    score, content, images, created_at)
SELECT
  9100 + p.id * 10 + 1,
  CONCAT('DEMO-A-', p.id),
  1002, '无相草', p.id,
  s.id, s.spec,
  5,
  CASE p.category
    WHEN '数码'  THEN ELT(1 + MOD(p.id,3), '做工扎实，连接稳定，用了两周没掉链子。', '实物和图片一致，功能都正常，性价比可以。', '包装完整，说明书清楚，上手很快。')
    WHEN '家居'  THEN ELT(1 + MOD(p.id,3), '质感比预期好，细节处理到位。', '尺寸合适，放在家里很搭，家里人也满意。', '用了一周，体验不错，推荐。')
    WHEN '厨房'  THEN ELT(1 + MOD(p.id,3), '加热均匀，清洗方便，天天在用。', '做工不错，容量够用，家里人都说好。', '比之前买的耐用，价格也合适。')
    WHEN '鞋靴'  THEN ELT(1 + MOD(p.id,3), '尺码标准，上脚舒服，走了几公里不磨脚。', '做工扎实，鞋底弹性好，日常通勤合适。', '码数正常，按平时买就行。')
    WHEN '箱包'  THEN ELT(1 + MOD(p.id,3), '容量比想象中大，做工结实。', '细节做得不错，拉链顺滑。', '通勤出差都够用。')
    WHEN '服饰'  THEN ELT(1 + MOD(p.id,3), '面料舒服，版型合身。', '洗了两次没变形。', '颜色和图片一致。')
    WHEN '食品'  THEN ELT(1 + MOD(p.id,3), '味道不错，日期新鲜。', '包装严实，口感可以。', '回购好几次了。')
    WHEN '美妆'  THEN ELT(1 + MOD(p.id,3), '质地清爽，吸收快不油腻。', '用了一周没有过敏。', '味道很淡，敏感肌也能用。')
    ELSE '东西不错，和描述一致。'
  END,
  CASE WHEN MOD(p.id,2) = 0 THEN p.cover_url ELSE NULL END,
  DATE_SUB(NOW(), INTERVAL MOD(p.id * 7, 20) DAY)
FROM product p
JOIN sku s ON s.id = (SELECT MIN(id) FROM sku WHERE product_id = p.id)
WHERE NOT EXISTS (
  SELECT 1 FROM review r WHERE r.product_id = p.id AND r.order_no LIKE 'DEMO-A-%'
);

-- 第 2 条评价（4 星，评价偏中性）
INSERT INTO review (order_id, order_no, user_id, user_nickname, product_id, sku_id, spec,
                    score, content, created_at)
SELECT
  9100 + p.id * 10 + 2,
  CONCAT('DEMO-B-', p.id),
  1003, '新用户测试', p.id,
  s.id, s.spec,
  4,
  CASE p.category
    WHEN '数码'  THEN ELT(1 + MOD(p.id,3), '功能没问题，就是说明书写得有点简略。', '整体满意，物流稍慢。', '用起来不错，价格再便宜点更好。')
    WHEN '家居'  THEN ELT(1 + MOD(p.id,3), '质量可以，就是颜色比图片略深。', '总体满意，包装有点简陋。', '用着还行，细节还能再打磨。')
    WHEN '厨房'  THEN ELT(1 + MOD(p.id,3), '用起来方便，就是有点占地方。', '整体不错，清洗时稍麻烦。', '做工可以，价格偏高一点。')
    WHEN '鞋靴'  THEN ELT(1 + MOD(p.id,3), '鞋型好看，就是码数偏紧，建议大半码。', '上脚舒服，鞋盒有点压扁了。', '质量不错，磨合期要两三天。')
    WHEN '箱包'  THEN ELT(1 + MOD(p.id,3), '容量够用，背带稍硬。', '做工可以，内衬有点薄。', '整体满意，颜色比图片暗。')
    WHEN '服饰'  THEN ELT(1 + MOD(p.id,3), '面料舒服，尺码偏大一点。', '版型不错，洗后略缩水。', '整体满意，线头有几处。')
    WHEN '食品'  THEN ELT(1 + MOD(p.id,3), '味道可以，包装有点散。', '口感不错，量稍少。', '还行，甜度偏高。')
    WHEN '美妆'  THEN ELT(1 + MOD(p.id,3), '用着温和，容量略小。', '质地不错，味道一般。', '整体可以，包装简陋了些。')
    ELSE '整体还可以，细节有待加强。'
  END,
  DATE_SUB(NOW(), INTERVAL MOD(p.id * 5, 25) DAY)
FROM product p
JOIN sku s ON s.id = (SELECT MIN(id) FROM sku WHERE product_id = p.id)
WHERE NOT EXISTS (
  SELECT 1 FROM review r WHERE r.product_id = p.id AND r.order_no LIKE 'DEMO-B-%'
);

-- 部分商品补第 3 条评价（3 星，让评分分布更真实）
INSERT INTO review (order_id, order_no, user_id, user_nickname, product_id, sku_id, spec,
                    score, content, created_at)
SELECT
  9100 + p.id * 10 + 3,
  CONCAT('DEMO-C-', p.id),
  1003, '新用户测试', p.id,
  s.id, s.spec,
  3,
  CASE p.category
    WHEN '数码'  THEN '功能正常，但做工手感不如同价位的大牌。'
    WHEN '家居'  THEN '能用，细节一般，期待改进。'
    WHEN '厨房'  THEN '基础功能没问题，噪音略大。'
    WHEN '鞋靴'  THEN '外观可以，鞋底偏硬。'
    WHEN '箱包'  THEN '容量够，材质一般。'
    WHEN '服饰'  THEN '版型一般，面料还行。'
    WHEN '食品'  THEN '口味一般，不算惊艳。'
    WHEN '美妆'  THEN '效果一般，可能不适合我的肤质。'
    ELSE '中规中矩，没有惊喜。'
  END,
  DATE_SUB(NOW(), INTERVAL MOD(p.id * 3, 30) DAY)
FROM product p
JOIN sku s ON s.id = (SELECT MIN(id) FROM sku WHERE product_id = p.id)
WHERE MOD(p.id, 3) = 0
  AND NOT EXISTS (
    SELECT 1 FROM review r WHERE r.product_id = p.id AND r.order_no LIKE 'DEMO-C-%'
  );

-- 商家回复几条（演示）
UPDATE review SET merchant_reply = '感谢支持！有任何问题随时联系客服。', replied_at = NOW()
WHERE order_no LIKE 'DEMO-B-%' AND MOD(id, 4) = 0;
