# 完整电商平台 —— 总体设计

> v1.0 ｜ 2026-11-21 ｜ 现有代码：`D:\ecom-ai`（已完成 AI 客服 + 基础交易）
> 本文档描述**完整平台**应包含的全部内容，并标注当前实现状态。

---

## 〇、全景架构

```
┌──────────────────────────────────────────────────────────────────┐
│                        接 入 层                                    │
│   用户端 H5 / 小程序 / App / PC     商户端后台     平台运营后台      │
└───────────────────────────┬──────────────────────────────────────┘
                            │ HTTPS / WebSocket / SSE
┌───────────────────────────▼──────────────────────────────────────┐
│                        网 关 层                                    │
│   API 网关：路由 / 鉴权 / 限流 / 灰度 / 日志 / 幂等键               │
└───────────────────────────┬──────────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────────┐
│                      业 务 中 心                                   │
│  用户中心 │ 商户中心 │ 商品中心 │ 交易中心 │ 营销中心 │ 结算中心    │
│  搜索推荐 │ AI 中心  │ 消息中心 │ 内容中心 │ 数据中心 │ 运营中心    │
└───────────────────────────┬──────────────────────────────────────┘
                            │
┌───────────────────────────▼──────────────────────────────────────┐
│                      支 撑 层                                      │
│  MySQL │ Redis │ Elasticsearch │ 向量库 │ MQ │ OSS │ 支付 │ 物流   │
└──────────────────────────────────────────────────────────────────┘
```

### 完成度总览

| 中心 | 模块数 | 当前状态 |
|---|---|---|
| 用户中心 | 8 | ❌ 未实现（用户 ID 写死 1001） |
| 商户中心 | 6 | ❌ 未实现 |
| 商品中心 | 9 | ⚠️ 仅 20%（product/sku 基础表） |
| 交易中心 | 10 | ⚠️ 仅 40%（下单、取消、退款草稿） |
| 营销中心 | 7 | ❌ 未实现 |
| 搜索推荐 | 5 | ⚠️ 30%（关键词 + 向量检索） |
| **AI 中心** | 7 | ✅ **80%（本项目的核心）** |
| 消息中心 | 5 | ❌ 未实现 |
| 结算中心 | 5 | ❌ 未实现 |
| 数据中心 | 4 | ⚠️ 20%（token 统计、评测） |
| 运营中心 | 5 | ⚠️ 30%（工单查询接口） |

---

## 一、用户中心（User Center）

### 1.1 功能清单

| 编号 | 功能 | 说明 | 状态 |
|---|---|---|---|
| UC-01 | 手机号注册 | 短信验证码，60s 防重发 | ❌ |
| UC-02 | 账号密码登录 | BCrypt 存储，登录失败锁定 | ❌ |
| UC-03 | 手机验证码登录 | 免密登录 | ❌ |
| UC-04 | 微信/支付宝授权登录 | OAuth2 | ❌ |
| UC-05 | 令牌管理 | JWT 双 Token（access 2h / refresh 7d） | ❌ |
| UC-06 | 实名认证 | 姓名 + 身份证，对接三要素 | ❌ |
| UC-07 | 收货地址簿 | 增删改查、默认地址、地址上限 20 | ❌ |
| UC-08 | 会员等级 | 普通/银卡/金卡，按累计消费自动升级 | ❌ |
| UC-09 | 积分体系 | 消费得积分，积分抵现 | ❌ |
| UC-10 | 收藏与足迹 | 商品收藏、浏览历史 | ❌ |
| UC-11 | 发票抬头管理 | 个人/企业抬头、税号 | ❌ |
| UC-12 | 账号安全 | 改密、换绑手机、注销冷静期 | ❌ |

### 1.2 核心数据表

| 表名 | 关键字段 | 说明 |
|---|---|---|
| `user` | id, phone, nickname, avatar, gender, birthday, level_id, points, status, created_at | 用户主表 |
| `user_auth` | id, user_id, auth_type(PHONE/WECHAT/PASSWORD), identifier, credential, updated_at | 多方式登录 |
| `user_address` | id, user_id, receiver, phone, province, city, district, detail, is_default | 地址簿 |
| `member_level` | id, name, min_amount, discount_rate, icon | 会员等级 |
| `points_record` | id, user_id, change, balance, biz_type, biz_id, created_at | 积分流水 |
| `user_favorite` | id, user_id, spu_id, created_at | 收藏 |
| `browse_history` | id, user_id, spu_id, viewed_at | 足迹 |
| `invoice_title` | id, user_id, type, title, tax_no | 发票抬头 |

