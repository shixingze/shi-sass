# shi-plugin-workflow

> 一个可独立构建、丢进 `plugins/` 就生效的工作流插件:自研轻量引擎 + JSON 流程契约 + Vue3 可视化设计器 + 业务绑定层。
> 不依赖 Flowable / Camunda / Activiti。

## 为什么这样设计

需求里有三条硬约束,这个插件就是围绕它们长的:

| 诉求 | 设计回答 |
| --- | --- |
| **高效、专业、基础功能齐、扩展性强** | 引擎只做 token 推进,状态全部落表(可审计、可恢复);节点类型走 `NodeHandler` SPI,条件走 SpEL,业务动作走 `BizActionHandler` SPI |
| **JSON 流程契约 + 可视化设计器,能嵌到别的项目** | 契约是"节点表 + 边表"的纯 JSON,坐标就在节点上;前端设计器不依赖任何图编辑库,只吃这份 JSON,导出即可带走 |
| **国内习惯:流程与业务绑定,业务模块也能处理流程** | 业务表**不含**任何流程字段;绑定关系独立存 `plugin_wf_binding`;业务只依赖 `WorkflowFacade`:**起流程 `start`、办任务 `complete`、撤回 `withdraw`、按业务找实例 `findInstanceId`**,另有 `instanceStatus` / `todoOfCurrentUser` 两个只读辅助。 |

一句话:流程是业务的**编排层**,不是业务的**宿主**。业务表和流程表互不写对方的字段;引擎通过节点上的 `bizActions` 回调业务,回调里也不出现任何引擎内部类。

## 目录结构

```
plugins/shi-plugin-workflow
├── pom.xml                        # 依赖 shi-spring-boot-starter(provided),可独立 package
└── src/main
    ├── java/com/shi/plugin/workflow
    │   ├── WorkflowPluginAutoConfiguration.java   # 唯一入口:@AutoConfiguration + @ComponentScan + @MapperScan
    │   ├── contract/     # 流程契约:FlowDefinition / FlowNode / FlowEdge / FlowParser / FlowValidator
    │   ├── engine/       # 自研引擎:WorkflowEngine、ExpressionEvaluator、AssigneeResolver、BizActionDispatcher、NodeHandler
    │   ├── spi/          # BizActionHandler(业务回调 SPI)
    │   ├── api/          # WorkflowFacade / StartCommand / WorkflowTask(业务侧唯一入口)
    │   ├── service/      # DefinitionService / InstanceService / TaskService
    │   ├── controller/   # /api/v1/plugin/workflow/**
    │   ├── entity|mapper|dto|convert
    │   ├── demo/         # 请假审批示例:DefaultFlows、LeaveBizHandler、LeaveService
    │   └── plugin/       # WorkflowPluginMenus(菜单与权限点)
    └── resources
        ├── META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
        └── db/migration-ext/V902.0.0.001__create_plugin_workflow_tables.sql
```

前端不在插件 jar 里,而是按宿主约定放在 `web/src/views/plugin-workflow/`:

```
web/src/views/plugin-workflow
├── flow.ts                    # 契约的前端镜像:类型、尺寸、校验、模板
├── components/FlowViewer.vue  # 只读流程图(详情页/业务面板共用,带进度着色)
├── components/TaskPanel.vue   # ★ 给业务页面嵌的审批面板(按 bizType + bizId 拉流程)
├── definition/index.vue       # 流程定义列表
├── designer/index.vue         # 可视化设计器
├── instance/index.vue         # 流程实例 + 只读详情
├── todo/index.vue             # 待办中心
└── leave/index.vue            # 请假申请(业务绑定示例)
```

菜单的 `component` 就是上面这些相对路径,宿主 `router/components.ts` 的 `import.meta.glob` 会自动收集,**不用改路由表**。

## 流程契约(JSON)

