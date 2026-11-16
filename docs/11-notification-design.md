# 11 通知管理与站内消息

> 状态:**设计稿 v1.0(待评审,尚未实现)** · 日期:2026-10-21
> 范围:通知(公告 / 系统消息)的发布与管理、站内信收件箱、顶栏消息铃铛、消息列表与详情、系统内部的消息发送接口。
> 路线图位置:原定 1.3.0「通用能力」,按文件存储、定时任务的先例提前到 1.0.0.x 增量(迁移 `V1.0.0.016/017`)。
> 关联:[01-架构设计](01-architecture.md) · [02-数据库与 Flyway](02-database-flyway.md) · [10-文件存储](10-file-storage-report.md)

## 0. 结论摘要

| 问题 | 结论 |
|---|---|
| 消息怎么存 | **内容一份 + 收件箱一人一行**(`sys_notice` + `sys_notice_receipt`,写扩散)。未读数、已读、删除都是用户自己的一行,互不影响 |
| 怎么投递 | 发布时在服务端按受众**幂等批量展开**成收件箱行;小受众(≤1000)同步完成,大受众异步完成;重复执行不会产生重复行 |
| 前端怎么感知新消息 | **轻量轮询**(未读数,60 秒一次),页面不可见或用户长时间无操作时暂停;预留 SSE 升级口,不引入 WebSocket |
| 顶栏 | 铃铛 + 未读角标(>99 显示 `99+`)→ 下拉面板(最近消息,可标已读)→ 详情弹窗 → 「查看全部」进消息中心页 |
| 谁能做什么 | **收消息不需要任何权限点**(任何登录用户只看到自己的);**发消息**受 `system:notice:*` 控制,菜单随套餐分配 |
| 内容安全 | 内容一律**纯文本**渲染,不使用 `v-html`;跳转链接只允许站内路径;发布后**内容不可修改**,只能撤回 |
| 跨租户 | 平台公告 = 对每个目标租户各生成一份副本,仍然遵守「租户表 fail closed」;不放宽租户隔离 |
| 必须避开的坑 | 会话空闲超时 30 分钟:轮询若不加约束会让会话永不过期,见 7.4 |

## 1. 目标与非目标

### 1.1 目标

1. 租户管理员可向本租户的 **全员 / 指定用户 / 指定角色 / 指定部门** 发布公告或通知,可保存草稿、定时发布、撤回、查看已读情况。
2. 每个用户在顶栏看到**自己的**未读数,可浏览最近消息、查看详情、标记已读、全部已读、删除。
3. 系统内其他模块(任务失败、租户到期、导入完成等)可以通过**一个公开接口**向用户发消息,不必各自建表。
4. 满足项目既有底线:租户隔离、越权防护、审计、数据分级、可测试、可升级(业务代码依赖 `api` 包而非内部实现)。
5. 在目标规模(单租户 ≤ 1 万用户、每日 ≤ 50 条通知)下,**未读数查询为毫秒级**,发布 1 万人 ≤ 数秒。

### 1.2 非目标(1.0 范围外,留口子)

| 不做 | 原因 / 预留 |
|---|---|
| 邮件、短信、企业微信等外部渠道 | 属于「Webhook / Outbox」(路线图 1.3),届时在 `NotificationChannel` 扩展点接入;本期收件箱是唯一渠道 |
| 富文本 / Markdown 内容 | 需要引入 HTML 净化并开 `v-html`,与安全基线冲突;如确需,走受控的 Markdown 子集渲染(另行设计) |
| WebSocket / 实时推送 | 轮询已满足「分钟级」感知;SSE 在多节点下需 Redis Pub/Sub,放第三期 |
| 用户级订阅偏好(按类型免打扰) | 先把事件类型沉淀下来,再做偏好;表结构不阻碍后加 |
| 已读回执的撤销、消息置顶、附件 | 附件可复用文件管理(`biz_type=notice`),不在首期 |
| 新用户补看历史公告 | 写扩散的取舍,见 3.1;需要时增加「公告栏」读扩散视图 |

## 2. 概念模型

### 2.1 两类消息

| 类别 `category` | 名称 | 典型来源 | 创建方式 | 生命周期 |
|---|---|---|---|---|
| 1 | **公告** | 管理员对全员/部门的通告(放假、维护、制度) | 管理页手工创建 | 草稿 → (定时) → 已发布 → 已撤回 |
| 2 | **通知** | 系统事件或管理员对指定对象的提醒(任务失败、密码被重置、导出完成) | 管理页或 `NotificationApi` | 手工:同公告;系统:直接「已发布」 |

两者共用一套表与接口,差别只在 UI 分组和默认行为;避免为「公告」「站内信」「系统消息」各建一套。

### 2.2 级别

| 值 | 名称 | UI | 用途 |
|---|---|---|---|
| 0 | 普通 | 灰色图标 | 一般信息 |
| 1 | 成功 | 绿色 | 操作完成 |
| 2 | 警告 | 橙色 | 即将到期、需关注 |
| 3 | 紧急 | 红色,发布后收到的用户首次轮询到时弹一次顶部提示 | 故障、安全事件 |

级别只影响展示,不影响投递与权限。

### 2.3 受众 `target_type`

| 值 | 受众 | `target_ids` | 解析规则 |
|---|---|---|---|
| 1 | 租户全员 | 空 | 本租户全部**启用**用户 |
| 2 | 指定用户 | 用户 ID 数组 | 与本租户启用用户求交集,数量上限 500 |
| 3 | 指定角色 | 角色 ID 数组 | 拥有任一角色的启用用户(去重) |
| 4 | 指定部门 | 部门 ID 数组 | 部门**及其子部门**(用 `sys_dept.ancestors`)下的启用用户 |
| 5 | 全平台租户 | 空 | 仅平台租户可用,见 5.8 |

受众在**发布时刻展开并固化**为收件箱行(快照语义):之后新增的用户、调岗的用户不会追溯收到。

### 2.4 状态机

```
                 ┌────────── 取消定时 ─────────┐
                 ▼                             │
  ┌──────┐  定时发布   ┌────────┐  到点   ┌──────────┐  撤回   ┌──────────┐
  │ 草稿 0 │ ────────▶ │ 待发布 1 │ ─────▶ │ 已发布 2  │ ─────▶ │ 已撤回 3  │
  └──┬───┘            └────────┘        └──────────┘        └─────┬────┘
     │   立即发布                              ▲                        │
     └───────────────────────────────────────┘                        │
  草稿 / 已撤回 ──────────── 删除(逻辑删除,连带清理收件箱) ◀────────────┘
```

