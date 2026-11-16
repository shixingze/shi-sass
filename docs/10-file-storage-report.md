# 10 本地化文件存储

范围:框架级文件存储 SPI 与本地磁盘实现、系统模块的文件元数据与管理接口、文件管理页面。
设计目标:业务代码只依赖 `FileStorage` 接口;默认零外部依赖(本地磁盘)即可运行,接入对象存储时只替换一个 Bean。

## 1. 分层

| 层 | 位置 | 职责 |
|---|---|---|
| SPI | `shi-framework` `com.shi.saas.framework.storage.FileStorage` | `write / open / exists / delete`,与"文件放在哪里"无关 |
| 本地实现 | `LocalFileStorage` | 原子写、边写边计数与摘要、路径收敛、空目录回收 |
| 类型判定 | `FileTypes` | 扩展名解析、Content-Type 映射、文件头魔数校验、可内联白名单 |
| 键规范 | `StorageKeys` | 生成 `tenant/{租户}/{年}/{月}/{uuid}.{扩展名}`,正则校验与租户前缀校验 |
| 配置 | `StorageProperties` | `shi.storage.*`,默认本地磁盘、20MB、办公/图片/音视频扩展名白名单 |
| 装配 | `ShiStorageAutoConfiguration` | `@ConditionalOnMissingBean(FileStorage.class)`:使用方提供实现时自动让位 |
| 业务 | `shi-module-system` `FileService` / `FileController` / `sys_file` | 权限点、租户隔离、审计、事务、下载响应头 |

依赖方向不变:业务模块 → `shi-framework` → `shi-common`。`FileStorage` 不含任何 MyBatis / HTTP 概念,可单独用于导出、报表等场景。

## 2. 存储键与目录布局

```
data/files/
└─ tenant/12/2026/10/6f1c0f9e2b7d4c1e8a3f5b9d0c2e4a68.pdf
```

- **用户文件名不进路径**:中文、超长、`../`、`C:\` 都只存在于 `sys_file.name`,落盘名固定是 UUID;
- 按租户与月份分层:单目录文件数可控,按租户备份 / 迁移 / 清理都是一条 `rm -r tenant/12`;
- 键先过正则 `tenant/\d{1,19}/\d{4}/\d{2}/[0-9a-f]{32}(\.[a-z0-9]{1,16})?`,再 `normalize()` 并校验仍在根目录内 —— 两道防线,任何库内脏数据都读不到根目录之外;
- 下载前再校验 `storageKey` 的租户前缀与当前租户一致(第二道租户防线,防"库被写脏后跨租户读文件")。

## 3. 上传链路

1. **文件名清洗**:去掉路径部分、控制字符与 `" < > | : * ?` 等歧义字符,限长 255(截断时保留扩展名);
2. **扩展名白名单**:`shi.storage.allowed-extensions`,默认不含 `svg / html / js`(可执行脚本的类型即使强制下载也不值得留口子);
3. **大小上限**:`shi.storage.max-file-size`(默认 20MB);写入时逐块计数,声明大小再大也不可信;
4. **魔数校验**:读取前 64 字节,要求"内容签名与扩展名一致"(`docx/xlsx/pptx` 是 zip 容器,`doc/xls/ppt` 是 OLE 容器,文本类不允许含 NUL 或已知二进制签名);不一致返回 **415 / 1004**;
5. **原子写**:写入同目录 `.upload-*.part`,边写边算 SHA-256,成功后再 `ATOMIC_MOVE`;任何失败都删除临时文件,不会留下"存在但残缺"的文件;
6. **落库**:`sys_file` 记录 `name / extension / content_type / size_bytes / sha256 / storage_type / storage_key / biz_type / biz_id`;插入失败则立刻回收内容,避免孤儿文件;
7. **审计**:`@AuditLog` 记录上传/改名/删除,`biz_type=file`,字段级变更由 `AuditDiff` 生成(存储键、摘要为 INTERNAL,不进普通响应)。

服务端判定并保存 Content-Type,不采用浏览器上报值。

## 4. 下载与预览

```
GET /api/v1/system/files/{id}/content[?inline=true]
```

| 响应头 | 值 | 说明 |
|---|---|---|
| `Content-Type` | 落库值 | 文本类带 `charset=UTF-8` |
| `Content-Length` | `size_bytes` | 流式输出也能让浏览器显示进度 |
| `Content-Disposition` | `attachment` / `inline` | 默认强制下载;`inline=true` **只对图片与 PDF 生效** |
| `Cache-Control` | `no-store, private` | 共享终端不留副本 |
| `X-Content-Type-Options` | `nosniff` | 防止浏览器猜测类型后执行 |

文件名按 RFC 5987 编码(`filename*=UTF-8''…`),中文名在各浏览器都能正确落盘。
下载不是静态目录:每次请求都过权限点与租户过滤,文件因此无法被猜到 URL 后直接访问。

## 5. 元数据表

迁移 `V1.0.0.015__create_file_table.sql`:

| 列 | 说明 |
|---|---|
| `tenant_id` | 租户列;插入时由框架强制写入,查询由租户拦截器追加条件(`TenantSchemaLint` 会检查) |
| `name` / `extension` | 展示名与小写扩展名;扩展名不可改(内容决定类型) |
| `content_type` / `size_bytes` / `sha256` | 服务端判定与写入时实测,摘要可用于完整性核对 |
| `storage_type` / `storage_key` | 定位内容;将来多存储并存时据此选择实现 |
| `biz_type` / `biz_id` | 把附件挂到业务对象,列表可按二者筛选 |

