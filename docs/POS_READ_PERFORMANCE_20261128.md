# Frontdesk 与 Uber Inbox 读路径修复

## Production 观察

2026-11-28（America/Toronto）只读检查确认 `origin/main` 为
`d89419a14e66126ed914f007506f367f920c198f`，Production 和共享 Staging
实际应用 SHA 均为 `5e1837594520ef264150cdd21e8cdfaf83fbc8cf`。
Production Flyway 最新版本是 V41。两核主机复核时 Load 为
3.36 / 7.02 / 6.26，PostgreSQL 的一帧 Docker CPU 采样为 104.39%。
该次采样和用户提供的 99.966% 截图属于不同时间。

Nginx 最近 3,000 行样本内有 2,084 次订单详情 GET。其中 2,080 次来自三个
Android WebView 来源的 Frontdesk 桌台页。样本无法将这些来源对应到具体 Pad
序列号。原桌台页在 IndexedDB 草稿与 Outbox 更新，以及重新打开、联网和回到
前台时，会拉取所有非终结关联记录的完整订单详情。Production 的四张订单关联
表缺少对应索引。Uber Inbox 为每张订单分别读取打印实体，且状态查询覆盖全部
打印状态，无法使用只覆盖活跃状态的部分索引。

## 修复范围

- Frontdesk 的草稿和 Outbox 事件只刷新本地徽标。打开桌台页、恢复联网或回到
  前台时，按当前账户、组织和门店合并刷新，查询显式终结状态。每次请求至多
  200 个订单 ID，串行分批，重复恢复事件间隔至少 30 秒。切换作用域时取消旧
  请求。只有明确返回的终结状态能更新对应本地记录。
- Uber Inbox 保留原订单列表路径和返回格式。每轮最多一次批量读取最新的
  GRAB／HOT_KITCHEN 状态，缺失时最多一次读取 Store 内的 Outbox 状态。
  Badge 和页面共用同一账户、组织、门店范围内的订阅和轮询。
- V42 新增四个订单关联索引和一个覆盖全状态的打印查询索引。已有迁移文件
  保留原内容。`GET /api/v1/orders/{id}` 继续给需要详情的界面返回完整快照。

## 隔离环境验收

- 在浏览器组件测试中，520 个已知订单由三次状态请求完成核对。本地草稿或
  Outbox 事件只刷新徽标。账户或门店切换后的旧请求不会写回。
- PostgreSQL 16.14 实测并发构索等待期间，另一笔订单明细写入成功。外部预建
  超时后 V41 账本不变。预建后 Flyway 登记 V42（checksum `-1530177095`）。
  V42 登记后，旧 V1–V41 迁移集仍通过 Flyway 校验。
- 以下为合成数据上五条代表查询的共享缓冲页访问数。索引前后返回值和顺序逐一相同。

| 查询 | 建索引前 | 建索引后 |
| --- | ---: | ---: |
| 订单明细 | 606 | 7 |
| 订单选项 | 1,858 | 16 |
| 厨房任务 | 679 | 7 |
| 饮料任务 | 406 | 6 |
| 打印任务状态 | 1,292 | 7 |

- 后端 `mvn clean verify` 共 1,282 项，1,260 项通过、22 项跳过。
  包含真实 PostgreSQL 的 Inbox、V42、Uber、历史财务及相关迁移回归。前端
  390 项测试和构建通过。Agent 6 独立审查通过。
- 打包 JAR 在本地 Cloud profile 两次返回健康 `UP`。第一次迁移至 V42，
  第二次核对账本一致，五个索引有效。

## Production 发布门禁

本批开发、PostgreSQL 验证及运行演练使用本地合成数据。Production 的 PostgreSQL
和服务保持在线。遇到高负载时，共享 Staging 的镜像构建和应用启动同样会争用
Production 所在主机的资源。

1. 审核并授权确切目标、V42 文件、候选 SHA 及负载窗口。再次确认 Production
   应用和 Flyway 账本、备份、磁盘、CPU、长事务、等待锁与并发发布任务。
2. 经授权后，可先在旧应用在线时使用 V42 的 SQL 并发预建索引。由现有操作锁
   串行执行，使用专用短会话、`ON_ERROR_STOP`，每条 SQL 单独提交。脚本设置
   两秒锁等待、两分钟语句超时并禁用并行构索。该步骤只构建索引，其会话没有
   Flyway 账本写入。根据健康、流量和锁等待观察执行，CPU 或 I/O 余量恶化时仅
   停止该构索会话。任何失败都需先核对索引的定义、`indisvalid`、
   `indisready` 和 `indislive`。
3. 等候经验证且符合 Owner 连续营业要求的应用切换路径。现有单实例 Compose
   重建会中断应用连接。发布前确认五个索引已有效预建，再让 Flyway 记录 V42。
   V42 采用独立的非事务脚本及 PG 会话级迁移锁。应用回退保留 V42 和兼容索引。
   如确需清理失败索引，按该具体索引的定义和状态单独审查并发清理。
4. 比较相近流量下的订单详情请求数、状态批量请求数、Inbox 请求数、五张表的
   顺序扫描增量、主机负载与 HTTP 错误率。检查 POS 下单、加点、打印与 Uber
   接单的只读状态。物理打印及门店真实测试订单需独立授权。

并发构索仍会消耗 CPU 和 I/O。PostgreSQL 在中断后可能留下无效索引。
[PostgreSQL 16 并发构索机制](https://www.postgresql.org/docs/16/sql-createindex.html#SQL-CREATEINDEX-CONCURRENTLY)
[Flyway PostgreSQL 迁移锁](https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-postgresql-namespace/flyway-postgresql-transactional-lock-setting)
