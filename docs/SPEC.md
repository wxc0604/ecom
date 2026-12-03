# AI 电商平台 —— 项目说明书

> 版本 v1.0 ｜ 2026-11-21 ｜ 对应代码 `D:\ecom-ai`

---

## 一、项目概述

### 1.1 定位

面向中小电商店铺的 **AI 智能客服 + 导购** 系统。用户既能像传统商城一样点按钮购物，也能用自然语言完成咨询、查单、售后、下单。

### 1.2 解决什么问题

| 传统客服痛点 | 本系统做法 |
|---|---|
| 80% 咨询是重复问题（退货政策、发货时间、库存） | RAG 知识库自动作答，有据可查 |
| 用户要翻订单页才能知道"到哪了" | 对话直接查订单/物流 |
| 人工客服 7×24 成本高 | 大模型 7×24，单次对话约 0.006 元 |
| 机器人答非所问、瞎编 | 检索阈值兜底 + 工具强约束 + 查不到转人工 |

### 1.3 能力边界（重要）

- ✅ **能做**：查商品、查库存、查订单、查物流、答政策、下单、取消、退款、转人工
- ❌ **不做**：真实支付、推荐算法、库存补货、发票开具、多店铺隔离
- ⚠️ **AI 不越权**：模型只能生成"待确认订单"，扣库存必须由用户点击确认

---

## 二、系统内容（功能清单）

### 2.1 用户端 —— 商城页面

| 编号 | 功能 | 说明 |
|---|---|---|
| U-01 | 商品列表 | 4 个商品卡片，含图片、名称、卖点、价格 |
| U-02 | 立即购买 | 弹窗选规格（缺货置灰）→ 选数量 → 确认支付 |
| U-03 | 问问小星 | 打开聊天窗并自动发送"我想买 XXX" |
| U-04 | 悬浮客服球 | 右下角常驻入口，点击展开聊天窗 |
| U-05 | 移动端适配 | ≤480px 时聊天窗全屏 |

### 2.2 AI 客服 —— 对话端

| 编号 | 功能 | 说明 |
|---|---|---|
| A-01 | 流式回复 | SSE 逐字输出，首字延迟约 1 秒 |
| A-02 | 工具过程可见 | "正在查询订单…" → ✓ |
| A-03 | 商品卡片 | 搜到商品时在对话内渲染图片卡片 + 购买按钮 |
| A-04 | 订单确认卡片 | AI 生成待确认订单后，用户点「确认下单」才扣库存 |
| A-05 | 多轮记忆 | 按会话隔离，窗口 20 条消息 |
| A-06 | 会话持久化 | sessionId 存 localStorage，刷新不丢 |
| A-07 | 清空对话 | 右上角 ⟲，重置会话与记忆 |

### 2.3 AI 能力矩阵

| 能力 | 实现 | 触发条件 |
|---|---|---|
| RAG 语义检索 | 文档切块 → bge-m3 向量 → 余弦 Top-4 | 政策/规则类问题 |
| 阈值兜底 | 相似度 < 0.55 不调模型，直接转人工 | 知识库无答案 |
| 工具调用（Agent） | 10 个 `@Tool` 方法，模型自主选择 | 按 System Prompt 规则 |
| 结构化输出 | 工具结果 + SSE 事件双通道 | 商品卡片、订单卡片 |
| 写操作保护 | DRAFT 订单 + 用户确认 + 条件扣库存 | 下单 |
| 人工兜底 | 自动建工单，返回工单号 | 答不出/要投诉/要转人工 |
| 成本监控 | ChatModelListener 自动累计 token | 实时 |

### 2.4 工具清单（模型可调用）

| 工具 | 作用 | 写操作 |
|---|---|---|
| `searchKnowledge` | 检索政策/FAQ/商品说明 | 否 |
| `searchProducts` | 关键词搜商品（三级降级匹配） | 否 |
| `checkStock` | 查规格与库存，返回 skuId | 否 |
| `queryOrder` | 按订单号查订单 | 否 |
| `listUserOrders` | 查用户最近 5 笔订单 | 否 |
| `queryLogistics` | 查物流轨迹 | 否 |
| `prepareOrder` | 生成 DRAFT 订单（不扣库存） | 是（草稿） |
| `cancelOrder` | 取消未发货订单 + 回滚库存 | 是 |
| `applyRefund` | 提交退款申请 | 是 |
| `createTicket` | 创建人工工单 | 是 |

