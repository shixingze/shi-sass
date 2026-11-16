package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文件管理:上传(类型/大小校验)、列表、下载与预览的响应头、重命名、删除、权限与租户隔离。
 * 存储根目录指向 target/test-files,不污染工作区。
 */
class FileAdminTest extends AdminTestBase {

    private static final String FILES = "/api/v1/system/files";
    /** 合法 PNG 文件头 + 少量像素数据(只校验魔数,不解析图片)。 */
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52};

    @DynamicPropertySource
    static void storageRoot(DynamicPropertyRegistry registry) {
        registry.add("shi.storage.local.root", () -> Path.of("target", "test-files").toAbsolutePath().toString());
    }

    @Test
    void uploadListPreviewDownloadRenameAndDelete() {
        TestHttp boss = platform("boss");
        String marker = "file-" + System.nanoTime();

        TestHttp.Response uploaded = boss.upload(FILES, Map.of("bizType", marker), "report.png", "image/png", PNG);
        assertThat(uploaded.status()).as(uploaded.body()).isEqualTo(200);
        JsonNode data = uploaded.json().path("data");
        String id = data.path("id").asText();
        assertThat(data.path("name").asText()).isEqualTo("report.png");
        assertThat(data.path("extension").asText()).isEqualTo("png");
        assertThat(data.path("contentType").asText()).isEqualTo("image/png");
        assertThat(data.path("sizeBytes").asText()).as("大小以字符串返回(后端 Long 序列化)").isEqualTo(String.valueOf(PNG.length));
        assertThat(data.path("sha256").asText()).hasSize(64);
        assertThat(data.path("storageType").asText()).isEqualTo("local");
        assertThat(data.path("bizType").asText()).isEqualTo(marker);

        TestHttp.Response page = boss.get(FILES + "?bizType=" + marker);
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        assertThat(texts(page, "data.records", "id")).contains(id);

        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'file' AND biz_id = ? AND op_type = 1", id))
                .as("上传写审计").isEqualTo(1);

        TestHttp.Response download = boss.get(FILES + "/" + id + "/content");
        assertThat(download.status()).as(download.body()).isEqualTo(200);
        assertThat(download.header("content-type").orElse("")).startsWith("image/png");
        assertThat(download.header("content-disposition").orElse("")).startsWith("attachment");
        assertThat(download.header("content-length").orElse("")).isEqualTo(String.valueOf(PNG.length));

        TestHttp.Response preview = boss.get(FILES + "/" + id + "/content?inline=true");
        assertThat(preview.status()).isEqualTo(200);
        assertThat(preview.header("content-disposition").orElse("")).as("图片允许内联预览").startsWith("inline");

        assertThat(boss.put(FILES + "/" + id, body("name", "renamed.pdf")).status())
                .as("不允许只改扩展名").isEqualTo(400);
        TestHttp.Response renamed = boss.put(FILES + "/" + id, body("name", "季度报告.png", "remark", "九月"));
        assertThat(renamed.status()).as(renamed.body()).isEqualTo(200);
        assertThat(renamed.json().path("data").path("name").asText()).isEqualTo("季度报告.png");
        assertThat(renamed.json().path("data").path("remark").asText()).isEqualTo("九月");

        assertThat(boss.delete(FILES + "/" + id).status()).isEqualTo(200);
        assertThat(texts(boss.get(FILES + "?bizType=" + marker), "data.records", "id")).doesNotContain(id);
        assertThat(boss.get(FILES + "/" + id + "/content").status()).as("删除后不可下载").isEqualTo(404);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'file' AND biz_id = ? AND op_type = 3", id))
                .as("删除写审计").isEqualTo(1);
    }

    @Test
    void rejectsDisallowedExtensionsAndMisleadingContent() {
        TestHttp boss = platform("boss");

        TestHttp.Response svg = boss.upload(FILES, Map.of(), "logo.svg", "image/svg+xml",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8));
        assertThat(svg.status()).as(svg.body()).isEqualTo(415);
        assertThat(svg.json().path("code").asInt()).isEqualTo(1004);

        TestHttp.Response fakePng = boss.upload(FILES, Map.of(), "fake.png", "image/png",
                "not a png".getBytes(StandardCharsets.UTF_8));
        assertThat(fakePng.status()).as("扩展名与内容不符").isEqualTo(415);

        TestHttp.Response noExtension = boss.upload(FILES, Map.of(), "README", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));
        assertThat(noExtension.status()).as("必须有扩展名").isEqualTo(415);
    }

    @Test
    void requiresPermissionAndKeepsFilesInsideTheTenant() {
        TestHttp boss = platform("boss");
        TestHttp nobody = platform("a1");
        assertThat(nobody.get(FILES).status()).as("无权限不可查看").isEqualTo(403);
        assertThat(nobody.upload(FILES, Map.of(), "x.png", "image/png", PNG).status()).as("无权限不可上传").isEqualTo(403);

        // 租户 10 的套餐不含文件菜单:把菜单加进套餐并授予其内置角色,
        // 验证"同一功能在不同租户下互相不可见"(权限 = 角色菜单 ∩ 套餐菜单)
        long t10Role = jdbc.queryForObject(
                "SELECT id FROM sys_role WHERE tenant_id = 10 AND code = 't10_admin'", Long.class);
        for (long menu : new long[]{1011, 1911, 1912, 1913, 1914}) {
            jdbc.update("INSERT IGNORE INTO sys_package_menu (package_id, menu_id) VALUES (900, ?)", menu);
            jdbc.update("INSERT IGNORE INTO sys_role_menu (tenant_id, role_id, menu_id) VALUES (10, ?, ?)", t10Role, menu);
        }
        TestHttp tenant10 = loginAs("t10", "t10admin");
        String marker = "tenant10-" + System.nanoTime();
        TestHttp.Response uploaded = tenant10.upload(FILES, Map.of("bizType", marker), "t10.png", "image/png", PNG);
        assertThat(uploaded.status()).as(uploaded.body()).isEqualTo(200);
        String id = uploaded.json().path("data").path("id").asText();

        assertThat(texts(tenant10.get(FILES + "?bizType=" + marker), "data.records", "id")).contains(id);
        assertThat(texts(boss.get(FILES + "?bizType=" + marker), "data.records", "id"))
                .as("平台租户看不到其他租户的文件").doesNotContain(id);
        assertThat(boss.get(FILES + "/" + id + "/content").status()).as("跨租户下载按不存在处理").isEqualTo(404);
    }
}
