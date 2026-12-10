# PaiSmart 待修清单（L1–L14 源码复盘产出）

> 来源：逐张学习笔记截图对照仓库真实源码时确认的问题。
> 行号基于 2026-12-05 的工作区代码，改动后请重新核对。
> 本文件是个人笔记，不含任何生产地址、密钥或账号信息。
> 2026-12-05 追加 L14「管理后台」部分：ID 24–35（P0 两条、P1 三条、P2 七条）。

> **免责说明**：这是**学习环境**的问题记录，用于排期修复与面试复盘，**不代表生产系统的安全状态**。
> 带「✅ 已修复」标记的条目已合入代码并补了回归测试，其余为待修项。

## P0：安全 / 资损 / 全站不可用

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 1 | 停止生成不校验归属 **✅ 已修复 2026-12-08** | `ChatHandler.stopResponse` 989-1027 行 | 任意已登录用户只要拿到 `generationId` 就能停掉别人的生成（IDOR） | 已改：先 `getGeneration` 取 meta，校验 `meta.userId()` 与当前用户一致，不一致回 403 且不触碰业务状态；回归测试 `ChatHandlerStopAuthorizationTest` |
| 2 | WebSocket 长连接不随登出/过期失效 **✅ 已修复 2026-12-09** | `ChatWebSocketHandler.handleTextMessage` 77 行；`JwtUtils.extractUserIdFromToken` 144-152 行；`ChatSessionRegistry.getCurrentSession` 45-47 行（无调用点） | 用户登出或 token 过期后，旧连接仍能继续提问；`extractUserIdFromToken` 忽略过期且不查 Redis 黑名单 | 已改：业务消息处理前 `validateToken`（覆盖过期/吊销/签名），失效则发错误帧 + `close(1008)`；心跳不校验以免放大 Redis QPS。回归测试 `ChatWebSocketAuthTest` |
| 3 | 余额模式预检只查不扣，并发可双花 **✅ 已修复 2026-12-09** | `UsageBalanceQuotaService.reserveLlmTokens` 46-58 行；`UserTokenService.consumeLlmTokens` 139-144 行 | 同一用户两个请求同时通过预检，实际扣费时余额可被扣成负数 | 已改：Lua 原子「查余额 + DECRBY 预扣」（`RESERVE_TOKEN_SCRIPT`），结算 `adjustReservedTokens` 多退少补、`abortReservation` 回滚、`recordConsumedTokens` 只记账不二次扣费；回归测试 `BalanceDoubleSpendTest` |
| 4 | 记账失败被吞且无对账/重建 | `UserTokenService.recordTokenIncrease` 378-380 行、`recordTokenConsume` 423-425 行；全库无 rebuild | Redis 已扣/已加，MySQL 无记录，账目永久漂移且无人知晓 | 记账失败落补偿表或重试队列，至少打点告警；新增每日对账任务（只告警不自动改） |
| 5 | 全局预算 `INCR` 后 `EXPIRE` 非原子 **✅ 已修复 2026-12-08** | `UsageQuotaService.reserveGlobalRollingTokens` 330-333 行 | 若 `EXPIRE` 失败，产生无 TTL 的 `budget:llm:global:*`，累计超限后全站永久 429 | 已改：Lua 原子脚本（`INCRBY` + `TTL<0` 才 `EXPIRE`），每次调用自愈僵尸 key；回归测试 `GlobalBudgetTtlTest` + 真实 Redis 行为验证 |

