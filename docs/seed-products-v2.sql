-- 商品结构优化 v2
-- 1. 清理重复/异常商品（有订单或评价的只重命名 + 下架，不物理删除）
-- 2. 新增 13 个商品，补齐稀疏类目，覆盖自然语言场景
-- 注意：新增部分只执行一次；如需重跑，请先删除名称以「v2」标记的商品
USE ecom_ai;

-- ============ 1. 清理 ============
-- 「周先明」改为真实商品，保留原 id / 评价
UPDATE product SET
  name = '一次性洗脸巾 100 抽',
  category = '家居',
  brand = '棉语',
  price = 9.90,
  selling_points = '一次性使用,加厚不掉絮,干湿两用',
  description = '【产品亮点】一次性洗脸巾，干湿两用，出差旅行不用带毛巾。\n【核心参数】100 抽/包，克重 60g/㎡，珍珠纹无纺布，尺寸 20×20cm。\n【适用场景】洗脸、卸妆、擦手、宝宝护理；用完即弃，干净卫生。\n【包装与售后】100 抽/包，7 天无理由退换。',
  cover_url = 'https://images.unsplash.com/photo-1600369672770-985fd30004eb?w=400&h=300&fit=crop',
  status = 1,
  audit_status = 'APPROVED'
WHERE id = 34;
UPDATE sku SET spec = '100 抽', price = 9.90, stock = 300 WHERE product_id = 34;

-- 4 个「手机」合并：保留 id 39 作为唯一在售型号，其余下架
UPDATE product SET
  name = '星耀 Phone Pro 256G',
  brand = '星耀',
  selling_points = '流畅系统,强劲芯片,高清双摄,256G 大存储',
  status = 1,
  audit_status = 'APPROVED'
WHERE id = 39;
UPDATE sku SET spec = '256G 曜石黑', price = 5999.00, stock = 300 WHERE product_id = 39;

UPDATE product SET name = '星耀 Phone Mini（已合并）', status = 0 WHERE id = 40;
UPDATE sku SET stock = 0 WHERE product_id = 40;
UPDATE product SET name = '手机旧款（已合并）', status = 0 WHERE id IN (35, 36);
UPDATE sku SET stock = 0 WHERE product_id IN (35, 36);

-- 手机壳：保留 id 38 作为在售配件，id 37 下架
UPDATE product SET
  name = '星耀 Phone Pro 磁吸壳',
  category = '数码配件',
  brand = '星耀',
  price = 39.00,
  selling_points = '磁吸稳固,防摔抗刮,精准开孔',
  description = '【产品亮点】专为星耀 Phone Pro 设计的磁吸手机壳，壳身轻薄，磁吸配件一贴即合。\n【核心参数】TPU 软边 + PC 背板，四角气囊防摔；支持磁吸充电与支架；镜头加高保护。\n【适用场景】日常通勤、户外使用；兼容 MagSafe 类磁吸配件。\n【包装与售后】含手机壳 1 个，30 天质量问题包换。',
  status = 1,
  audit_status = 'APPROVED'
WHERE id = 38;
UPDATE sku SET spec = '透明磁吸', price = 39.00, stock = 200 WHERE product_id = 38;
UPDATE product SET name = '通用手机壳（已下架）', status = 0 WHERE id = 37;

-- ============ 2. 新增商品 ============

-- 1) 65W 氮化镓充电器
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'65W 氮化镓充电器','数码配件','闪极',
'【产品亮点】65W 氮化镓快充，体积比传统充电器小一半，一个充电器同时给笔记本和手机供电。\n【核心参数】双 USB-C 口，单口最高 65W，双口 45W+20W；支持 PD3.0 / QC4+ / PPS；折叠插脚，重约 120g。\n【适用场景】出差、通勤只带一个充电器；MacBook、轻薄本、手机、平板都能充。\n【包装与售后】含充电器与说明书，18 个月质保，非人为损坏只换不修。',
'65W快充,双C口,氮化镓,折叠插脚','129.00',
'https://images.unsplash.com/photo-1583863788434-e58a36330cf0?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'白色',129.00,120,1),(@p,'深空灰',129.00,80,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1001,'SEED-V2-01A',1003,'新用户测试',@p,@s,'白色',5,'充电很快，出差带一个就够了。',NOW()-INTERVAL 8 DAY),
(-1002,'SEED-V2-01B',1004,'qwe',@p,@s,'白色',4,'体积小，插脚稳，就是线要另买。',NOW()-INTERVAL 5 DAY),
(-1003,'SEED-V2-01C',1005,'ER',@p,@s,'白色',2,'用了一周开始发热明显，充电速度也不稳定。',NOW()-INTERVAL 2 DAY);

