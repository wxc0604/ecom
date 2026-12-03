-- =====================================================
-- 电商智能客服 Agent —— 建表脚本
-- 执行方式：mysql -u root -p < schema.sql
-- =====================================================

CREATE DATABASE IF NOT EXISTS ecom_ai
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE ecom_ai;

-- ---------- 商品 ----------
DROP TABLE IF EXISTS `product`;
CREATE TABLE `product` (
  `id`             BIGINT PRIMARY KEY AUTO_INCREMENT,
  `name`           VARCHAR(200) NOT NULL COMMENT '商品名称',
  `category`       VARCHAR(50)  NOT NULL COMMENT '类目',
  `brand`          VARCHAR(50)           COMMENT '品牌',
  `description`    TEXT                  COMMENT '商品详情',
  `selling_points` VARCHAR(500)          COMMENT '卖点标签，逗号分隔',
  `price`          DECIMAL(10,2) NOT NULL COMMENT '展示价',
  `cover_url`      VARCHAR(500)          COMMENT '主图',
  `status`         TINYINT DEFAULT 1     COMMENT '1上架 0下架',
  `created_at`     DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB COMMENT='商品';

-- ---------- SKU ----------
DROP TABLE IF EXISTS `sku`;
CREATE TABLE `sku` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `product_id` BIGINT NOT NULL,
  `spec`       VARCHAR(100) NOT NULL COMMENT '规格，如 白色/标准版',
  `cover_url`  VARCHAR(500) DEFAULT NULL COMMENT '规格图片，未设置时使用商品主图',
  `price`      DECIMAL(10,2) NOT NULL,
  `stock`      INT NOT NULL DEFAULT 0,
  `status`     TINYINT DEFAULT 1,
  KEY `idx_product` (`product_id`)
) ENGINE=InnoDB COMMENT='商品规格';

-- ---------- 订单 ----------
DROP TABLE IF EXISTS `orders`;
CREATE TABLE `orders` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `order_no`     VARCHAR(32) NOT NULL UNIQUE COMMENT '订单号',
  `user_id`      BIGINT NOT NULL,
  `status`       VARCHAR(20) NOT NULL COMMENT 'PAID/SHIPPED/DELIVERED/REFUNDING/CLOSED',
  `total_amount` DECIMAL(10,2) NOT NULL,
  `created_at`   DATETIME NOT NULL,
  KEY `idx_user` (`user_id`),
  KEY `idx_no` (`order_no`)
) ENGINE=InnoDB COMMENT='订单';

DROP TABLE IF EXISTS `order_item`;
CREATE TABLE `order_item` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `order_id`     BIGINT NOT NULL,
  `sku_id`       BIGINT NOT NULL,
  `product_name` VARCHAR(200) NOT NULL,
  `spec`         VARCHAR(100),
  `qty`          INT NOT NULL,
  `price`        DECIMAL(10,2) NOT NULL,
  KEY `idx_order` (`order_id`)
) ENGINE=InnoDB COMMENT='订单明细';

-- ---------- 知识库 ----------
DROP TABLE IF EXISTS `kb_document`;
CREATE TABLE `kb_document` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `title`      VARCHAR(200) NOT NULL,
  `type`       VARCHAR(20) NOT NULL COMMENT 'PRODUCT / FAQ / POLICY',
  `content`    MEDIUMTEXT NOT NULL,
  `version`    INT DEFAULT 1,
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB COMMENT='知识文档';

DROP TABLE IF EXISTS `kb_chunk`;
CREATE TABLE `kb_chunk` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `doc_id`      BIGINT NOT NULL,
  `chunk_index` INT NOT NULL,
  `content`     TEXT NOT NULL,
  `embedding`   MEDIUMTEXT COMMENT 'JSON 数组，1024 维',
  `tokens`      INT DEFAULT 0,
  KEY `idx_doc` (`doc_id`)
) ENGINE=InnoDB COMMENT='文档切块 + 向量';

