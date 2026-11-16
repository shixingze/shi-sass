package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 一个"浏览器"的最小模拟:保存 Cookie,写操作自动带上 X-XSRF-TOKEN(取自 XSRF-TOKEN Cookie),
 * 走真实 HTTP,验证 Cookie 属性、CSRF、会话行为——这些是 MockMvc 覆盖不到的。
 */
final class TestHttp {

    private static final ObjectMapper JSON = new ObjectMapper();

    record Response(int status, String body, HttpResponse<String> raw) {
        JsonNode json() {
            try {
                return JSON.readTree(body);
            } catch (IOException e) {
                throw new IllegalStateException("响应不是 JSON: " + body, e);
            }
        }

        int code() {
            return json().path("code").asInt(-1);
        }

        List<String> setCookies() {
            return raw.headers().allValues("set-cookie");
        }

        Optional<String> header(String name) {
            return raw.headers().firstValue(name);
        }
    }

    private final String base;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();

    TestHttp(int port) {
        this.base = "http://127.0.0.1:" + port;
    }

    Response get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
    }

    /** 写操作:自动附带 CSRF 头(如果当前有 XSRF-TOKEN Cookie)。 */
    Response post(String path, String jsonBody) {
        return postWithCsrf(path, jsonBody, true);
    }

    Response postWithCsrf(String path, String jsonBody, boolean withCsrf) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody == null ? "" : jsonBody, StandardCharsets.UTF_8));
        if (withCsrf) {
            cookie("XSRF-TOKEN").ifPresent(token -> builder.header("X-XSRF-TOKEN", token));
        }
        return send(builder);
    }

    Response put(String path, String jsonBody) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonBody == null ? "" : jsonBody, StandardCharsets.UTF_8));
        cookie("XSRF-TOKEN").ifPresent(token -> builder.header("X-XSRF-TOKEN", token));
        return send(builder);
    }

    Response delete(String path) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path)).DELETE();
        cookie("XSRF-TOKEN").ifPresent(token -> builder.header("X-XSRF-TOKEN", token));
        return send(builder);
    }

    /**
     * multipart/form-data 上传:附加普通字段 + 一个名为 file 的文件。
     * 浏览器不会为 multipart 设置固定的 Content-Type(需要 boundary),这里手动拼装。
     */
    Response upload(String path, Map<String, String> fields, String filename, String contentType, byte[] content) {
        String boundary = "----shiTest" + System.nanoTime();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            writeText(body, "--" + boundary + "\r\n");
            writeText(body, "Content-Disposition: form-data; name=\"" + field.getKey() + "\"\r\n\r\n");
            writeText(body, field.getValue() + "\r\n");
        }
        writeText(body, "--" + boundary + "\r\n");
        writeText(body, "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n");
        writeText(body, "Content-Type: " + contentType + "\r\n\r\n");
        body.writeBytes(content);
        writeText(body, "\r\n--" + boundary + "--\r\n");

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        cookie("XSRF-TOKEN").ifPresent(token -> builder.header("X-XSRF-TOKEN", token));
        return send(builder);
    }

    private static void writeText(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    /** 浏览器通常先请求任意 GET 拿到 CSRF Cookie。 */
    Response fetchCsrf() {
        return get("/api/v1/auth/csrf");
    }

    Optional<String> cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals(name))
                .map(HttpCookie::getValue)
                .findFirst();
    }

    String describeCookies() {
        return cookies.getCookieStore().getCookies().toString();
    }

    /** 直接塞入一个 Cookie(用来重放旧会话)。 */
    void setCookie(String name, String value) {
        HttpCookie cookie = new HttpCookie(name, value);
        cookie.setPath("/");
        cookies.getCookieStore().add(URI.create(base), cookie);
    }

    private Response send(HttpRequest.Builder builder) {
        try {
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body(), response);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException(e);
        }
    }

    static String login(String tenant, String username, String password) {
        return "{\"tenantCode\":\"" + tenant + "\",\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }
}
