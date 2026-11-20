# 电商智能客服 Agent —— 项目总纲

> 目标：用 Java 技术栈，从 0 到 1 做出一个「能查商品、能查订单、能答售后」的电商 AI 客服。
> 参考：`Shubhamsaboo/awesome-llm-apps` 的 Customer Support Agent / RAG 教程（Python），本项目用 Java 重写并接入真实电商业务数据。

---

## 1. 技术栈

| 层 | 选型 | 说明 |
|---|---|---|
| 语言 | Java 17 | 已装 |
| 框架 | Spring Boot 3.5.x | 已装 |
| 构建 | Maven 3.9.12（阿里云镜像已配） | 已装 |
| AI 框架 | **LangChain4j 1.x** | Java 生态最主流的 LLM 框架 |
| 对话模型 | **DeepSeek** `deepseek-chat` | 已有 key，OpenAI 兼容 |
| Embedding | **硅基流动** `BAAI/bge-m3` | 1024 维，中文强 |
| 业务库 | **MySQL 8.0** | 已装并运行 |
| ORM | MyBatis-Plus 3.5.x | 熟悉 |
| 向量存储 | 阶段一：MySQL 存 float 数组 + 内存暴力检索<br>阶段二：可升级 pgvector / Elasticsearch | 不引入新服务，先跑通 |
| 前端 | Vue 3 + Vite 7 + TypeScript（可选） | 独立工程 |
| 流式 | SSE（Server-Sent Events） | 打字机效果 |

## 2. 架构

```
Vue3 聊天组件 ──SSE──► Spring Boot
                         ├─ ChatController      会话 / 流式
                         ├─ CustomerServiceAgent  LangChain4j AiServices
                         │    ├─ ChatMemory       多轮记忆
                         │    └─ @Tool 方法        模型可自主调用
                         ├─ RagService          切块 / 向量 / 检索
                         └─ 业务 Service         商品 / 库存 / 订单
                              │            │
                           MySQL        向量(JSON in MySQL)
```

### 2.1 Agent 可调用的工具

| 工具 | 作用 | 数据来源 |
|---|---|---|
| `searchKnowledge(question)` | 语义检索 FAQ / 商品说明 / 售后政策 | 向量库 |
| `searchProducts(keyword)` | 按名称/卖点找商品 | MySQL + 向量 |
| `checkStock(skuId)` | 查实时库存 | MySQL |
| `queryOrder(orderNo)` | 查订单状态/物流 | MySQL |
| `listUserOrders(userId)` | 查用户近期订单 | MySQL |
| `createTicket(desc)` | 转人工工单 | MySQL |

### 2.2 RAG 数据流

```
入库：文档 → 清洗 → 切块(500字/50重叠) → bge-m3 向量化 → 存 kb_chunk.embedding
问答：问题 → 向量化 → 与所有 chunk 算余弦相似度 → Top-4 →
      拼进 Prompt：「根据以下资料回答，资料没有就说不知道」→ DeepSeek 生成
```

## 3. 数据模型

```sql
product       (id, name, category, brand, description, selling_points, price, cover_url, status)
sku           (id, product_id, spec, price, stock, status)
orders        (id, order_no, user_id, status, total_amount, created_at)
order_item    (id, order_id, sku_id, product_name, qty, price)
kb_document   (id, title, type, content, version, created_at)          -- type: PRODUCT/FAQ/POLICY
kb_chunk      (id, doc_id, chunk_index, content, embedding JSON, tokens)
chat_session  (id, user_id, title, created_at)
chat_message  (id, session_id, role, content, tool_calls JSON, tokens_in, tokens_out, created_at)
```

## 4. 交互设计

### 4.1 用户视角
- 页面右下角悬浮球 → 点开聊天窗口（400×600）
- 支持多轮上下文：「这个耳机多少钱」→「有白色吗」→「能退吗」
- **过程可见**：执行工具时显示「正在查询订单…」「正在检索商品…」，不是干等
- **富内容**：商品返回卡片（图/名/价/库存），不是纯文字
- 回答流式输出，可中途打断
- 无法解决 → 一键转人工，带上上下文摘要

### 4.2 模型视角（Prompt 设计）
- System Prompt 定义：你是 XX 商城客服，语气亲切简洁，只用资料回答，不确定就说不知道并转人工
- 工具描述要写清「什么时候用」，模型靠这个决定调用
- 强制：涉及订单号/金额必须查库，不许编

### 4.3 兜底
- 检索相似度低于阈值 → 不硬答，直接转人工
- 工具调用失败 → 告知用户并记录日志，不暴露堆栈
- 敏感问题（辱骂/越权）→ 固定话术

## 5. 任务拆解（你来做，我指导）

> 每个任务都有**验收标准**，做完能跑通才算过。

### 阶段 0：准备（约 1 小时）
- [ ] **T0.1** 注册硅基流动，拿到 API Key，用 curl 测试 embedding 接口
- [ ] **T0.2** 确认 DeepSeek Key 可用，用 curl 测试对话接口
- [ ] **T0.3** 建数据库 `ecom_ai`，执行建表 SQL，灌入演示数据

