package com.queueless.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;

/** Keeps cookies between requests and echoes the CSRF token, as a browser running the client does. */
public class Browser {

    private final MockMvc mvc;
    private final Map<String, Cookie> cookies = new LinkedHashMap<>();

    Browser(MockMvc mvc) {
        this.mvc = mvc;
    }

    public Result get(String path) throws Exception {
        return send(HttpMethod.GET, path, null, false);
    }

    public Result post(String path, String json) throws Exception {
        ensureCsrfCookie();
        return send(HttpMethod.POST, path, json, true);
    }

    public Result patch(String path, String json) throws Exception {
        ensureCsrfCookie();
        return send(HttpMethod.PATCH, path, json, true);
    }

    public Result put(String path, String json) throws Exception {
        ensureCsrfCookie();
        return send(HttpMethod.PUT, path, json, true);
    }

    public Result delete(String path) throws Exception {
        ensureCsrfCookie();
        return send(HttpMethod.DELETE, path, null, true);
    }

    /** For endpoints that need an Idempotency-Key. Each call is a new request with a new key. */
    public Result command(String path, String json) throws Exception {
        return command(path, json, UUID.randomUUID().toString());
    }

    public Result command(String path, String json, String key) throws Exception {
        ensureCsrfCookie();
        return send(HttpMethod.POST, path, json, true, "Idempotency-Key", key);
    }

    public Result postWithoutCsrf(String path, String json) throws Exception {
        return send(HttpMethod.POST, path, json, false);
    }

    public String cookie(String name) {
        Cookie cookie = cookies.get(name);
        return cookie == null ? null : cookie.getValue();
    }

    public void setCookie(String name, String value) {
        cookies.put(name, new Cookie(name, value));
    }

    private void ensureCsrfCookie() throws Exception {
        if (!cookies.containsKey("XSRF-TOKEN")) {
            get("/api/v1/auth/csrf").expectStatus(204);
        }
    }

    private Result send(HttpMethod method, String path, String json, boolean withCsrf, String... headers)
            throws Exception {
        var request = MockMvcRequestBuilders.request(method, path);
        if (!cookies.isEmpty()) {
            request.cookie(cookies.values().toArray(Cookie[]::new));
        }
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        if (withCsrf) {
            request.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN").getValue());
        }
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        for (Cookie cookie : response.getCookies()) {
            if (cookie.getMaxAge() == 0) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie);
            }
        }
        return new Result(response);
    }

    public record Result(MockHttpServletResponse response) {

        public Result expectStatus(int status) throws Exception {
            assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
            return this;
        }

        public Result expectProblem(int status, String code) throws Exception {
            expectStatus(status);
            assertThat(response.getContentType()).startsWith("application/problem+json");
            assertThat(this.<String>json("$.code")).isEqualTo(code);
            return this;
        }

        public <T> T json(String path) throws Exception {
            return JsonPath.read(response.getContentAsString(), path);
        }
    }
}