```json
{
  "schemaVersion": "1.0",
  "key": "leave_approval",
  "name": "请假审批",
  "description": "部门主管审批;超过 3 天再走人事备案",
  "nodes": [
    { "id": "start", "type": "start", "name": "发起", "x": 80, "y": 170, "props": {} },
    { "id": "manager", "type": "userTask", "name": "部门主管审批", "x": 230, "y": 170,
      "props": { "assignee": "role:manager", "formKey": "leave_form", "dueInHours": 24,
                 "bizActions": { "onEnter": "leaveBizHandler#handle" } } },
    { "id": "gw_days", "type": "exclusiveGateway", "name": "天数判断", "x": 450, "y": 170, "props": {} },
    { "id": "hr", "type": "userTask", "name": "人事备案", "x": 600, "y": 80,
      "props": { "assignee": "role:hr", "dueInHours": 48 } },
    { "id": "end", "type": "end", "name": "结束", "x": 790, "y": 170,
      "props": { "bizActions": { "onEnter": "leaveBizHandler#handle" } } }
  ],
  "edges": [
    { "id": "e1", "source": "start", "target": "manager", "name": "", "props": {} },
    { "id": "e3", "source": "gw_days", "target": "hr", "name": "超过 3 天", "props": { "condition": "vars.days > 3" } },
    { "id": "e4", "source": "gw_days", "target": "end", "name": "3 天以内", "props": { "isDefault": true } }
  ],
  "variables": [
    { "key": "title", "name": "事由", "type": "string", "required": true },
    { "key": "days", "name": "请假天数", "type": "number", "required": true }
  ],
  "extensions": {}
}
```

设计要点:

- **节点表 + 边表**,不是嵌套树。树改一条边要动整棵子树,边表就是数据库/图算法的天然结构。
- **`type` 与 `props` 分离**。`type` 是引擎认识的行为,`props` 是该行为的参数;新增节点类型不用改契约结构。
- **`x` / `y` 写在节点上**。位置是流程的一部分:导出的 JSON 换个渲染器也能还原同一张图。
- **`extensions` 是逃生舱**,`schemaVersion` 是升级锚点。任何私有需求放 `extensions`,不动主干字段。
- **`variables` 是给发起表单和条件表达式看的说明书**,不参与执行。

### 内置节点

| type | 行为 | 关键 props |
| --- | --- | --- |
| `start` | 流程入口,必须唯一 | — |
| `end` | 终点,进入后流程完成 | `bizActions.onEnter` |
| `userTask` | 生成待办,等人办理 | `assignee`、`formKey`、`dueInHours`、`bizActions` |
| `serviceTask` | 同步调用 `bean#method` | `action` |
| `exclusiveGateway` | 按条件选**一条**出边,`isDefault` 兜底 | 边上的 `condition` |
| `parallelGateway` | 分叉发多个 token;**汇聚时等齐才合并** | — |

`assignee` 取值:`starter`(发起人)、`all`(候选人池)、`user:1001`、`role:manager`、`dept:12`、`expression:...`。

## 引擎语义

- **状态机**:实例 `RUNNING / COMPLETED / REJECTED / WITHDRAWN / TERMINATED`;token `ACTIVE / WAITING / COMPLETED / CANCELLED`;任务 `PENDING / COMPLETED / REJECTED / CANCELLED`。
- **推进**:进入节点 → 执行节点行为 → 沿出边发 token;并行网关汇聚点检查"该来的 token 是否到齐",到齐才继续。
- **驳回**:当前任务置 `REJECTED`,token 取消,实例 `REJECTED`,已产生的待办全部取消——不做"退回上一节点"的隐式重跑(需要退回就用显式网关画回去)。
- **撤回**:有撤回权限的人可撤回 `RUNNING` 实例;同样取消 token 与待办,并触发 `onWithdraw` 回调。需要"仅发起人可撤回"时,在 `InstanceService.withdraw` 前加一条 `starterId` 判定即可(默认按权限点控制,便于管理员介入)。
- **条件表达式**:SpEL + `SimpleEvaluationContext`,只读属性访问与比较。**刻意不支持 `T(...)` 类型引用**,避免"一条流程配置变成远程代码执行"。`vars.days > 3` 与 `days > 3` 等价。
- **一致性**:引擎内部状态更新走 `LambdaUpdateWrapper`(同一事务里多次 `updateById` 会撞乐观锁),任务完成用 `updateById` 并校验影响行数;业务与流程在同一事务,失败一起回滚。
- **留痕**:每次流转写 `plugin_wf_operation`(只追加,不改不删),详情页的流转记录就来自它。