---

## 三、原始数据

### 3.1 数据总览

数据库：`ecom_ai`（MySQL 8.0，utf8mb4）

| 表名 | 用途 | 当前行数 | 是否被使用 |
|---|---|---|---|
| `product` | 商品主表 | 5 | ✅ |
| `sku` | 商品规格/库存 | 11 | ✅ |
| `orders` | 订单主表 | 6 | ✅ |
| `order_item` | 订单明细 | 7 | ✅ |
| `kb_document` | 知识库原文 | 13 | ✅ |
| `kb_chunk` | 切块 + 向量 | 13 | ✅ |
| `order_logistics` | 物流轨迹 | 8 | ✅ |
| `ticket` | 人工工单 | 2 | ✅ |
| `refund` | 退款申请 | 0 | ✅（尚无数据） |
| `chat_session` | 会话表 | 0 | ⚠️ 预留未用 |
| `chat_message` | 消息表 | 0 | ⚠️ 预留未用 |

### 3.2 数据字典

#### product — 商品

| 字段 | 类型 | 说明 | 示例 |
|---|---|---|---|
| id | BIGINT PK | 主键 | 1 |
| name | VARCHAR(200) | 商品名 | 轻羽蓝牙耳机 Pro |
| category | VARCHAR(50) | 类目 | 数码配件 |
| brand | VARCHAR(50) | 品牌 | 声悦 |
| description | TEXT | 简介（约 60~90 字） | 半入耳式主动降噪耳机… |
| selling_points | VARCHAR(500) | 卖点，逗号分隔 | 主动降噪,长续航,双设备连接 |
| price | DECIMAL(10,2) | 展示价 | 399.00 |
| cover_url | VARCHAR(500) | 主图 URL | https://picsum.photos/… |
| status | TINYINT | 1 上架 / 0 下架 | 1 |
| created_at | DATETIME | 创建时间 | — |

#### sku — 规格

| 字段 | 类型 | 说明 | 示例 |
|---|---|---|---|
| id | BIGINT PK | 规格 ID（下单必传） | 2 |
| product_id | BIGINT | 所属商品 | 1 |
| spec | VARCHAR(100) | 规格名 | 月光白 |
| price | DECIMAL(10,2) | 该规格价格 | 399.00 |
| stock | INT | 库存 | 34 |
| status | TINYINT | 1 有效 | 1 |

#### orders — 订单

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| order_no | VARCHAR(32) UNIQUE | 订单号，SO + 时间戳 + 3 位随机 |
| user_id | BIGINT | 用户 ID（演示固定 1001） |
| session_id | VARCHAR(64) | 会话 ID，用于定位 AI 生成的草稿单 |
| status | VARCHAR(20) | DRAFT / PAID / SHIPPED / DELIVERED / REFUNDING / CLOSED |
| total_amount | DECIMAL(10,2) | 总金额 |
| created_at | DATETIME | 下单时间 |

#### order_item — 订单明细

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| order_id | BIGINT | 订单 ID |
| sku_id | BIGINT | 规格 ID |
| product_name | VARCHAR(200) | 商品名快照 |
| spec | VARCHAR(100) | 规格快照 |
| qty | INT | 数量 |
| price | DECIMAL(10,2) | 单价快照 |

#### kb_document — 知识库原文

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| title | VARCHAR(200) | 文档标题 |
| type | VARCHAR(20) | PRODUCT / FAQ / POLICY |
| content | MEDIUMTEXT | 正文 |
| version | INT | 版本号 |
| created_at | DATETIME | 创建时间 |

演示数据分布：政策 3 篇（退货/换货/退款时效）、FAQ 5 篇（物流/发票/会员/售前/售后）、商品说明 5 篇。

#### kb_chunk — 切块 + 向量

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| doc_id | BIGINT | 所属文档 |
| chunk_index | INT | 块序号 |
| content | TEXT | 块文本（默认 ≤400 字） |
| embedding | MEDIUMTEXT | 1024 维向量的 JSON 数组 |
| tokens | INT | 字符数（近似 token） |

