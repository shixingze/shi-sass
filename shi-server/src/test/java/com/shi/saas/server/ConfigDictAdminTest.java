package com.shi.saas.server;

import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.service.ConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 参数配置(租户级、敏感值脱敏)与字典(全局数据、仅平台租户可改)。 */
class ConfigDictAdminTest extends AdminTestBase {

    private static final String CONFIGS = "/api/v1/system/configs";
    private static final String TYPES = "/api/v1/system/dict-types";
    private static final String DATA = "/api/v1/system/dict-data";

    @Autowired
    ConfigService configService;

    // ------------------------------------------------------------------ 参数

    @Test
    void sensitiveValuesAreNeverReturnedAndAMaskedUpdateKeepsTheRealValue() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response created = bossHttp.post(CONFIGS, body("configKey", "smtp.password", "configValue", "S3cret-Value",
                "name", "SMTP 密码", "sensitive", 1));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        assertThat(created.json().path("data").path("configValue").asText()).isEqualTo("******");
        long id = idOf(created, "data.id");

        TestHttp.Response list = bossHttp.get(CONFIGS + "?keyword=smtp");
        TestHttp.Response one = bossHttp.get(CONFIGS + "/" + id);
        assertThat(list.body() + one.body() + created.body()).as("任何响应都不能含明文").doesNotContain("S3cret-Value");
        assertThat(one.json().path("data").path("configValue").asText()).isEqualTo("******");
        String stored = (String) row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value");
        assertThat(stored).as("敏感参数加密存储,库里没有明文").startsWith("enc:v1:t1:").doesNotContain("S3cret-Value");

        // 前端回显占位符再提交:保持原值,只改其他字段
        TestHttp.Response keep = bossHttp.put(CONFIGS + "/" + id, body("configValue", "******", "name", "SMTP 密码(新)"));
        assertThat(keep.status()).isEqualTo(200);
        assertThat(row("SELECT config_value, name FROM sys_config WHERE id = ?", id))
                .as("占位符表示保持原值:密文原封不动").containsEntry("config_value", stored).containsEntry("name", "SMTP 密码(新)");

        assertThat(bossHttp.put(CONFIGS + "/" + id, body("configValue", "N3w-Value")).status()).isEqualTo(200);
        assertThat((String) row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value"))
                .startsWith("enc:v1:t1:").isNotEqualTo(stored).doesNotContain("N3w-Value");

        // 取消敏感标记等于绕过脱敏读出明文,不允许
        assertThat(bossHttp.put(CONFIGS + "/" + id, body("sensitive", 0)).status()).isEqualTo(403);
        assertThat(count("SELECT `sensitive` FROM sys_config WHERE id = ?", id)).isEqualTo(1);

        // 服务内部读取拿到真实值(其他业务代码使用)
        String internal = TenantContext.runAs(1L, () -> configService.getValue("smtp.password").orElseThrow());
        assertThat(internal).isEqualTo("N3w-Value");
    }