### 1.3 接口域

```
POST /api/user/register            手机注册
POST /api/user/login               密码/验证码登录
POST /api/user/refresh             刷新令牌
GET  /api/user/profile             我的信息
PUT  /api/user/profile             修改资料
GET  /api/user/addresses           地址列表
POST /api/user/addresses           新增地址
PUT  /api/user/addresses/{id}      修改地址
DELETE /api/user/addresses/{id}    删除地址
GET  /api/user/points              积分明细
```

### 1.4 要求

- 密码必须加盐哈希（BCrypt），禁止明文/可逆加密
- 短信验证码 5 分钟有效，同一手机号 60s 内只能发一次，每日上限 10 条
- JWT 必须校验签名与过期，refresh token 可吊销
- 涉及用户隐私的接口必须鉴权 + 数据脱敏（手机号中间四位打码）
- 注销采用"冷静期 7 天"，期间可撤回

---

## 二、商户中心（Merchant Center）

### 2.1 功能清单

| 编号 | 功能 | 说明 | 状态 |
|---|---|---|---|
| MC-01 | 商户入驻申请 | 营业执照、法人身份证、经营类目 | ❌ |
| MC-02 | 资质审核 | 平台审核通过后才可开店 | ❌ |
| MC-03 | 店铺信息管理 | 店铺名、Logo、简介、客服电话 | ❌ |
| MC-04 | 店员与权限 | 店主/运营/客服/财务角色，RBAC 授权 | ❌ |
| MC-05 | 结算账户 | 银行卡/支付宝，打款验证 | ❌ |
| MC-06 | 店铺数据看板 | 销售额、订单量、转化率、退款率 | ❌ |

### 2.2 核心数据表

| 表名 | 关键字段 |
|---|---|
| `merchant` | id, name, license_no, legal_person, contact, status(APPLYING/APPROVED/REJECTED/FROZEN), created_at |
| `shop` | id, merchant_id, name, logo, description, service_phone, status |
| `shop_staff` | id, shop_id, user_id, role, status |
| `role` / `permission` / `role_permission` | RBAC 三张表 |
| `settlement_account` | id, merchant_id, type, account_no, account_name, verified |

### 2.3 商户端页面清单

```
登录 / 入驻申请 / 资质上传
├── 工作台        今日订单、销售额、待发货、待处理售后
├── 商品管理      发布商品、批量上下架、库存修改、规格管理
├── 订单管理      待发货、已发货、售后单、导出
├── 营销中心      优惠券、满减活动、秒杀报名
├── 数据看板      销售趋势、商品排行、流量来源
├── 售后管理      退款审核、退货处理、纠纷响应
└── 店铺设置      店铺信息、店员权限、结算账户
```

### 2.4 要求

- 商户数据必须按 `merchant_id` / `shop_id` 严格隔离，越权访问直接 403
- 资质文件存 OSS，不得直接暴露公网 URL，需签名访问
- 金额相关操作需二次确认 + 操作日志

---

## 三、商品中心（Product Center）

### 3.1 功能清单

| 编号 | 功能 | 说明 | 状态 |
|---|---|---|---|
| PC-01 | 类目管理 | 三级类目树，支持移动/排序 | ⚠️ 仅有 category 字段 |
| PC-02 | 品牌管理 | 品牌库、LOGO、授权 | ❌ |
| PC-03 | 属性与规格模板 | 颜色、尺码、材质等可复用模板 | ❌ |
| PC-04 | SPU/SKU 管理 | 一个 SPU 多 SKU，SKU 独立价格库存 | ⚠️ 有 product + sku |
| PC-05 | 价格体系 | 售价、划线价、会员价、活动价 | ⚠️ 仅单一售价 |
| PC-06 | 库存管理 | 可售库存、锁定库存、在途库存 | ⚠️ 仅可售库存 |
| PC-07 | 上下架 | 定时上架、批量操作 | ⚠️ 仅 status 字段 |
| PC-08 | 商品审核 | 平台审核通过才上架 | ❌ |
| PC-09 | 商品素材 | 主图、详情图、视频、详情富文本 | ⚠️ 仅 cover_url |
| PC-10 | 商品问答/评论数 | 关联 UGC 数据 | ❌ |

### 3.2 核心数据表