### 阶段 1：后端骨架 + LLM 打通（约半天）
- [x] **T1.1** 生成 Spring Boot 项目 `D:\ecom-ai\backend`，引入依赖
- [x] **T1.2** 配置 `application.yml`（两个模型 + MySQL）
- [x] **T1.3** 跑通最简单的 `/api/chat/test`：发一句话，返回模型回答
- [x] **T1.4** 改造为 SSE 流式接口 ✅ 2026-11-19 验证通过（event:token / event:done）

### 阶段 2：RAG 最小闭环（核心，约 2 天）
- [x] **T2.1** 写 `EmbeddingService`：调硅基流动把文本转成 1024 维向量
- [x] **T2.2** 写 `DocumentIngestService`：文档切块 → 向量化 → 存数据库（13 篇 → 13 块）
- [x] **T2.3** 写 `VectorSearchService`：余弦相似度 Top-K 检索
- [x] **T2.4** 写 `RagService`：检索结果拼 Prompt → 调用模型 → 带引用回答
- [x] **T2.5** 调 `/api/rag/ask` 验证：5 个真实问题全部答对 ✅ 2026-11-19
  - 阈值调优：真实问题 0.605~0.833，无关问题 0.36~0.454 → min-score 定为 0.55

### 阶段 3：Agent 工具化（约 2 天）
- [x] **T3.1** 写业务工具类：`checkStock` / `queryOrder` / `listUserOrders` / `searchProducts` / `searchKnowledge`
- [x] **T3.2** 用 `@Tool` 注解 + `AiServices` 装配成 Agent
- [x] **T3.3** 加入 `ChatMemory`，实现多轮对话（内存版，重启丢失）
- [x] **T3.4** 测试复合问题 ✅ 2026-11-19，5 个单轮场景 + 4 轮多轮对话全部通过
  - 修复：中文关键词 `LIKE` 匹配不到 → 改为 2 字滑窗拆分（"降噪耳机" → 降噪/耳机）
- [ ] **T3.5** 待办：配置 tool 错误处理器（启动时 LangChain4j 警告，异常信息会泄露给模型）

### 阶段 4：前端（约 2-3 天）
- [x] **T4.1** Vite 创建 Vue3 项目 `D:\ecom-ai\frontend`（Vue 3.5 + Vite 7.3）
- [x] **T4.2** 聊天窗口组件（消息列表 + 输入框 + 发送 + 会话持久化）
- [x] **T4.3** 接入 SSE（EventSource），实现流式打字
- [x] **T4.4** 工具调用状态展示（"正在查询订单…" → ✓）
- [ ] **T4.5** 商品卡片组件（聊天里返回图文卡片）
- [x] **T4.6** 悬浮球 + 嵌入页面 ✅ 2026-11-19 前后端联调通过

### 阶段 5：打磨（约 2 天）
- [x] **T5.1** 相似度阈值兜底 + 转人工工单（`createTicket` 工具 + `/api/tickets` 后台）
- [x] **T5.2** 异常处理、工具错误处理器、token 成本统计（`/api/stats`）
- [x] **T5.3** 20 条评测集 `docs/eval.mjs` ✅ **20/20 = 100%**
  - 单次完整对话约 0.006 元，20 条评测总消耗 0.117 元
  - 修复记录：2 字关键词不拆分（跑鞋）、商品参数在 kb_document 不在 product 表
- [x] **T5.4** 打包部署 + README ✅ 2026-11-20
  - `mvn package` 自动把 `frontend/dist` 塞进 jar 的 `static/`
  - 产物 `backend/target/ecom-ai-0.0.1-SNAPSHOT.jar`（34 MB），`java -jar` 单进程可跑
  - 附 `build.bat` / `start.bat` 一键脚本

### 阶段六：下单闭环 ✅ 2026-11-20
- [x] **T6.1** `checkStock` 返回 skuId
- [x] **T6.2** `prepareOrder` 工具：只生成 DRAFT 订单，不扣库存
- [x] **T6.3** `POST /api/orders/confirm`：事务内条件扣库存 + 状态流转（`stock >= qty` 防超卖）
- [x] **T6.4** 前端订单确认卡片（确认 / 取消 / 成功态）
  - 实测：库存 35 → 34，状态 DRAFT → PAID，重复确认返回 400

## 6. 关键概念（遇到不懂的查这里）

- **Embedding**：把文字变成一串数字（向量），意思相近的文字向量也相近
- **余弦相似度**：两个向量夹角越小越相似，取值 -1~1，通常 >0.7 算相关
- **切块（Chunking）**：长文档要切小，因为模型上下文有限，且小块检索更精准
- **RAG**：先检索相关资料，再让模型基于资料回答，避免胡编
- **Agent**：模型不只是聊天，还能自己决定调用你写的 Java 方法
- **Tool / Function Calling**：把 Java 方法暴露给模型的方式
- **SSE**：服务器单向持续推数据给浏览器，用于打字机效果