| 当前状态 | 允许的动作 | 说明 |
|---|---|---|
| 草稿 0 | 编辑、立即发布、定时发布、删除 | |
| 待发布 1 | 取消定时(回草稿)、编辑(自动回草稿)、删除 | 到点由任务执行发布 |
| 已发布 2 | 撤回 | **内容与受众不可改**:用户已经读过的东西不应被悄悄改写;写错了撤回再发 |
| 已撤回 3 | 删除 | 已撤回的消息立刻从所有人的收件箱消失(查询时过滤,不改收件箱行) |

投递状态 `delivery_status` 与业务状态正交,只描述展开收件箱的进度:0 无需投递(草稿)/ 1 待投递 / 2 投递中 / 3 已完成 / 4 失败。

## 3. 关键设计决策

### 3.1 写扩散 vs 读扩散

| 方案 | 做法 | 优点 | 缺点 |
|---|---|---|---|
| **写扩散(采用)** | 发布时给每个收件人插一行 | 未读数、已读、删除都是单用户行,查询简单,索引命中;可按人统计已读;受众快照可追溯 | 全员公告写入量 = 用户数;新用户看不到历史公告 |
| 读扩散 | 只存一条广播,用户端维护「已读游标/已读集合」 | 写入少;新用户可见历史 | 未读数要靠「广播 − 已读」计算;按人已读统计、单条删除、角色/部门定向都变复杂 |
| 混合 | 全员广播读扩散,定向写扩散 | 兼顾 | 两套代码路径、两套测试,首期不值得 |

采用写扩散的依据:目标规模下写入量可控(1 万人 = 1 万行 ≈ 几百 ms 的批量插入);本项目已经把「定向到角色/部门/用户」作为主要场景;**可追溯「谁收到、谁读了」**对管理员是刚需。
降级口:若出现数十万用户的租户,把受众为「全员」的公告切换为读扩散视图(新增 `sys_notice_board` 即可),收件箱接口不变。

### 3.2 轮询 vs SSE vs WebSocket

| 方案 | 实时性 | 多节点 | 与本项目的契合 | 结论 |
|---|---|---|---|---|
| **短轮询(采用)** | ≤ 60 秒 | 无状态,天然支持 | 复用现有会话 + CSRF + 反向代理,无新基础设施 | 首期 |
| SSE | 秒级 | 需 Redis Pub/Sub 把事件路由到持有连接的节点;长连接占用线程/连接数 | 单向推送恰好够用;Nginx 需关闭缓冲 | 第三期,接口见 5.9 |
| WebSocket | 秒级 | 同上,且需要独立的握手鉴权、CSRF、会话失效处理 | 双向能力用不上 | 不做 |

轮询的成本很低:接口只做一次走索引的受限计数(见 4.3),1000 个在线用户 ≈ 17 次/秒。

### 3.3 其他决策

| 编号 | 决策 | 理由 | 代价 |
|---|---|---|---|
| N-1 | 内容纯文本,`white-space: pre-wrap` 展示 | 不开 `v-html`,XSS 面为零,无需净化库 | 无法加粗/插图;链接用独立的「跳转」按钮 |
| N-2 | 已发布内容不可改 | 防止悄悄改写已读内容;审计简单;不需要「已读后内容变更」的语义 | 笔误要撤回重发 |
| N-3 | 跨租户广播 = 每租户一份副本(`origin_id` 关联) | 全部表仍是租户表,租户拦截器无需豁免,收件人查询路径单一 | 副本数 = 租户数(文本很小);撤回需级联 |
| N-4 | 未读数不进 Redis | 一个用户的未读集合很小(通常个位数),索引计数 < 1ms;缓存引入失效一致性问题 | 极端高频场景再加(见 8.3) |
| N-5 | 收件箱行与消息内容分表 | 内容只存一份;撤回/过期靠 JOIN 过滤,无需批量改写收件箱 | 列表要 JOIN(每页 ≤ 20 行,按主键关联,代价可忽略) |
| N-6 | 自助接口不挂权限点,按「本人」鉴权 | 与个人资料同类;若挂权限点,套餐没勾选的租户就收不到消息 | 必须有归属校验测试(IDOR) |
| N-7 | 用户「删除」只隐藏自己的收件箱行 | 不影响他人,不影响管理员的已读统计 | 收件箱行保留到过期清理 |
| N-8 | 阅读状态变更**不写审计** | 高频、低价值、无敏感信息;审计表只追加,不应被已读事件淹没 | 需在「所有写接口必须带 `@AuditLog`」的架构规则里列入豁免 |

## 4. 数据模型

迁移脚本:`V1.0.0.016__create_notice_tables.sql`(表与内置任务)、`V1.0.0.017__add_notice_menu_permissions.sql`(菜单与权限)。两张表都是**租户表**(默认受租户拦截器隔离,无需改忽略清单)。

### 4.1 `sys_notice`:消息内容(一份)

```sql
CREATE TABLE IF NOT EXISTS `sys_notice` (
  `id`              BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`       BIGINT        NOT NULL COMMENT '租户ID',
  `category`        TINYINT       NOT NULL DEFAULT 1 COMMENT '类别:1公告 2通知',
  `level`           TINYINT       NOT NULL DEFAULT 0 COMMENT '级别:0普通 1成功 2警告 3紧急',
  `title`           VARCHAR(100)  NOT NULL COMMENT '标题(纯文本)',
  `content`         VARCHAR(4000) NOT NULL COMMENT '正文(纯文本,允许换行)',
  `link_path`       VARCHAR(255)  NULL COMMENT '站内跳转路径,必须以 / 开头;不允许外链与协议',
  `source`          TINYINT       NOT NULL DEFAULT 1 COMMENT '来源:1管理员发布 2系统事件 3平台广播副本',
  `target_type`     TINYINT       NOT NULL COMMENT '受众:1全员 2用户 3角色 4部门 5全平台租户',
  `target_ids`      JSON          NULL COMMENT '受众ID数组(字符串),仅用于发布时展开与详情展示,不参与过滤',
  `status`          TINYINT       NOT NULL DEFAULT 0 COMMENT '状态:0草稿 1待发布 2已发布 3已撤回',
  `delivery_status` TINYINT       NOT NULL DEFAULT 0 COMMENT '投递:0无需 1待投递 2投递中 3完成 4失败',
  `publish_at`      DATETIME(3)   NULL COMMENT '定时发布时间(UTC);立即发布时等于实际发布时间',
  `published_at`    DATETIME(3)   NULL COMMENT '实际发布时间(UTC)',
  `revoked_at`      DATETIME(3)   NULL COMMENT '撤回时间(UTC)',
  `revoked_by`      BIGINT        NULL COMMENT '撤回人',
  `expire_at`       DATETIME(3)   NULL COMMENT '失效时间(UTC):之后不计入未读数,仍可在消息中心查看',
  `recipient_count` INT           NOT NULL DEFAULT 0 COMMENT '实际投递人数',
  `sender_name`     VARCHAR(64)   NULL COMMENT '发布者名称快照(系统事件为"系统",平台广播为"平台运营")',
  `origin_id`       BIGINT        NULL COMMENT '平台广播:源通知ID(平台租户内的那一条)',
  `biz_type`        VARCHAR(64)   NULL COMMENT '业务类型(系统事件用,如 job-failed)',
  `biz_id`          VARCHAR(64)   NULL COMMENT '业务对象ID',
  `dedup_key`       VARCHAR(128)  NULL COMMENT '幂等键:同租户内相同键只会创建一条(系统事件重放保护)',
  `created_by` ... `deleted` `version`  -- 公共字段,与其他租户表一致
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dedup` (`tenant_id`, `dedup_key`, `deleted`),
  KEY `idx_tenant_status` (`tenant_id`, `status`, `publish_at`),
  KEY `idx_tenant_created` (`tenant_id`, `created_at`),
  KEY `idx_origin` (`origin_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知内容';