#### ticket — 人工工单

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| session_id | VARCHAR(64) | 来源会话 |
| user_id | BIGINT | 用户 ID |
| summary | VARCHAR(500) | AI 生成的问题摘要 |
| status | VARCHAR(20) | OPEN / PROCESSING / CLOSED |
| created_at | DATETIME | 创建时间 |

#### refund — 退款申请

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| order_id / order_no | BIGINT / VARCHAR(32) | 关联订单 |
| user_id | BIGINT | 用户 ID |
| reason | VARCHAR(500) | 退款原因 |
| amount | DECIMAL(10,2) | 退款金额 |
| status | VARCHAR(20) | PENDING / APPROVED / REJECTED |
| created_at | DATETIME | 申请时间 |

#### order_logistics — 物流轨迹

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 主键 |
| order_id | BIGINT | 订单 ID |
| node | VARCHAR(50) | 已揽收 / 运输中 / 派送中 / 已签收 |
| description | VARCHAR(200) | 节点描述 |
| happened_at | DATETIME | 发生时间 |

#### chat_session / chat_message（预留）

会话与消息表已建但**未接入**。当前多轮记忆存在 JVM 内存，重启丢失。

### 3.3 演示数据样例

**商品（5 条）**

| id | 名称 | 价格 |
|---|---|---|
| 1 | 轻羽蓝牙耳机 Pro | 399.00 |
| 2 | 轻羽蓝牙耳机 Pro 青春版 | 249.00 |
| 3 | 云感记忆棉枕 | 159.00 |
| 4 | 极简保温杯 500ml | 129.00 |
| 5 | 轻量跑步鞋 疾风 2 | 499.00 |

**SKU（11 条）**

| skuId | 商品 | 规格 | 价格 | 库存 |
|---|---|---|---|---|
| 1 | 耳机 Pro | 曜石黑 | 399 | 120 |
| 2 | 耳机 Pro | 月光白 | 399 | 34 |
| 3 | 耳机 Pro | 樱花粉 | 419 | 0（缺货） |
| 4 | 青春版 | 曜石黑 | 249 | 200 |
| 5 | 青春版 | 月光白 | 249 | 88 |
| 6 | 记忆棉枕 | 标准款 | 159 | 300 |
| 7 | 保温杯 | 哑光黑 500ml | 129 | 150 |
| 8 | 保温杯 | 雾霾蓝 500ml | 129 | 60 |
| 9 | 跑鞋 | 42 码 | 499 | 12 |
| 10 | 跑鞋 | 43 码 | 499 | 0（缺货） |
| 11 | 跑鞋 | 44 码 | 499 | 7 |

**订单（演示用户 1001）**

| 订单号 | 状态 | 金额 | 下单时间 |
|---|---|---|---|
| SO20251113001 | DELIVERED 已签收 | 399.00 | 2025-11-13 |
| SO20251105002 | DELIVERED 已签收 | 288.00 | 2025-11-05 |
| SO20251118003 | SHIPPED 在途 | 499.00 | 2025-11-18 |
| SO20251116004 | PAID 待发货 | 159.00 | 2025-11-16（用户 1002） |

**知识库（13 篇）**

退货政策、换货政策、退款时效、物流与配送、发票说明、会员与优惠、售前咨询常见问题、售后常见问题、5 篇商品详细说明。

### 3.4 敏感数据管理

| 数据 | 存放位置 | 是否入库 |
|---|---|---|
| MySQL 密码 | `application-local.yml` | ❌ 已在 .gitignore |
| DeepSeek API Key | `application-local.yml` | ❌ |
| 硅基流动 API Key | `application-local.yml` | ❌ |
| 用户真实信息 | 无（全部虚构） | — |

---

## 四、技术参数

### 4.1 版本清单

| 组件 | 版本 | 备注 |
|---|---|---|
| JDK | 17.0.12 | Spring Boot 3.x 最低要求 17 |
| Spring Boot | 3.5.16 | |
| LangChain4j | 1.24.0 | 核心 + open-ai 适配 |
| MyBatis-Plus | 3.5.18.1 | spring-boot3-starter |
| mysql-connector-j | 9.7.0 | |
| Maven | 3.9.12 | 阿里云镜像 + 本地仓库 `D:\MavenRepo` |
| MySQL | 8.0 | 服务名 MySQL80 |
| Node.js | 24.19.0 | 仅前端构建需要 |
| Vue | 3.5.45 | |
| Vite | 7.3.8 | |
| @vitejs/plugin-vue | 6.0.11 | |