| 表名 | 关键字段 | 说明 |
|---|---|---|
| `category` | id, parent_id, name, level, sort, status | 类目树 |
| `brand` | id, name, logo, description | 品牌 |
| `attr_template` | id, category_id, name, input_type | 属性模板 |
| `attr_value` | id, template_id, value, sort | 属性值 |
| `spu` | id, shop_id, category_id, brand_id, name, subtitle, main_image, detail_html, status, audit_status | 标准商品单元 |
| `sku` | id, spu_id, sku_code, spec_json, price, market_price, member_price, stock, locked_stock, status | 最小库存单元 |
| `sku_attr` | id, sku_id, attr_value_id | SKU 与属性关联 |
| `product_audit` | id, spu_id, auditor_id, result, remark, audited_at | 审核记录 |

### 3.3 关键规则

| 规则 | 说明 |
|---|---|
| SKU 编码 | 全局唯一，建议 `SPU前缀 + 规格哈希`，禁止复用 |
| 库存拆分 | `stock` 可售、`locked_stock` 下单锁定、`available = stock - locked` |
| 价格优先级 | 活动价 > 会员价 > 售价，取最低可成交价 |
| 上下架 | 下架后不可下单，但已下单的订单不受影响 |
| 审核 | 新商品、改价超 20%、改主图 需重新审核 |

### 3.4 接口域

```
GET  /api/products                  商品搜索/列表（分页、筛选、排序）
GET  /api/products/{id}             商品详情（含 SKU、属性）
GET  /api/products/{id}/skus        规格与库存
GET  /api/categories                类目树
GET  /api/brands                    品牌列表
--- 商户端 ---
POST /api/merchant/products         发布商品
PUT  /api/merchant/products/{id}    编辑商品
POST /api/merchant/products/{id}/on-shelf    上架
POST /api/merchant/products/{id}/off-shelf   下架
PUT  /api/merchant/skus/{id}/stock  改库存
```

---

## 四、交易中心（Trade Center）

### 4.1 功能清单

| 编号 | 功能 | 说明 | 状态 |
|---|---|---|---|
| TC-01 | 购物车 | 加购、改数量、选中、删除、合并游客车 | ❌ |
| TC-02 | 下单结算 | 选地址、选优惠券、计算运费、预览金额 | ⚠️ 直购，无结算页 |
| TC-03 | 价格计算 | 商品金额 - 优惠 + 运费 | ❌ |
| TC-04 | 库存锁定 | 下单锁定，15 分钟未支付自动释放 | ⚠️ 直接扣减 |
| TC-05 | 订单创建 | 支持拆单（多店铺） | ⚠️ 单商品 |
| TC-06 | 支付 | 微信/支付宝/余额，回调验签 | ❌ |
| TC-07 | 订单状态机 | 待支付→待发货→待收货→已完成 | ⚠️ 简化版 |
| TC-08 | 发货与物流 | 填运单号、物流轨迹、自动确认收货 | ⚠️ 有轨迹表 |
| TC-09 | 售后 | 仅退款、退货退款、换货 | ⚠️ 仅退款申请 |
| TC-10 | 评价 | 评分、晒图、追评、商家回复 | ❌ |

### 4.2 订单状态机

```
        创建
         │
      ┌──▼──┐  支付成功   ┌──────┐  发货   ┌───────┐  确认收货  ┌───────┐
      │待支付├──────────►│待发货 ├───────►│待收货  ├─────────►│已完成  │
      └──┬──┘             └───┬──┘         └───┬───┘           └───┬───┘
         │ 超时/取消           │ 取消            │ 退货               │ 售后
         ▼                    ▼                ▼                   ▼
      ┌──────┐             ┌──────┐        ┌────────┐          ┌────────┐
      │已取消 │             │已取消 │        │退款中   │          │售后中   │
      └──────┘             └──────┘        └────────┘          └────────┘
```

### 4.3 核心数据表

| 表名 | 关键字段 |
|---|---|
| `cart` | id, user_id, updated_at |
| `cart_item` | id, cart_id, sku_id, qty, selected, added_at |
| `order` | id, order_no, user_id, shop_id, status, goods_amount, discount_amount, freight, pay_amount, address_snapshot, created_at, pay_at, ship_at, finish_at |
| `order_item` | id, order_id, spu_id, sku_id, product_name, spec, price, qty, total |
| `payment` | id, order_no, channel, trade_no, amount, status, paid_at, raw_response |
| `delivery` | id, order_id, express_company, tracking_no, shipped_at |
| `refund` | id, order_id, type(REFUND/RETURN/EXCHANGE), reason, amount, status, applied_at, audited_at |
| `review` | id, order_item_id, user_id, sku_id, score, content, images, created_at |

