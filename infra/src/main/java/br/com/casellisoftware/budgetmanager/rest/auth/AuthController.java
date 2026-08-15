package br.com.casellisoftware.budgetmanager.rest.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenRevocationPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailInput;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.AuthRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ForgotPasswordRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ForgotPasswordResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.RefreshRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.RegisterRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.RegisterResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ResendVerificationRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ResendVerificationResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ResetPasswordRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.ResetPasswordResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.TokenResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.VerifyEmailRequestDto;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.VerifyEmailResponseDto;
import br.com.casellisoftware.budgetmanager.rest.auth.mappers.AuthRestMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    /**
     * Generic registration response — intentionally identical whether the email was
     * new or already registered. Callers cannot distinguish the two outcomes, which
     * prevents account enumeration (OWASP ASVS V3.2.2).
     */
    private static final RegisterResponseDto REGISTER_RESPONSE =
            new RegisterResponseDto("If this email is not yet registered, your account has been created.");

    /**
     * Generic resend-verification response (Sword &amp; Shield B6) — intentionally
     * identical whether the email doesn't exist, already belongs to a verified account,
     * or genuinely got a new verification email. See {@link ResendVerificationResponseDto}.
     */
    private static final ResendVerificationResponseDto RESEND_VERIFICATION_RESPONSE =
            new ResendVerificationResponseDto(
                    "If an account exists and needs verification, a new email has been sent.");

    /**
     * Generic forgot-password response (Sword &amp; Shield C1) — intentionally identical
     * whether the email doesn't exist, belongs to an account that hasn't verified its
     * email yet, or genuinely got a password-reset email sent. See {@link
     * ForgotPasswordResponseDto}.
     */
    private static final ForgotPasswordResponseDto FORGOT_PASSWORD_RESPONSE =
            new ForgotPasswordResponseDto(
                    "If an account exists, a password reset email has been sent.");

    /**
     * Success response for {@code POST /auth/reset-password} (Sword &amp; Shield C3/C4).
     * Unlike the register/resend/forgot-password responses above, this one is NOT a
     * generic anti-enumeration response — by the time this response is returned, the
     * caller has already proven possession of a valid, unconsumed reset token, so there
     * is no account-existence signal left to protect here.
     */
    private static final ResetPasswordResponseDto RESET_PASSWORD_RESPONSE =
            new ResetPasswordResponseDto("Password reset successfully. Please log in again.");

    private final RegisterUserBoundary registerUserBoundary;
    private final AuthenticateUserBoundary authenticateUserBoundary;
    private final RefreshBoundary refreshBoundary;
    private final TokenRevocationPort tokenRevocationPort;
    private final VerifyEmailBoundary verifyEmailBoundary;
    private final ResendVerificationBoundary resendVerificationBoundary;
    private final ForgotPasswordBoundary forgotPasswordBoundary;
    private final ResetPasswordBoundary resetPasswordBoundary;
    private final AuthRestMapper authRestMapper;

    @PostMapping("/register")
    public ResponseEntity<RegisterResponseDto> register(@Valid @RequestBody RegisterRequestDto body) {
        try {
            registerUserBoundary.execute(authRestMapper.toRegisterInput(body));
        } catch (UserAlreadyExistsException ignored) {
            // Intentionally swallowed — response is identical to the success path
            // to prevent account enumeration via status code or body differences.
        }
        return ResponseEntity.ok(REGISTER_RESPONSE);
    }

    @PostMapping("/token")
    public ResponseEntity<TokenResponseDto> token(@Valid @RequestBody AuthRequestDto body) {
        TokenResponseDto response = authRestMapper.toTokenResponse(
                authenticateUserBoundary.execute(authRestMapper.toAuthInput(body))
        );
        return ResponseEntity.ok(response);
    }

    /**
     * Revokes the bearer token supplied in the {@code Authorization} header.
     *
     * <p>Requires a valid, non-expired JWT (protected chain). Once revoked, the same
     * token will be rejected by {@link br.com.casellisoftware.budgetmanager.configs.security.JtiRevocationValidator}
     * on every subsequent request, even before its natural expiry.</p>
     *
     * <p>Tokens without a {@code jti} claim (issued before N-2) are accepted by this
     * endpoint but cannot be revoked — they will continue to work until expiry.</p>
     *
     * @return {@code 204 No Content} — idempotent, safe to call multiple times.
     */
    /**
     * Exchanges a valid refresh token for a new access + refresh token pair.
     *
     * <p>Refresh tokens are single-use and rotated on every call. A consumed or
     * unknown token results in {@code 401}. This endpoint is on the public chain
     * (no bearer token required) — the refresh token itself authenticates the request.</p>
     */
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponseDto> refresh(@Valid @RequestBody RefreshRequestDto body) {
        TokenResponseDto response = authRestMapper.toTokenResponse(
                refreshBoundary.execute(new RefreshTokenInput(body.refreshToken()))
        );
        return ResponseEntity.ok(response);
    }

    /**
     * Consumes a plaintext email-verification token (Sword &amp; Shield B5). Public
     * endpoint — a just-registered user has no session yet, and the link may be opened
     * in a browser with no active token.
     *
     * <p>Unknown, expired, already-consumed, and wrong-purpose tokens all surface as
     * the same {@link br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException},
     * handled centrally by {@link br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler}
     * — this method has nothing case-specific to do beyond delegating.</p>
     *
     * <p>Rate-limited per-IP by {@link br.com.casellisoftware.budgetmanager.configs.ratelimit.AuthRateLimitFilter}
     * (Sword &amp; Shield B8) — no email dimension, since the request body carries only
     * an unguessable 256-bit token, not an email address.</p>
     */
    @PostMapping("/verify-email")
    public ResponseEntity<VerifyEmailResponseDto> verifyEmail(@Valid @RequestBody VerifyEmailRequestDto body) {
        verifyEmailBoundary.execute(new VerifyEmailInput(body.token()));
        return ResponseEntity.ok(new VerifyEmailResponseDto(true));
    }

    /**
     * Requests a fresh email-verification email (Sword &amp; Shield B6) — lets a user who
     * didn't get, or lost, the original verification email from {@code /auth/register}
     * ask for a new one. Public endpoint, same reasoning as {@code /auth/verify-email}: a
     * just-registered user has no session yet.
     *
     * <p>Always returns {@code 200} with the same generic body regardless of whether the
     * email exists, is already verified, or genuinely triggers a new email — see {@link
     * br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase}
     * for the full anti-enumeration reasoning. This method has nothing case-specific to do
     * beyond delegating; the boundary itself never throws for a "not found" input.</p>
     *
     * <p>Rate-limited both per-IP and per-email by
     * {@link br.com.casellisoftware.budgetmanager.configs.ratelimit.AuthRateLimitFilter}
     * (Sword &amp; Shield B8) — stricter than {@code /auth/token}'s per-email limit, since
     * this endpoint's abuse cost is external (spamming a victim's real inbox, burning
     * Resend sending reputation/quota) rather than just wasted DB cycles. The per-email
     * dimension stops an attacker from hammering one victim's inbox even while rotating
     * IPs; the per-IP dimension stops one attacker from spraying many victims.</p>
     */
    @PostMapping("/resend-verification")
    public ResponseEntity<ResendVerificationResponseDto> resendVerification(
            @Valid @RequestBody ResendVerificationRequestDto body) {
        resendVerificationBoundary.execute(new ResendVerificationInput(body.email()));
        return ResponseEntity.ok(RESEND_VERIFICATION_RESPONSE);
    }

    /**
     * Requests a password-reset email (Sword &amp; Shield C1) — the first step of the
     * reset flow; only issues a token, never consumes one (see {@code
     * /auth/reset-password}, Tema C3). Public endpoint, same reasoning as {@code
     * /auth/resend-verification}: a user who forgot their password has no session.
     *
     * <p>Always returns {@code 200} with the same generic body regardless of whether the
     * email exists, hasn't confirmed its address yet, or genuinely triggers a reset email
     * — see {@link br.com.casellisoftware.budgetmanager.application.auth.usecase.ForgotPasswordUseCase}
     * for the full anti-enumeration reasoning, including why the unverified-email branch
     * is a no-op (a confirmed decision, not a cosmetic one: password reset is one of only
     * two flows in this epic gated on a confirmed email). This method has nothing
     * case-specific to do beyond delegating; the boundary itself never throws for a "not
     * found" or "not verified" input.</p>
     *
     * <p>Rate-limited both per-IP and per-email by
     * {@link br.com.casellisoftware.budgetmanager.configs.ratelimit.AuthRateLimitFilter}
     * — same dual-dimension treatment as {@code /auth/resend-verification} (Sword &amp;
     * Shield B8), since this endpoint has an identical external-cost profile: spamming a
     * victim's real inbox and burning Resend sending reputation/quota, not just wasted DB
     * cycles. Added in C1 itself rather than deferred to C6 (which the plan doc scopes as
     * rate-limit review/tuning) — B5/B6 shipping with no rate limit until B8 landed was
     * flagged as an increasingly costly gap across two tasks; C1 does not repeat that
     * pattern. Numbers here are a reasonable starting policy, not final tuning.</p>
     */
    @PostMapping("/forgot-password")
    public ResponseEntity<ForgotPasswordResponseDto> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequestDto body) {
        forgotPasswordBoundary.execute(new ForgotPasswordInput(body.email()));
        return ResponseEntity.ok(FORGOT_PASSWORD_RESPONSE);
    }

    /**
     * Consumes a plaintext password-reset token (Sword &amp; Shield C3/C4) — the second
     * step of the reset flow started by {@code /auth/forgot-password}. Re-hashes the new
     * password via BCrypt and revokes every refresh token (active session) belonging to
     * the account, in the same request. Public endpoint — the caller has no session at
     * this point, possibly never did if this is a first-time forgotten password.
     *
     * <p>Unknown, expired, already-consumed, and wrong-purpose tokens (e.g. a token
     * issued for {@code EMAIL_VERIFICATION} or {@code ACCOUNT_DELETION}) all surface as
     * the same {@link br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException},
     * handled centrally by {@link br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler}
     * — this method has nothing case-specific to do beyond delegating. A password-policy
     * violation on {@code newPassword} is a distinct, standard {@code @Valid} 400
     * (different response shape/field) — not an anti-enumeration concern, since the
     * caller already holds a token. {@code @Valid} runs before this method body, so a
     * validation failure never reaches {@link ResetPasswordBoundary#execute} at all —
     * the token is NOT consumed by a request that fails only because of a
     * too-short/malformed new password.</p>
     *
     * <p>See {@code ResetPasswordUseCase}'s javadoc for the full order-of-operations
     * reasoning and the deliberate, documented decision to accept a residual window
     * (up to 900s / 15 min, this project's JWT TTL) during which an already-issued
     * access token minted with the old password remains valid — access tokens are
     * stateless and out of scope for revocation here.</p>
     *
     * <p>Rate-limited per-IP only (no per-token or per-email dimension) by
     * {@link br.com.casellisoftware.budgetmanager.configs.ratelimit.AuthRateLimitFilter}
     * ({@code RateLimitPolicy.ipOnly(...)}) — added in C3/C4 itself rather than deferred
     * to C6, same discipline as C1 established for {@code /auth/forgot-password}. The
     * request body carries a token, not an email address, so there is no email dimension
     * to rate-limit on (same reasoning as {@code /auth/verify-email}); a per-token
     * dimension would be meaningless here too, since each token is single-use by
     * construction ({@code tryConsume}'s CAS gate) and a new request always carries a
     * different token (Tema C review, m1 — this javadoc previously and incorrectly
     * claimed a per-token bucket that was never implemented).</p>
     */
    @PostMapping("/reset-password")
    public ResponseEntity<ResetPasswordResponseDto> resetPassword(
            @Valid @RequestBody ResetPasswordRequestDto body) {
        resetPasswordBoundary.execute(new ResetPasswordInput(body.token(), body.newPassword()));
        return ResponseEntity.ok(RESET_PASSWORD_RESPONSE);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt) {
        String jti = jwt.getId();
        if (jti != null && jwt.getExpiresAt() != null) {
            tokenRevocationPort.revoke(jti, jwt.getExpiresAt());
        }
        return ResponseEntity.noContent().build();
    }
}