### 4.2 模型参数

| 项 | 值 | 说明 |
|---|---|---|
| 对话模型 | `deepseek-chat` | DeepSeek OpenAI 兼容端点 |
| 对话 Base URL | `https://api.deepseek.com/v1` | 必须带 `/v1` |
| temperature | 0.7 | 客服场景需一定灵活性 |
| 请求超时 | 60 s | |
| Embedding 模型 | `BAAI/bge-m3` | 硅基流动 |
| Embedding Base URL | `https://api.siliconflow.cn/v1` | |
| 向量维度 | 1024 | |

### 4.3 RAG 参数

| 参数 | 值 | 调优依据 |
|---|---|---|
| 切块长度 | 400 字符 | 中文语义完整性与检索精度的平衡 |
| 切块重叠 | 60 字符 | 防止句子被拦腰截断 |
| 检索 Top-K | 4 | 覆盖多文档场景，又不超上下文 |
| 兜底阈值 | 0.55 | 真实问题 0.605~0.833，无关问题 0.36~0.454 |
| 相似度算法 | 余弦相似度 | 对向量长度不敏感 |

### 4.4 Agent 参数

| 参数 | 值 |
|---|---|
| 记忆窗口 | 20 条消息（user + assistant + tool） |
| 记忆存储 | JVM 内存，按 sessionId 隔离 |
| 工具数量 | 10 个 |
| 参数错误处理 | 把错误抛给模型，让它自己改正重试 |
| 执行异常处理 | 只给模型一句通用话术，不泄露堆栈/SQL |
| SSE 超时 | 180 s |

### 4.5 运行时参数

| 项 | 值 |
|---|---|
| 后端端口 | 8080 |
| 前端开发端口 | 5173（Vite 代理 `/api` → 8080） |
| 数据库连接池 | HikariCP 默认 |
| 时区 | Asia/Shanghai |
| 字符集 | utf8mb4 / utf8 |

### 4.6 成本参数

| 项 | 值 |
|---|---|
| 输入单价 | 2 元 / 百万 token |
| 输出单价 | 8 元 / 百万 token |
| 单次完整对话 | 约 0.006 元 |
| 20 题评测总消耗 | 0.117 元（51,722 tokens） |

> 单价在 `application.yml` 的 `ai.cost` 下可改，仅用于估算。

### 4.7 实测性能

| 指标 | 数值 | 场景 |
|---|---|---|
| 首字延迟 | 约 1.0 s | 含一次工具调用 |
| 完整回复 | 2~3 s | 一般问答 |
| 知识库入库 | 3.1 s | 13 篇文档 → 13 块 |
| 向量检索 | < 50 ms | 13 块全表余弦 |
| 应用启动 | 1.7~1.8 s | |
| 打包体积 | 34 MB | 含前端 |

---

## 五、接口清单

### 5.1 REST 接口

| 方法 | 路径 | 参数 | 说明 |
|---|---|---|---|
| GET | `/api/agent/stream` | `message`, `sessionId?` | **流式对话（前端主用）** |
| POST | `/api/agent/chat` | `{sessionId, message}` | 同步对话（调试） |
| GET | `/api/chat/test` | `msg` | 模型连通性测试 |
| GET | `/api/embedding/test` | `msg` | 向量连通性测试 |
| POST | `/api/rag/ingest` | — | 重建知识库向量 |
| GET | `/api/rag/search` | `q`, `topK` | 只检索不生成 |
| GET | `/api/rag/ask` | `q` | 纯 RAG 问答 |
| GET | `/api/rag/debug/chunk` | `text`, `maxLen`, `overlap` | 查看切块效果 |
| GET | `/api/rag/debug/similarity` | `a`, `b` | 比较两句话相似度 |
| GET | `/api/products` | — | 商品列表 |
| GET | `/api/products/{id}/skus` | — | 商品规格与库存 |
| GET | `/api/orders/draft` | `sessionId` | 查待确认订单 |
| POST | `/api/orders/confirm` | `orderNo` | 确认下单（扣库存） |
| POST | `/api/orders/cancel` | `orderNo` | 取消草稿单 |
| POST | `/api/orders/direct` | `skuId`, `qty`, `sessionId?` | 立即购买 |
| GET | `/api/tickets` | `status?` | 工单列表 |
| PATCH | `/api/tickets/{id}/close` | — | 关闭工单 |
| GET | `/api/stats` | — | token 用量与费用 |

