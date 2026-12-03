-- Run after the demo products and SKU image migration. Preserve images already set by merchants.
USE ecom_ai;

UPDATE sku AS s
JOIN product AS p ON s.product_id = p.id
JOIN (
  SELECT '轻羽蓝牙耳机 Pro' AS product_name, '声悦' AS brand, '月光白' AS sku_spec, '/sku-images/headphones-pro-white.webp' AS cover_url
  UNION ALL SELECT '轻羽蓝牙耳机 Pro', '声悦', '樱花粉', '/sku-images/headphones-pro-pink.webp'
  UNION ALL SELECT '轻羽蓝牙耳机 Pro 青春版', '声悦', '曜石黑', '/sku-images/headphones-lite-black.webp'
  UNION ALL SELECT '轻羽蓝牙耳机 Pro 青春版', '声悦', '月光白', '/sku-images/headphones-lite-white.webp'
  UNION ALL SELECT '极简保温杯 500ml', '温水', '哑光黑 500ml', '/sku-images/bottle-black.webp'
  UNION ALL SELECT '极简保温杯 500ml', '温水', '雾霾蓝 500ml', '/sku-images/bottle-blue.webp'
  UNION ALL SELECT '智能手表 Fit 3', '时感', '曜石黑', '/sku-images/watch-black.webp'
  UNION ALL SELECT '智能手表 Fit 3', '时感', '星河银', '/sku-images/watch-silver.webp'
  UNION ALL SELECT '便携榨汁杯 350ml', '小鲜', '薄荷绿', '/sku-images/blender-mint.webp'
  UNION ALL SELECT '便携榨汁杯 350ml', '小鲜', '樱花粉', '/sku-images/blender-pink.webp'
  UNION ALL SELECT '全棉四件套 1.8m', '棉语', '1.8m 米白', '/sku-images/bedding-ivory.webp'
  UNION ALL SELECT '全棉四件套 1.8m', '棉语', '1.8m 浅灰', '/sku-images/bedding-gray.webp'
  UNION ALL SELECT '空气炸锅 5L', '厨悦', '5L 白色', '/sku-images/air-fryer-white.webp'
  UNION ALL SELECT '空气炸锅 5L', '厨悦', '5L 黑色', '/sku-images/air-fryer-black.webp'
  UNION ALL SELECT '防泼水双肩包 20L', '行客', '黑色 20L', '/sku-images/backpack-black.webp'
  UNION ALL SELECT '防泼水双肩包 20L', '行客', '深灰 20L', '/sku-images/backpack-gray.webp'
  UNION ALL SELECT '国AA级护眼台灯', '明道', '白色', '/sku-images/desk-lamp-white.webp'
  UNION ALL SELECT '国AA级护眼台灯', '明道', '黑色', '/sku-images/desk-lamp-black.webp'
  UNION ALL SELECT '便携蓝牙音箱 Mini', '声悦', '曜石黑', '/sku-images/speaker-black.webp'
  UNION ALL SELECT '便携蓝牙音箱 Mini', '声悦', '雾霾蓝', '/sku-images/speaker-blue.webp'
  UNION ALL SELECT '20000mAh 移动电源', '电巢', '经典黑', '/sku-images/power-bank-black.webp'
  UNION ALL SELECT '20000mAh 移动电源', '电巢', '珍珠白', '/sku-images/power-bank-white.webp'
  UNION ALL SELECT '陶瓷餐具 12 件套', '陶居', '12 件套 白色', '/sku-images/dinnerware-white.webp'
  UNION ALL SELECT '陶瓷餐具 12 件套', '陶居', '12 件套 蓝色', '/sku-images/dinnerware-blue.webp'
  UNION ALL SELECT '超声波香薰机', '眠好', '木纹白', '/sku-images/diffuser-wood-white.webp'
  UNION ALL SELECT '超声波香薰机', '眠好', '深灰', '/sku-images/diffuser-gray.webp'
  UNION ALL SELECT '纯棉毛巾三件套', '棉语', '三件套 白色', '/sku-images/towels-white.webp'
  UNION ALL SELECT '纯棉毛巾三件套', '棉语', '三件套 咖色', '/sku-images/towels-coffee.webp'
  UNION ALL SELECT '布艺收纳箱 66L', '行客', '66L 浅灰', '/sku-images/storage-box-gray.webp'
  UNION ALL SELECT '布艺收纳箱 66L', '行客', '66L 深蓝', '/sku-images/storage-box-navy.webp'
  UNION ALL SELECT '万向轮行李箱 24 寸', '行客', '24 寸 深空灰', '/sku-images/suitcase-gray.webp'
  UNION ALL SELECT '万向轮行李箱 24 寸', '行客', '24 寸 象牙白', '/sku-images/suitcase-ivory.webp'
  UNION ALL SELECT '65W 氮化镓充电器', '闪极', '白色', '/sku-images/charger-white.webp'
  UNION ALL SELECT '65W 氮化镓充电器', '闪极', '深空灰', '/sku-images/charger-gray.webp'
  UNION ALL SELECT '磁吸手机支架', '闪极', '银色', '/sku-images/phone-stand-silver.webp'
  UNION ALL SELECT '磁吸手机支架', '闪极', '深空灰', '/sku-images/phone-stand-gray.webp'
  UNION ALL SELECT '蓝牙鼠标', '键客', '白色', '/sku-images/mouse-white.webp'
  UNION ALL SELECT '蓝牙鼠标', '键客', '深灰', '/sku-images/mouse-gray.webp'
  UNION ALL SELECT '轻量通勤单肩包', '行客', '黑色', '/sku-images/crossbody-black.webp'
  UNION ALL SELECT '轻量通勤单肩包', '行客', '卡其', '/sku-images/crossbody-khaki.webp'
  UNION ALL SELECT '旅行收纳袋三件套', '行客', '灰色', '/sku-images/packing-cubes-gray.webp'
  UNION ALL SELECT '旅行收纳袋三件套', '行客', '蓝色', '/sku-images/packing-cubes-blue.webp'
  UNION ALL SELECT '户外露营灯', '野趣', '暖光', '/sku-images/lantern-warm.webp'
  UNION ALL SELECT '户外露营灯', '野趣', '白光', '/sku-images/lantern-white.webp'
  UNION ALL SELECT '轻羽蓝牙耳机 Pro', '声悦', '曜石黑', '/products/headphones-pro.webp'
  UNION ALL SELECT '全棉四件套 1.8m', '棉语', '1.5m 米白', '/sku-images/bedding-ivory.webp'
) AS covers
  ON CAST(p.name AS BINARY) = CAST(covers.product_name AS BINARY)
 AND CAST(COALESCE(p.brand, '') AS BINARY) = CAST(covers.brand AS BINARY)
 AND CAST(s.spec AS BINARY) = CAST(covers.sku_spec AS BINARY)
SET s.cover_url = covers.cover_url
WHERE s.cover_url IS NULL;
