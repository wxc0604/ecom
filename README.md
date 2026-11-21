# 小美商城 · AI 电商平台

一套可运行的电商平台，含 **用户端 / 商户端 / 平台管理端** 三端，并内置 **AI 智能客服 Agent**（RAG + 工具调用）。

不是"接个 API 聊天"的 Demo：它有完整的注册登录、商品、购物车、收银台、订单、售后、评价、优惠券，以及一个有据可查、会拒绝编造的 AI 客服。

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

- 商品：33 个商品 / 63 个 SKU，9 个类目筛选、关键词搜索（中文 2 字拆分）、价格与上新排序
- 商品详情：四段式介绍（亮点 / 参数 / 场景 / 售后）、规格与库存、**好评率与评价列表**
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
- 评价管理：查看评价、回复
- 优惠券：创建满减券 / 折扣券
- 店铺设置：修改店名与简介

### 平台端（深色后台）

- 平台看板：用户数、商户数、商品数、订单数、GMV、待处理工单
- 商户管理：查看所有店铺与店主，冻结 / 解冻
- 商品监管：全平台商品搜索，强制下架 / 恢复
- 工单处理：查看 AI 转人工的工单并关闭

### AI 客服

- **RAG 问答**：知识库文档 → 1024 维向量 → 余弦检索 Top-4 → 阈值兜底
- **10 个工具**：查订单、查物流、查库存、搜商品、查政策、生成订单、取消订单、申请退款、创建工单
- **多轮记忆**：按会话隔离，换账号自动重置
- **流式输出**：SSE（`session` / `tool` / `tool_end` / `products` / `token` / `done`）
- **结构化卡片**：商品卡片、订单确认卡片
- **安全边界**：AI 不能伪造用户、不能查别人的订单、不能直接扣库存
- **成本统计**：`/api/stats` 实时累计 token 与预估费用

---

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / 框架 | Java 17 · Spring Boot 3.5.16 |
| AI 框架 | LangChain4j 1.24.0 |
| 对话模型 | DeepSeek `deepseek-chat`（OpenAI 兼容） |
| Embedding | 硅基流动 `BAAI/bge-m3`（1024 维） |
| 数据库 / ORM | MySQL 8.0 · MyBatis-Plus 3.5.18 |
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

JDK 17+ · MySQL 8.0 · Node.js 20+（仅前端构建需要）

### 1. 初始化数据库

```bash
mysql -u root -p < docs/schema.sql
mysql -u root -p < docs/seed-more-products.sql
mysql -u root -p < docs/seed-merchant.sql
mysql -u root -p < docs/seed-review.sql
mysql -u root -p < docs/seed-coupon.sql
mysql -u root -p < docs/seed-reviews-demo.sql
mysql -u root -p < docs/seed-rich-desc.sql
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
| 商品 | `GET /api/products?category=&keyword=&sort=`、`GET /api/products/categories` |
| 购物车 | `GET/POST/PUT/DELETE /api/cart/**` |
| 订单 | `POST /api/orders/create-from-cart`、`/direct`、`/{no}/pay|ship|receive|logistics` |
| 优惠券 | `GET /api/coupons`、`POST /api/coupons/{id}/receive`、`GET /api/coupons/usable` |
| 评价 | `GET /api/reviews/product/{id}`、`GET .../summary`、`POST /api/reviews` |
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

## 数据表

`user` `user_address` `shop` `product` `sku` `cart_item` `orders` `order_item` `order_logistics`
`coupon_template` `user_coupon` `review` `refund` `ticket` `kb_document` `kb_chunk`

## AI 评测

```bash
node docs/eval.mjs
```

```
通过 20/20，准确率 100.0%
单次完整对话约 0.006 元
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
│   │                MerchantService · RagService · VectorStoreService
│   └── security/    JwtUtil · AuthInterceptor · UserContext · AgentSessionRegistry
├── frontend/src/components/
│   ├── ChatWidget        AI 客服窗（流式 + 工具进度 + 卡片）
│   ├── CheckoutModal     收银台（地址 / 优惠券 / 支付方式 / 备注）
│   ├── CartDrawer        购物车
│   ├── ProductDetailModal 商品详情（分段介绍 + 评分分布 + 评价）
│   ├── OrdersModal       我的订单（支付 / 收货 / 物流 / 评价）
│   ├── CouponCenter      领券中心
│   ├── ProfileModal      个人中心（资料 / 地址簿）
│   ├── MerchantPanel     商户后台（6 模块）
│   └── AdminPanel        平台后台（4 模块）
└── docs/  schema.sql · seed-*.sql · eval.mjs · PROJECT_PLAN.md · SPEC.md · PLATFORM_SPEC.md
```

## 踩过的坑

| 问题 | 原因 | 解决 |
|---|---|---|
| 中文乱码 | Git Bash 把内联中文转 GBK | curl 用文件体 / Node fetch |
| `@SystemMessage` 不生效 | LangChain4j 注解是方法级 | 每个方法单独标，Prompt 提常量 |
| SSE 拿不到登录用户 | 回调在别的线程，ThreadLocal 失效 | `AgentSessionRegistry` 绑定会话→用户 |
| "降噪耳机"搜不到 | 中文无空格，LIKE 整词不匹配 | 完整词 → 2 字滑窗 → 单字降级 |
| 换账号还看到旧订单 | 会话记忆 + 旧 sessionId | 切换账号重置会话 |
| 改配置不生效 | IDEA 未重新 copy resources | Build → Rebuild Project |

## 后续可做

- [ ] 订单超时自动关闭（延时消息）
- [ ] 优惠券叠加规则（平台券 + 店铺券）
- [ ] 语义搜索（商品走向量检索）
- [ ] 管理后台知识库上传（PDF → 自动切块入库）
- [ ] AI 商品文案生成 / 评论情感分析 / 客服质检

## License

学习演示项目，数据均为虚构。