-- 2) 磁吸手机支架
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'磁吸手机支架','数码配件','闪极',
'【产品亮点】磁吸支架，手机一贴即稳，横竖屏都能用，追剧、视频通话不用手扶。\n【核心参数】N52 磁铁，吸力约 1.2kg；360° 阻尼旋转；铝合金支臂，折叠后厚 1.2cm，重 85g。\n【适用场景】办公桌、床头、高铁小桌板；支持 MagSafe 与附赠引磁片的安卓机。\n【包装与售后】含支架、引磁片与 Type-C 线，12 个月质保。',
'磁吸稳固,360°旋转,折叠便携,铝合金','49.00',
'https://images.unsplash.com/photo-1512499617640-c74ae3a79d37?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'银色',49.00,150,1),(@p,'深空灰',49.00,120,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1004,'SEED-V2-02A',1003,'新用户测试',@p,@s,'银色',5,'吸得很稳，横屏看剧很方便。',NOW()-INTERVAL 7 DAY),
(-1005,'SEED-V2-02B',1004,'qwe',@p,@s,'银色',4,'做工不错，引磁片粘得牢。',NOW()-INTERVAL 4 DAY),
(-1006,'SEED-V2-02C',1005,'ER',@p,@s,'银色',5,'桌面终于清爽了。',NOW()-INTERVAL 1 DAY);

-- 3) 蓝牙鼠标
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'蓝牙鼠标','数码配件','键客',
'【产品亮点】静音微动，点击声比普通鼠标低 80%，适合办公室和深夜使用。\n【核心参数】2.4G / 蓝牙 5.1 / 有线三模；DPI 800-2400 可调；内置 500mAh 电池，续航约 30 天。\n【适用场景】办公、网课、轻设计；可同时记忆三台设备，一键切换。\n【包装与售后】含鼠标、接收器与说明书，12 个月质保。',
'静音按键,三模连接,长续航,轻办公','99.00',
'https://images.unsplash.com/photo-1527864550417-7fd91fc51a46?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'白色',99.00,100,1),(@p,'深灰',99.00,90,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1007,'SEED-V2-03A',1003,'新用户测试',@p,@s,'白色',5,'按键很静音，办公室用不打扰同事。',NOW()-INTERVAL 9 DAY),
(-1008,'SEED-V2-03B',1004,'qwe',@p,@s,'白色',4,'手感偏小，适合手小的。',NOW()-INTERVAL 6 DAY),
(-1009,'SEED-V2-03C',1005,'ER',@p,@s,'白色',4,'三模切换方便。',NOW()-INTERVAL 3 DAY);

-- 4) 轻量通勤单肩包
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'轻量通勤单肩包','箱包','行客',
'【产品亮点】9L 轻量通勤包，防泼水面料，雨天不用手忙脚乱。\n【核心参数】尺寸 34×24×10cm，可放 13 寸笔记本；主仓 + 前袋 + 防盗背袋；肩带可调，重 380g。\n【适用场景】通勤、短途出行、周末逛街；男女同款，单肩/斜挎两用。\n【包装与售后】含防尘袋，7 天无理由退换，30 天质量问题包邮换新。',
'防泼水,9L容量,可放13寸,轻量','139.00',
'https://images.unsplash.com/photo-1548036328-c9fa89d128fa?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'黑色',139.00,80,1),(@p,'卡其',139.00,60,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1010,'SEED-V2-04A',1003,'新用户测试',@p,@s,'黑色',5,'容量刚好，13 寸电脑能放下。',NOW()-INTERVAL 10 DAY),
(-1011,'SEED-V2-04B',1004,'qwe',@p,@s,'黑色',4,'防泼水试过，小雨没问题。',NOW()-INTERVAL 5 DAY),
(-1012,'SEED-V2-04C',1005,'ER',@p,@s,'黑色',5,'肩带不勒。',NOW()-INTERVAL 2 DAY);