索引:`uk_storage_key(storage_key, deleted)`、`idx_tenant_biz(tenant_id, biz_type, biz_id)`、`idx_tenant_created`、`idx_tenant_sha`。

删除语义:**元数据软删 + 事务提交后物理删除**。回滚时文件仍在;提交后物理删除失败只留下孤儿文件(日志带 key),不会出现"库里已删但仍可下载"。

## 6. 接口与权限

| 方法与路径 | 权限点 | 说明 |
|---|---|---|
| `GET /api/v1/system/files` | `system:file:list` | 分页;`keyword`(文件名)、`bizType`、`bizId` |
| `GET /api/v1/system/files/{id}` | `system:file:list` | 元数据 |
| `GET /api/v1/system/files/{id}/content` | `system:file:download` | 下载 / 预览 |
| `POST /api/v1/system/files` | `system:file:upload` | `multipart/form-data`:`file` + 可选 `bizType` / `bizId` / `remark` |
| `PUT /api/v1/system/files/{id}` | `system:file:update` | 改展示名与备注;改扩展名返回 400 |
| `DELETE /api/v1/system/files/{id}` | `system:file:delete` | 逻辑删除并回收内容 |

菜单:`系统管理 > 文件管理`(`/system/files`,`system/file/index`,菜单 ID 1011,按钮 1911–1914)。
迁移把菜单授予平台套餐与平台内置角色;普通租户需要在「租户套餐」里勾选后才可见 —— 与其他业务菜单一致,文件是租户内数据,不是全局数据。

## 7. 配置与部署

```yaml
spring:
  servlet:
    multipart:
      # 比业务上限略大:超限时由应用返回统一错误码 1003,而不是容器返回 HTML
      max-file-size: 25MB
      max-request-size: 30MB

shi:
  storage:
    type: local
    max-file-size: 20MB
    local:
      root: ./data/files
```

| 变量 | 用途 | 默认 |
|---|---|---|
| `SHI_STORAGE_ROOT` | 存储根目录 | `./data/files` |
| `SHI_STORAGE_MAX_FILE_SIZE` | 单文件上限 | `20MB` |
| `SHI_UPLOAD_MAX_FILE_SIZE` / `SHI_UPLOAD_MAX_REQUEST_SIZE` | 容器 multipart 上限 | `25MB` / `30MB` |

部署要点:

- **多节点必须使用共享卷**(NFS / 云盘):本地实现把内容写在节点本地,没有共享时 A 节点上传的文件 B 节点会 404;
- 反向代理的请求体上限要同步放大(Nginx `client_max_body_size 30m`),否则请求在网关就被拒绝;
- 备份分两部分:数据库(元数据)+ 存储根目录(内容),二者按同一时间点备份才能保证可恢复;
- `data/` 已加入 `.gitignore`;生产建议放在独立数据盘,不要与应用日志共用目录。

错误码:`1003 / HTTP 413` 超过大小上限(含容器拦截),`1004 / HTTP 415` 扩展名不允许或内容与扩展名不符。

## 8. 测试

| 测试 | 数量 | 覆盖 |
|---|---|---|
| `LocalFileStorageTest` | 5 | 写入/读取/摘要/删除、空目录回收、非法键(穿越、绝对路径、非 UUID、大写扩展名)、实际字节超限与声明大小超限、保留键租户前缀 |
| `FileTypesTest` | 6 | 扩展名解析、各类型魔数、内容与扩展名不符、未知扩展名、读头后流复位、内联白名单 |
| `FileAdminTest` | 3 | 上传→列表→下载(attachment/content-length)→预览(inline)→改名(拒改扩展名)→删除(审计与 404);`svg`、伪装 PNG、无扩展名 415;无权限 403;跨租户不可见、下载按 404 |

`FileAdminTest` 需要真实 MySQL + Redis(与其他管理端测试同一套夹具),基础设施不可用时整体跳过。
本地存储的单测不依赖数据库与网络,`mvn -pl shi-framework test` 即可运行。

## 9. 扩展对象存储

1. 实现 `FileStorage`(例如 `S3FileStorage`):`type()` 返回 `s3`,key 直接作为对象名使用;
2. 声明 Bean(或者提供自动配置)。`ShiStorageAutoConfiguration` 的本地实现带 `@ConditionalOnMissingBean`,不会冲突;
3. 设置 `shi.storage.type=s3`,把 `max-file-size` 与扩展名白名单保持不变 —— 校验在业务层,与存储实现无关;
4. 元数据里的 `storage_type` 已经记录了每条文件由哪种存储写入,迁移历史文件时可以按类型分批搬运。

已知边界(1.0 的取舍):

- **隔离粒度是租户,不是部门**:文件挂在租户下,拥有 `system:file:list` 的人能看到本租户全部文件。若某个业务需要"部门内可见",在 `sys_file` 增加 `dept_id` 并接入现有数据权限拦截器即可,不要在业务表里再复制一套文件元数据;
- 不做秒传/去重:相同内容重复上传会各存一份,避免"删除一个引用把另一个的文件删掉"的引用计数复杂度;`sha256` 已足够支撑日后按需加去重;
- 不做租户配额与保留期:配额需要按租户聚合统计与后台清理任务,属于后续增量;
- 不做病毒扫描:本地实现只做类型与大小校验,需要时在 `FileStorage.write` 之前加扫描实现(ClamAV 等)。