    @Test
    void plainValuesAreReturnedKeysAreUniquePerTenantAndTenantsCannotSeeEachOthersConfigs() {
        TestHttp bossHttp = platform("boss");
        TestHttp t10 = loginAs("t10", "t10admin");
        TestHttp.Response created = bossHttp.post(CONFIGS, body("configKey", "site.title", "configValue", "Hello", "name", "站点标题"));
        assertThat(created.json().path("data").path("configValue").asText()).isEqualTo("Hello");
        long id = idOf(created, "data.id");

        assertThat(bossHttp.post(CONFIGS, body("configKey", "site.title", "configValue", "x", "name", "x")).status()).isEqualTo(409);
        assertThat(bossHttp.post(CONFIGS, body("configKey", "1bad", "configValue", "x", "name", "x")).status()).isEqualTo(400);
        assertThat(t10.post(CONFIGS, body("configKey", "site.title", "configValue", "T10", "name", "站点标题")).status())
                .as("不同租户可以有同名的键").isEqualTo(200);

        assertThat(t10.get(CONFIGS + "/" + id).status()).isEqualTo(404);
        assertThat(t10.put(CONFIGS + "/" + id, body("configValue", "hijack")).status()).isEqualTo(404);
        assertThat(t10.delete(CONFIGS + "/" + id).status()).isEqualTo(404);
        assertThat(texts(t10.get(CONFIGS + "?size=200"), "data.records", "configValue")).doesNotContain("Hello");
        assertThat(row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value")).isEqualTo("Hello");

        assertThat(bossHttp.delete(CONFIGS + "/" + id).status()).isEqualTo(200);
        assertThat(bossHttp.post(CONFIGS, body("configKey", "site.title", "configValue", "again", "name", "站点标题")).status())
                .as("逻辑删除后可以重建").isEqualTo(200);
    }

    @Test
    void configListIsPaged() {
        TestHttp bossHttp = platform("boss");
        for (int i = 1; i <= 3; i++) {
            assertThat(bossHttp.post(CONFIGS, body("configKey", "pg.cfg." + i, "configValue", "v", "name", "分页" + i)).status()).isEqualTo(200);
        }
        TestHttp.Response page = bossHttp.get(CONFIGS + "?keyword=pg.cfg&size=2&page=2");
        assertThat(page.json().path("data").path("total").asInt()).isEqualTo(3);
        assertThat(page.json().path("data").path("records")).hasSize(1);
    }

    // ------------------------------------------------------------------ 字典

    @Test
    void platformManagesDictionariesAndOptionsOnlyListEnabledItemsInOrder() {
        TestHttp bossHttp = platform("boss");
        assertThat(bossHttp.post(TYPES, body("type", "test_color", "name", "测试颜色")).status()).isEqualTo(200);
        assertThat(bossHttp.post(TYPES, body("type", "test_color", "name", "重复")).status()).isEqualTo(409);
        assertThat(bossHttp.post(TYPES, body("type", "Bad-Code", "name", "x")).status()).isEqualTo(400);
        assertThat(bossHttp.post(DATA, body("dictType", "no_such_type", "label", "x", "value", "1")).status())
                .as("字典类型必须存在").isEqualTo(400);

        long red = idOf(bossHttp.post(DATA, body("dictType", "test_color", "label", "红", "value", "1", "sort", 2)), "data.id");
        idOf(bossHttp.post(DATA, body("dictType", "test_color", "label", "绿", "value", "2", "sort", 1)), "data.id");
        long gray = idOf(bossHttp.post(DATA, body("dictType", "test_color", "label", "灰", "value", "3", "sort", 3)), "data.id");
        assertThat(bossHttp.post(DATA, body("dictType", "test_color", "label", "重复值", "value", "1")).status()).isEqualTo(409);

        assertThat(texts(bossHttp.get(DATA + "/options?dictType=test_color"), "data", "label")).containsExactly("绿", "红", "灰");
        assertThat(bossHttp.put(DATA + "/" + gray, body("status", 1)).status()).isEqualTo(200);
        assertThat(texts(bossHttp.get(DATA + "/options?dictType=test_color"), "data", "label")).containsExactly("绿", "红");
        assertThat(texts(bossHttp.get(DATA + "?dictType=test_color"), "data", "label")).as("管理列表包含停用项").hasSize(3);

        // 字典值不可修改(业务数据里存的是值)
        assertThat(bossHttp.put(DATA + "/" + red, body("label", "大红", "value", "99")).status()).isEqualTo(200);
        assertThat(row("SELECT label, `value` FROM sys_dict_data WHERE id = ?", red))
                .containsEntry("label", "大红").containsEntry("value", "1");

        long typeId = jdbc.queryForObject("SELECT id FROM sys_dict_type WHERE `type` = 'test_color'", Long.class);
        assertThat(bossHttp.put(TYPES + "/" + typeId, body("type", "renamed", "name", "新名称")).status()).isEqualTo(200);
        assertThat(row("SELECT `type`, name FROM sys_dict_type WHERE id = ?", typeId))
                .containsEntry("type", "test_color").containsEntry("name", "新名称");

        assertThat(bossHttp.delete(TYPES + "/" + typeId).status()).as("还有数据时不能删类型").isEqualTo(409);
        for (Long id : jdbc.queryForList("SELECT id FROM sys_dict_data WHERE dict_type = 'test_color'", Long.class)) {
            assertThat(bossHttp.delete(DATA + "/" + id).status()).isEqualTo(200);
        }
        assertThat(bossHttp.delete(TYPES + "/" + typeId).status()).isEqualTo(200);
        assertThat(bossHttp.get(DATA + "/options").status()).as("缺少必填参数").isEqualTo(400);
    }

    @Test
    void tenantsCanReadGlobalDictionariesButCannotChangeThem() {
        TestHttp t10 = loginAs("t10", "t10admin");      // 套餐里有字典的增删改权限,但不是平台租户

        assertThat(texts(t10.get(TYPES + "?size=200"), "data.records", "type")).contains("sys_common_status");
        assertThat(t10.get(DATA + "?dictType=sys_common_status").status()).isEqualTo(200);
        assertThat(texts(t10.get(DATA + "/options?dictType=sys_common_status"), "data", "label")).containsExactly("启用", "停用");

        TestHttp.Response create = t10.post(TYPES, body("type", "tenant_sneaky", "name", "x"));
        assertThat(create.status()).isEqualTo(403);
        assertThat(create.json().path("message").asText()).contains("平台");
        assertThat(t10.put(TYPES + "/1", body("name", "hijack")).status()).isEqualTo(403);
        assertThat(t10.delete(TYPES + "/1").status()).isEqualTo(403);
        assertThat(t10.post(DATA, body("dictType", "sys_common_status", "label", "x", "value", "9")).status()).isEqualTo(403);
        assertThat(t10.put(DATA + "/1", body("label", "hijack")).status()).isEqualTo(403);
        assertThat(t10.delete(DATA + "/1").status()).isEqualTo(403);

        assertThat(count("SELECT COUNT(*) FROM sys_dict_type WHERE `type` = 'tenant_sneaky'")).isZero();
        assertThat(row("SELECT name FROM sys_dict_type WHERE id = 1").get("name")).isEqualTo("通用状态");
        assertThat(row("SELECT label FROM sys_dict_data WHERE id = 1").get("label")).isEqualTo("启用");
        assertThat(List.of(count("SELECT COUNT(*) FROM sys_dict_data WHERE dict_type = 'sys_common_status'"))).containsExactly(2);
    }
}