## 业务绑定怎么用

### 1. 业务服务里发起(同一个事务)

```java
@Service
public class LeaveService {
    private final WorkflowFacade workflow;

    public WfDemoLeave create(LeaveCreateReq req) {
        WfDemoLeave leave = saveLeave(req);            // 业务表:没有 defKey / instanceId 字段
        Map<String, Object> vars = Map.of("title", leave.getTitle(), "days", leave.getDays());
        workflow.start(new StartCommand(
                "leave_approval",                       // 已发布的流程 key
                "LEAVE-" + leave.getId(),               // 业务单号
                "leave",                                // bizType
                String.valueOf(leave.getId()),          // bizId
                vars));
        return leave;
    }
}
```

绑定关系落在 `plugin_wf_binding(tenant_id, biz_type, biz_id, instance_id)`,唯一键保证"一单一条流程"。
业务模块想知道流程走到哪,只调 `workflow.findInstanceId(bizType, bizId)` / `instanceStatus(instanceId)`。

### 2. 流程回调业务(单向权威)

```java
@Component("leaveBizHandler")
public class LeaveBizHandler implements BizActionHandler {
    @Override
    public void handle(BizActionContext context) {
        // context 里只有 instanceId/bizType/bizId/variables/action...
        // 业务代码不需要认识引擎的任何内部类
        if ("onEnter".equals(context.action()) && "end".equals(context.nodeId())) {
            markApproved(context.bizId());
        }
        if ("onReject".equals(context.action())) {
            markRejected(context.bizId());
        }
    }
}
```

节点上写 `"bizActions": { "onEnter": "leaveBizHandler#handle", "onReject": "leaveBizHandler#handle" }`。
`BizActionDispatcher` 支持 `beanName#method`(反射调用,带参数类型匹配),也支持只写 bean 名(取 `handle`)。回调抛异常 → 整个事务回滚,不会出现"流程走了、业务没改"。

### 3. 业务页面里直接办理

```vue
<TaskPanel biz-type="leave" :biz-id="current.id" @changed="reload" />
```

这个组件按 `bizType + bizId` 反查实例,渲染流程图、当前待办、流转记录,并直接调 `/tasks/{id}/complete` 通过/驳回。
**业务页面不需要跳去"流程中心"**——待办中心只是没有业务页面时的兜底入口。

## 扩展点

| 扩展点 | 怎么做 | 适用 |
| --- | --- | --- |
| 新节点类型 | 实现 `NodeHandler`(`type()` + `execute(NodeContext)`),注册为 Bean | 会签、抄送、定时等待、调用外部系统 |
| 业务动作 | 实现 `BizActionHandler` 或在 `serviceTask` 写 `bean#method` | 状态回写、发消息、归档 |
| 私有字段 | 放节点的 `extensions`,不要塞 `props` | 表单联动、UI 提示、埋点 |
| 契约升级 | 提升 `schemaVersion`,在解析层做兼容 | 多版本共存 |
| 办理人解析 | 现有 `AssigneeResolver` 支持 starter/all/user/role/dept/expression,新增规则在 `ResolveAssignee` 处扩 | 上级主管、按组织架构找人 |

## 嵌到别的项目里

按需要的层次取,不用整体搬:

