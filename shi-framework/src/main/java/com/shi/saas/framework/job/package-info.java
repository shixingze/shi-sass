/**
 * 定时任务:分布式锁、处理器注册表与执行日志。
 *
 * <p>任务定义与执行记录存库,调度由 ShedLock 保证同一时刻只有一个节点执行(多节点部署不会重复跑)。
 * {@code JobHandler} 是业务处理器接口:放在 {@code system.jobs} 包下的 {@code @Component} 会自动出现在
 * 管理界面的处理器下拉框里,界面只引用名字,不依赖类名。
 * 支持手动触发、补跑与执行明细查询。
 *
 * <p>依赖方向:依赖 tenant(在租户上下文下执行任务)与 web(链路 ID 写入执行日志);不被其他 framework 包依赖。
 */
package com.shi.saas.framework.job;