-- 5) 旅行收纳袋三件套
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'旅行收纳袋三件套','箱包','行客',
'【产品亮点】三件套旅行收纳袋，把行李箱按衣物、洗漱、鞋袜分区，找东西不用翻箱。\n【核心参数】大 40×30×12cm、中 30×22×10cm、小 20×15×8cm；可压缩拉链，防泼水尼龙。\n【适用场景】出差、旅行、换季收纳；可机洗，不用时折叠收起。\n【包装与售后】三件套一组，30 天质量问题包换。',
'三件套,可压缩,防泼水,可机洗','59.00',
'https://images.unsplash.com/photo-1581553680321-4fffae59fccd?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'灰色',59.00,150,1),(@p,'蓝色',59.00,120,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1013,'SEED-V2-05A',1003,'新用户测试',@p,@s,'灰色',5,'收纳整齐，行李箱空间利用率高。',NOW()-INTERVAL 11 DAY),
(-1014,'SEED-V2-05B',1004,'qwe',@p,@s,'灰色',5,'材质厚实，拉链顺滑。',NOW()-INTERVAL 6 DAY),
(-1015,'SEED-V2-05C',1005,'ER',@p,@s,'灰色',4,'小号再大一点就好了。',NOW()-INTERVAL 3 DAY);

-- 6) 云缓震跑鞋
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'云缓震跑鞋','鞋靴','疾风',
'【产品亮点】云缓震中底，落地软弹，日常 5-10 公里慢跑不累脚。\n【核心参数】单只约 240g；透气飞织鞋面；橡胶大底，前后掌落差 8mm；尺码 39-42。\n【适用场景】慢跑、快走、通勤；正常足型可按平时运动鞋尺码选择。\n【包装与售后】含备用鞋带，7 天无理由退换，30 天开胶包换。',
'云缓震,透气网面,防滑大底,轻量','399.00',
'https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'39 码',399.00,40,1),(@p,'40 码',399.00,45,1),(@p,'41 码',399.00,40,1),(@p,'42 码',399.00,30,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1016,'SEED-V2-06A',1003,'新用户测试',@p,@s,'39 码',5,'缓震明显，跑 5 公里脚不酸。',NOW()-INTERVAL 12 DAY),
(-1017,'SEED-V2-06B',1004,'qwe',@p,@s,'39 码',4,'鞋面透气，夏天不闷。',NOW()-INTERVAL 7 DAY),
(-1018,'SEED-V2-06C',1005,'ER',@p,@s,'39 码',4,'尺码正常。',NOW()-INTERVAL 4 DAY);

-- 7) 户外防滑徒步鞋
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'户外防滑徒步鞋','鞋靴','疾风',
'【产品亮点】户外徒步鞋，防滑大底 + 防泼水鞋面，湿滑山路也稳。\n【核心参数】单只约 360g；5mm 深齿橡胶底；鞋头防撞包边；中帮护踝；尺码 40-42。\n【适用场景】轻徒步、露营、雨天通勤；建议选大半码，给厚袜留空间。\n【包装与售后】含鞋袋，30 天质量问题包换。',
'防滑大底,防泼水,护踝支撑,耐磨','459.00',
'https://images.unsplash.com/photo-1520639888713-7851133b1ed0?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'40 码',459.00,35,1),(@p,'41 码',459.00,35,1),(@p,'42 码',459.00,30,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1019,'SEED-V2-07A',1003,'新用户测试',@p,@s,'40 码',5,'防滑不错，湿滑石板路也稳。',NOW()-INTERVAL 13 DAY),
(-1020,'SEED-V2-07B',1004,'qwe',@p,@s,'40 码',4,'中帮护踝，走久了不磨脚。',NOW()-INTERVAL 8 DAY),
(-1021,'SEED-V2-07C',1005,'ER',@p,@s,'40 码',3,'鞋头偏硬，需要磨合。',NOW()-INTERVAL 5 DAY);

