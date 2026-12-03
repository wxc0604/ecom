# 星选商城 · AI 电商平台

[![CI](https://github.com/wxc0604/ecom/actions/workflows/ci.yml/badge.svg)](https://github.com/wxc0604/ecom/actions/workflows/ci.yml)

一套可运行的电商平台，含 **用户端 / 商户端 / 平台管理端** 三端，并内置 **AI 智能客服 Agent**（RAG + 工具调用）。

不是"接个 API 聊天"的 Demo：它有完整的注册登录、商品、购物车、收银台、订单、售后、评价、优惠券，以及一个有据可查、会拒绝编造的 AI 客服。

---

## 项目截图

以下截图均来自本地运行的演示环境。

### 欢迎页

![星选商城欢迎页，提供商城、登录注册和商家入口](docs/screenshots/welcome.webp)

### AI 客服

![小星 AI 客服与用户对话，说明如何申请退货](docs/screenshots/ai-support.webp)

### 限时秒杀

![用户端秒杀活动卡片，显示秒杀价、库存、倒计时以及抢购中和即将开始两种状态](docs/screenshots/seckill.webp)

### 差评预警

![平台端差评预警列表，显示风险等级、问题标签、AI 摘要和建议回复](docs/screenshots/review-alerts.webp)

### AI 客服质检

![平台端客服质检报告，展示准确性、解决率、服务态度和效率四项评分及改进建议](docs/screenshots/ai-quality.webp)

---

## 三端一览

| 端 | 入口 | 角色 | 核心能力 |
|---|---|---|---|
| **用户端** | `http://localhost:8080` | 买家 | 逛商品、搜分类、加购、下单支付、查物流、评价、领券、AI 客服 |
| **商户端** | `http://localhost:8080/#merchant` | 店主 | 数据看板、发布商品、改库存、订单发货、售后审核、评价回复、发券 |
| **平台端** | `http://localhost:8080/#admin` | 平台管理员 | GMV 看板、商户冻结、商品强制下架、AI 工单处理 |

> 演示账号：`13800138000 / 123456`（管理员 + 店主）

---

## 功能矩阵

### 用户端

- 商品：类目筛选、**AI 语义搜索**（支持「能降噪的耳机」这类自然语言，向量 + 关键词混合召回）、价格与上新排序
- 商品详情：四段式介绍（亮点 / 参数 / 场景 / 售后）、规格与库存、**好评率与评价列表**、**看了又看**
- 推荐：首页「猜你喜欢」按浏览/收藏/购买历史个性化（向量相似 + 类目偏好 + 热度），未登录展示热销
- **限时秒杀**：倒计时、进度条、Redis Lua 原子扣库存、一人一单、异步生成订单
- 购物：加入购物车（同规格累加）、立即购买、数量与库存校验
- 收银台：收货地址选择/新增、**优惠券自动抵扣**、支付方式（微信/支付宝/余额）、订单备注、金额明细
- 订单：状态筛选、支付、确认收货、**物流轨迹**、**评价（打分 + 文字 + 晒图）**
- 个人中心：等级、积分、地址簿增删改、默认地址、退出登录
- 优惠券：领券中心、我的券

### 商户端（深色后台）

- 工作台：销售额、订单数、待发货、待处理退款、在售商品 + 待办列表
- 商品管理：发布商品、上下架、规格库存修改、搜索
- 订单管理：状态筛选、一键发货（写入物流轨迹）
- 售后管理：退款申请审核（同意 / 驳回，状态联动）
- 评价管理：查看评价、回复；**AI 情感分析**（风险等级、问题标签、摘要、建议回复），可批量分析未处理评价
- 优惠券：创建满减券 / 折扣券
- 秒杀活动：独立面板，选商品/SKU、设置秒杀价与活动库存、起止时间；创建后自动预热 Redis，并展示已抢/库存与活动状态
- 店铺设置：修改店名与简介

### 平台端（深色后台）

- 平台看板：用户数、商户数、商品数、订单数、GMV、待处理工单
- 商户管理：查看所有店铺与店主，冻结 / 解冻
- 商品监管：全平台商品搜索，强制下架 / 恢复
- **差评预警**：AI 分析全站评价，按风险等级展示差评、问题标签、摘要与建议回复；高风险自动给商户发站内信
- **AI 客服质检**：对最近会话按准确性 / 解决率 / 服务态度 / 效率打分，展示标签、总结与改进建议
- 工单处理：查看 AI 转人工的工单并关闭

### AI 客服

- **RAG 问答**：知识库文档 → 1024 维向量 → 余弦检索 Top-4 → 阈值兜底
- **10 个工具**：查订单、查物流、查库存、搜商品、查政策、生成订单、取消订单、申请退款、创建工单
- **多轮记忆**：按会话隔离，换账号自动重置
- **流式输出**：SSE（`session` / `tool` / `tool_end` / `products` / `token` / `done`）
- **结构化卡片**：商品卡片、订单确认卡片
- **安全边界**：AI 不能伪造用户、不能查别人的订单、不能直接扣库存
- **成本统计**：`/api/stats` 实时累计 token 与预估费用
- **商品语义搜索**：商品文案 → 1024 维向量，查询时余弦召回 + 关键词加成；阈值可配（`ai.search.min-score`），embedding 不可用自动降级为关键词
- **差评情感预警**：新评价异步分析情绪/风险/标签/摘要/建议回复；1-2 星强制 HIGH，高风险给店主发站内信
- **客服质检**：问答落库（`chat_session` / `chat_message`），平台端批量让 AI 给会话打分并给出改进建议

---

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / 框架 | Java 17 · Spring Boot 3.5.16 |
| AI 框架 | LangChain4j 1.24.0 |
| 对话模型 | DeepSeek `deepseek-chat`（OpenAI 兼容） |
| Embedding | 硅基流动 `BAAI/bge-m3`（1024 维） |
| 数据库 / ORM | MySQL 8.0 · MyBatis-Plus 3.5.18 |
| 缓存 / 队列 | Redis 5+（StringRedisTemplate · Lua · List 队列） |
| 认证 | JWT（jjwt 0.13）+ BCrypt |
| 前端 | Vue 3.5 · Vite 7.3 |
| 流式 | SSE（Server-Sent Events） |

## 架构

```
┌──────────────────────────────────────────────────────────┐
│ 用户端 / 商户端(#merchant) / 平台端(#admin)  ·  Vue 3      │
└──────────────────────────┬───────────────────────────────┘
                           │ REST + SSE
┌──────────────────────────▼───────────────────────────────┐
│ Spring Boot                                              │
│ ├─ 用户中心   UserService / AuthInterceptor / UserContext │
│ ├─ 商品中心   ProductController（筛选/搜索/评分统计）        │
│ ├─ 交易中心   CartService / OrderService（状态机/事务）      │
│ ├─ 营销中心   CouponService（领券/校验/抵扣）                │
│ ├─ 评价中心   ReviewService（评分/好评率/回复）              │
│ ├─ 商户端     MerchantService（商品/订单/售后/券/评价）      │
│ ├─ 平台端     AdminController（商户/商品监管、工单）          │
│ └─ AI 中心    ShopAssistant（AiServices + 10 个 @Tool）     │
│               RagService / VectorStoreService              │
└──────┬───────────────────────────────┬───────────────────┘
       │                               │
   MySQL 8.0                    DeepSeek + SiliconFlow
 (业务 + 向量 JSON)              （对话 / Embedding）
```

## 快速开始

### 环境

JDK 17+ · MySQL 8.0 · Redis 5+ · Node.js 20+（仅前端构建需要）

### 1. 初始化数据库

```bash
mysql -u root -p < docs/schema.sql
# 已有库升级（幂等）
mysql -u root -p < docs/migration-sku-cover.sql       # 为规格添加可选图片
mysql -u root -p < docs/migration-product-embedding.sql
mysql -u root -p < docs/migration-seckill.sql
mysql -u root -p < docs/migration-review-analysis.sql
mysql -u root -p < docs/migration-chat-quality.sql
mysql -u root -p < docs/migration-indexes.sql
mysql -u root -p < docs/seed-more-products.sql
mysql -u root -p < docs/seed-merchant.sql
mysql -u root -p < docs/seed-review.sql
mysql -u root -p < docs/seed-coupon.sql
mysql -u root -p < docs/seed-reviews-demo.sql
mysql -u root -p < docs/seed-rich-desc.sql
mysql -u root -p < docs/seed-products-v2.sql  # 清理重复手机/异常商品 + 新增 13 个商品（只执行一次）
mysql -u root -p < docs/migration-product-covers.sql # 替换演示商品的错配及重复主图，保留商户后续修改
mysql -u root -p < docs/seed-sku-covers.sql           # 为演示商品的颜色和灯光规格设置图片
mysql -u root -p < docs/migration-product-details.sql # 刷新在售演示商品的介绍、卖点和对应的客服资料
mysql -u root -p < docs/seed-seckill.sql   # 3 场演示秒杀（含 1 场即将开始）
```

### 2. 配置密钥

编辑 `backend/src/main/resources/application-local.yml`：

```yaml
spring:
  datasource:
    password: "你的MySQL密码"
ai:
  chat:
    api-key: "你的DeepSeekKey"
  embedding:
    api-key: "sk-你的硅基流动Key"
```

### 3. 运行

**先启动 Redis**（秒杀依赖；Windows 便携版）：

```bash
start-redis.bat            # 默认 D:\redis\redis-5.0.14.1，可在脚本里改路径
# 或：redis-server
```

**开发模式**

```bash
# 终端 1
cd backend && mvn spring-boot:run
# 终端 2（可选，需要热更新时）
cd frontend && npm install && npm run dev   # http://localhost:5173
```

**一体化（单 jar，前端已内嵌）**

```bash
cd frontend && npm run build
cd ../backend && mvn -DskipTests package
java -jar target/ecom-ai-0.0.1-SNAPSHOT.jar
```

### 4. 建向量库（首次必须）

```bash
curl -X POST http://localhost:8080/api/rag/ingest
```

商品向量索引会**在应用启动后自动增量构建**（新增/改文案的商品才重新向量化），无需手动操作。
需要全量重建时，用管理员账号调用 `POST /api/admin/products/embeddings/rebuild`。

### 5. 打开

- 商城：`http://localhost:8080`
- 商户端：`http://localhost:8080/#merchant`
- 平台端：`http://localhost:8080/#admin`

---

## 主要接口

| 域 | 路径 |
|---|---|
| AI 对话 | `GET /api/agent/stream`、`POST /api/agent/chat` |
| 知识库 | `POST /api/rag/ingest`、`GET /api/rag/search`、`GET /api/rag/ask` |
| 用户 | `/api/user/{send-code,register,login,profile,addresses}` |
| 商品 | `GET /api/products?category=&keyword=&sort=`、`GET /api/products/search?q=`（语义）、`GET /api/products/categories` |
| 推荐 | `GET /api/recommendations/home?limit=`（猜你喜欢）、`GET /api/recommendations/similar/{productId}`（看了又看） |
| 秒杀 | `GET /api/seckill/activities`、`POST /api/seckill/{id}/grab`、`GET /api/seckill/result/{id}`、`GET/POST /api/merchant/seckill` |
| 购物车 | `GET/POST/PUT/DELETE /api/cart/**` |
| 订单 | `POST /api/orders/create-from-cart`、`/direct`、`/{no}/pay|ship|receive|logistics` |
| 优惠券 | `GET /api/coupons`、`POST /api/coupons/{id}/receive`、`GET /api/coupons/usable` |
| 评价 | `GET /api/reviews/product/{id}`、`GET .../summary`、`POST /api/reviews` |
| 差评预警 | `GET /api/admin/review-risks`、`POST /api/admin/reviews/analyze-pending`、`POST /api/merchant/reviews/analyze-pending` |
| AI 质检 | `GET /api/admin/chat-quality`、`POST /api/admin/chat-quality/analyze` |
| 商户 | `/api/merchant/{shop,products,orders,refunds,reviews,coupons,stats}` |
| 平台 | `/api/admin/{stats,shops,products,tickets}` |

### SSE 事件协议

```
event: session    data: <sessionId>
event: tool       data: {"name":"queryOrder","label":"正在查询订单…"}
event: tool_end   data: {"name":"queryOrder","failed":false}
event: products   data: [{"id":1,"name":"…","price":399,"coverUrl":"…","stock":154}]
event: token      data: <文字片段>
event: done       data: [DONE]
event: error      data: <错误描述>
```

---

## 关键设计

**1. AI 不越权**
模型只能调用 `prepareOrder` 生成 `DRAFT` 订单；扣库存只能由用户在收银台点击触发。订单查询按登录用户过滤，模型无机会伪造 userId。

**2. 防超卖**
```sql
UPDATE sku SET stock = stock - ? WHERE id = ? AND stock >= ?
```
影响行数为 0 即失败，绝不用"先查再改"。

**3. 金额与状态安全**
- 下单：商品校验 → 优惠券校验 → 事务内扣库存 → 写快照（商品名/规格/单价/地址）
- 状态机：`PENDING → PAID → SHIPPED → DELIVERED`，非法流转直接报错；重复支付被拒绝

**4. RAG 防幻觉**
检索相似度低于 `0.55` 不调用模型，直接转人工；System Prompt 明确"资料没有就说不知道，禁止编造"。

**5. 权限三层**
- 用户：JWT + `@RequireLogin`
- 商户：`shop.ownerUserId == 当前用户`，只能操作自己的商品/订单/券/评价
- 平台：`role == ADMIN`，否则 403

**6. 秒杀：Redis 挡在 MySQL 前面**
```
抢购 → Redis Lua（查库存 + 扣减 + 记一人一单，原子）
     → 写 seckill_record(QUEUED) → Redis List 队列
     → 定时消费者：扣 DB 库存 → 建订单 → 记录 SUCCESS
     → 失败：回补 Redis 名额并允许重试
```
Redis 只负责挡住瞬时流量，订单和库存最终以 MySQL 为准；DB 层仍有 `stock >= 1` 条件更新兜底。
超时/取消订单会把名额退回 Redis（`OrderService.restoreAndClose` 调用 `SeckillService.restoreForOrder`）。

## 数据表

`user` `user_address` `shop` `product` `sku` `cart_item` `orders` `order_item` `order_logistics`
`coupon_template` `user_coupon` `review` `refund` `ticket` `kb_document` `kb_chunk`
`product_embedding`（商品向量索引） `seckill_activity` `seckill_record` `review_analysis`（AI 评价分析）
`chat_session` `chat_message` `chat_quality`（聊天记录 + AI 质检）

## 测试与 CI

本地测试需要独立的 `ecom_ai_test` 库（不影响开发库）：

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS ecom_ai_test CHARACTER SET utf8mb4"
mysql -u root -p ecom_ai_test < backend/src/test/resources/schema-test.sql
cd backend && mvn test
```

默认使用 `root/123456` 连接测试库；密码不同时：

```bash
DB_PASSWORD=你的密码 mvn test
```

秒杀并发测试需要真实 Redis，默认跳过；本地启动 Redis 后：

```bash
RUN_REDIS_TESTS=true mvn test
```

覆盖的关键不变量：
- 草稿订单不扣库存，人工确认才扣且只能扣一次
- 库存不足时订单与库存一起回滚
- 用户不能支付别人的订单；普通用户不能访问平台端；无店铺账号不能用商户端
- 20 个用户并发抢 5 个秒杀库存，只能成功 5 个

CI：`.github/workflows/ci.yml`，push / PR 时自动启动 MySQL 8 + Redis 7，跑后端测试和前端构建。

## AI 评测

```bash
node docs/eval.mjs
```

```
通过 20/20，准确率 100.0%
单次完整对话约 0.006 元
```

商品语义搜索 / 推荐冒烟测试：

```bash
node docs/test-semantic-search.mjs
node docs/test-recommendation.mjs
TOKEN=<登录token> node docs/test-recommendation.mjs   # 验证个性化推荐
TOKEN=<登录token> node docs/test-seckill.mjs          # 秒杀（会真实创建 1 条订单）
```

## 目录结构

```
ecom-ai/
├── backend/src/main/java/com/ecom/ai/
│   ├── agent/       ShopAssistant · ShopTools（10 个工具）
│   ├── config/      LlmConfig · AgentConfig · WebConfig · DataInitializer
│   ├── controller/  Agent · Rag · Product · Cart · Order · Coupon · Review
│   │                User · Merchant · Admin · Ticket · Stats
│   ├── entity/      User · Product · Sku · Order · Coupon · Review …
│   ├── service/     OrderService · CartService · CouponService · ReviewService
│   │                MerchantService · RagService · VectorStoreService · ProductSearchService
│   │                ProductEnrichmentService · RecommendationService · SeckillService
│   │                ReviewAnalysisService（AI 差评预警）
│   │                ChatHistoryService · ChatQualityService（聊天落库 + AI 质检）
│   ├── task/        OrderTimeoutTask · SeckillOrderConsumer（Redis List 消费者）
│   └── security/    JwtUtil · AuthInterceptor · UserContext · AgentSessionRegistry
├── frontend/src/components/
│   ├── ChatWidget        AI 客服窗（流式 + 工具进度 + 卡片）
│   ├── CheckoutModal     收银台（地址 / 优惠券 / 支付方式 / 备注）
│   ├── CartDrawer        购物车
│   ├── ProductDetailModal 商品详情（分段介绍 + 评分分布 + 评价）
│   ├── OrdersModal       我的订单（支付 / 收货 / 物流 / 评价）
│   ├── CouponCenter      领券中心
│   ├── ProfileModal      个人中心（资料 / 地址簿）
│   ├── MerchantPanel     商户后台（工作台 / 商品 / 订单 / 售后 / 评价 / 券 / 秒杀）
│   └── AdminPanel        平台后台（4 模块）
└── docs/  schema.sql · migration-*.sql · seed-*.sql · eval.mjs · PROJECT_PLAN.md · SPEC.md · PLATFORM_SPEC.md
```

## 踩过的坑

| 问题 | 原因 | 解决 |
|---|---|---|
| 中文乱码 | Git Bash 把内联中文转 GBK | curl 用文件体 / Node fetch |
| `@SystemMessage` 不生效 | LangChain4j 注解是方法级 | 每个方法单独标，Prompt 提常量 |
| SSE 拿不到登录用户 | 回调在别的线程，ThreadLocal 失效 | `AgentSessionRegistry` 绑定会话→用户 |
| "降噪耳机"搜不到 | 中文无空格，LIKE 整词不匹配 | 完整词 → 2 字滑窗 → 单字降级 |
| 语义搜索把整个商品库都搜出来 | 关键词 2 字滑窗让「通勤」命中了雨伞/背包 | 语义路径的关键词加成只认完整词/空格分词，滑窗只用于关键词兜底 |
| 换账号还看到旧订单 | 会话记忆 + 旧 sessionId | 切换账号重置会话 |
| 改配置不生效 | IDEA 未重新 copy resources | Build → Rebuild Project |
| Windows 没有 Redis | 官方不再提供 Windows 版 | 用 tporadowski/redis 便携版，`start-redis.bat` 启动 |
| 秒杀落单失败后名额不回来 | DB 扣库存失败但 Redis 已扣 | 消费者捕获异常 → `handleFailure` 回补库存 + 移出一人一单集合 |

## 后续可做

- [ ] 订单超时自动关闭（延时消息）
- [ ] 优惠券叠加规则（平台券 + 店铺券）
- [x] 语义搜索（商品走向量检索，混合召回 + 自动降级）
- [x] 猜你喜欢 / 看了又看（浏览 + 收藏 + 购买历史 + 向量相似度）
- [x] 秒杀（Redis Lua 原子扣库存 + 一人一单 + Redis List 异步落单 + 失败回补）
- [ ] 管理后台知识库上传（PDF → 自动切块入库）
- [x] AI 商品文案生成
- [x] 评论情感分析 / 差评预警（AI 风险分级 + 站内信）
- [x] AI 客服质检（会话四维打分 + 改进建议）

## License

学习演示项目，数据均为虚构。