```

要点:`uk_dedup` 含 `tenant_id`(租户内唯一规范),`dedup_key` 为空时 MySQL 允许多行,手工发布不受影响;`target_ids` 用 JSON 是因为只在展开与展示时整体读写(符合文档 02「JSON 仅用于不参与过滤的数据」)。

### 4.2 `sys_notice_receipt`:收件箱(一人一行)

```sql
CREATE TABLE IF NOT EXISTS `sys_notice_receipt` (
  `id`        BIGINT      NOT NULL COMMENT '主键(雪花ID,按投递顺序递增,列表按它倒序)',
  `tenant_id` BIGINT      NOT NULL COMMENT '租户ID',
  `notice_id` BIGINT      NOT NULL COMMENT '通知ID',
  `user_id`   BIGINT      NOT NULL COMMENT '收件人',
  `read_flag` TINYINT     NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  `read_at`   DATETIME(3) NULL COMMENT '首次阅读时间(UTC)',
  `removed`   TINYINT     NOT NULL DEFAULT 0 COMMENT '用户已删除(仅对本人隐藏):0否 1是',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '投递时间(UTC)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_notice_user` (`tenant_id`, `notice_id`, `user_id`),
  KEY `idx_inbox` (`tenant_id`, `user_id`, `removed`, `read_flag`, `id`),
  KEY `idx_notice_read` (`tenant_id`, `notice_id`, `read_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知收件箱(按保留期物理清理)';
```

- 属于「关系表/日志表」:无 `deleted`/`version`,过期**物理删除**(文档 02 2.2)。
- `uk_notice_user` 是幂等投递的基础:`INSERT IGNORE` 重复执行不产生重复行。
- `idx_inbox` 同时服务三类查询:未读计数(前四列等值)、未读列表(前四列等值 + `id` 有序,免排序)、全部列表(前三列等值,用户的行数有限,排序代价可忽略)。
- `idx_notice_read` 服务管理页的「已读/未读人数」。

### 4.3 核心查询与执行计划

**未读数(铃铛轮询,最热路径)**——封顶 100,避免大量未读时扫描过多:

```sql
SELECT COUNT(*) FROM (
  SELECT 1
  FROM sys_notice_receipt r
  JOIN sys_notice n ON n.id = r.notice_id
  WHERE r.tenant_id = ? AND r.user_id = ? AND r.removed = 0 AND r.read_flag = 0
    AND n.status = 2 AND n.deleted = 0
    AND (n.expire_at IS NULL OR n.expire_at > NOW(3))
  LIMIT 100
) t;
```

`idx_inbox` 前缀 `(tenant_id, user_id, 0, 0)` 范围扫描 → 按主键关联 `sys_notice`。扫描行数 ≈ 该用户的未读数(通常个位数),`LIMIT 100` 给出上界。前端把 ≥100 显示为 `99+`。

**列表**:`receipt r JOIN notice n` + 过滤 `n.status=2` + 可选 `category/level/read_flag/keyword(title LIKE)`,`ORDER BY r.id DESC`,标准分页 `pageNo/pageSize`(与全项目一致,上限 200,默认 20)。列表只返回摘要(正文前 80 字),详情再取全文,避免大字段随列表传输。

**管理页统计**:`SELECT read_flag, COUNT(*) FROM sys_notice_receipt WHERE tenant_id=? AND notice_id=? GROUP BY read_flag`,走 `idx_notice_read`。已读数**不冗余**到 `sys_notice`(否则每次阅读更新同一行,形成热点行)。

### 4.4 菜单与权限(迁移 017)

菜单沿用文件管理的编号习惯:目录「系统管理」(1000)下第 12 项。

| 菜单 ID | 名称 | 类型 | 权限点 | 路径 / 组件 |
|---|---|---|---|---|
| 1012 | 通知管理 | 菜单 | `system:notice:list` | `/system/notices` · `system/notice/index` · 图标 `NotificationOutlined` |
| 1921 | 新增/编辑 | 按钮 | `system:notice:save` | |
| 1922 | 发布 | 按钮 | `system:notice:publish` | 立即或定时发布、取消定时 |
| 1923 | 撤回 | 按钮 | `system:notice:revoke` | |
| 1924 | 删除 | 按钮 | `system:notice:delete` | |
| 1925 | 平台广播 | 按钮 | `system:notice-broadcast:publish` | **平台专属**,见 5.8 |

- `system:notice-broadcast:` 加入 `PlatformGuard.PLATFORM_ONLY_PREFIXES`,任何普通租户套餐都无法包含。
- 迁移把 1012 及按钮授予平台套餐(`sys_package_menu` package 1)与平台内置角色(`sys_role_menu` role 1);普通租户在「租户套餐」勾选后可见——与文件管理一致。
- **铃铛与收件箱不是菜单**:不入 `sys_menu`,没有权限点;前端用固定路由 `/notifications`(与「概览」同类),不受套餐影响。
- 内置任务写入 `sys_job`:`notice.dispatch`(每分钟,id 3)、`notice.cleanup`(每天 04:00,id 4)。

## 5. 后端设计

### 5.1 分层与包结构

遵循既有约定(模块化单体,`Req/Resp` + MapStruct,Controller 不碰 Entity):

```
shi-module-system
 ├─ api/
 │   ├─ NotificationApi          # 【公开契约】系统内发消息(5.7),遵循 semver
 │   └─ NotifyMessage, NotifyLevel  # 入参 record
 ├─ spi/
 │   └─ NotificationChannel      # 【预留】外部渠道扩展点,本期仅 INBOX 内置实现
 ├─ controller/
 │   ├─ NoticeController         # /api/v1/system/notices      管理端
 │   └─ NotificationController   # /api/v1/notifications        用户自助
 ├─ service/
 │   ├─ NoticeService            # 管理端业务:CRUD、状态流转、受众校验
 │   ├─ NoticeFanoutService      # 受众展开 + 批量投递(幂等,可重入)
 │   ├─ NotificationService      # 收件箱:计数、列表、详情、已读、删除
 │   ├─ NotificationApiImpl      # 实现 api.NotificationApi
 │   ├─ NoticeDispatchHandler    # JobHandler: notice.dispatch
 │   └─ NoticeCleanupHandler     # JobHandler: notice.cleanup
 ├─ mapper/  SysNoticeMapper, SysNoticeReceiptMapper(含批量 INSERT IGNORE 的 XML)
 ├─ entity/  SysNotice, SysNoticeReceipt
 ├─ dto/     NoticeCreateReq, NoticeUpdateReq, NoticePublishReq, NoticeQuery, NoticeResp, NoticeDetailResp,
 │           ReceiptQuery, ReceiptResp, NotificationQuery, NotificationItemResp, NotificationDetailResp, UnreadCountResp
 └─ convert/ NoticeConvert, NotificationConvert
```

`api` 包只放接口与不可变 DTO;其余实现随时可变(第 4.2 节约定)。

### 5.2 管理端接口 `/api/v1/system/notices`

| 方法与路径 | 权限点 | 说明 |
|---|---|---|
| `GET /` | `system:notice:list` | 分页;`keyword`(标题)、`category`、`level`、`status`、`publishedFrom/To` |
| `GET /{id}` | `system:notice:list` | 详情 + 统计:`recipientCount / readCount / unreadCount` |
| `GET /{id}/receipts` | `system:notice:list` | 阅读明细分页:`readFlag`、`keyword`(昵称/账号);返回昵称、部门、阅读时间 |
| `POST /` | `system:notice:save` | 新建草稿 |
| `PUT /{id}` | `system:notice:save` | 修改草稿/待发布;已发布返回 409 |
| `POST /{id}/publish` | `system:notice:publish` | body 可选 `publishAt`:为空立即发布,有值则转「待发布」 |
| `POST /{id}/cancel-schedule` | `system:notice:publish` | 待发布 → 草稿 |
| `POST /{id}/revoke` | `system:notice:revoke` | 已发布 → 已撤回 |
| `DELETE /{id}` | `system:notice:delete` | 仅草稿/已撤回;逻辑删除,收件箱行交给清理任务 |

全部写接口带 `@AuditLog(module="通知", bizType="notice", bizId="#id")`;字段级变更由 `AuditDiff` 生成,`content` 在审计里只记前 200 字摘要(避免长文本撑大审计表)。

校验规则(Jakarta Validation + Service 层二次校验):

| 字段 | 规则 |
|---|---|
| `title` | 必填,1–100 字,去除首尾空白与控制字符 |
| `content` | 必填,1–4000 字;仅允许 `\n` 作为控制字符 |
| `linkPath` | 空或匹配 `^/[A-Za-z0-9\-._~/%?#=&]*$` 且不以 `//` 开头;**拒绝** `http(s):`、`javascript:`、`data:` 等任何带协议的值 |
| `targetType/targetIds` | 类型 2/3/4 的 ID 必须**全部属于当前租户**且有效,否则 400(防止拿别租户 ID 探测);用户数 ≤ 500,角色/部门 ≤ 50 个 |
| `publishAt` | 须晚于当前时间至少 1 分钟,不超过 1 年 |
| `expireAt` | 须晚于发布时间 |
| `status` 等内部字段 | **不在 Req 中**,MapStruct 入站映射显式忽略(防批量赋值) |

### 5.3 用户自助接口 `/api/v1/notifications`

全部 `@PreAuthorize("isAuthenticated()")`(满足「默认拒绝、新接口必须有注解」的规则),所有查询条件里的 `tenant_id` 与 `user_id` **取自 Principal**,不接收任何用户 ID 参数。

| 方法与路径 | 说明 |
|---|---|
| `GET /unread-count` | `{ "count": 7 }`,封顶 100(铃铛轮询) |
| `GET /` | 分页列表;`category`、`readFlag`(0/1)、`keyword`;返回 `NotificationItemResp`(含摘要,不含全文) |
| `GET /{id}` | 详情(`id` 是**收件箱行 ID**);他人的行、已撤回、已删除一律 404;**GET 不改变状态** |
| `POST /{id}/read` | 标记已读,幂等 |
| `POST /read-all` | 全部已读,可带 `category`;单条 `UPDATE ... WHERE tenant_id=? AND user_id=? AND read_flag=0` |
| `DELETE /{id}` | 从我的收件箱移除(`removed=1`),幂等 |

用收件箱行 ID 而不是消息 ID 做路径参数,使「是不是我的」成为查询条件本身:`WHERE id=? AND tenant_id=? AND user_id=?`,从机制上排除 IDOR。

`NotificationItemResp`:`id, noticeId, category, level, title, summary, sender, linkPath, read, expired, publishedAt`。
`NotificationDetailResp`:在上面基础上加 `content, expireAt, readAt`。

### 5.4 发布与受众展开(`NoticeFanoutService`)

```
publish(noticeId):
  1. 校验状态(草稿/待发布)与受众合法性;事务内置 status=2、published_at=now、delivery_status=1
  2. recipients ≤ sync-limit ?  → 同步:deliver(noticeId)        (请求线程内完成)
                            否 → 异步:交给 @Async 线程池立即执行(带租户上下文,TenantTaskDecorator)
                                 同时依赖 notice.dispatch 任务兜底(2.4 末尾的状态)
deliver(noticeId):                     # 幂等、可重入
  CAS: UPDATE sys_notice SET delivery_status=2 WHERE id=? AND (delivery_status=1 OR (delivery_status=2 AND 停滞超过 10 分钟))
  loop:  按用户主键游标分页取 1000 个启用用户 ID(见下)
         INSERT IGNORE INTO sys_notice_receipt(...) VALUES (...)  × 1000 行/批
  收尾: recipient_count = COUNT(receipt); delivery_status=3
  任意异常: delivery_status=4 并记日志(下一轮 dispatch 重试 ≤ 3 次)
```

- **受众展开用游标分页,不用 OFFSET**:`WHERE id > :cursor AND status=0 AND deleted=0 AND <受众条件> ORDER BY id LIMIT 1000`。
  - 角色:`id IN (SELECT user_id FROM sys_user_role WHERE role_id IN (...))`
  - 部门:`dept_id IN (SELECT id FROM sys_dept WHERE id IN (...) OR <ancestors 包含所选部门>)`(与现有数据权限的子部门判断同源)
- 批量插入使用 MyBatis XML 的多值 `INSERT IGNORE`,主键用 `IdWorker.nextId` 预生成;**`tenant_id` 显式写入**。自定义 XML SQL 必须有独立的租户隔离测试(见第 11 节),不依赖拦截器兜底。
- 幂等:同一消息被重复执行(节点宕机重试、手动与任务重叠)只会补齐缺失的行。
- 发布者是否包含在受众里:按规则展开,不特殊排除(便于发布者自己确认展示效果)。
- 受众上限:`shi.notice.max-recipients`(默认 50000),超过拒绝并提示缩小范围。
- 并发保护:同一消息的并发 `publish` 由状态 CAS + 乐观锁(`version`)互斥,第二个返回 409。
- 撤回:`status` 置 3 即刻生效(所有查询都过滤 `n.status=2`),不触碰收件箱行,代价为 O(1);平台广播的撤回按 `origin_id` 级联到各租户副本(异步)。

### 5.5 定时任务

沿用文档 01 第 5.2.1 节的 `JobHandler` + `JobRunner`,**不新建调度机制**。

| 任务 | 周期 | 职责 |
|---|---|---|
| `notice.dispatch` | 每分钟 | ① 到点的「待发布」转「已发布」并投递;② 补跑 `delivery_status=1` 或停滞 >10 分钟的 `=2`;③ 失败重试 |
| `notice.cleanup` | 每天 04:00 | 删除 `created_at` 早于保留期(`retention-days`,默认 180)的收件箱行,分批(每批 1000,批间让出);随后清理已无收件箱行的过期/删除通知 |

跨租户扫描:定时线程没有租户上下文,租户表必须逐租户访问。`notice.dispatch` 取启用租户列表(`sys_tenant` 是全局表),经 `JobRunner.runForTenants` 逐个租户执行,每个租户一次 `idx_tenant_status` 索引探测;单租户失败不影响其他租户。
租户数很大(> 数千)时每分钟的探测成本会上升,届时改为「发布时登记到期时间的 Redis 有序集合」(见 8.3),任务代码结构不变。

### 5.6 配置项

| 配置 | 默认 | 说明 |
|---|---|---|
| `shi.notice.sync-fanout-limit` | `1000` | ≤ 此人数在请求内同步投递,超过则异步 |
| `shi.notice.max-recipients` | `50000` | 单条通知受众上限 |
| `shi.notice.fanout-batch-size` | `1000` | 受众游标页与批量插入的行数 |
| `shi.notice.retention-days` | `180` | 收件箱保留期 |
| `shi.notice.publish-rate-limit` | `20/小时/用户` | 管理端发布的频控(Redis),防误操作与滥用 |

### 5.7 系统内发消息:`NotificationApi`(公开契约)

其他模块与扩展项目通过它发消息,不得直接写表(ArchUnit:模块间只依赖对方 `api` 包)。

```java
public interface NotificationApi {

    /** 向当前租户的若干用户发送一条通知;需要已有租户上下文(请求线程或 TenantContext.runAs)。 */
    void send(NotifyMessage message);
}

public record NotifyMessage(
        String title,                 // ≤100
        String content,               // ≤4000,纯文本;禁止放入 RESTRICTED 级数据(密码、证件号、完整手机号)
        NotifyLevel level,            // INFO / SUCCESS / WARNING / URGENT
        Set<Long> userIds,            // 收件人,≤500
        String linkPath,              // 可空,站内路径
        String bizType, String bizId, // 可空,用于归集
        String dedupKey) {}           // 可空;同租户同键只发一次,事件重放安全
```

行为约定:

- **尽力而为,不拖累业务**:`send` 在 `REQUIRES_NEW` 事务内执行并捕获异常(只记日志与指标),消息发送失败不会让调用方的业务事务回滚。
- 来源记为 `source=2`、`sender_name="系统"`,状态直接为「已发布」,同步投递。
- 租户上下文缺失时直接抛异常(与其他租户表访问一致,fail closed)。
- 建议首批接入点(各自独立小改动,不属于本设计的首期范围):租户即将到期(给租户管理员)、定时任务失败(给平台管理员)、管理员重置了你的密码(给本人)。

### 5.8 平台广播(第二期)

平台租户(id=1)可向「所有/选定租户」的全员发公告(如停机维护):

1. 平台管理员创建 `target_type=5` 的通知,需 `system:notice-broadcast:publish`,服务端再用 `PlatformGuard.requirePlatformTenant()` 校验。
2. 发布时在平台租户内保存**源通知**;随后经 `runForTenants` 对每个目标租户 `TenantContext.runAs(租户)` 创建一份**副本**(`source=3`、`origin_id=源 ID`、`sender_name="平台运营"`,内容与级别相同,受众=该租户全员),各租户内走同一套投递逻辑。
3. 租户管理员能在自己的管理页看到副本,但**不能修改/撤回/删除**(`source=3` 只读);平台撤回源通知时级联撤回全部副本。
4. 不新增任何全局表,不放宽租户拦截器——跨租户行为只发生在「平台显式切换租户上下文」这一已审计的路径上。

### 5.9 SSE 升级口(第三期,预留)

`NotificationService` 在投递完成后发布 Spring 事件 `NoticeDeliveredEvent(tenantId, userIds, count)`。首期无监听者;第三期新增监听者经 Redis Pub/Sub 广播到各节点,持有该用户 SSE 连接的节点把「未读数已变」推给浏览器,前端收到后仍然调用 `unread-count` 刷新——**推送只做触发信号,数据口径保持唯一**,轮询作为降级手段保留。

## 6. 前端设计

### 6.1 总体结构

```
web/src
 ├─ api/            notifications 与 notices 两组请求函数和类型(沿用 client.ts 的 CSRF/错误映射)
 ├─ stores/notification.ts      未读数、轮询调度(见 6.4)
 ├─ components/
 │   ├─ NotificationBell.vue    顶栏铃铛 + 下拉面板
 │   ├─ NotificationDetail.vue  详情弹窗(铃铛与消息中心共用)
 │   └─ NotificationLevelIcon.vue  级别图标(统一颜色语义)
 ├─ views/
 │   ├─ notification/index.vue  消息中心(固定路由 /notifications,不入菜单表)
 │   └─ system/notice/index.vue 通知管理(菜单 component = system/notice/index)
 └─ layouts/AdminLayout.vue     顶栏右侧加入 <NotificationBell />
```

### 6.2 顶栏铃铛

位置:`shi-header__right` 内,**夜间模式按钮之前**(顺序:铃铛、昼夜、主题、用户),与现有 `shi-header__icon-btn` 同尺寸同交互样式。

```
 ┌ 顶栏 ──────────────────────────────────────────────────────┐
 │ 概览 / 系统管理 / 用户管理              🔔⁷  ☾  🎨  👤 管理员 ▾ │
 └────────────────────────────────────────────────────────────┘
                                          │ 点击
        ┌─────────────────────────────────▼──────┐
        │ 消息                        全部已读    │
        │ [全部] [通知] [公告]            ○ 仅未读 │
        ├────────────────────────────────────────┤
        │ ● ⚠ 租户 acme 将于 3 天后到期      10:42 │
        │      请联系平台续期以免影响使用…         │
        │ ● ⓘ 10 月 25 日 22:00 系统维护   昨天   │
        │      预计停机 30 分钟…                  │
        │ ○ ✓ 导出任务已完成               10-19  │
        ├────────────────────────────────────────┤
        │              查看全部消息               │
        └────────────────────────────────────────┘
```

- 角标:Ant Design Vue `Badge`,`:count`,`:overflow-count="99"`;为 0 时不显示。
- 面板用与 `UserDropdown` 相同的自绘弹层与样式变量(`--shi-surface / --shi-border / --shi-shadow-md`),宽 360px,最大高 420px 内部滚动,点击外部关闭。
- 面板**只在打开时**请求列表(第 1 页,10 条),关闭即丢弃;角标由 store 独立维护。
- 每条:未读圆点、级别图标、标题(未读加粗)、一行摘要、相对时间。点击 → 打开详情并标已读。
- 「全部已读」「仅未读」作用于当前分类;空状态显示「暂无消息」;加载失败显示重试,不阻塞其他顶栏控件。
- 移动/窄屏:面板宽度取 `min(360px, 100vw - 16px)`。

### 6.3 详情与消息中心

**详情**(`NotificationDetail`,Ant `Modal`,宽 560):

- 头部:级别标签 + 类别标签;标题;发布者 · 发布时间(用户时区,沿用 `utils/format.ts`)。
- 正文:`<div class="notice-body">{{ content }}</div>`,`white-space: pre-wrap; word-break: break-word`,**文本插值,不用 `v-html`**。
- 底部:有 `linkPath` 时显示主按钮「前往处理」→ `router.push`(前端再校验一次以 `/` 开头且不含 `//` 前缀;不合法则不显示按钮);「关闭」「删除」。
- 打开后先展示,再静默 `POST /{id}/read`(乐观更新:本地先置已读、角标 −1;失败则回滚并提示)。
- 过期消息显示「已过期」标签;已撤回/已删除的消息打开时服务端返回 404,前端提示「该消息已不可用」并刷新列表。

**消息中心**(`/notifications`):

- 筛选条:类别(全部/通知/公告)、级别、已读状态、关键字(标题)。
- 表格/列表:复用 `TablePageLayout`;勾选后批量「标为已读」「删除」;点击行打开同一个详情组件。
- 路由为固定路由 `meta: { title: '消息中心' }`;面包屑走现有 `meta.title` 回退逻辑;不受动态菜单与套餐影响。

### 6.4 未读数轮询(`stores/notification.ts`)

```ts
state:  unread: number, lastFetchedAt: number | null
actions: start()  // 登录成功、auth.me 就绪后调用
         stop()   // 退出登录、401 时调用
         refresh() // 立即拉一次
```

调度规则(全部用一个定时器和三个事件监听实现,不引入库):

| 规则 | 值 | 目的 |
|---|---|---|
| 基础间隔 | 60 秒,±10% 抖动 | 多个浏览器不对齐,避免整点齐发 |
| 页面不可见(`document.hidden`) | 暂停;重新可见时立即 `refresh()` | 省请求;回到页面马上看到最新 |
| **用户空闲** | 超过 10 分钟无鼠标/键盘/触摸(节流采样)即暂停;下一次操作立即 `refresh()` 并恢复 | **不让轮询续命会话**,见 7.4 |
| 失败退避 | 连续失败按 2 倍退避,上限 5 分钟,成功后复位 | 服务端故障或重启时不雪崩 |
| 401 | 立即 `stop()`,交给全局 `onUnauthorized` 跳登录 | 与现有请求层一致 |
| 数量增加 | 与上次比较,增加则铃铛抖动一次;若新增含「紧急」级,弹一次顶部提示 | 轻量的新消息感知 |
| 多标签页 | 用 `BroadcastChannel('shi-notice')` 同步已读/删除,使各标签页角标一致;每个标签页各自轮询 | 实现简单;重复请求量可接受 |

### 6.5 通知管理页(`system/notice/index.vue`)

- 查询区:标题、类别、级别、状态、发布时间范围。
- 表格列:标题(点开详情抽屉)、类别、级别(色点)、受众(「全员」「3 个角色」…)、状态(标签)、发布时间/计划时间、**已读率**(`已读/投递`,进度条)、创建人、操作。
- 行内操作按权限点显隐(`v-permission`):编辑(仅草稿/待发布)、发布、撤回、删除、查看阅读明细;不可用的动作隐藏而不是置灰报错。
- 表单(Modal):类别、级别、标题、正文(带字数计数)、受众(单选 + 动态选择器:用户多选 / 角色多选 / 部门树多选,复用 `MenuTreePicker` 的树选择思路)、跳转路径(可选)、失效时间(可选)。
- 发布动作二次确认:展示「将发送给 N 人」(受众预估接口 `POST /notices/audience-preview` 返回人数,不落库),定时发布选择时间。
- 阅读明细抽屉:已读/未读分段,人员列表分页,支持导出前提示「含姓名」(导出本期不做)。
- 状态展示:`delivery_status=2` 显示「投递中」并 5 秒轮询该行进度;`=4` 显示「投递失败」并提示等待自动重试或联系管理员。

### 6.6 无障碍与主题

- 铃铛是 `<button aria-label="消息,7 条未读" aria-haspopup="dialog" :aria-expanded>`;角标变化通过 `aria-live="polite"` 的隐藏文本播报;面板支持 `Esc` 关闭、`Tab` 在条目间移动、`Enter` 打开详情,关闭后焦点回到铃铛。
- 颜色全部使用 `shi.css` 的主题变量;级别色同时有**图标形状**区分,不只靠颜色。
- 暗色模式下各级别色用已有的语义色变量,不新增硬编码颜色。

## 7. 安全与合规

### 7.1 威胁与控制

| 威胁 | 控制 | 验证 |
|---|---|---|
| 读取他人消息(IDOR) | 自助接口以「收件箱行 ID」寻址,`WHERE id=? AND tenant_id=? AND user_id=?` 取自 Principal;无任何用户 ID 入参 | `NotificationInboxTest`:A 用户读/改/删 B 用户的行 → 404 |
| 跨租户读取/投递 | 两表均为租户表;受众 ID 逐个校验属于当前租户;批量 SQL 显式写 `tenant_id` | `TenantIsolationIT` 自动覆盖新 Mapper + 自定义 XML 专项用例 |
| 垂直越权(普通用户发公告) | 管理接口全部 `@PreAuthorize("@ss.has('system:notice:...')")`;平台广播另加 `PlatformGuard` | `AdminAuthorizationMatrixTest` 补充新接口 |
| XSS | 纯文本存储与渲染;禁用 `v-html`(ESLint 已拦截);服务端清理控制字符 | 前端测试:`<img onerror>` 作为正文原样显示 |
| 钓鱼/恶意跳转 | `linkPath` 只允许站内路径,服务端与前端双重校验;不支持外链 | 单测:`javascript:`、`//evil.com`、`https://…` 全部拒绝 |
| 伪造发布者 | `sender_name` 由服务端按来源写入,不接受客户端传值 | 测试 Req 中不含该字段 |
| 垃圾公告 / 误群发 | 发布频控、受众上限、发布二次确认显示人数、全程审计 | 频控与上限用例 |
| 敏感数据外泄 | `NotificationApi` 约定禁止放 RESTRICTED 数据;审计只存内容摘要;日志不打印正文 | 评审清单 + 日志检查 |
| 阅读明细的隐私 | 仅 `system:notice:list` 持有者可见;只暴露昵称/部门/阅读时间 | 授权矩阵用例 |
| 撤回后残留可见 | 所有读路径统一 JOIN 过滤 `n.status=2`;不依赖前端隐藏 | 用例:撤回后列表/计数/详情均不可见 |
| 内容被事后篡改 | 已发布内容不可改(409);撤回/删除均有审计 | 用例 |

### 7.2 审计

- 管理端所有写操作进审计(创建、修改、发布、定时、取消定时、撤回、删除、平台广播)。
- 用户阅读/删除收件箱行**不审计**(N-8)。「所有写接口必须声明 `@AuditLog`」的架构测试落地时,为 `/api/v1/notifications/**` 的状态变更接口提供显式豁免注解,并在测试里断言豁免范围只含这几个方法。

### 7.3 数据分级

`title`、`content` 为 `INTERNAL`。系统事件消息的拼装方负责不引入 `CONFIDENTIAL/RESTRICTED` 字段(例如只写「用户 xxx 的密码已被重置」,不写新密码、不写完整手机号)。`NotifyMessage` 的 Javadoc 与评审清单明确这一点。

### 7.4 会话空闲超时与轮询(必须处理)

`application.yml` 里 `spring.session.timeout: 30m`。Spring Session 对**任何**带会话的请求都会刷新最后访问时间,因此朴素的「每分钟轮询」会让一个被遗忘的标签页**永远不会过期**,等于废掉空闲超时。本设计的处理:

1. **前端空闲暂停**(6.4):10 分钟无用户操作即停止轮询,小于 30 分钟超时,会话可以正常过期。
2. 过期后下一次用户操作触发请求得到 401,走现有跳登录流程。
3. 此为前端侧约束;如需服务端强制,可在后续为 `/unread-count` 增加「不续期」处理(需改动会话过滤器,风险较高,不作为首期方案)。验收项:`SecurityCheck` 增加说明,并在端到端测试里验证「空闲 11 分钟后无轮询请求」。

## 8. 性能与容量

| 项 | 估算 / 目标 |
|---|---|
| 未读数查询 | 扫描 = 用户未读数(通常 <10,上界 100),单次 < 1ms;1000 在线用户 ≈ 17 QPS |
| 发布 1 万人 | 10 批 × 1000 行 `INSERT IGNORE`,约 1–3 秒;请求内同步(≤ `sync-limit`)或异步(超过) |
| 存储 | 收件箱行约 60 字节 + 索引 ≈ 150–200 B;1 万人 × 50 条/天 × 180 天 ≈ 9000 万行**极端上界**,实际远低于;清理任务分批删除 |
| 清理 | 每批 1000 行,批间 `sleep`,走 `idx_tenant_created`/按 `created_at` 范围;不做大事务 |
| 列表接口 | 每页 ≤ 20,按主键 JOIN;正文不随列表返回 |
| 前端 | 面板打开才拉列表;角标请求体积 < 100B;空闲/隐藏零请求 |

### 扩容路线(出现瓶颈再做,不预先实现)

1. 未读数请求量过大:`unread-count` 前加 Redis 短缓存(键 `shi:{tenantId}:notice:unread:{userId}`,TTL 30 秒,投递/已读/删除/撤回时主动失效)。
2. 租户数过多导致每分钟探测过多:发布时在 Redis ZSET `shi:notice:due` 登记 `score=publish_at`,任务只取到期成员。
3. 超大租户全员公告:改读扩散视图(3.1)。
4. 收件箱表过大:按月分区(`created_at`),清理改为 `DROP PARTITION`。

## 9. 可观测

| 指标 / 日志 | 说明 |
|---|---|
| `shi.notice.published{source}` | 发布次数(管理员/系统/平台) |
| `shi.notice.fanout.duration`、`shi.notice.fanout.recipients` | 投递耗时与人数分布 |
| `shi.notice.delivery.failed` | 投递失败次数(告警) |
| `shi.notice.api.send.failed` | `NotificationApi.send` 吞掉的失败(告警) |
| 日志 | 投递开始/结束/失败带 `noticeId`、`tenantId`、人数、耗时;**不记正文** |
| 任务日志 | `notice.dispatch` / `notice.cleanup` 的执行结果沿用定时任务页面查看 |
| 后台可见 | 管理页显示 `delivery_status`;`delivery_status=4` 在「安全体检」或首页给出提示(可选) |

## 10. 国际化与时间

- 时间库内 UTC,接口返回 ISO-8601(带 `Z`),前端按用户时区展示;相对时间:1 分钟内「刚刚」、当天显示时间、昨天、7 天内「N 天前」、更早显示日期。
- 文案中文,常量集中在前端 `i18n` 预留位置;系统事件消息的标题/正文在发送方拼装,不依赖客户端语言。

## 11. 测试计划

沿用项目约定:集成测试使用 `application.yml` 的真实 MySQL/Redis 夹具,不可用时整体跳过;框架纯逻辑用单测。

### 11.1 后端

| 测试类 | 重点用例 |
|---|---|
| `NoticeAdminTest` | 草稿→发布→撤回→删除全流程;已发布修改 409;定时发布设置/取消;受众合法性(别租户 ID、不存在 ID → 400);越界长度;`linkPath` 非法值全部 400;发布频控;审计记录含字段变更且正文被截断 |
| `NoticeFanoutTest` | 四种受众展开结果正确(含子部门、去重、排除停用与已删除用户);**重复执行不重复插入**;>sync-limit 走异步且最终 `delivery_status=3`;部分失败后重试补齐;`recipient_count` 正确 |
| `NotificationInboxTest` | 未读数(封顶 100、过期不计、撤回不计、已删不计);列表过滤与分页;详情不改状态;`read`/`read-all`/`delete` 幂等;**他人行 404(IDOR)**;跨租户 404;`read-all` 不影响他人 |
| `NotificationApiTest` | `send` 创建消息与收件箱行;`dedupKey` 重放只一条;无租户上下文抛异常;内部异常不回滚调用方事务 |
| `NoticeJobTest` | `notice.dispatch` 到点发布、补跑停滞投递;`notice.cleanup` 分批清理且不误删保留期内数据;测试内关闭自动调度,直接调用处理器 |
| `NoticeBroadcastTest`(二期) | 非平台租户 403;各目标租户各得一份副本;副本只读;撤回级联;租户 A 看不到租户 B 的副本 |
| 授权矩阵 | 补充全部新接口:未登录 401、无权限 403、管理接口对自助账号 403、自助接口对任意已登录用户 200 |
| 租户隔离 | `TenantIsolationIT` 自动覆盖新 Mapper;专项:批量 `INSERT IGNORE` XML 对跨租户 `user_id` 不产生行 |
| `TenantSchemaLint` | 两表均含 `tenant_id`,唯一索引含 `tenant_id` |
| ArchUnit | Controller 不返回 Entity;模块间只依赖 `api` 包 |

### 11.2 前端(Vitest)

| 测试 | 重点用例 |
|---|---|
| `stores/notification.test.ts` | 启动立即拉取;60 秒调度(假定时器);隐藏暂停、可见恢复并立即刷新;**空闲 10 分钟停止、操作后恢复**;失败退避与复位;401 停止;`stop()` 清理监听器与定时器 |
| `NotificationBell.test.ts` | 角标 0 隐藏、100 显示 `99+`;打开才请求列表;点击条目标已读并更新角标;「全部已读」;键盘操作与焦点回归;请求失败的重试态 |
| `NotificationDetail.test.ts` | 正文中的 HTML 按文本显示;`linkPath` 非法时不显示跳转按钮;已撤回 404 的提示 |
| `views/system/notice` | 权限点控制按钮显隐;状态机允许的动作;发布确认显示人数;表单校验 |
| 路由 | `/notifications` 对任何登录用户可访问,不依赖菜单树 |

### 11.3 验收清单(手工 + 端到端)

1. 管理员 A 发布「全员公告」,用户 B 在 ≤60 秒内看到角标 +1(回到前台页签时立即更新)。
2. B 点开详情后角标 −1,刷新页面后状态保持;A 的阅读明细显示 B 已读。
3. A 撤回后 B 的列表、角标、详情均不可见。
4. 无 `system:notice:list` 的用户看不到「通知管理」菜单且直连接口 403,但铃铛正常工作。
5. 页面空闲 11 分钟后抓包无轮询请求;30 分钟后操作 → 跳登录。
6. 夜间模式、窄屏(375px)、键盘全流程可用。

## 12. 交付分期

| 阶段 | 内容 | 粗估 |
|---|---|---|
| **M1 可用版** | 迁移 016/017;管理端 CRUD + 立即发布 + 撤回 + 阅读明细(用户/角色/部门/全员,同步投递,受众上限 5000);收件箱接口;铃铛/下拉/详情/消息中心;`notice.cleanup`;全部后端与前端测试;文档回填 | 5–7 人天 |
| **M2 完整版** | 异步投递 + `notice.dispatch`(定时发布、补跑);`NotificationApi` + 首批 3 个接入点;发布频控;审计与指标 | 3–4 人天 |
| **M3 扩展版** | 平台广播(副本机制);SSE 推送(Redis Pub/Sub);`NotificationChannel` 外部渠道(与 Webhook/Outbox 一起) | 另行评估 |

估算为单人、含测试与文档的粗估,不含评审等待。M1 结束即满足用户提出的「顶部消息按钮、列表、详情」全部诉求。

M1 涉及的文件(预估):

- 后端:迁移 2 个;`SysNotice`/`SysNoticeReceipt` 实体与 Mapper(+XML);`NoticeService`/`NoticeFanoutService`/`NotificationService`;两个 Controller;DTO 约 12 个;两个 Convert;`NoticeCleanupHandler`;`SystemModuleAutoConfiguration` 注册;`application.yml` 增加 `shi.notice.*`;`PlatformGuard` 增加平台专属前缀。
- 前端:`api` 增 2 组;`stores/notification.ts`;3 个组件;2 个页面;`AdminLayout.vue` 接入铃铛;`router/components.ts` 登记 `system/notice/index`;固定路由 `/notifications`;样式并入 `style/shi.css`。
- 文档:本文件;完成后回填 01 路线图(1.3.0 中「通知」改为已提前完成)与 02 的迁移清单。

## 13. 风险与待确认

| # | 事项 | 建议 |
|---|---|---|
| 1 | 空闲超时与轮询的交互(7.4) | 采用前端空闲暂停;验收项写入测试 |
| 2 | 「所有写接口必须带 `@AuditLog`」架构规则尚未落地(进度备忘中的未决项) | 规则落地时为自助已读接口提供显式豁免(N-8) |
| 3 | `PermissionTest` 现有 `GET /auth/tenants` 缺 `@PreAuthorize` 的存量失败 | 与本设计无关,但新自助接口必须带 `isAuthenticated()`,避免增加同类问题 |
| 4 | 新用户不补看历史公告(写扩散的取舍) | 默认接受;若业务要求「入职即看全部公告」,二期增加公告栏读扩散视图 |
| 5 | 管理员发布范围是否应受其数据权限约束(如部门管理员只能通知本部门) | 首期**不约束**(通知属于租户级沟通,与文件模块一致,靠权限点 + 审计 + 频控);需要时在受众校验处接入 `DataScopeProvider` |
| 6 | 外部渠道(邮件/短信/企微) | 不在本期;`NotificationChannel` 扩展点预留,与路线图 1.3 的 Webhook(Outbox)统一设计 |
| 7 | 平台广播是否纳入首期 | 建议放 M3;目前平台自身的维护通知可先用「每租户管理员手工发」过渡 |
| 8 | MySQL 8.4 上的 `JSON` 列与 `INSERT IGNORE` 多值语句 | 本地 8.0.41 验证后,随文档 02 第 8 条「8.4 待验证」一并确认 |
