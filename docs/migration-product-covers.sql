-- Replace only the original covers of the demo products. Run after the product seed scripts.
-- Match the current URL to preserve merchant changes and make repeated runs safe.
UPDATE product AS p
JOIN (
  SELECT '便携榨汁杯 350ml' AS product_name, 'https://images.unsplash.com/photo-1570222094114-d054a817e56b?w=400&h=300&fit=crop' AS old_cover_url, '/products/portable-blender.webp' AS new_cover_url
  UNION ALL SELECT '空气炸锅 5L', 'https://images.unsplash.com/photo-1556911220-bff31c812dba?w=400&h=300&fit=crop', '/products/air-fryer.webp'
  UNION ALL SELECT '挂耳咖啡 20 包', 'https://images.unsplash.com/photo-1447933601403-0c6688de566e?w=400&h=300&fit=crop', '/products/drip-coffee.webp'
  UNION ALL SELECT '15W 无线充电板', 'https://images.unsplash.com/photo-1583863788434-e58a36330cf0?w=400&h=300&fit=crop', '/products/wireless-charging-pad.webp'
  UNION ALL SELECT '陶瓷餐具 12 件套', 'https://images.unsplash.com/photo-1556910103-1c02745aae4d?w=400&h=300&fit=crop', '/products/ceramic-dinnerware.webp'
  UNION ALL SELECT '电热水壶 1.7L', 'https://images.unsplash.com/photo-1594213114663-d94db9b17125?w=400&h=300&fit=crop', '/products/electric-kettle.webp'
  UNION ALL SELECT '不粘炒锅 28cm', 'https://images.unsplash.com/photo-1590794056226-79ef3a8147e1?w=400&h=300&fit=crop', '/products/nonstick-wok.webp'
  UNION ALL SELECT '超声波香薰机', 'https://images.unsplash.com/photo-1608571423902-eed4a5ad8108?w=400&h=300&fit=crop', '/products/aroma-diffuser.webp'
  UNION ALL SELECT '布艺收纳箱 66L', 'https://images.unsplash.com/photo-1595428774223-ef52624120d2?w=400&h=300&fit=crop', '/products/fabric-storage-box.webp'
  UNION ALL SELECT '家居棉拖鞋', 'https://images.unsplash.com/photo-1603487742131-4160ec999306?w=400&h=300&fit=crop', '/products/cotton-slippers.webp'
  UNION ALL SELECT '每日坚果礼盒 30 包', 'https://images.unsplash.com/photo-1599599810769-bcde5a160d32?w=400&h=300&fit=crop', '/products/mixed-nuts.webp'
  UNION ALL SELECT '即食燕麦片 1kg', 'https://images.unsplash.com/photo-1517673132405-a56a62b18caf?w=400&h=300&fit=crop', '/products/instant-oats.webp'
  UNION ALL SELECT '保湿面霜 50g', 'https://images.unsplash.com/photo-1571781926291-c477ebfd024b?w=400&h=300&fit=crop', '/products/face-cream.webp'
  UNION ALL SELECT '清爽防晒霜 SPF50+', 'https://images.unsplash.com/photo-1556228578-8c89e6adf883?w=400&h=300&fit=crop', '/products/sunscreen.webp'
  UNION ALL SELECT '一次性洗脸巾 100 抽', 'https://images.unsplash.com/photo-1600369672770-985fd30004eb?w=400&h=300&fit=crop', '/products/disposable-face-towels.webp'
  UNION ALL SELECT '65W 氮化镓充电器', 'https://images.unsplash.com/photo-1583863788434-e58a36330cf0?w=400&h=300&fit=crop', '/products/gan-charger.webp'
  UNION ALL SELECT '磁吸手机支架', 'https://images.unsplash.com/photo-1512499617640-c74ae3a79d37?w=400&h=300&fit=crop', '/products/magnetic-phone-stand.webp'
  UNION ALL SELECT '旅行收纳袋三件套', 'https://images.unsplash.com/photo-1581553680321-4fffae59fccd?w=400&h=300&fit=crop', '/products/packing-cubes.webp'
  UNION ALL SELECT '云缓震跑鞋', 'https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=400&h=300&fit=crop', '/products/cushioned-running-shoes.webp'
  UNION ALL SELECT '玻尿酸补水面膜 10 片', 'https://images.unsplash.com/photo-1596755094514-f87e34085b2c?w=400&h=300&fit=crop', '/products/hydrating-face-masks.webp'
  UNION ALL SELECT '温和卸妆水 300ml', 'https://images.unsplash.com/photo-1556228578-8c89e6adf883?w=400&h=300&fit=crop', '/products/micellar-water.webp'
  UNION ALL SELECT '冷泡茶包 20 袋', 'https://images.unsplash.com/photo-1544787219-7f47ccb76574?w=400&h=300&fit=crop', '/products/cold-brew-tea.webp'
  UNION ALL SELECT '防晒轻薄外套', 'https://images.unsplash.com/photo-1551028719-00167b16eac5?w=400&h=300&fit=crop', '/products/uv-protection-jacket.webp'
  UNION ALL SELECT '户外露营灯', 'https://images.unsplash.com/photo-1504851149312-7a075b496cc7?w=400&h=300&fit=crop', '/products/camping-lantern.webp'
  UNION ALL SELECT '床帘', '/uploads/ai-f3f384c1.png', '/products/bed-curtain.webp'
  UNION ALL SELECT '轻羽蓝牙耳机 Pro', 'https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=400&h=300&fit=crop', '/products/headphones-pro.webp'
) AS covers
  ON p.name = covers.product_name AND BINARY p.cover_url = BINARY covers.old_cover_url
SET p.cover_url = covers.new_cover_url;