### 4.4 关键规则（电商核心）

| 规则 | 实现要点 |
|---|---|
| **防超卖** | `UPDATE sku SET stock = stock - ? WHERE id = ? AND stock >= ?`，影响行数为 0 即失败 |
| **幂等** | 下单/支付回调必须带幂等键（用户 ID + 业务号），重复请求返回同一结果 |
| **库存锁定** | 下单锁库存，超时 15 分钟释放（延时队列/MQ 延迟消息） |
| **金额快照** | 订单保存商品名、规格、单价快照，不随商品变更 |
| **地址快照** | 订单保存收货地址快照，不随地址簿修改 |
| **支付回调** | 必须验签 + 查询支付平台确认 + 落库幂等 |
| **拆单** | 多店铺商品拆成多笔子订单，父单负责支付 |
| **超时取消** | 待支付超时自动关闭并释放库存 |

---

## 五、营销中心（Marketing Center）

| 编号 | 功能 | 状态 |
|---|---|---|
| MK-01 | 优惠券（满减券、折扣券、无门槛券） | ❌ |
| MK-02 | 满减/满赠活动 | ❌ |
| MK-03 | 秒杀 | ✅ Redis Lua 原子扣库存 + 一人一单 + 异步落单（简化版完整链路） |
| MK-04 | 拼团 | ❌ |
| MK-05 | 会员价 | ❌ |
| MK-06 | 积分抵扣 | ❌ |
| MK-07 | 活动规则引擎（叠加/互斥） | ❌ |

核心表：`coupon_template`、`user_coupon`、`promotion`、`promotion_rule`、`seckill_activity`、`seckill_order`、`group_buy`。

**优惠叠加规则（建议）**：平台券 + 店铺券可叠加；同类券互斥；秒杀商品不参与满减；会员价与优惠券可叠加。

---

## 六、搜索与推荐（Search & Recommend）

| 编号 | 功能 | 说明 | 状态 |
|---|---|---|---|
| SR-01 | 关键词搜索 | ES 倒排，支持中文分词 | ❌ |
| SR-02 | 条件筛选 | 类目、品牌、价格区间、属性 | ❌ |
| SR-03 | 排序 | 综合、销量、价格、上新 | ❌ |
| SR-04 | 语义搜索 | 向量检索，"能降噪的耳机" | ✅ 商品已实现（向量 + 关键词混合，embedding 不可用自动降级） |
| SR-05 | 推荐 | 猜你喜欢、看了又看、搭配推荐 | ✅ 猜你喜欢 + 看了又看（向量 + 类目 + 热度），搭配推荐未做 |

技术：Elasticsearch 8（关键词）+ 向量库（语义）+ 规则召回（热销、新品）。

---

## 七、AI 中心（已有，核心亮点）

| 编号 | 功能 | 状态 |
|---|---|---|
| AI-01 | 智能客服 Agent（RAG + 10 工具） | ✅ 已实现 |
| AI-02 | 流式对话 + 工具过程可见 | ✅ |
| AI-03 | 知识库管理与重建 | ⚠️ 仅接口，无界面 |
| AI-04 | 商品导购（卡片推荐） | ✅ 基础版 |
| AI-05 | 售后自助（退款/取消/物流） | ✅ |
| AI-06 | 人工工单兜底 | ✅ |
| AI-07 | 成本统计 | ✅ |
| AI-08 | 商品文案自动生成 | ❌ |
| AI-09 | 评论情感分析 / 差评预警 | ✅ 异步分析 + 风险分级 + 商户站内信 + 平台预警列表 |
| AI-10 | 客服质检（对话质量打分） | ✅ 问答落库 + 四维打分 + 改进建议 |
| AI-11 | 数据问答（自然语言查报表） | ❌ |
| AI-12 | 知识库管理后台（上传 PDF → 自动切块入库） | ❌ |

---

## 八、消息中心（Message Center）

| 编号 | 功能 | 状态 |
|---|---|---|
| MSG-01 | 站内信 | ❌ |
| MSG-02 | 短信通知（下单、发货、退款） | ❌ |
| MSG-03 | 邮件通知 | ❌ |
| MSG-04 | App/小程序推送 | ❌ |
| MSG-05 | 模板管理与发送记录 | ❌ |

核心表：`message_template`、`message_record`、`message_channel`。

---