-- ---------- 商品语义搜索 ----------
DROP TABLE IF EXISTS `product_embedding`;
CREATE TABLE `product_embedding` (
  `id`           BIGINT PRIMARY KEY AUTO_INCREMENT,
  `product_id`   BIGINT NOT NULL,
  `content_hash` CHAR(32) NOT NULL COMMENT '商品文本的 MD5，用来判断是否需要重新向量化',
  `embedding`    MEDIUMTEXT NOT NULL COMMENT 'JSON 数组，1024 维（BAAI/bge-m3）',
  `updated_at`   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_product` (`product_id`)
) ENGINE=InnoDB COMMENT='商品向量索引（语义搜索用）';

-- ---------- 秒杀 ----------
DROP TABLE IF EXISTS `seckill_activity`;
CREATE TABLE `seckill_activity` (
  `id`            BIGINT NOT NULL AUTO_INCREMENT,
  `shop_id`       BIGINT NOT NULL,
  `product_id`    BIGINT NOT NULL,
  `sku_id`        BIGINT NOT NULL,
  `title`         VARCHAR(120) NOT NULL,
  `seckill_price` DECIMAL(10,2) NOT NULL,
  `total_stock`   INT NOT NULL,
  `start_at`      DATETIME NOT NULL,
  `end_at`        DATETIME NOT NULL,
  `status`        VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  `created_at`    DATETIME DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_time` (`start_at`, `end_at`),
  KEY `idx_product` (`product_id`)
) ENGINE=InnoDB COMMENT='秒杀活动';

DROP TABLE IF EXISTS `seckill_record`;
CREATE TABLE `seckill_record` (
  `id`          BIGINT NOT NULL AUTO_INCREMENT,
  `activity_id` BIGINT NOT NULL,
  `user_id`     BIGINT NOT NULL,
  `order_no`    VARCHAR(40) DEFAULT NULL,
  `status`      VARCHAR(20) NOT NULL COMMENT 'QUEUED / SUCCESS / FAILED / CANCELLED',
  `fail_reason` VARCHAR(255) DEFAULT NULL,
  `created_at`  DATETIME DEFAULT CURRENT_TIMESTAMP,
  `updated_at`  DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_activity_user` (`activity_id`, `user_id`),
  KEY `idx_order_no` (`order_no`)
) ENGINE=InnoDB COMMENT='秒杀抢购记录';

-- ---------- 会话 ----------
DROP TABLE IF EXISTS `chat_session`;
CREATE TABLE `chat_session` (
  `id`         VARCHAR(64) PRIMARY KEY COMMENT 'UUID',
  `user_id`    BIGINT,
  `title`      VARCHAR(100),
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB COMMENT='会话';

DROP TABLE IF EXISTS `chat_message`;
CREATE TABLE `chat_message` (
  `id`          BIGINT PRIMARY KEY AUTO_INCREMENT,
  `session_id`  VARCHAR(64) NOT NULL,
  `role`        VARCHAR(20) NOT NULL COMMENT 'user / assistant / tool',
  `content`     TEXT,
  `tool_calls`  JSON,
  `tokens_in`   INT DEFAULT 0,
  `tokens_out`  INT DEFAULT 0,
  `created_at`  DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_session` (`session_id`)
) ENGINE=InnoDB COMMENT='消息';