### 5.2 SSE 事件协议

```
event: session    data: <sessionId>           首次对话由后端生成
event: tool       data: {"name":"queryOrder","label":"正在查询订单…"}
event: tool_end   data: {"name":"queryOrder","failed":false}
event: products   data: [{"id":1,"name":"…","price":399,"coverUrl":"…","sellingPoints":"…","stock":154}]
event: token      data: <文字片段>
event: done       data: [DONE]
event: error      data: <错误描述>
```

---

## 六、运行环境与部署要求

### 6.1 硬件

| 项 | 最低 | 推荐 |
|---|---|---|
| CPU | 2 核 | 4 核 |
| 内存 | 2 GB | 4 GB |
| 磁盘 | 500 MB | 2 GB（含 Maven 依赖） |
| 网络 | 能访问 DeepSeek 与硅基流动 API | — |

### 6.2 软件

- JDK 17+
- MySQL 8.0（必须，含服务）
- Node.js 20+（仅开发/构建前端时需要）
- 浏览器：Chrome / Edge 最新版

### 6.3 端口

| 端口 | 用途 | 冲突处理 |
|---|---|---|
| 8080 | 后端 + 前端（生产模式） | 改 `server.port` |
| 5173 | 前端开发服务器 | 改 `vite.config.js` |
| 3306 | MySQL | 改连接串 |

### 6.4 启动步骤

**首次部署**

```bash
# 1. 建库建表 + 演示数据
mysql -u root -p < docs/schema.sql

# 2. 配置密钥
#    编辑 backend/src/main/resources/application-local.yml
#    - spring.datasource.password
#    - ai.chat.api-key
#    - ai.embedding.api-key

# 3. 构建（Windows 双击 build.bat 亦可）
cd frontend && npm install && npm run build
cd ../backend && mvn -DskipTests package

# 4. 启动
java -jar backend/target/ecom-ai-0.0.1-SNAPSHOT.jar

# 5. 建向量库（必须执行一次）
curl -X POST http://localhost:8080/api/rag/ingest

# 6. 访问
http://localhost:8080
```

**日常开发**

```bash
# 终端 1
cd backend && mvn spring-boot:run
# 终端 2
cd frontend && npm run dev   # http://localhost:5173
```

### 6.5 配置项说明

| 配置 | 默认 | 说明 |
|---|---|---|
| `server.port` | 8080 | 服务端口 |
| `spring.datasource.url` | jdbc:mysql://localhost:3306/ecom_ai | 数据库 |
| `ai.chat.model` | deepseek-chat | 换模型改这里 |
| `ai.chat.temperature` | 0.7 | 越高越发散 |
| `ai.embedding.model` | BAAI/bge-m3 | 换 embedding 必须重建向量库 |
| `ai.rag.top-k` | 4 | 召回条数 |
| `ai.rag.min-score` | 0.55 | 低于此值走兜底 |

---

## 七、开发工作要求

### 7.1 代码规范

1. **分层清晰**：controller → service → mapper，禁止 controller 直接写 SQL
2. **配置外置**：模型/阈值/价格一律进 `application.yml`，不硬编码
3. **密钥隔离**：任何 key 不得提交到 git，统一进 `application-local.yml`
4. **工具方法单一职责**：一个 `@Tool` 只做一件事，返回给模型的文本要简洁准确
5. **写操作必须可回滚**：涉及金额/库存的操作必须 `@Transactional`

### 7.2 Prompt 规范

1. System Prompt 必须包含：人设、当前用户上下文、工具使用规则、禁止事项、说话风格
2. 每个 `@Tool` 的描述必须写清"什么时候调用"
3. 每条业务规则要说明"工具查不到时怎么办"
4. Prompt 改动后必须跑评测集回归

