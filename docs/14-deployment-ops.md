# 14 部署与运维

面向把 shi-saas 装到服务器上的人。开发环境怎么跑见 README,扩展开发见 15 号文档。

## 1. 部署形态

**前后端分离,两份产物**:

```
浏览器
  │  HTTPS
  ▼
Nginx ── /            → 静态文件(web/dist)
  │    └ /api/*       → 反代
  ▼
shi-server.jar(仅 API,18099)
  ├─ MySQL 8.4(业务数据)
  └─ Redis 7(会话、权限版本、限流、幂等键)
```

**必须同源**:会话 Cookie 是 `SameSite=Lax`,后端没有开 CORS。把前端挂到 `a.example.com`、API 放 `b.example.com`
这种分域部署,浏览器不会带 Cookie,表现是"登录成功但下一秒又变未登录",写接口还会被 CSRF 拦成 403。
要跨域必须三件事同时做:CORS(带凭证)、`SameSite=None; Secure`、HTTPS。

容器编排见 `deploy/`,最小起环境:

```bash
cd deploy && cp .env.example .env && vi .env && docker compose up -d --build
```

## 2. 环境变量

必填项没有默认值,缺了会启动失败或连不上库。

| 变量 | 必填 | 说明 |
|---|---|---|
| `SHI_DB_URL` | 是 | JDBC 串,含时区参数(见 `.env.example`) |
| `SHI_DB_USER` / `SHI_DB_PASSWORD` | 是 | 运行时账号,只给 DML 权限 |
| `SHI_FLYWAY_URL` / `SHI_FLYWAY_USER` / `SHI_FLYWAY_PASSWORD` | 推荐 | 迁移账号,DDL 权限;不配则退回运行时账号(不推荐) |
| `SHI_REDIS_HOST` / `SHI_REDIS_PORT` / `SHI_REDIS_PASSWORD` | 是 | 会话与限流的基础 |
| `SHI_REDIS_DATABASE` | 否 | 默认 9 |
| `SHI_INIT_ADMIN_USERNAME` / `SHI_INIT_ADMIN_PASSWORD` | 首次启动 | 库里没有管理员时创建;之后改这里无效 |
| `SHI_STORAGE_ROOT` | 否 | 默认 `./data/files`;**多节点必须是共享卷** |
| `SHI_STORAGE_MAX_FILE_SIZE` | 否 | 默认 20MB;Nginx 的 `client_max_body_size` 要更大(默认 30m) |
| `SHI_DATA_KEYS_<ID>`(如 `SHI_DATA_KEYS_V1`) | 用加密列时 | 32 字节随机数的 Base64:`openssl rand -base64 32` |
| `SHI_DATA_ACTIVE_KEY` | 多密钥时 | 新数据用哪把钥匙 |
| `SHI_LOG_FORMAT` | 否 | `text`(默认)或 `json`(容器建议) |
| `SHI_IDEMPOTENCY_ENABLED` / `_TTL_SECONDS` | 否 | 幂等键开关与保留时长,默认开启 / 600 秒 |

## 3. 升级

Flyway 是**只前进**的(ADR-7),所以升级靠"备份 + 新版本启动时自动迁移",没有回滚脚本。

1. **备份**(见第 4 节),确认备份可恢复再做下一步;
2. 停掉旧版本(容器:`docker compose stop app web`);
3. 换 `shi-server` 新 jar(或 `docker compose up -d --build app`);
4. 启动时 Flyway 自动执行核心迁移,失败则应用不启动——看日志里的 SQL 与错误码,**不要手工改 `flyway_schema_history`**;
5. 前端发版:新的 `dist` 替换静态目录。`index.html` 不缓存,用户刷新即可拿到新版本;
6. 升级后验证:登录、打开一个列表页、做一次写操作并到审计日志里确认有记录。

扩展项目自己的迁移(`db/migration-ext` + `flyway_schema_history_ext`)与核心互不影响,升级核心不必改它们。

> 会话:升级会保留 Redis 里的会话。如果新版本改了 `ShiPrincipal` 的结构,老会话反序列化会失败,
> 表现为用户被踢下线——这是可接受的;发版公告里写一句"本次升级需要重新登录"即可。

## 4. 备份与恢复

**要备份的两样**:MySQL 数据、文件存储目录(`SHI_STORAGE_ROOT`)。

```bash
# 逻辑备份(带一致性事务,不锁表)
mysqldump --single-transaction --routines --triggers \
  -h <host> -u <user> -p shi_saas | gzip > shi_saas-$(date +%F-%H%M).sql.gz

# 文件
tar czf files-$(date +%F).tar.gz -C /srv/shi data/files
```

Redis **不用备份**:里面是会话、权限版本号、限流计数、幂等键,丢了的表现是"所有人重新登录",
不丢数据。MySQL 是唯一的事实来源。

恢复:`gunzip -c xxx.sql.gz | mysql -h <host> -u <user> -p shi_saas`,然后解包文件目录,
最后重启应用(权限版本号会重建)。

**发布前必须验证备份能恢复**:在另一个库上恢复一次,跑一次登录。没验证过的备份等于没有备份。

## 5. 数据加密密钥轮换

加密列的值形如 `enc:v1:<base64>`,前缀里带的是**加密时用的密钥 ID**。因此:

1. 新密钥追加即可,不要删旧的:`SHI_DATA_KEYS_V2=<新 Base64>`;
2. 把 `SHI_DATA_ACTIVE_KEY=V2`,重启:新写入用 v2,旧数据仍能用 v1 解出来;
3. 需要彻底退役 v1 时,先跑一次数据重写(读出再写回,把所有行迁到 v2),确认没有 `enc:v1:` 残留后再删 v1。

