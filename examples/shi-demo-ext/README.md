# shi-demo-ext:扩展项目示例

这个项目的唯一职责是**证明"依赖而非 fork"真的可行**——它不复制核心的任何源码,只依赖
`shi-spring-boot-starter`,却拿到了完整的认证、会话、租户隔离、迁移体系,并且能用自己的扩展点改变行为。
CI 里它随核心一起构建、一起跑测试;核心升级时如果破坏了契约,这里会先炸。

## 里面有什么

| 文件 | 说明 |
|---|---|
| `DemoExtApplication` | 包名 `com.shi.demo.ext`,与核心完全不同;没有 `@ComponentScan("com.shi.saas")` |
| `entity/DemoNote` + `mapper/DemoNoteMapper` | 自己的业务表,继承 `TenantBaseEntity`,自动租户隔离 |
| `db/migration-ext/V1.0.0.001__create_demo_note.sql` | 扩展迁移,独立历史表 `flyway_schema_history_ext` |
| `ext/DemoTenantInitializer` | 扩展点 `TenantInitializer`:新租户开通时建一条示例数据 |
| `ext/DemoAuditEnricher` | 扩展点 `AuditEnricher`:给审计记录补上下文 |
| `ext/DemoTenantCreatedListener` | 领域事件:`TenantCreatedEvent` 在事务提交后触发 |
| `ext/DemoHelloHandler` | 定时任务处理器 `JobHandler`:在「定时任务」页新建任务时选 `demo.hello` |
| `test/.../DemoExtDbTest` | 4+1 项断言,见下 |
| `test/resources/db/bad-ext/` | 故意违规的迁移脚本,用来验证"扩展脚本动 `sys_` 表会在启动时被拒" |

## 测试断言了什么

1. 核心迁移 `001`–`017` 与扩展迁移各写各的历史表,互不干扰;
2. 扩展表被纳入租户隔离检查(`TenantSchemaLint` / `TenantIsolationVerifier`),租户 1 看不到租户 2 的数据;
3. **不写任何安全配置**,就拿到了 `PasswordEncoder`、初始管理员、`/api/**` 的鉴权;
4. 扩展迁移如果改了 `sys_` 表,应用启动直接失败并指出违规表名;
5. 扩展点靠"声明为 Bean"生效,并在租户上下文里能正常写自己的表。

## 怎么跑

需要真实的 MySQL 与 Redis(与核心测试用同一套环境变量):

```bash
export SHI_IT_MYSQL_ADMIN_URL='jdbc:mysql://127.0.0.1:3306/'
export SHI_IT_MYSQL_ADMIN_USER=root
export SHI_IT_MYSQL_ADMIN_PASSWORD='<你的口令>'
export SHI_IT_REDIS_HOST=127.0.0.1
export SHI_IT_REDIS_PORT=6379

mvn -pl examples/shi-demo-ext -am test
```

没有可用的库时会跳过(测试里用 `assumeAvailable()` 判断),不会假绿。

## 复制成自己的项目

1. 拷 `pom.xml` 与 `src/main/java` 结构,改 `groupId` / 包名 / `application.yml` 里的库名;
2. 保留 `db/migration-ext` 目录与 `shi.flyway.ext.enabled=true`(starter 已给默认值);
3. 把 `ext/` 下的示例换掉,按需实现 `docs/15-extension-guide.md` 里的扩展点;
4. 不需要的扩展点直接删掉对应类即可,核心不会因为缺少实现而报错。