## P1：功能正确性 / 严重体验

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 6 | 余额不足被吞成“AI 服务暂时不可用” **✅ 已修复 2026-12-10** | `ChatHandler.runReActLoopSafely` 238-243 行 → `handleError` 967-973 行；异常定义 `InsufficientBalanceException:6` | 用户看到通用错误，会一直重试而不是去充值；真实原因只在 Redis meta 里 | 已改：`runReActLoopSafely` 增加 `RateLimitExceededException` 分支；`sendRateLimitMessage` 对余额不足推 `code=402 + action=recharge`，普通限流仍 429。回归测试 `ChatBalanceErrorTest` |
| 7 | 抽出 0 个分块仍置 COMPLETED **✅ 已修复 2026-12-10** | `VectorizationService.vectorizeWithUsage`（只 warn 不抛） | 扫描件/损坏文件上传后显示“成功”，但知识库里查不到任何内容 | 已改：抛 `EmptyDocumentException`；`FileProcessingConsumer` 识别为确定性失败 → `lease.fail` + 不重试。回归测试 `EmptyDocumentGuardTest` |
| 8 | PDF 解析引擎配置与实现冲突 | `ParseService` PDF 分支只调用 `parsePdfWithLiteParse`，非 `liteparse` 抛 `IOException("不支持的 PDF 解析引擎")`；`.env` 中 `FILE_PARSING_PDF_ENGINE=tika` | 配了 tika 也不会走 Tika，而是直接失败；配置项形同虚设 | 二选一：实现 Tika 分支并回退，或把 `.env` 改回 `liteparse` 并删掉该配置项 |
| 9 | 消费账本并发丢更新 | `UserTokenService.recordTokenConsume` 395-403 行（先查后改再 save） | 同一天两个请求并发结算，后写覆盖先写，账本少记 | 改成原子 SQL：`UPDATE ... SET amount = amount + ?, request_count = request_count + 1`；配合 `(user_id, record_date, token_type, change_type)` 唯一索引 |
| 10 | 首次余额初始化非原子 | `UserTokenService.getLlmTokenBalance` 83-89 行 | 并发首次访问会重复写“注册赠送”，账本金额虚增、无法与余额对上 | 用 `setIfAbsent` 抢初始化权，只有抢到的线程写赠送记录 |
| 11 | 余额 key 无 TTL，可能被淘汰后重置 | `UserTokenService.getLlmTokenBalance` 86 行（`set` 未带过期） | 若 Redis 使用 `allkeys-lru`，余额 key 被淘汰后用户白得 10000，且账本无法恢复 | Redis 改 `volatile-lru`；或对余额 key 做持久化保障；补对账任务兜底 |
| 12 | 看板已用量由两个源相减 | `UsageBalanceQuotaService` 182 行（`limit - balance`）；对比 `getDailyAggregates` 204-259 行（`SUM(CONSUME)`） | 任一源出错就显示错数（可能为负）；与日报口径天生不一致 | 统一为单一真相：全部用 `SUM(CONSUME)` 或全部用余额差，并在页面上标注口径 |

