package com.shi.saas.framework.plugin;

import java.util.regex.Pattern;

/**
 * 插件声明的一条菜单或权限点。插件把界面入口与权限点写成声明式数据,由核心统一落库,
 * 插件自己<b>不直接写 {@code sys_menu}</b>(扩展迁移里操作 {@code sys_} 表会在启动时被拒绝)。
 *
 * <p>规则:
 * <ul>
 *   <li>{@code id} 由插件从自己的 id 段里分配(约定见 {@code docs/16-plugin-development.md}),必须稳定:
 *       核心按 id 做幂等 upsert,同一个 id 重复注册只会更新定义,不会产生重复菜单;</li>
 *   <li>{@code type=MENU} 必须同时给 {@code permission}、{@code path}、{@code component},
 *       其中 {@code path} 以 {@code /} 开头,{@code component} 是前端 {@code src/views/} 下的相对路径;</li>
 *   <li>{@code type=BUTTON} 必须给 {@code permission}:这是接口 {@code @PreAuthorize} 用的权限标识;</li>
 *   <li>{@code type=DIRECTORY} 只做分组,不需要权限与组件。</li>
 * </ul>
 *
 * <p>用静态工厂方法构造,比手写构造器可读:
 * <pre>{@code
 * PluginMenu.directory(9100, 0, "示例插件", "/plugin-demo", "appstore", 90)
 * PluginMenu.menu(9101, 9100, "示例业务", "plugin:demo:gadget:list",
 *         "/plugin-demo/gadget", "plugin-demo/gadget/index", "experiment", 1)
 * PluginMenu.button(9102, 9101, "新增", "plugin:demo:gadget:create", 1)
 * }</pre>
 *
 * @param id         菜单 id(插件 id 段内唯一)
 * @param parentId   父菜单 id,0 表示根
 * @param name       展示名称
 * @param type       类型
 * @param permission 权限标识,按钮与菜单必填
 * @param path       前端路由路径,菜单必填
 * @param component  前端组件路径(相对 {@code src/views/}),菜单必填
 * @param icon       图标名
 * @param sort       同级排序
 */
public record PluginMenu(
        long id,
        long parentId,
        String name,
        Type type,
        String permission,
        String path,
        String component,
        String icon,
        int sort) {

    private static final Pattern PATH = Pattern.compile("^/[A-Za-z0-9/_-]*$");
    private static final Pattern PERMISSION = Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){2,3}$");

    /** 菜单类型,code 与 {@code sys_menu.type} 一一对应。 */
    public enum Type {
        /** 目录:只做分组,不落路由。 */
        DIRECTORY(1),
        /** 菜单:侧栏可见、有路由、有权限点。 */
        MENU(2),
        /** 按钮:不进侧栏,只作为权限点存在。 */
        BUTTON(3);

        private final int code;

        Type(int code) {
            this.code = code;
        }

        public int code() {
            return code;
        }
    }

    public PluginMenu {
        if (id <= 0) {
            throw new IllegalArgumentException("插件菜单 id 必须大于 0:" + id);
        }
        if (parentId < 0) {
            throw new IllegalArgumentException("插件菜单 parentId 不能为负:" + parentId);
        }
        if (parentId == id) {
            throw new IllegalArgumentException("插件菜单不能以自己为父节点:" + id);
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("插件菜单 name 不能为空:" + id);
        }
        if (permission != null && !PERMISSION.matcher(permission).matches()) {
            throw new IllegalArgumentException("权限标识必须形如 module:resource:action,实际为:" + permission);
        }
        if (type == Type.MENU) {
            if (permission == null) {
                throw new IllegalArgumentException("菜单必须声明权限标识:" + id);
            }
            if (path == null || !PATH.matcher(path).matches()) {
                throw new IllegalArgumentException("菜单 path 必须以 / 开头且只含字母数字与 /_- :" + path);
            }
            if (component == null || component.isBlank()) {
                throw new IllegalArgumentException("菜单必须声明前端组件路径:" + id);
            }
        }
        if (type == Type.BUTTON && permission == null) {
            throw new IllegalArgumentException("按钮必须声明权限标识:" + id);
        }
        if (type == Type.DIRECTORY && permission != null) {
            throw new IllegalArgumentException("目录不承载权限点,请把权限放到菜单或按钮上:" + id);
        }
    }

    /** 目录节点。 */
    public static PluginMenu directory(long id, long parentId, String name, String path, String icon, int sort) {
        return new PluginMenu(id, parentId, name, Type.DIRECTORY, null, path, null, icon, sort);
    }

    /** 侧栏菜单节点(带路由与权限点)。 */
    public static PluginMenu menu(long id, long parentId, String name, String permission,
                                  String path, String component, String icon, int sort) {
        return new PluginMenu(id, parentId, name, Type.MENU, permission, path, component, icon, sort);
    }

    /** 按钮权限点。 */
    public static PluginMenu button(long id, long parentId, String name, String permission, int sort) {
        return new PluginMenu(id, parentId, name, Type.BUTTON, permission, null, null, null, sort);
    }
}