### 7.3 数据规范

1. 商品参数类信息放 `kb_document`（检索用），商品表只放列表展示字段
2. `kb_document` 内容变更后**必须**重新执行 `/api/rag/ingest`
3. 换 embedding 模型必须重建全部向量
4. 订单金额、商品名、规格在下单时做快照，不依赖后续商品变更

### 7.4 测试与验收

| 类型 | 方式 | 频率 |
|---|---|---|
| 连通性 | `/api/chat/test`、`/api/embedding/test` | 每次部署 |
| 检索质量 | `/api/rag/search` 看召回与分数 | 知识库变更后 |
| 端到端 | `node docs/eval.mjs`（20 题） | 每次 Prompt/工具变更 |
| 下单 | 浏览器走一遍购买流程 + 查库存 | 每次订单相关变更 |

**验收门槛**：评测集 ≥ 90% 通过；下单后库存必须准确变化；重复确认必须被拒绝。

### 7.5 安全要求

1. 模型不得直接执行有副作用的操作（下单、扣库存），必须经用户确认
2. 工具异常不得把堆栈/SQL/路径透传给模型（已配置通用话术）
3. 防超卖必须用条件更新 `WHERE stock >= qty`
4. 数据库账号生产环境不得使用 root
5. 上线前需配置限流与敏感词过滤

---

## 八、验收标准

| 编号 | 项目 | 标准 | 当前状态 |
|---|---|---|---|
| V-01 | 对话可用 | 20 题评测 ≥ 90% | ✅ 100% |
| V-02 | 知识准确性 | 政策类问题必须引用知识库 | ✅ |
| V-03 | 兜底能力 | 无答案问题不编造 | ✅ |
| V-04 | 工具正确性 | 10 个工具按场景正确调用 | ✅ |
| V-05 | 多轮记忆 | 指代可解析 | ✅ |
| V-06 | 流式体验 | 首字 < 2 s，过程可见 | ✅ 约 1 s |
| V-07 | 下单安全 | 未确认不扣库存、重复确认被拒 | ✅ |
| V-08 | 打包部署 | 单 jar 可运行（含前端） | ✅ 34 MB |
| V-09 | 成本可控 | 单次对话 < 0.01 元 | ✅ 0.006 元 |

---

## 九、已知限制

| 限制 | 影响 | 改进方向 |
|---|---|---|
| 无登录体系 | 用户 ID 写死 1001 | 接入 JWT / OAuth |
| 无真实支付 | 确认即视为已付款 | 接入支付网关 |
| 记忆在内存 | 重启丢失，无法多实例 | 接入 `chat_message` 表 + Redis |
| 向量全表扫描 | 万级以上会慢 | 升级 pgvector / ES / Milvus |
| 中文分词简陋 | 2 字滑窗有误召回 | 接入 IK 分词或纯向量检索 |
| 仓库/会话为单租户 | 无法多店铺 | 增加 tenant_id 隔离 |
| 无管理后台页面 | 工单只能接口查 | 做 Vue 后台 |

---

## 十、岗位能力要求（若用于团队/答辩）

### 10.1 后端开发（Java）

- 熟练 Spring Boot 3、MyBatis-Plus、事务与并发控制
- 理解 LangChain4j 的 `AiServices`、`@Tool`、`ChatMemory`、`TokenStream`
- 能设计防超卖、幂等、状态机等电商核心逻辑

### 10.2 AI 应用工程

- 理解 RAG 全链路：切块 → 向量化 → 检索 → 拼 Prompt → 生成
- 会调 Prompt，能写出"不许编造"这类硬约束
- 会做 RAG 评测：召回率、准确率、兜底率
- 知道 RAG 排查顺序：库里有没有 → 有没有召回 → 召回内容全不全 → 模型用没用上

### 10.3 前端（Vue 3）

- 熟悉 SSE / EventSource 流式处理
- 能设计"工具过程可见"这类 AI 交互
- 组件化：聊天窗、商品卡片、订单卡片、购买弹窗

### 10.4 交付能力

- 能独立完成：数据库设计、接口设计、前端页面、打包部署
- 有工程意识：配置外置、密钥隔离、异常兜底、成本监控
