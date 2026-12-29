package com.queueless.shared.security;

import java.io.IOException;
import java.util.Optional;

import com.queueless.shared.tenancy.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Turns the access cookie into a signed-in user and an active tenant.
 *
 * <p>Spring's resource-server support is not used on purpose: it switches CSRF checks off for any request that
 * carries a token, which is right for an Authorization header and wrong for a cookie the browser sends by itself.
 */
class SessionAuthenticationFilter extends OncePerRequestFilter {

    private final AccessTokens accessTokens;
    private final SessionDirectory sessions;
    private final HandlerExceptionResolver exceptionResolver;

    SessionAuthenticationFilter(
            AccessTokens accessTokens, SessionDirectory sessions, HandlerExceptionResolver exceptionResolver) {
        this.accessTokens = accessTokens;
        this.sessions = sessions;
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<CurrentUser> user;
        try {
            user = SessionCookies.read(request, SessionCookies.ACCESS)
                    .flatMap(accessTokens::verify)
                    .flatMap(subject -> sessions.findLive(subject.sessionId(), subject.userId()));
        } catch (RuntimeException ex) {
            // Exceptions here never reach the controller advice by themselves.
            exceptionResolver.resolveException(request, response, null, ex);
            return;
        }
        user.ifPresent(SessionAuthenticationFilter::signIn);
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.set(null);
        }
    }

    private static void signIn(CurrentUser user) {
        var authorities = user.permissions().stream().map(SimpleGrantedAuthority::new).toList();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, authorities));
        SecurityContextHolder.setContext(context);
        TenantContext.set(user.organizationId());
    }
}