-- 8) 玻尿酸补水面膜 10 片
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'玻尿酸补水面膜 10 片','美妆','净颜',
'【产品亮点】玻尿酸补水面膜，熬夜、空调房急救，敷完不黏腻。\n【核心参数】每盒 10 片，每片 25ml 精华；含透明质酸钠、泛醇、积雪草；无酒精无香精。\n【适用场景】干皮、混干皮日常补水；敏感肌建议先耳后测试。\n【包装与售后】10 片/盒，未拆封 3 年保质期，7 天无理由退换。',
'玻尿酸,深层补水,敏感肌可用,无香精','69.00',
'https://images.unsplash.com/photo-1596755094514-f87e34085b2c?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES (@p,'10 片装',69.00,200,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1022,'SEED-V2-08A',1003,'新用户测试',@p,@s,'10 片装',5,'敷完很水润，不黏。',NOW()-INTERVAL 9 DAY),
(-1023,'SEED-V2-08B',1004,'qwe',@p,@s,'10 片装',5,'敏感肌用着没刺痛。',NOW()-INTERVAL 6 DAY),
(-1024,'SEED-V2-08C',1005,'ER',@p,@s,'10 片装',4,'精华液再多一点更好。',NOW()-INTERVAL 2 DAY);

-- 9) 温和卸妆水 300ml
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'温和卸妆水 300ml','美妆','净颜',
'【产品亮点】温和卸妆水，眼唇全脸可用，卸完不紧绷。\n【核心参数】300ml；水油双相配方；含氨基酸表活与甘油；免洗设计。\n【适用场景】日常淡妆、防晒卸除；敏感肌可用，浓妆建议搭配卸妆油。\n【包装与售后】300ml/瓶，12 个月保质期，7 天无理由退换。',
'温和不刺激,深层清洁,免洗,敏感肌','89.00',
'https://images.unsplash.com/photo-1556228578-8c89e6adf883?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES (@p,'300ml',89.00,160,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1025,'SEED-V2-09A',1003,'新用户测试',@p,@s,'300ml',5,'卸得干净，不辣眼睛。',NOW()-INTERVAL 10 DAY),
(-1026,'SEED-V2-09B',1004,'qwe',@p,@s,'300ml',4,'温和，卸完不紧绷。',NOW()-INTERVAL 7 DAY),
(-1027,'SEED-V2-09C',1005,'ER',@p,@s,'300ml',4,'浓妆要多擦两次。',NOW()-INTERVAL 3 DAY);

-- 10) 冷泡茶包 20 袋
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'冷泡茶包 20 袋','食品','茶里',
'【产品亮点】冷泡茶包，冷水泡 10 分钟就能喝，0 糖 0 卡。\n【核心参数】20 袋/盒，每袋 3g；白桃乌龙、茉莉绿茶、桂花红茶、栀子白茶四种口味。\n【适用场景】办公室、健身、夏日冷饮；也可热水冲泡。\n【包装与售后】独立茶包，18 个月保质期，30 天质量问题包换。',
'冷泡0糖,4种口味,独立茶包,便携','49.00',
'https://images.unsplash.com/photo-1544787219-7f47ccb76574?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'混合口味',49.00,200,1),(@p,'白桃乌龙',49.00,150,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1028,'SEED-V2-10A',1003,'新用户测试',@p,@s,'混合口味',5,'冷泡很方便，白桃味很香。',NOW()-INTERVAL 8 DAY),
(-1029,'SEED-V2-10B',1004,'qwe',@p,@s,'混合口味',5,'0 糖喝着没负担。',NOW()-INTERVAL 5 DAY),
(-1030,'SEED-V2-10C',1005,'ER',@p,@s,'混合口味',4,'茶包稍微有点淡。',NOW()-INTERVAL 1 DAY);