1. **只要契约 + 设计器**:拿走 `contract` 包 + `web/src/views/plugin-workflow/{flow.ts,designer}`。契约是纯 JSON,任何引擎(包括 Flowable 的适配层)都能消费;设计器只产出 JSON,不发请求。
2. **只要引擎**:`contract` + `engine` + 8 张表,自己接 Controller;`WorkflowFacade` 可以删掉直接调 `WorkflowEngine`。
3. **整套(推荐)**:按本仓库的插件约定投放——jar 进 `plugins/`,`V902` 迁移进 `migration-ext`,菜单由 `PluginMenuContributor` 声明,前端页面按路径放好即可,宿主零改代码。

> 注意:插件 jar 里 `shi-spring-boot-starter` 是 `provided`,不打进 jar;数据库表全部带 `tenant_id` 并继承 `TenantBaseEntity`,不写任何 `sys_` 表(`ExtMigrationLinter` 会在启动时拦。

## 构建与验证

```bash
# 后端编译
mvn -pl plugins/shi-plugin-workflow -DskipTests compile
# 打包(jar 在 target/)
mvn -pl plugins/shi-plugin-workflow -DskipTests package
# 单元测试(不需要数据库)
mvn -pl plugins/shi-plugin-workflow -Dtest=PluginArchitectureTest,FlowContractTest test
# 前端类型检查 + 构建
cd web && npm run typecheck && npm run build
```

已通过的检查:

- `mvn -pl plugins/shi-plugin-workflow -am test -Dtest=PluginArchitectureTest,FlowContractTest` → 10 个用例全绿(契约解析、校验、SpEL 沙箱、5 条架构规则)。
- `npm run typecheck`、`npm run build` 通过。

`DemoPluginDbTest` 那类集成测试需要 MySQL + Redis,本插件没有内置;接真库时按 `docs/06-插件开发与投放.md` 的测试约定补。

### 在 IDEA 里让宿主加载这个插件

`-Dloader.path` 只对**打包后的** `shi-server-1.0.0.jar` 生效(它的 layout 是 `ZIP`,启动器是 PropertiesLauncher)。
IDEA 里"Spring Boot / Application"运行配置走的是模块 classpath(`-cp shi-server`),在「虚拟机选项」里填 `-Dloader.path=plugins` **不会生效**。

- **方式一(推荐,与生产一致)**:新建 `JAR Application` 运行配置
  - JAR path:`D:\Work\SHI\shi-server\target\shi-server-1.0.0.jar`
  - Working directory:`D:\Work\SHI\shi-server`(相对路径 `plugins` 以它为基准)
  - VM options:`-Dloader.path=plugins`(或绝对路径 `-Dloader.path=D:\Work\SHI\shi-server\plugins`)
- **方式二(继续用现在的"构建并运行")**:Project Structure → Modules → `shi-server` → Dependencies → `+` → JARs or directories,选中 `D:\Work\SHI\shi-server\plugins` 目录;之后不需要任何 VM 参数,插件 jar 会直接在 classpath 上。

两种方式都要求 `shi-server\plugins\shi-plugin-workflow-1.0.0.jar` 存在;首次启动会执行 `V902` 迁移并落菜单。

## 已知边界(故意没做)

- **没有**会签/加签/转办/委托/抄送/催办:这些是"人"的协作语义,交给 `NodeHandler` + 业务侧实现,引擎不预设。
- **没有**定时器、边界事件、子流程、补偿:契约里没有"时间"这个一等公民,加进来会把轻量引擎变成 BPM 套件。
- **驳回不做隐式回退**:退回是显式网关的事,避免"到底退到哪"的歧义。
- **未做性能压测**:单实例推进是数据库事务级,量级评估请以真实库为准;任务表已按 `instance_id`、`assignee_id` 建索引。
- **前端设计器不做多人协同**:JSON 即状态,协同需要版本锁,超出示例插件范围。
