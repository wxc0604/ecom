# 会话交接文档（Codex / 新 Claude 会话）

这份文档记录 2026-12-02 ~ 2026-12-03 这一轮开发做了什么、为什么这么做、下一步是什么。
读它之前先看根目录 `AGENTS.md` 和 `README.md`。

## 一、这一轮完成了什么

### AI 能力

- **商品语义搜索**：`product_embedding` 表 + `ProductSearchService`
  - bge-m3 1024 维向量；启动增量建索引；商户改商品异步刷新
  - 向量 + 完整关键词混合召回；embedding 失败降级关键词
  - 关键经验：bge-m3 中文相似度压缩严重（无关商品也能到 0.6+），必须用「相对最高分的窗口」而不是绝对阈值
- **猜你喜欢 / 看了又看**：`RecommendationService`
  - 种子 = 最近浏览 + 收藏；排除已购买
  - 得分 = 向量相似 + 类目/品牌偏好 + 热度
  - 看了又看：同品类优先，跨品类只补位
- **差评情感预警**：`review_analysis` + `ReviewAnalysisService`
  - 新评价异步分析：情绪 / 风险 / 标签 / 摘要 / 建议回复
  - 1-2 星强制 HIGH；高风险给店主发 `REVIEW_RISK` 站内信
  - 平台端「差评预警」+ 批量分析（优先低分评价）
- **AI 客服质检**：`chat_session` / `chat_message` / `chat_quality` + `ChatQualityService`
  - 之前聊天只在 LangChain4j 内存里；现在同步落库
  - 四维打分：准确性 / 解决率 / 态度 / 效率
  - 平台端「AI 质检」菜单
- **秒杀**：`SeckillService` + `SeckillOrderConsumer`
  - Redis Lua 原子扣库存 + 一人一单
  - Redis List 异步落单；失败回补；订单超时 afterCommit 归还名额
  - 实测：20 并发抢 5 库存，恰好 5 单成功
  - 商户端有「秒杀活动」面板（创建即预热 Redis）

### 前端

- 首页：AI 语义搜索、猜你喜欢、限时秒杀
- 商品详情：看了又看
- AI 客服：全屏欢迎语、快捷问题、流式工具状态、商品/订单卡片
- 登录页：左图右表单，山湖风景图，支持身份切换/注册/密码显隐
- 首次访问欢迎页：全屏风景图、单行标题、居中操作面板，`localStorage` 只显示一次
- 品牌：**星选商城**，AI 客服 **小星**

### 数据

- `docs/seed-products-v2.sql`：
  - 清理 4 个同名「手机」、2 个「手机壳」、异常商品「周先明」
  - 有订单/评价的商品只重命名并下架，不物理删除
  - 新增 13 个商品，总数 56（52 在售），补齐稀疏类目
- 语义搜索实测：「露营照明」「通勤单肩包」「送女朋友的礼物」「手机充电器」均能命中

### 工程化

- `backend/src/test` 4 个测试类（10 个用例）：
  - 订单不变量：草稿不扣库存、确认只扣一次、库存不足回滚
  - 权限：支付他人订单 / 普通用户访问平台 / 无店铺商户
  - 秒杀并发：20 抢 5
  - 销量聚合
- `.github/workflows/ci.yml`：MySQL 8 + Redis 7 + 后端测试 + 前端构建
- 性能：
  - 评价列表消除 N+1
  - 商品销量改 SQL 聚合
  - 平台看板改 count/sum
  - 秒杀回补改 afterCommit
  - `docs/migration-indexes.sql`

## 二、最近提交

```text
6acf01b docs: 添加 GitHub Actions CI 徽章
40398eb feat: 星选商城品牌与欢迎/登录页升级
f9a61d8 perf: 优化查询与秒杀回补时机
2a9898e test: 增加关键路径测试与 CI
a352fbd feat: 商品结构优化与文档
2b7a489 feat: 优化 AI 客服界面
3f26d02 feat: AI 客服质检
388c198 feat: 秒杀与 Redis 异步下单
a707a5c feat: 商品语义搜索与个性化推荐
c1e49a4 feat: 用户运营与 AI 内容生成
```

仓库：https://github.com/wxc0604/ecom

## 三、下一步优先级

1. **线上演示**（简历最需要）
   - 加 `Dockerfile` + `docker-compose.yml`（MySQL 8 + Redis 7 + 后端 jar）
   - 前端已经打进 jar 的 static，不需要单独部署
   - 环境变量注入 DB/Redis/AI key；不要提交 `application-local.yml`
2. **README 截图 / 演示 GIF**
   - 欢迎页、AI 客服、语义搜索、秒杀、差评预警、AI 质检
3. **继续工程化**
   - Flyway 管理数据库变更
   - Actuator 健康检查 + Micrometer
   - 登录/发码/AI 接口限流
   - AI 评测扩展到差评/质检
4. **业务闭环**
   - 支付宝/微信沙箱支付 + 回调验签 + 幂等
   - 商户结算、平台佣金、对账
   - WebSocket 实时通知

## 四、已知限制

- 支付、物流是模拟实现，不要声称生产可用
- 秒杀只做了单机 Redis + Redis List，不是完整 MQ/分布式方案
- 商品向量在内存暴力计算，适合几十~几千商品，不是 ES/pgvector 规模
- 测试覆盖关键路径，不是全量
- Windows 本地依赖 Redis 便携版；CI 用 Docker service

## 五、给 Codex 的启动提示

在 `D:\ecom-ai` 打开 Codex 后，可以直接说：

> 先读 AGENTS.md、docs/HANDOFF.md、README.md 和 docs/PLATFORM_SPEC.md，
> 然后检查 git status / git log。接下来我要继续做 [任务]。
> 改完请运行相关测试和前端构建，不要自动 commit/push，不要提交任何密钥。

Claude 的原始会话记录是本地 JSONL（约 16MB），不包含在仓库里；如果确实需要，
让用户提供本地路径，或者用 Claude Code 的 `/export` 导出可读文本。