## 九、结算中心（Settlement Center）

| 编号 | 功能 | 状态 |
|---|---|---|
| ST-01 | 支付渠道接入（微信/支付宝/余额） | ❌ |
| ST-02 | 支付回调与验签 | ❌ |
| ST-03 | 分账（平台佣金 + 商户货款） | ❌ |
| ST-04 | 商户结算单（T+7 打款） | ❌ |
| ST-05 | 对账（订单 vs 支付流水） | ❌ |
| ST-06 | 发票开具 | ❌ |

---

## 十、数据中心（Data Center）

| 编号 | 功能 | 状态 |
|---|---|---|
| DC-01 | 用户行为埋点 | ❌ |
| DC-02 | 核心指标（GMV、订单量、客单价、转化率） | ❌ |
| DC-03 | 商品分析（销量排行、动销率） | ❌ |
| DC-04 | AI 运营指标（会话量、解决率、转人工率、token 成本） | ⚠️ 仅 token |
| DC-05 | 报表导出 | ❌ |

---

## 十一、平台运营中心（Platform Ops）

| 编号 | 功能 | 状态 |
|---|---|---|
| OP-01 | 商户审核 | ❌ |
| OP-02 | 商品审核 | ❌ |
| OP-03 | 类目与品牌维护 | ❌ |
| OP-04 | 活动配置 | ❌ |
| OP-05 | 纠纷仲裁（用户 vs 商户） | ❌ |
| OP-06 | 工单处理（AI 转人工） | ⚠️ 仅接口 |
| OP-07 | 敏感词/风控规则 | ❌ |

---

## 十二、用户端（Consumer App）

### 12.1 形态

| 形态 | 技术 | 优先级 |
|---|---|---|
| H5 | Vue 3 + Vite（已有基础） | P0 |
| 微信小程序 | Taro / uni-app | P1 |
| App | uni-app / Flutter | P2 |
| PC 商城 | Vue 3 SSR（Nuxt） | P2 |

### 12.2 页面清单

```
首页（轮播 / 金刚区 / 推荐 / 秒杀）
├── 分类页（类目树 + 商品列表）
├── 搜索页（关键词 / 历史 / 热搜）
├── 商品详情（图集 / 规格 / 评论 / 加购 / 立即购买）
├── 购物车（选择 / 改数量 / 结算）
├── 确认订单（地址 / 优惠券 / 运费 / 提交）
├── 支付页（微信 / 支付宝）
├── 订单列表（全部 / 待付款 / 待发货 / 待收货 / 待评价）
├── 订单详情（物流 / 售后入口 / 再次购买）
├── 售后中心（申请退款 / 退货 / 换货 / 进度）
├── 评价页（打分 / 晒图）
├── 我的（订单 / 地址 / 优惠券 / 积分 / 收藏 / 足迹）
└── 客服（AI 客服窗口，常驻悬浮球）
```

---

## 十三、商户端（Merchant Admin）

```
登录 / 入驻
├── 工作台       今日销售额、订单数、待发货、售后待处理
├── 商品管理     发布 / 编辑 / 上下架 / 库存 / 规格
├── 订单管理     待发货 / 已发货 / 订单详情 / 批量发货
├── 售后管理     退款审核 / 退货处理 / 纠纷响应
├── 营销中心     优惠券 / 满减 / 秒杀报名
├── 数据看板     销售趋势 / 商品排行 / 流量
├── 客服工作台   AI 工单队列 / 会话记录 / 快捷回复
└── 店铺设置     店铺信息 / 店员权限 / 结算账户
```

---

## 十四、平台运营端（Platform Admin）

```
├── 商户管理     入驻审核 / 冻结 / 资质查看
├── 商品审核     待审列表 / 通过 / 驳回
├── 类目品牌     类目树 / 品牌库 / 属性模板
├── 订单监管     全平台订单 / 异常订单
├── 售后仲裁     用户与商户纠纷
├── 营销配置     平台券 / 活动
├── AI 运营      知识库管理 / 会话质检 / token 成本 / 转人工率
├── 财务管理     结算单 / 对账 / 发票
└── 数据大屏     GMV / 用户 / 商品 / AI 指标
```

---

## 十五、技术架构

### 15.1 服务划分建议

**阶段一：模块化单体（推荐起步）**

```
ecom-all (Spring Boot)
├── module-user       用户中心
├── module-product    商品中心
├── module-trade      交易中心
├── module-market     营销中心
├── module-ai         AI 中心
├── module-message    消息中心
└── module-admin      运营后台
```

