# 电商智能客服 Agent

一个基于 **Spring Boot + LangChain4j + Vue 3** 的电商 AI 客服系统。能查商品、查订单、答售后政策，也能在用户确认后完成下单。

不是"接个 API 聊天"的玩具：它有 RAG 知识库、工具调用、多轮记忆、流式响应、人工兜底和成本统计，并且有一套 20 题的评测基线。

---

## 功能

| 能力 | 说明 |
|---|---|
| 🛍️ 商品推荐 | 语义检索 + 关键词降级匹配，支持参数型提问（重量、续航、降噪深度） |
| 📦 订单查询 | 按订单号查状态，或列出用户最近订单 |
| 📊 库存查询 | 规格、颜色、尺码的实时库存 |
| 📄 政策问答 | 退货 / 换货 / 退款时效 / 物流 / 发票 / 会员，全部基于知识库作答 |
| 🧠 多轮记忆 | 同一会话内理解指代（"白色的有货吗"知道在问耳机） |
| ⚡ 流式输出 | SSE 逐字返回，工具调用过程可见（"正在查询订单…"） |
| 🙋 人工兜底 | 答不上来自动建工单，不编造答案 |
| 🛒 下单闭环 | AI 生成待确认订单，**用户点击确认**后才扣库存 |
| 📈 成本统计 | 自动累计 token 用量与预估费用 |

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / 框架 | Java 17 · Spring Boot 3.5.16 |
| AI 框架 | LangChain4j 1.24.0 |
| 对话模型 | DeepSeek `deepseek-chat`（OpenAI 兼容接口） |
| Embedding | 硅基流动 `BAAI/bge-m3`（1024 维） |
| 数据库 | MySQL 8.0 · MyBatis-Plus 3.5.18 |
| 前端 | Vue 3.5 · Vite 7.3 |
| 流式传输 | SSE（Server-Sent Events） |

## 架构

```
┌─────────────────────────────────────────────┐
│  Vue 3 聊天窗（悬浮球，:5173 / 打包后 :8080）  │
└──────────────────┬──────────────────────────┘
                   │ SSE: tool / tool_end / token / done
┌──────────────────▼──────────────────────────┐
│  Spring Boot                                │
│  ├─ AgentController   会话 / 流式            │
│  ├─ ShopAssistant     LangChain4j AiServices │
│  │    ├─ SystemMessage   人设 + 工具规则      │
│  │    ├─ ChatMemory      按 sessionId 隔离    │
│  │    └─ 7 个 @Tool      模型自主调用         │
│  ├─ RagService        检索 → 拼 Prompt → 生成 │
│  ├─ VectorStoreService 切块 / 向量 / 余弦检索  │
│  ├─ OrderService       DRAFT 订单 / 事务扣库存 │
│  └─ UsageStatsService  ChatModelListener 统计 │
└──────┬───────────────────────┬───────────────┘
       │                       │
   MySQL 8.0            DeepSeek + SiliconFlow
 (业务 + 向量 JSON)       （对话 / Embedding）
```

## 快速开始

### 环境要求

- JDK 17+
- MySQL 8.0（服务名 `MySQL80`）
- Node.js 20+（仅开发前端需要）

### 1. 初始化数据库

```bash
mysql -u root -p < docs/schema.sql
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

> 这个文件已在 `.gitignore` 中，不会被提交。

### 3. 建向量库（首次必须做）

启动后端后，执行一次：

```bash
curl -X POST http://localhost:8080/api/rag/ingest
```

### 4. 运行

**开发模式**（前端热更新）：

```bash
# 终端 1：后端
cd backend && mvn spring-boot:run

# 终端 2：前端
cd frontend && npm install && npm run dev
# 打开 http://localhost:5173
```

**生产模式**（单个 jar，前端已内嵌）：

```bash
# Windows 双击 build.bat，或手动：
cd frontend && npm run build
cd ../backend && mvn -DskipTests package

java -jar backend/target/ecom-ai-0.0.1-SNAPSHOT.jar
# 打开 http://localhost:8080
```

## API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/agent/stream?message=&sessionId=` | **流式对话**（前端主用） |
| POST | `/api/agent/chat` | 同步对话（调试用） |
| POST | `/api/rag/ingest` | 重建知识库向量 |
| GET | `/api/rag/search?q=&topK=` | 只检索不生成（排查用） |
| GET | `/api/rag/ask?q=` | 纯 RAG 问答（不含工具） |
| GET | `/api/orders/draft?sessionId=` | 查当前会话待确认订单 |
| POST | `/api/orders/confirm?orderNo=` | 确认下单（扣库存） |
| POST | `/api/orders/cancel?orderNo=` | 取消待确认订单 |
| GET | `/api/tickets` | 人工工单列表 |
| GET | `/api/stats` | token 用量与预估费用 |

