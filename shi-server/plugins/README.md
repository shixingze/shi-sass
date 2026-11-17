# plugins/ 业务插件投放目录

这里放**业务插件 jar**,不放核心 jar。

启动时用 `-Dloader.path=plugins` 把本目录追加进 classpath,`PropertiesLauncher` 会发现其中每个 jar 的
`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`,插件随之装配:

```
java -Dloader.path=plugins -jar shi-server-1.0.0.jar
```

- **装插件**:把 `shi-plugin-xxx-<version>.jar` 拷进来,重启应用;
- **卸插件**:删掉 jar,重启应用(插件已写入的菜单与业务数据不会自动清理,按需在「菜单管理」里停用);
- **只支持平铺 jar**:插件必须是普通 jar(不是可执行 fat jar),它依赖的核心能力由主应用提供;
- **不要重名**:目录里同名 jar 会被后者覆盖,升级时先删旧的再拷新的。

示例插件见 `examples/shi-plugin-demo`,README 里有一条从零到"页面能用"的完整命令。