-- 11) 黑巧克力礼盒 24 颗
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'黑巧克力礼盒 24 颗','食品','可可',
'【产品亮点】72% 黑巧克力礼盒，微苦回甘，送人有面子。\n【核心参数】24 颗独立包装，每颗 8g；可可含量 72%；含坚果/原味混合。\n【适用场景】节日送礼、办公室零食、下午茶；建议 18-22℃ 阴凉保存。\n【包装与售后】礼盒装，12 个月保质期，7 天无理由退换。',
'72%可可,独立包装,礼盒装,送礼物','79.00',
'https://images.unsplash.com/photo-1549007994-cb92caebd54b?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES (@p,'24 颗礼盒',79.00,120,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1031,'SEED-V2-11A',1003,'新用户测试',@p,@s,'24 颗礼盒',5,'72% 苦甜刚好，送礼包装好看。',NOW()-INTERVAL 9 DAY),
(-1032,'SEED-V2-11B',1004,'qwe',@p,@s,'24 颗礼盒',5,'独立包装，办公室分享方便。',NOW()-INTERVAL 6 DAY),
(-1033,'SEED-V2-11C',1005,'ER',@p,@s,'24 颗礼盒',4,'夏天收到有点软，建议加冰袋。',NOW()-INTERVAL 2 DAY);

-- 12) 防晒轻薄外套
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'防晒轻薄外套','服饰','轻动',
'【产品亮点】UPF50+ 防晒外套，轻薄到可以团进包里，夏天出门不晒黑。\n【核心参数】UPF50+，紫外线阻隔率 98%；冰感锦纶面料；带帽檐；可收纳进自带收纳袋。\n【适用场景】通勤、骑行、露营、海边；男女同款，建议按平时尺码选择。\n【包装与售后】含收纳袋，7 天无理由退换。',
'UPF50+,轻薄透气,可收纳,男女同款','159.00',
'https://images.unsplash.com/photo-1551028719-00167b16eac5?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'M 码',159.00,70,1),(@p,'L 码',159.00,80,1),(@p,'XL 码',159.00,60,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1034,'SEED-V2-12A',1003,'新用户测试',@p,@s,'M 码',5,'很轻薄，骑车穿不闷。',NOW()-INTERVAL 11 DAY),
(-1035,'SEED-V2-12B',1004,'qwe',@p,@s,'M 码',4,'收纳袋实用，颜色好看。',NOW()-INTERVAL 6 DAY),
(-1036,'SEED-V2-12C',1005,'ER',@p,@s,'M 码',2,'尺码偏小，面料有点闷，防晒效果暂时看不出来。',NOW()-INTERVAL 3 DAY);

-- 13) 户外露营灯
INSERT INTO product (shop_id,name,category,brand,description,selling_points,price,cover_url,status,audit_status)
VALUES (1,'户外露营灯','家居','野趣',
'【产品亮点】户外露营灯，三档亮度，挂帐篷、放桌面都能用。\n【核心参数】最高 300 流明；暖光/白光双色温；内置 4000mAh 电池，低亮续航约 12 小时；USB-C 充电。\n【适用场景】露营、停电应急、阳台夜聊；IPX4 防泼溅。\n【包装与售后】含挂钩与充电线，12 个月质保。',
'三档亮度,USB充电,可挂可立,露营','99.00',
'https://images.unsplash.com/photo-1504851149312-7a075b496cc7?w=400&h=300&fit=crop',1,'APPROVED');
SET @p = LAST_INSERT_ID();
INSERT INTO sku (product_id,spec,price,stock,status) VALUES
(@p,'暖光',99.00,100,1),(@p,'白光',99.00,80,1);
SET @s = (SELECT id FROM sku WHERE product_id=@p ORDER BY id LIMIT 1);
INSERT INTO review (order_id,order_no,user_id,user_nickname,product_id,sku_id,spec,score,content,created_at) VALUES
(-1037,'SEED-V2-13A',1003,'新用户测试',@p,@s,'暖光',5,'露营挂帐篷上很亮，暖光舒服。',NOW()-INTERVAL 10 DAY),
(-1038,'SEED-V2-13B',1004,'qwe',@p,@s,'暖光',4,'充电方便，做工扎实。',NOW()-INTERVAL 5 DAY),
(-1039,'SEED-V2-13C',1005,'ER',@p,@s,'暖光',1,'续航和页面写的不一样，最高亮度只能用一个多小时。',NOW()-INTERVAL 1 DAY);