### SSE 事件协议

```
event: session    data: <sessionId>        首次对话由后端生成
event: tool       data: {"name":"queryOrder","label":"正在查询订单…"}
event: tool_end   data: {"name":"queryOrder","failed":false}
event: token      data: <文字片段>
event: done       data: [DONE]
event: error      data: <错误描述>
```

## 关键设计决策

**1. AI 不能直接下单**
模型只调用 `prepareOrder` 生成 `status=DRAFT` 订单，真正的扣库存只能由用户在页面上点击「确认下单」触发。模型越权也改不了状态。

**2. 防超卖用条件更新**
```sql
UPDATE sku SET stock = stock - ? WHERE id = ? AND stock >= ?
```
不能"先 SELECT 再 UPDATE"——并发下会超卖。

**3. 阈值兜底优于让模型硬答**
检索相似度低于 `0.55` 直接走人工，不调用模型。省一次调用，也避免编造。
实测：真实问题 0.605–0.833，无关问题 0.36–0.454。

**4. Prompt 里写死"不许编造"**
政策、价格、库存、时效必须来自工具返回，工具查不到就如实说不知道。

**5. 工具结果要完整喂给模型**
产品参数存在知识库文档里而不是商品表，`searchProducts` 会额外去 `kb_document` 补全详细说明——否则模型只能回答"资料里没写"。

## 评测

```bash
node docs/eval.mjs
```

20 条用例覆盖政策、商品参数、订单、库存、无答案兜底。

```
通过 20/20，准确率 100.0%
模型调用次数 38   总 tokens 51,722   预估费用 0.1174 元
```

单次完整对话（含工具调用）约 **0.006 元**。

> 这是自建小样本基线，不代表真实场景 100%。但每条答对的问题都有知识库依据，答不上来的会老实兜底。

## 目录结构

```
ecom-ai/
├── backend/
│   └── src/main/java/com/ecom/ai/
│       ├── agent/        ShopAssistant（Agent 接口）· ShopTools（7 个工具）
│       ├── config/       LlmConfig · AgentConfig · AiProperties · CorsConfig
│       ├── controller/   Agent / Rag / Order / Ticket / Stats
│       ├── entity/       Product · Sku · Order · OrderItem · KbDocument · KbChunk · Ticket
│       ├── mapper/       MyBatis-Plus
│       └── service/      RagService · VectorStoreService · OrderService · UsageStatsService
├── frontend/
│   └── src/components/ChatWidget.vue
├── docs/
│   ├── schema.sql        建表 + 演示数据
│   ├── PROJECT_PLAN.md   完整规划
│   └── eval.mjs          评测脚本
├── build.bat             一键打包
└── start.bat             一键启动
```

## 踩过的坑

| 问题 | 原因 | 解决 |
|---|---|---|
| 中文变乱码 | Windows Git Bash 把内联中文转成 GBK | curl 用 `--data-binary @file`，脚本用 Node `fetch` |
| `@SystemMessage` 不生效 | LangChain4j 注解是**方法级**的，不会继承 | 每个方法单独标注，Prompt 提成接口常量 |
| "降噪耳机"搜不到商品 | 中文没有分词，`LIKE '%降噪耳机%'` 匹配不到"蓝牙耳机"+"主动降噪" | 完整词 → 2 字滑窗 → 单字，三级降级匹配 |
| 问"35dB"答"查不到" | 参数在 `kb_document`，商品表里只有简介 | `searchProducts` 顺带补全知识库文档 |
| 改配置不生效 | IDEA 只重启不重新 copy resources | `Build → Rebuild Project` |
| IDEA 依赖解析不到 | 没指向 D 盘 Maven 的 `settings.xml` | 手动指定 Maven home 与 user settings |

## 后续可做

- [ ] 商品图文卡片（聊天内渲染）
- [ ] 会话与消息落库，支持历史记录
- [ ] 向量库升级（pgvector / Elasticsearch），支持万级知识量
- [ ] 多租户：按店铺隔离知识库与商品
- [ ] 回复质量评估：接入 LLM-as-judge 自动打分
- [ ] 管理后台：知识库维护、工单处理、数据看板

## License

学习演示项目，数据均为虚构。
