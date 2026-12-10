# 派聪明（PaiSmart）· 企业级 AI 知识库问答系统

> 基于公开课程项目的**完整走读 + 缺陷修复**。本仓库记录我对这套 RAG 系统的理解、可复现的运行方式，以及我实际修复并验证过的真实缺陷。
>
> 业务代码版权归原作者；本仓库的增量是学习笔记、缺陷修复与回归测试。

## 它是什么

一条完整的 RAG 闭环：

```
上传文档 → 分片上传/合并 → 解析切块 → 向量化 → 混合检索 → 流式问答（带引用）
```

支持多租户隔离、额度计费、异步处理与失败重试。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Spring Boot 3.4 · Java 17 · Spring Data JPA · Spring Security + JWT |
| 存储 | MySQL 8 · Redis · MinIO · Elasticsearch 8.10（IK 分词） |
| 异步 | Kafka（事务性 Outbox + 死信） |
| 前端 | Vue 3 · TypeScript · Pinia · naive-ui · Vite |
| AI | DeepSeek（对话）· DashScope text-embedding-v4（2048 维）· gte-rerank-v2 |

## 核心链路（我逐层走读并实测）

| 能力 | 关键实现 |
|---|---|
| 分片上传 | 5MB 固定分片、Redis BitMap 记录进度、MinIO `composeObject` 服务端合并、状态机幂等 |
| 可靠异步 | 本地消息表（Outbox）与业务同事务、`afterCommit` 投递、指数退避 + 抖动补发、DLT 死信 |
| 文档解析 | Tika 流式 SAX（1MB 父块）、512 字符切片 + 100 重叠、`document_vectors` 落库 |
| 向量化 | 分页批量 embedding、2048 维、每批刷新租约心跳、余额不足不重试 |
| 混合检索 | BM25 ∥ kNN 并行召回 → RRF 融合 → rerank → 阈值截断；四级降级 |
| 流式问答 | WebSocket（URL 带 token）、`chunk` 帧流式推送、中断、断线快照对账 |
| 多租户 | 组织标签树 + 资源级鉴权（`OrgTagAuthorizationFilter`） |
| 计费限流 | 余额（Redis 计数器）+ 每日额度 + 全局滚动预算 + 用户频率限制 |

## 我修复的缺陷（持续更新）

| # | 问题 | 改动 | 验证 |
|---|---|---|---|
| 1 | **越权停止生成（IDOR）**：拿到他人 `generationId` 即可停掉对方回答 | `stopResponse` 增加归属校验，越权回 403 且不触碰业务状态 | `ChatHandlerStopAuthorizationTest`（3 例） |
| 2 | **全局预算 TTL 非原子**：`INCR` 后单独 `EXPIRE`，一次失败即产生永不过期的 key，累计超限后全站永久 429 | 改为 Lua 原子脚本（`INCRBY` + `TTL<0` 才 `EXPIRE`），并自愈历史僵尸 key | 真实 Redis 行为验证 + `GlobalBudgetTtlTest` |
| 3 | **WebSocket 长连接不随登出/过期失效**：握手后不再校验 token，登出或过期后旧连接仍可提问 | 业务消息处理前重校验 `validateToken`（覆盖过期/吊销/签名），失效即发错误帧并 `close(1008)`；心跳不校验以免放大 Redis QPS | `ChatWebSocketAuthTest`（3 例） |
| 4 | **余额预检只查不扣（双花）**：预检与扣费分两段，并发请求可同时通过，余额可被扣成负数 | 预检改为 Lua 原子「查余额 + DECRBY 预扣」，结算按实际多退少补、失败回滚；记账与扣费分离，避免二次扣费 | `BalanceDoubleSpendTest`（4 例） |
| 5 | **余额不足被吞成「AI 服务暂时不可用」**：`InsufficientBalanceException` 属于 429 家族，但异步 ReAct 循环只走通用 catch | 增加额度类异常分支：余额不足推 `code=402 + action=recharge`，普通限流仍为 429 + `retryAfterSeconds` | `ChatBalanceErrorTest`（2 例） |
| 6 | **解析出 0 块仍标记完成**：只打一条 WARN 就返回成功，前端显示「已完成」但检索不到内容 | 抛 `EmptyDocumentException`，消费端识别为确定性失败、标记 FAILED 且不重试 | `EmptyDocumentGuardTest`（1 例） |

> 完整的待修清单与每条修复过程见 `docs/派聪明-通关手册.md` §6.9。

## 快速开始（本地）

### 前置

- JDK 17（**必须 17**，25 会报 `TypeTag :: UNKNOWN`）
- Maven 3.8+
- Node 18+ / pnpm 8+
- Docker Desktop（或 WSL2 + Docker）

### 1. 启动中间件

```bash
cd docs
docker compose up -d
```

包含 MySQL(3307) · Redis(6379) · MinIO(19000/19001) · Kafka(9092) · Elasticsearch(9200)。

> ES 需要 IK 分词插件；容器首次启动会安装，网络不佳时可离线安装后重建卷。

### 2. 配置环境变量

```bash
cp .env.example .env
# 填入 MySQL/Redis/MinIO/ES 的本地密码，以及 DEEPSEEK_API_KEY / EMBEDDING_API_KEY
```

### 3. 启动后端

```bash
mvn spring-boot:run
# 或指定 JDK：JAVA_HOME=/path/to/jdk17 mvn spring-boot:run
```

首次启动如需创建管理员，把 `.env` 中 `ADMIN_BOOTSTRAP_ENABLED` 设为 `true`，启动后再改回 `false`。

### 4. 启动前端

```bash
cd frontend
pnpm install
pnpm dev        # http://localhost:9527
```

## 目录结构

```
docs/                  # 学习手册、待修清单、docker-compose
frontend/              # Vue3 前端
src/main/java/.../
  ├─ controller/       # HTTP 入口（含 admin、上传、聊天、检索）
  ├─ service/          # 业务：上传/解析/向量化/检索/聊天/计费
  ├─ consumer/         # Kafka 消费者与死信处理
  ├─ handler/          # WebSocket 处理器
  ├─ config/           # 安全、Kafka、WS、限流、Quota
  └─ service/eval/     # RAG 离线评估（数据集 + 分阶段指标）
```

## 已知限制

- **PDF 解析依赖 LiteParse CLI**（`lit` 命令），未安装时真实 PDF 上传会失败
- 余额（Redis 计数器）与账本（MySQL）可能漂移，无自动对账
- 上下文检索（Contextual Retrieval）默认关闭（每块额外调用 LLM，成本线性增长）
- 前端未读取 `New-Token` 响应头，续期 token 会被丢弃

## 学习文档

- `docs/派聪明-通关手册.md`：16 个关卡笔记、术语表、修复日志
- `PaiSmart-待修清单.md`：23 条待修项（P0/P1/P2，含位置与验证方式）