**删除一把仍在使用的密钥 = 那批数据永久不可读。** 密钥不要和备份放在同一台机器上。

## 6. 常见故障

| 现象 | 原因 | 处理 |
|---|---|---|
| 登录成功但立刻变未登录 / 写接口 403 | 前后端不同源,Cookie(Lax)没带上,或 CSRF 令牌取不到 | 检查是否同源反代;浏览器看 `XSRF-TOKEN` Cookie 的 Domain |
| 刷新子路由 404 | Nginx 缺 SPA 回退 | `try_files $uri $uri/ /index.html` |
| 上传大文件 413 | Nginx `client_max_body_size` 太小 | 调到大于业务上限,业务上限由 `SHI_STORAGE_MAX_FILE_SIZE` 控制并返回统一错误码 |
| 启动失败,日志里有 `Access denied` + `ALTER TABLE` | 运行时账号被拿去跑迁移 | 配 `SHI_FLYWAY_USER` / `SHI_FLYWAY_PASSWORD` |
| 启动失败 `扩展迁移违反规则` | 扩展脚本动了 `sys_` 表 | 扩展迁移只能建/改自己的表,见 15 号文档第 8 节、16 号文档第 5 节 |
| 装插件后接口 404 | 启动命令漏了 `-Dloader.path=plugins`,或 jar 不在该目录 | 见第 10 节 |
| 多节点时 A 上传的文件 B 下载 404 | 文件目录不是共享卷 | `SHI_STORAGE_ROOT` 指向共享存储 |
| 定时任务重复执行 | Redis 不可用导致分布式锁失效 | 先修 Redis;任务本身仍应尽量幂等 |
| `409 重复提交:同一个幂等键...` | 客户端复用了同一个 `Idempotency-Key` | 成功后换新键;确实要重试同一个业务动作时换键 |

## 7. 探针与监控

- 存活/就绪:`GET /actuator/health`(只有这一个端点在非开发环境放行,`/actuator/**` 其余一律拒绝);
- 指标:`GET /actuator/metrics` 已开放但同样在安全链之后(内网 + 有权限的会话才能访问);
- Prometheus:引入 `micrometer-registry-prometheus` 后才有 `/actuator/prometheus`,再加到白名单;
- 日志:JSON 格式一行一条,`traceId` / `tenantId` / `userId` 在 MDC 里,可直接按 traceId 串起一次请求的审计记录。

## 8. 幂等键(写接口)

写接口支持 `Idempotency-Key` 请求头,用于防止重复提交(双击、网关重试、前端重试):

```
POST /api/v1/system/tenants
Idempotency-Key: 8f1c2f1e-...     # 进入表单时生成一次,成功后换新的
```

- 同一个键在 TTL(默认 600 秒)内只允许成功进入一次,第二次直接 409,不会重复执行业务;
- 键按「租户 + 用户 + 方法 + 路径」隔离,不同用户/不同接口不会互相干扰;
- 业务返回 5xx 时键会释放,允许用同一个键重试;
- Redis 不可用时放行(幂等是保护措施,不能因为缓存故障堵死写入口),日志里有 warn。

## 9. 发布前检查清单

- [ ] 所有 `change-me` 口令都换成了强口令,`.env` 不在版本库里
- [ ] `SHI_FLYWAY_USER` 与运行时账号分离
- [ ] 数据库与文件目录都做了备份,且**验证过能恢复**
- [ ] Nginx 前面有 HTTPS(会话 Cookie 没有 `Secure` 时尤其重要)
- [ ] `/actuator/**` 与 OpenAPI 文档不对外
- [ ] 用初始管理员登录后改过密码,并把 `SHI_INIT_ADMIN_PASSWORD` 从 `.env` 里删掉
- [ ] 时间统一 UTC(容器 `TZ=UTC`,JDBC 串带 `connectionTimeZone=UTC`)

## 10. 业务插件目录

后端以插件形式承载业务功能:插件是独立构建的普通 jar,放在运行目录的 `plugins/` 下,启动时通过
`-Dloader.path` 追加进 classpath。

```bash
java -Dloader.path=plugins -jar shi-server-1.0.0.jar
```

- **装/卸**:拷入或删除 jar 后重启生效;不需要重打主包,也不需要改任何配置;
- **版本升级**:先停应用,删旧 jar、放新 jar,再启动(同名 jar 共存会有一份被忽略,现象是"改了没生效");
- **容器部署**:`plugins/` 要挂成卷或打进镜像,`-Dloader.path` 建议写成 `JAVA_TOOL_OPTIONS=-Dloader.path=/app/plugins`;
- **多节点**:每个节点都必须有同一套插件 jar,否则负载均衡打到没有该插件的节点上会 404;
- **下线清理**:插件写的菜单与业务数据不会自动删除。菜单在「菜单管理」里停用/删除,
  业务表按保留策略自行处理(插件不持有删除自己数据的权限)。
- **临时关闭某条业务线**:不用删 jar,配 `SHI_PLUGIN_DISABLED=demo,crm`(逗号分隔)重启即可
  ——菜单隐藏、权限不计入、接口 404;数据与授权原样保留,取消配置就恢复。详见 16 号文档 6.3。

插件自己的表迁移由扩展 Flyway 执行,历史表是 `flyway_schema_history_ext`;插件脚本不得触碰 `sys_` 表,
启动时会被 `ExtMigrationLinter` 拒绝。约定详见 16 号文档。