优点：开发快、事务简单、部署一个包；缺点：单点、扩展受限。

**阶段二：按域拆分微服务**

```
gateway → user-svc / product-svc / trade-svc / market-svc / ai-svc / message-svc
        ↑ 服务注册 Nacos · 配置中心 Nacos · RPC Dubbo/OpenFeign · MQ RocketMQ
```

### 15.2 技术选型

| 层 | 推荐 | 备注 |
|---|---|---|
| 后端框架 | Spring Boot 3.5 | 现有 |
| AI 框架 | LangChain4j 1.24 | 现有 |
| ORM | MyBatis-Plus | 现有 |
| 数据库 | MySQL 8.0 | 现有 |
| 缓存 | Redis 7 | 会话、库存预热、验证码、分布式锁 |
| 搜索 | Elasticsearch 8 | 商品搜索 |
| 向量库 | pgvector / Milvus | 知识量 > 1 万时替换 MySQL 方案 |
| 消息队列 | RocketMQ / RabbitMQ | 订单超时、异步通知、削峰 |
| 对象存储 | 阿里云 OSS / MinIO | 商品图、资质、评价图 |
| 网关 | Spring Cloud Gateway | 鉴权、限流 |
| 服务注册 | Nacos | |
| 前端 | Vue 3 + Vite + Pinia + Element Plus | 商户端/运营端 |
| 小程序 | uni-app | |
| 监控 | Prometheus + Grafana / SkyWalking | |
| 日志 | ELK | |

### 15.3 非功能要求

| 项 | 指标 |
|---|---|
| 接口响应 | 读接口 P99 < 200ms，写接口 P99 < 500ms |
| AI 首字 | < 2s |
| 并发 | 单机 500 QPS（无缓存）/ 3000 QPS（有缓存） |
| 可用性 | 核心交易链路 99.9% |
| 数据一致性 | 订单与库存最终一致（MQ 补偿） |
| 安全 | 全站 HTTPS、接口鉴权、SQL 注入防护、XSS 过滤、限流防刷 |
| 合规 | 用户数据脱敏、日志脱敏、注销与导出 |

---

## 十六、权限模型（RBAC）

```
用户 ──< 用户角色 >── 角色 ──< 角色权限 >── 权限（菜单/按钮/接口）
```

| 端 | 角色 |
|---|---|
| 用户端 | 游客、注册用户、银卡、金卡 |
| 商户端 | 店主、运营、客服、财务 |
| 平台端 | 超级管理员、运营、审核员、财务、客服主管 |

**数据权限**：商户只能看自己店铺数据；客服只能看分配到的会话。

---

## 十七、迭代路线

| 阶段 | 目标 | 内容 | 预估 |
|---|---|---|---|
| **P0** | 可运行的商城 + AI 客服 | 用户登录、商品浏览、购物车、下单支付、AI 客服（已完成大半） | 已完成 60% |
| **P1** | 交易闭环完整 | 支付、发货、收货、评价、售后全流程、优惠券 | 3~4 周 |
| **P2** | 商户端上线 | 入驻、商品发布、订单管理、结算 | 3~4 周 |
| **P3** | 运营端 + 数据 | 审核、仲裁、看板、AI 运营指标 | 2~3 周 |
| **P4** | 性能与架构 | Redis 缓存、ES 搜索、MQ 异步、拆服务 | 3~4 周 |
| **P5** | AI 增强 | 文案生成、评论分析、质检、Text-to-SQL | 2~3 周 |

---

## 十八、当前代码与目标的差距

| 已有 | 位置 |
|---|---|
| AI 客服 Agent（10 工具） | `backend/.../agent/` |
| RAG 知识库 | `backend/.../service/` |
| 基础商品/订单/退款/物流表 | `docs/schema.sql` |
| 商品浏览、立即购买、AI 下单 | `frontend/src/` |
| SSE 流式 + 卡片渲染 | `AgentController` + `ChatWidget.vue` |

| 缺口（按优先级） | 说明 |
|---|---|
| 1. 用户中心 | 没有登录，用户 ID 写死 |
| 2. 购物车 + 结算页 | 只有"立即购买" |
| 3. 支付 | 没有真实支付与回调 |
| 4. 订单状态机完整化 | 缺待收货、评价、超时取消 |
| 5. 商户端 | 完全没有 |
| 6. 优惠券 | 没有 |
| 7. 管理后台页面 | 只有接口 |
