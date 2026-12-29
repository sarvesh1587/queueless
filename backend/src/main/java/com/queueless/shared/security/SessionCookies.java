package com.queueless.shared.security;

import java.time.Duration;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/** Both tokens live in HttpOnly cookies, out of reach of page scripts. */
@Component
public class SessionCookies {

    public static final String ACCESS = "ql_access";
    public static final String REFRESH = "ql_refresh";
    private static final String ACCESS_PATH = "/api";
    /** The refresh token is sent only to the endpoints that need it. */
    private static final String REFRESH_PATH = "/api/v1/auth";

    private final SecurityProperties properties;

    public SessionCookies(SecurityProperties properties) {
        this.properties = properties;
    }

    public void write(HttpServletResponse response, String accessToken, String refreshToken) {
        add(response, ACCESS, accessToken, ACCESS_PATH, properties.accessTokenTtl());
        add(response, REFRESH, refreshToken, REFRESH_PATH, properties.refreshTokenTtl());
    }

    public void clear(HttpServletResponse response) {
        add(response, ACCESS, "", ACCESS_PATH, Duration.ZERO);
        add(response, REFRESH, "", REFRESH_PATH, Duration.ZERO);
    }

    public static Optional<String> read(HttpServletRequest request, String name) {
        return Optional.ofNullable(WebUtils.getCookie(request, name)).map(Cookie::getValue).filter(v -> !v.isBlank());
    }

    private void add(HttpServletResponse response, String name, String value, String path, Duration maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value)
                .httpOnly(true).secure(properties.cookieSecure()).sameSite("Lax").path(path).maxAge(maxAge)
                .build().toString());
    }
}
