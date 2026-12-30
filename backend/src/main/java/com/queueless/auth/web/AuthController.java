package com.queueless.auth.web;

import com.queueless.auth.application.AccountService;
import com.queueless.auth.application.EmailVerificationService;
import com.queueless.auth.application.IssuedTokens;
import com.queueless.auth.application.PasswordResetService;
import com.queueless.auth.application.SessionService;
import com.queueless.auth.domain.PasswordPolicy.AcceptablePassword;
import com.queueless.shared.error.BusinessException;
import com.queueless.shared.error.ErrorCode;
import com.queueless.shared.security.SessionCookies;
import com.queueless.shared.web.Phones;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Tokens travel only in cookies, so none of these endpoints returns a body. */
@RestController
@RequestMapping("/api/v1/auth")
@ResponseStatus(HttpStatus.NO_CONTENT)
class AuthController {

    private final AccountService accounts;
    private final SessionService sessions;
    private final PasswordResetService passwordResets;
    private final EmailVerificationService verification;
    private final SessionCookies cookies;

    AuthController(AccountService accounts, SessionService sessions, PasswordResetService passwordResets,
                   EmailVerificationService verification, SessionCookies cookies) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.passwordResets = passwordResets;
        this.verification = verification;
        this.cookies = cookies;
    }

    record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = Phones.PATTERN, message = Phones.MESSAGE) String phone,
            @NotBlank @AcceptablePassword String password) {
    }

    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 200) String password,
                        @Schema(description = "From the authenticator app, or a recovery code. Send it after the "
                                + "answer TWO_FACTOR_REQUIRED.")
                        @Size(max = 40) String code) {
    }

    record VerifyEmailRequest(@NotBlank @Size(max = 200) String token) {
    }

    record ForgotPasswordRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    record ResetPasswordRequest(
            @NotBlank @Size(max = 200) String token, @NotBlank @AcceptablePassword String password) {
    }

    /** Reading the token makes the CSRF filter write its cookie. */
    @GetMapping("/csrf")
    void csrf(@Parameter(hidden = true) CsrfToken token) {
        token.getToken();
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    void register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        write(response, accounts.register(
                body.email(), body.fullName(), body.phone(), body.password(), request.getRemoteAddr()));
    }

    @PostMapping("/login")
    void login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        write(response, accounts.signIn(body.email(), body.password(), body.code(), request.getRemoteAddr()));
    }

    @PostMapping("/refresh")
    void refresh(HttpServletRequest request, HttpServletResponse response) {
        String token = SessionCookies.read(request, SessionCookies.REFRESH)
                .orElseThrow(() -> new BusinessException(ErrorCode.SESSION_EXPIRED));
        try {
            write(response, sessions.refresh(token));
        } catch (BusinessException ex) {
            cookies.clear(response);
            throw ex;
        }
    }

    @PostMapping("/logout")
    void logout(HttpServletRequest request, HttpServletResponse response) {
        SessionCookies.read(request, SessionCookies.REFRESH).ifPresent(sessions::signOut);
        cookies.clear(response);
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        passwordResets.request(body.email(), request.getRemoteAddr());
    }

    @PostMapping("/password/reset")
    void resetPassword(@Valid @RequestBody ResetPasswordRequest body) {
        passwordResets.reset(body.token(), body.password());
    }

    @PostMapping("/email/confirm")
    void confirmEmail(@Valid @RequestBody VerifyEmailRequest body) {
        verification.verify(body.token());
    }

    private void write(HttpServletResponse response, IssuedTokens tokens) {
        cookies.write(response, tokens.accessToken(), tokens.refreshToken());
    }
}