## P2：一致性 / 边缘正确性 / 技术债

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 13 | 线程池 core 4 + 队列 200 使 max 16 失效 | `AsyncExecutorConfig` 17-19 行；`ChatHandler` 118 行开始计 deadline | 请求大量排队，排到时预算已耗尽，用户拿到残答 | 队列降到 20-50 或改 `SynchronousQueue`，让扩容真正生效 |
| 14 | 幂等键“已结束”分支用普通 `set` 非 CAS | `ChatGenerationStateService.claimRequest` 71 行 | 两个并发重发同时判定上一条已结束，会各开一条生成，重复计费 | 用 Lua 做 CAS，或 `delete` 后 `setIfAbsent`，失败则重新读一次状态 |
| 15 | 幂等 TTL（2 分钟）短于最长生成 | `ChatGenerationStateService` 22、24 行 | 生成超过 2 分钟时重发不会复用，而是新开一条 | 把 TTL 提到 3-5 分钟，或在 `appendChunk` 时同步续期 |
| 16 | 复用进行中生成的 `start` 帧不带引用映射 | `ChatHandler.attachToInFlightGeneration` 204-211 行 | 断线重发补回了正文，但正文里的来源编号此时点不动，要等完成帧 | `start` 帧带上 `referenceMappings`，或前端收到后主动拉一次 `/generation/{id}` |
| 17 | 注释与实现不一致 | `HybridSearchProperties` 61 行注释 vs `HybridSearchService.rrfTopK` 275-287 行 | 关闭 rerank 后仍按 RRF 阈值截断，与注释“不做阈值截断”矛盾 | 改注释或改逻辑，二选一并写清取舍 |
| 18 | docker profile 引用格式缺页码 | `application-docker.yml` 178 行 vs `application.yml` 434 行 | docker 环境生成的引用不带页码，前端定位失效 | 同步为 `(来源#编号: 文件名 \| 第X页)` |
| 19 | dev 环境切块大小覆盖主配置 | `application-dev.yml` 104 行（512）覆盖 `application.yml` 199-202 行（200） | 本地实际按 512 切，与文档/实验结论不一致 | 确认意图后统一，或删掉 dev 的覆盖让主配置生效 |
| 20 | 死代码 | `ChatSessionRegistry.getCurrentSession` 45-47 行 | 无调用点，容易被误认为“单点推送”仍在使用 | 删除，或接到“登出踢连接”的逻辑里（配合 ID 2） |
| 21 | 两个 batchSize 同 key 不同默认值 | `VectorizationService`（默认 10）/ `EmbeddingClient`（默认 100）；`application.yml` 419-426 行 | 配了 key 后两个类行为一致，不配时行为不同，排查困难 | 合并为一个配置项，另一个显式引用同一属性 |
| 22 | 结算的 `hasKey` 与 `INCR` 之间存在过期窗口 | `UsageQuotaService.settleReservation` 157-162 行 | 极端情况下仍会重建一个无 TTL 的僵尸预算 key | 与 ID 5 一起改成 Lua，把“存在才加”做成原子操作 |
| 23 | 聊天次数在限流通过即记账，模型失败也算一次 | `RateLimitService.checkChatByUser` 38 行 → `recordChatRequest` | 产品口径问题：失败提问也占用每日次数 | 确认是否有意；若按“成功回答”计数，改到 `finalizeResponse` 成功后 |

## L14 新增（2026-12-05）：管理后台

### P0

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 24 | 危险运维接口硬编码明文口令，且用 query 传参 | `AdminController.clearAllData` 992 行、`migrateMinioFiles` 924 行；参数为 `@RequestParam String adminKey` | 仓库公开 = 口令公开；URL 会进 Nginx access log、浏览器历史；拿到管理员 token + 口令即可清库 | 移到环境变量或 `SecretCryptoService` 加密存储；改 POST body；加 `@Profile("dev")` 或独立开关；清库再加一次“输入库名确认” |
| 25 | 清库时先删表后查表，MinIO 文件永远删不掉 | `MinioMigrationUtil.clearAllData` 180-185 行（`deleteAll()` 在前，`findAll()` 在后） | MySQL/ES 被清空，对象存储残留全部文件，接口却返回成功；孤儿文件持续占空间和费用 | 把 `findAll()` 提到 `deleteAll()` 之前存进局部变量；或先按前缀列举对象再删 |

### P1

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 26 | 原地改 active 的 embedding 模型/维度可绕过 409 闸门 | `ModelProviderConfigService.applyScopeUpdate` 152-157 行（外层条件 `!Objects.equals(request.activeProvider(), currentActiveProvider)`）；判定在 `requiresEmbeddingReindex` 348-356 行 | 同维度换模型 → 不报错但检索质量静默下降；改维度 → ES mapping 不符，之后上传全部向量化失败；且配置变了会导致无法回滚（`EmbeddingReindexService.rollback` 156-160 要求配置与索引 meta 一致） | 删掉外层“active 是否变化”这个条件，改成“provider/model/dimension 任一不同于当前就要求先重建”；`requiresEmbeddingReindex` 逻辑本身不用改 |
| 27 | 模型配置写库无事务，可能留下双 active / 零 active；两处 active 取法不一致 | `applyScopeUpdate` 159-198 行（两轮 `save`，无 `@Transactional`）；`mergeScope` 315-317 行（最后一个 active 胜出）vs `getActiveProvider` 76-79 行（按字母序 `findFirst`） | 零 active → `getActiveProvider` 抛 500，聊天全挂；双 active → 页面显示的 active 与实际调用不是同一家 | 加 `@Transactional`；写法改成“先 `UPDATE ... SET active=false WHERE config_scope=?`，再单独置一条 true”；DB 层补“一个 scope 只能一个 active”的约束（MySQL 可用生成列 + 唯一索引） |
| 28 | 看板“已用”混用三套口径，预警比值也算错 | `UsageDashboardService.buildOverview` 29-64 行、`buildAlert` 100-137 行；`UsageBalanceQuotaService` 182 行 | 同一响应里 `today` 是全站 `SUM(CONSUME)`，排行榜和预警是个人 `limit - balance`，数字对不上；`ratio = used / 累计入账`，用户充值后比值反而下降、警报消失；文案写“今日”但余额 key 无 TTL、跨天不清零 | 展示统一用 `SUM(CONSUME)`；`limit` 改名为 `totalGranted`（累计入账）并单独展示；预警改看 `remainingTokens` 与单日预算，文案去掉“今日”或改成“累计额度” |

