package com.shi.saas.framework.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.common.api.ErrorCode;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.web.TraceIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 在 Security 过滤器链里(进不到 Controller 的地方)输出与业务接口一致的 JSON 错误体。 */
public class SecurityResponses {

    private final ObjectMapper objectMapper;

    public SecurityResponses(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, int status, ErrorCode code) throws IOException {
        R<Void> body = R.fail(code);
        body.setTraceId(MDC.get(TraceIdFilter.MDC_KEY));
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
