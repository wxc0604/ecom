# AGENTS.md — 星选商城项目交接

> Codex：开始工作前请先读本文件、`README.md`、`docs/HANDOFF.md` 和 `docs/PLATFORM_SPEC.md`。
> 这是一个已经在运行的电商项目，不要从零重构。

## 项目概况

- 名称：**星选商城**（AI 电商平台），AI 客服叫 **小星**
- 仓库：https://github.com/wxc0604/ecom
- 本地路径：`D:\ecom-ai`
- 三端：用户端 `/`、商户端 `/#merchant`、平台端 `/#admin`
- 技术栈：Java 17 · Spring Boot 3.5 · LangChain4j 1.24 · MyBatis-Plus · MySQL 8 · Redis 5+ · Vue 3 · Vite 7 · JWT · SSE
- AI：DeepSeek `deepseek-chat` + 硅基流动 `BAAI/bge-m3`（1024 维）

## 本地运行

1. **MySQL**：库名 `ecom_ai`，默认 `root/123456`；`application-local.yml` 已被 git 忽略。
2. **Redis**：项目根 `start-redis.bat`（默认 `D:\redis\redis-5.0.14.1`）。
3. **后端**：`cd backend && mvn spring-boot:run`，端口 8080。
4. **前端开发**：`cd frontend && npm run dev`（默认 Vite 5173，接口代理到 8080）。
5. **前端构建 / 本地静态预览**：`cd frontend && npm run build`，再把 `frontend/dist/*` 同步到 `backend/target/classes/static/`；当前 IDEA 运行方式就是从这里读静态资源。
6. **测试**：
   - 先建独立库 `ecom_ai_test` 并导入 `backend/src/test/resources/schema-test.sql`
   - `cd backend && mvn test`
   - Redis 并发测试默认跳过：`RUN_REDIS_TESTS=true mvn test`

## 代码地图

- `backend/.../agent/`：`ShopAssistant`（AI 人设与 Prompt）、`ShopTools`（10 个业务工具）
- `backend/.../controller/`：Agent/Rag/Product/Cart/Order/Coupon/Review/User/Merchant/Admin/Seckill/Recommendation/UserInteraction/Wallet/Message
- `backend/.../service/`
  - `OrderService`：下单、确认、支付、关闭、秒杀名额回补
  - `ProductSearchService`：商品向量索引 + 语义搜索
  - `RecommendationService`：猜你喜欢 / 看了又看
  - `SeckillService`：Redis Lua 扣库存、异步落单、回补
  - `ReviewAnalysisService`：差评情感预警
  - `ChatHistoryService` / `ChatQualityService`：聊天落库 + AI 质检
- `backend/.../task/`：`OrderTimeoutTask`、`SeckillOrderConsumer`（test profile 下禁用）
- `frontend/src/App.vue`：用户端首页/列表/欢迎页
- `frontend/src/components/`：ChatWidget、LoginModal、ProductDetailModal、MerchantPanel、AdminPanel 等
- `docs/`：`schema.sql`、`migration-*.sql`、`seed-*.sql`、PLATFORM_SPEC、测试脚本

## 关键不变量（改动时不得破坏）

1. **AI 不能直接扣库存**：模型只能生成 `DRAFT` 订单；扣库存只发生在用户确认（`POST /api/orders/confirm` / `/direct`），使用 `UPDATE ... WHERE stock >= qty`。
2. **订单/用户数据按登录用户隔离**：订单查询必须带当前 userId；商户接口校验 `shop.ownerUserId`；平台接口要求 `role == ADMIN`。
3. **SSE 的身份绑定**：回调不在请求线程，使用 `AgentSessionRegistry` 维护 `sessionId -> userId`，不能只依赖 ThreadLocal。
4. **秒杀**：Redis Lua 原子扣库存 + 一人一单；`seckill_record` 唯一键 (activity_id,user_id) 兜底；异步落单失败要回补 Redis；订单关闭后 `afterCommit` 归还名额。
5. **商品语义搜索**：商品文案变更要刷新向量；embedding 不可用时必须降级为关键词；不要用绝对余弦阈值（bge-m3 中文相似度压缩，使用相对窗口）。
6. **AI 输出容错**：模型返回非 JSON 时不能把整个请求打成 500，要有重试/降级/错误提示。

## 当前状态

- `master` 已推送；最近提交：品牌改名、欢迎/登录页、性能优化、测试 + CI。
- CI：`.github/workflows/ci.yml`，push/PR 启动 MySQL 8 + Redis 7，跑后端测试和前端构建。
- 已知未完成：
  - 没有 Docker Compose / 线上部署；支付、物流是模拟
  - 没有 Flyway、Actuator、限流、真实支付回调
  - README 还缺截图/演示 GIF
  - AI 评测只覆盖客服问答，新 AI 能力（差评/质检）还没有固定评测集
- 详细会话交接见 `docs/HANDOFF.md`。

## 工作约定

- **不要自动 commit / push**，除非用户明确要求。
- 不要提交 `application-local.yml`、`.env`、`uploads/`、`target/`、`frontend/dist/`、任何 API key。
- 改后端 Java 后用户通常会在 IDEA 重启 8080；改前端后需要硬刷新，必要时同步 `dist` 到 `target/classes/static`。
- Windows 下 Git Bash 容易把内联中文转 GBK：中文写入优先用文件体/Node，MySQL CLI 加 `--default-character-set=utf8mb4`。
- 数据库脚本是手动执行的；新表/字段请同时更新 `docs/schema.sql` 并在 README 增加 migration 步骤。