### P2

| ID | 问题 | 位置 | 影响 | 建议修法 |
|---|---|---|---|---|
| 29 | 日报的 `userIds` 参数完全没生效，实际是全站统计 | `UsageBalanceQuotaService.getDailyAggregates` 204-213 行 → `UserTokenService.getDailyStatsByType` 492-500 行 → `UserTokenRecordRepository` 48-58 行（JPQL 无 userId 条件） | 传任何用户列表都返回全站汇总，按用户筛选用不了，看板趋势与个人数据必然不一致 | JPQL 加 `AND r.userId IN :userIds`，或删掉这个参数避免误导 |
| 30 | 两个后台接口返回写死的假数据，且返回结构与其他接口不一致 | `AdminController.getSystemStatus` 162-186 行（固定 30%/45%/60%/15/250/1200）、`getUserActivities` 191-227 行（两条 2023 年假记录，三个查询参数全未使用） | 监控和活动审计实际不可用；返回 `{data}` / `{error}` 而非 `{code,message,data}`，前端按 code 判断会永远走不到成功分支 | 接 Actuator / Micrometer 或自建指标表；短期先从接口表里删掉；统一响应包一层 `code/message/data` |
| 31 | 保存模型配置不校验 API Key，可把空 Key 的供应商设为 active | `validateUpdateRequest` 373-403 行（只校验 baseUrl/model/dimension/enabled）；对比 `getLlmFailoverChain` 107 行对备用供应商反而校验了 `hasValue(apiKey)` | 保存成功、页面显示正常，第一次聊天才 401；主供应商无校验、备用反而有校验，逻辑正好反了 | active 供应商保存前校验 `hasApiKey`（或允许“仅保存不激活”）；把校验提到与备用链一致 |
| 32 | 配置缓存只在本实例生效，多副本无广播 | `ModelProviderConfigService` 36 行 `volatile currentSettings`、256-258 行 `reloadSettings`；127/135/256 均 `synchronized` | 多副本部署时 A 机改配置，B 机仍用旧值，直到重启；`synchronized` 管不到别的 JVM | Redis pub/sub 广播“配置已变更”，各实例收到后 `reloadSettings()`；或引入配置中心 |
| 33 | 权限拒绝没有审计日志，404/403 混用 | `AdminController.validateAdmin` 886-899 行 | 普通用户反复撞 admin 接口，系统零记录；404（用户不存在）与 403（非管理员）可区分，泄露用户名是否存在（需先有 admin token，低危） | 403 分支加 `LogUtils.logUserOperation(..., "FORBIDDEN")`；用户不存在也统一返回 403 |
| 34 | 项目未启用方法级鉴权，`@PreAuthorize` 会静默失效 | `SecurityConfig` 18-20 行只有 `@EnableWebSecurity`；全仓 grep 无 `@EnableMethodSecurity`、无 `@PreAuthorize` | 直接加 `@PreAuthorize` 不报错、不生效、不拦截，看起来有防护实际为零 | 要用就先加 `@EnableMethodSecurity`；不用就在 SecurityConfig 写注释说明“仅用 URL 级鉴权”，避免后人误加 |
| 35 | 看板 `getSnapshots` 是 N+1 查询，作者自标 OOM 风险；`days` 只有 7/30 两档 | `UsageDashboardService` 22 行（`days <= 7 ? 7 : 30`）、28 行（`fixme ... OOM 风险`）、29 行；`UsageBalanceQuotaService.getSnapshots` 144-159 行 | 每个用户约 7 次查询（Redis get + SUM + COUNT × 2 scope + 聊天次数），用户上千时一次打开后台就是数千次同步查询；传 15 天会静默变成 30 天 | 预聚合成 `usage_daily_summary` 表或分页/异步加载；`days` 支持任意区间或用枚举约束 |