DROP TABLE IF EXISTS `chat_quality`;
CREATE TABLE `chat_quality` (
  `id`            BIGINT PRIMARY KEY AUTO_INCREMENT,
  `session_id`    VARCHAR(64) NOT NULL,
  `user_id`       BIGINT DEFAULT NULL,
  `score`         INT NOT NULL COMMENT '综合分 0-100',
  `accuracy`      INT DEFAULT NULL,
  `resolution`    INT DEFAULT NULL,
  `attitude`      INT DEFAULT NULL,
  `efficiency`    INT DEFAULT NULL,
  `tags`          VARCHAR(255) DEFAULT NULL,
  `summary`       VARCHAR(500) DEFAULT NULL,
  `suggestion`    VARCHAR(500) DEFAULT NULL,
  `message_count` INT DEFAULT 0,
  `created_at`    DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_session` (`session_id`),
  KEY `idx_score` (`score`)
) ENGINE=InnoDB COMMENT='AI 客服质检结果';

-- ---------- 工单 ----------
DROP TABLE IF EXISTS `ticket`;
CREATE TABLE `ticket` (
  `id`         BIGINT PRIMARY KEY AUTO_INCREMENT,
  `session_id` VARCHAR(64),
  `user_id`    BIGINT,
  `summary`    VARCHAR(500) COMMENT 'AI 生成的上下文摘要',
  `status`     VARCHAR(20) DEFAULT 'OPEN' COMMENT 'OPEN/PROCESSING/CLOSED',
  `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB COMMENT='人工工单';


-- =====================================================
-- 演示数据
-- =====================================================

INSERT INTO `product` (`name`,`category`,`brand`,`description`,`selling_points`,`price`,`cover_url`) VALUES
('轻羽蓝牙耳机 Pro','数码配件','声悦','半入耳式主动降噪耳机，单次续航 8 小时，配合充电仓可达 36 小时。支持蓝牙 5.3，双设备连接。IPX5 级防水，运动通勤两相宜。','主动降噪,长续航,双设备连接','399.00','https://picsum.photos/seed/earbuds/300/300'),
('轻羽蓝牙耳机 Pro 青春版','数码配件','声悦','轻羽 Pro 的青春版本，保留了主动降噪与长续航，去掉无线充电功能，价格更亲民。','主动降噪,高性价比,长续航','249.00','https://picsum.photos/seed/earbuds-lite/300/300'),
('云感记忆棉枕','家居','眠好','慢回弹记忆棉，贴合颈部曲线，缓解颈椎压力。外套可拆洗，透气网眼面料。','护颈,可拆洗,慢回弹','159.00','https://picsum.photos/seed/pillow/300/300'),
('极简保温杯 500ml','家居','温水','316 不锈钢内胆，6 小时保温，一键弹盖，单手可开。附赠茶隔。','316不锈钢,6小时保温,防漏','129.00','https://picsum.photos/seed/bottle/300/300'),
('轻量跑步鞋 疾风 2','鞋靴','疾风','单只重量 218g，回弹中底，适合 5-10 公里日常训练。鞋面透气网布，夏季不闷脚。','轻量,透气,高回弹','499.00','https://picsum.photos/seed/shoes/300/300');

INSERT INTO `sku` (`product_id`,`spec`,`price`,`stock`) VALUES
(1,'曜石黑',399.00,120),
(1,'月光白',399.00,35),
(1,'樱花粉',419.00,0),
(2,'曜石黑',249.00,200),
(2,'月光白',249.00,88),
(3,'标准款',159.00,300),
(4,'哑光黑 500ml',129.00,150),
(4,'雾霾蓝 500ml',129.00,60),
(5,'42 码',499.00,12),
(5,'43 码',499.00,0),
(5,'44 码',499.00,7);

INSERT INTO `orders` (`order_no`,`user_id`,`status`,`total_amount`,`created_at`) VALUES
('SO20251113001',1001,'DELIVERED',399.00,'2025-11-13 10:23:00'),
('SO20251105002',1001,'DELIVERED',288.00,'2025-11-05 19:02:00'),
('SO20251118003',1001,'SHIPPED',499.00,'2025-11-18 08:45:00'),
('SO20251116004',1002,'PAID',159.00,'2025-11-16 21:10:00');

INSERT INTO `order_item` (`order_id`,`sku_id`,`product_name`,`spec`,`qty`,`price`) VALUES
(1,1,'轻羽蓝牙耳机 Pro','曜石黑',1,399.00),
(2,4,'极简保温杯 500ml','雾霾蓝 500ml',1,129.00),
(2,3,'云感记忆棉枕','标准款',1,159.00),
(3,9,'轻量跑步鞋 疾风 2','42 码',1,499.00),
(4,3,'云感记忆棉枕','标准款',1,159.00);

INSERT INTO `kb_document` (`title`,`type`,`content`) VALUES
('退货政策','POLICY','本店支持七天无理由退货。自签收之日起 7 天内，商品未使用、不影响二次销售的，可申请退货。数码类商品拆封后如无质量问题不支持七天无理由退货。退货产生的运费：质量问题由本店承担，非质量问题由买家承担。定制类、贴身衣物、食品类商品不支持七天无理由退货。'),
('换货政策','POLICY','商品签收后 15 天内出现非人为质量问题，可申请换货。换货需提供商品问题照片或视频。换货来回运费由本店承担。同一商品换货一次后再次出现问题的，可申请退款。'),
('退款时效','POLICY','退款审核通过后，原路退回。微信/支付宝支付通常 1-3 个工作日到账，银行卡支付 3-7 个工作日到账。大促期间可能延迟，最长不超过 15 个工作日。'),
('物流与配送','FAQ','本店默认使用顺丰快递，偏远地区改用邮政。付款后 48 小时内发货，预售商品以商品页说明为准。支持修改收货地址：未发货可直接联系客服修改；已发货需联系快递拦截，可能产生额外费用。'),
('发票说明','FAQ','本店支持开具电子普通发票，下单时可填写抬头与税号，发货后 3 个工作日内发送至预留邮箱。如需增值税专用发票，请联系客服提供完整开票资料。'),
('会员与优惠','FAQ','店铺会员分普通会员、银卡会员、金卡会员三档。银卡享 95 折，金卡享 9 折。优惠券与会员折扣可叠加使用，但不与其他满减活动同享。'),
('轻羽蓝牙耳机 Pro 商品说明','PRODUCT','轻羽蓝牙耳机 Pro 是声悦品牌推出的半入耳式主动降噪耳机。采用蓝牙 5.3 协议，支持双设备同时连接，切换流畅。单耳重量仅 4.2g，长时间佩戴不累。主动降噪深度可达 35dB，通勤地铁场景表现良好。续航方面，单次充电可用 8 小时，配合充电仓总续航 36 小时。支持无线充电。防水等级 IPX5，可应对运动出汗与小雨。适配 iOS 与安卓，支持 App 内自定义 EQ。'),
('轻羽蓝牙耳机 Pro 青春版 商品说明','PRODUCT','轻羽耳机 Pro 青春版在保留主动降噪与 36 小时总续航的基础上，取消了无线充电功能，改为 Type-C 有线充电，价格下调 150 元。音质调校与 Pro 版一致。适合预算有限但看重降噪和续航的用户。'),
('轻量跑步鞋 疾风 2 商品说明','PRODUCT','疾风 2 代跑鞋单只重量 218g（42 码），中底采用超临界发泡材料，回弹率 78%。鞋面为单层透气网布，适合夏季及南方潮湿气候。大底为耐磨橡胶，实测 500 公里后仍有 60% 以上磨损寿命。建议日常 5-10 公里训练使用，不建议用作马拉松竞速鞋。尺码偏正常，脚宽的用户建议选大半码。'),
('云感记忆棉枕 商品说明','PRODUCT','云感记忆棉枕采用 60D 慢回弹记忆棉，高度 10cm，适合仰睡与侧睡。外套为透气网眼面料，可拆卸机洗。内芯不可水洗，建议定期通风晾晒。产品通过 OEKO-TEX 认证，无异味。'),
('极简保温杯 商品说明','PRODUCT','极简保温杯容量 500ml，内胆为 316 食品级不锈钢，外壳为 304 不锈钢。实测 95℃ 热水 6 小时后仍保持 62℃ 以上。杯盖为食品级 PP 材质，一键弹盖设计，单手可操作。附赠可拆卸茶隔，方便泡茶。整体可整杯机洗（建议手洗以延长密封圈寿命）。'),
('售前咨询常见问题','FAQ','问：商品是正品吗？答：本店为品牌官方授权店铺，所有商品均为正品，支持专柜验货。问：可以货到付款吗？答：暂不支持货到付款。问：什么时候发货？答：现货商品 48 小时内发货，预售商品按商品页说明。问：可以指定快递吗？答：默认顺丰，如需其他快递请联系客服备注。'),
('售后常见问题','FAQ','问：收到的商品有质量问题怎么办？答：请在签收后 15 天内联系客服，提供问题照片或视频，我们核实后安排换货或退款。问：超过 7 天还能退吗？答：超过七天无理由期限的，如属质量问题仍可申请售后。问：退货地址是什么？答：客服确认退货申请后会提供仓库地址，请勿自行寄回。问：退款多久到账？答：审核通过后 1-7 个工作日原路退回。');
