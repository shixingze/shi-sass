/**
 * 插件接入:让业务插件以 jar 的形式插进框架,不改核心源码。
 *
 * <p>插件的三件事都由这里兜住:
 * <ul>
 *   <li><b>Bean 装配</b>——插件自带 {@code @AutoConfiguration} + {@code @ComponentScan} + {@code @MapperScan},
 *       通过 {@code META-INF/spring/...AutoConfiguration.imports} 被发现,主应用一条扫描配置都不用改;</li>
 *   <li><b>菜单与权限点</b>——{@link com.shi.saas.framework.plugin.PluginMenuContributor} 声明,
 *       核心幂等落库,插件自己不去写 {@code sys_} 表;</li>
 *   <li><b>数据库迁移</b>——插件脚本放 {@code classpath:db/migration-ext},与核心共用扩展历史表,
 *       但被 {@code ExtMigrationLinter} 禁止触碰核心表。</li>
 * </ul>
 *
 * <p>插件不参与核心的二进制兼容承诺:{@code api} / {@code spi} / {@code framework.plugin} 是契约,其余内部实现随时可变。
 */
package com.shi.saas.framework.plugin;