## 建议修复顺序

1. **先堵安全口子**：ID 1、2（越权停止、登出后连接仍有效）、ID 24（明文运维口令，公开仓库里最急）。
2. **再让资损可见可控**：ID 3、4、5（双花、账目漂移无感知、全站 429 风险）。
3. **再修体验与数据正确性**：ID 6、7、9、10、25（错误文案、0 块假成功、账本丢更新、重复赠送、清库残留）。
4. **配置与非功能一致性成批处理**：ID 8、18、19、21、27、31、32、34（改配置/加注解比改逻辑风险低）。
5. **看板与后台治理**：ID 12、28、29、30、33、35（口径、假数据、审计、N+1）。
6. **最后做优化与清理**：ID 11、13、14、15、16、17、20、22、23、26（26 虽是 P1，但改动只有一行条件，可随第 4 批一起做）。

## 验收方式（建议）

- ID 1：A 用户拿 B 的 generationId 发 stop，期望 403 且 B 的生成不受影响。
- ID 2：登录 → 连接 WS → 登出（或让 token 过期）→ 再发 chat，期望被拒。
- ID 3：同一账号并发两次提问，余额只够一次时，期望第二次在预检阶段被拒，余额不为负。
- ID 4：手动让 `user_token_record` 写入失败（如临时改表名/加只读锁），期望有告警且补偿表有记录。
- ID 5：构造 `budget:llm:global:minute` 无 TTL 且值超限，期望巡检能报出来；修复后不再出现 `TTL == -1`。
- ID 6：把余额调到低于预估，发一条消息，期望看到“余额不足 + 去充值”而不是“服务不可用”。
- ID 7：上传一个无文字层的扫描 PDF，期望状态为 FAILED 且有明确错误信息，而不是 COMPLETED + 0 分块。
- ID 9：并发调用两次结算，期望当天 `amount` 等于两次之和。
- ID 10：并发触发首次余额查询，期望只有一条“注册赠送”记录。
- ID 24：全仓 grep 不到明文口令；调用 `clear-all-data` / `migrate-minio` 时 URL 里不再出现 `adminKey`；非 dev profile 下这两个接口不可达。
- ID 25：清空后 MinIO `uploads/merged/` 下对象数为 0，且接口返回的删除数量与实际一致。
- ID 26：保持 `activeProvider` 不变、只改它的 `model`，期望返回 409；改回原值后可正常保存。
- ID 27：人为让第二轮 `save` 抛异常，期望事务整体回滚，`model_provider_configs` 中该 scope 仍恰好一条 `active=1`。
- ID 28：同一用户追加 Token 后，“已用”数值保持不变（不因充值而跳变）；预警不会因为充值而消失。
- ID 29：只传一个 userId 调日报，期望结果只含该用户的消耗，且与 `SELECT SUM(amount) ... WHERE user_id=?` 一致。
- ID 30：`/system/status` 的 CPU/内存随实际负载变化；`/user-activities` 传 `username` 能过滤；两者返回体含 `code/message/data`。
- ID 31：把 active 供应商的 Key 清空后保存，期望 400 而不是保存成功。
- ID 32：起两个实例，A 改配置后 B 在约定时间内（如 5 秒）生效，无需重启。
- ID 34：临时加一个 `@PreAuthorize("hasRole('ADMIN')")` 方法，用普通用户调用——未启用时能通（证明静默失效），启用后返回 403。
