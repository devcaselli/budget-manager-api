package br.com.casellisoftware.budgetmanager.application.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.function.BiFunction;

/**
 * Generates an opaque verification token, persists its hash, and sends the associated
 * email — the shared shape behind every {@link TokenPurpose} the epic needs: {@code
 * RegisterUserUseCase}/{@code ResendVerificationUseCase} ({@link #issueAndSendEmailVerification},
 * Sword &amp; Shield B4/B6) and {@code ForgotPasswordUseCase} ({@link
 * #issueAndSendPasswordReset}, Tema C1).
 *
 * <p>Originally {@code EmailVerificationTokenIssuer}, hard-coded to {@code
 * EMAIL_VERIFICATION} only. Its own javadoc predicted this exact generalization: "a
 * future third caller is plausible (Tema C's password-reset flow shares the same
 * shape, even though it is a different {@code TokenPurpose})". Generalized rather than
 * duplicated in C1 once that prediction came true — every step (draw a random token,
 * hash it, save it via {@link VerificationTokenPort}, compose and send an email) is
 * identical across purposes; only the {@link TokenPurpose}, TTL, URL path, subject line,
 * and which {@link EmailContentRendererPort} method renders the body differ, and all of
 * those are now per-purpose constants plus a render-method reference rather than a
 * reason to fork the class. Keeping this logic in one place means the token format
 * can't drift between purposes, and adding a fourth purpose (Tema E's {@code
 * ACCOUNT_DELETION}) means adding one more {@code issueAndSendXxx} method here, not a
 * new sibling class.</p>
 *
 * <p>The one genuine (non-cosmetic) divergence between purposes is TTL: email
 * verification is long-lived (24h — the user might not check their inbox right away)
 * while password reset is short-lived (45min — a live, security-sensitive credential
 * change, matching the plan doc's 30-60min guidance). This is captured as a per-method
 * constant, not unified.</p>
 *
 * <p>Callers decide when to invoke this — e.g. whether a prior unconsumed token must be
 * invalidated first via {@link VerificationTokenPort#deleteByUserIdAndPurposeExcept} is a
 * caller concern (registration never needs to, since no prior token can exist yet;
 * resend and forgot-password always do, since they may run more than once for the same
 * user). This class only issues.</p>
 *
 * <h2>Render-failure resilience (Tema C review, M1)</h2>
 * <p>{@link #issueAndSend} wraps the template-render call ({@code renderEmail.apply(...)})
 * together with the {@link BestEffortEmailSender#send} call in one {@code catch
 * (RuntimeException)}. {@link BestEffortEmailSender} only guards its own {@code
 * EmailPort#send} call — it has no visibility into rendering, which happens one line
 * above it, entirely outside its try/catch. Left unguarded, a renderer failure (e.g.
 * {@code EmailContentRendererPort#renderPasswordResetEmail}) would propagate straight out
 * of this method, through the calling use case, to the controller, with no generic
 * handler catching it — a raw 500. For {@code ForgotPasswordUseCase} specifically this is
 * critical, not just untidy: that use case returns a generic 200 on its other two
 * branches (unknown email, unverified email) specifically to prevent account-existence
 * enumeration; only the verified-and-real branch reaches this method, so an uncaught
 * exception here becomes a perfect account-existence-plus-verification-status oracle via
 * HTTP status code, defeating the entire point of the always-200 design.</p>
 *
 * <p>Fixed once, here, rather than with a point-local try/catch in each of the three (soon
 * four, once Tema E's {@code ACCOUNT_DELETION} lands) callers — the same reasoning that
 * generalized this class in C1 rather than forking it: one shared step should have one
 * shared failure policy, not three independently-remembered copies of it. The token save
 * still happens before the guarded block, so a render/send failure never rolls back
 * issuance — the token remains valid and returned to the caller exactly as on the happy
 * path.</p>
 *
 * <p>Catching bare {@code RuntimeException} here does swallow genuine programming bugs too
 * (e.g. an NPE from an unexpectedly-null {@code displayName} reaching the renderer) — a
 * deliberate, narrow trade-off for this specific case (a notification-adjacent side effect
 * where "email work never fails the business operation" was already established at task
 * A9 for the send step; this extends the identical guarantee to the render step). The
 * failure is never silent: it is logged at {@code ERROR} with the email type, recipient,
 * and full stack trace (never the rendered HTML body, which can carry a live token/URL),
 * so it stays diagnosable even though it can't fail the caller.</p>
 */
public class VerificationTokenIssuer {

    private static final Logger log = LoggerFactory.getLogger(VerificationTokenIssuer.class);

    private static final String EMAIL_VERIFICATION_EMAIL_TYPE = "EMAIL_VERIFICATION";
    private static final String EMAIL_VERIFICATION_SUBJECT = "Confirm your email";
    private static final Duration EMAIL_VERIFICATION_TOKEN_TTL = Duration.ofHours(24);
    private static final String EMAIL_VERIFICATION_URL_PATH = "/confirm-email";

    /**
     * Sword &amp; Shield Tema C1. 45 minutes — inside the plan doc's stated 30-60min
     * band, picked as the midpoint: long enough that a user checking a slightly delayed
     * inbox (common with transactional-email providers under load) doesn't lose the
     * link, short enough that a leaked/intercepted link has a tight window of usefulness
     * against a live credential-change flow (unlike email verification, which only ever
     * flips a boolean and has no comparable blast radius if delayed or replayed within
     * its window).
     */
    private static final Duration PASSWORD_RESET_TOKEN_TTL = Duration.ofMinutes(45);
    private static final String PASSWORD_RESET_EMAIL_TYPE = "PASSWORD_RESET";
    private static final String PASSWORD_RESET_SUBJECT = "Reset your password";
    private static final String PASSWORD_RESET_URL_PATH = "/reset-password";

    private static final int TOKEN_BYTES = 32; // 256 bits

    // Sword & Shield Tema B review, m3 (minor): static rather than per-instance — this
    // class is a singleton @Bean anyway so it made no functional difference, but static
    // is the more conventional form for a shared SecureRandom and avoids the appearance
    // of a per-instance seed/state concern on future re-reads of this class.
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final VerificationTokenPort verificationTokenPort;
    private final BestEffortEmailSender emailSender;
    private final EmailContentRendererPort emailContentRenderer;
    private final Clock clock;
    private final String appBaseUrl;

    public VerificationTokenIssuer(VerificationTokenPort verificationTokenPort,
                                    BestEffortEmailSender emailSender,
                                    EmailContentRendererPort emailContentRenderer,
                                    Clock clock,
                                    String appBaseUrl) {
        this.verificationTokenPort = verificationTokenPort;
        this.emailSender = emailSender;
        this.emailContentRenderer = emailContentRenderer;
        this.clock = clock;
        this.appBaseUrl = appBaseUrl;
    }

    /**
     * Generates a fresh token, persists its hash, and sends the email-verification email
     * to {@code user}. Does not check for or delete any prior token — see class javadoc.
     *
     * @return the SHA-256 hash of the newly-issued token, as persisted via {@link
     *     VerificationTokenPort#save}. Added for Sword &amp; Shield Tema B review finding
     *     M2: {@code ResendVerificationUseCase} needs this to exclude the just-issued
     *     token when invalidating the user's other {@code EMAIL_VERIFICATION} tokens
     *     (issue-then-delete-others, not delete-then-issue). Callers that don't need it
     *     (e.g. {@code RegisterUserUseCase}, which has no prior token to invalidate) are
     *     free to ignore the return value.
     */
    public String issueAndSendEmailVerification(User user) {
        return issueAndSend(
                user,
                TokenPurpose.EMAIL_VERIFICATION,
                EMAIL_VERIFICATION_TOKEN_TTL,
                EMAIL_VERIFICATION_URL_PATH,
                EMAIL_VERIFICATION_EMAIL_TYPE,
                EMAIL_VERIFICATION_SUBJECT,
                emailContentRenderer::renderVerificationEmail);
    }

    /**
     * Generates a fresh token, persists its hash, and sends the password-reset email to
     * {@code user} (Sword &amp; Shield Tema C1). Does not check for or delete any prior
     * {@code PASSWORD_RESET} token — see class javadoc; {@code ForgotPasswordUseCase}
     * invalidates any prior unconsumed one via {@link
     * VerificationTokenPort#deleteByUserIdAndPurposeExcept} using the returned hash,
     * issue-then-delete-others, mirroring the ordering lesson from Tema B review M2 (issue
     * before delete, so a crash mid-flow never leaves the user with zero valid tokens).
     *
     * @return the SHA-256 hash of the newly-issued token, as persisted via {@link
     *     VerificationTokenPort#save} — see {@link #issueAndSendEmailVerification} for why
     *     callers need this.
     */
    public String issueAndSendPasswordReset(User user) {
        return issueAndSend(
                user,
                TokenPurpose.PASSWORD_RESET,
                PASSWORD_RESET_TOKEN_TTL,
                PASSWORD_RESET_URL_PATH,
                PASSWORD_RESET_EMAIL_TYPE,
                PASSWORD_RESET_SUBJECT,
                emailContentRenderer::renderPasswordResetEmail);
    }

    private String issueAndSend(User user,
                                 TokenPurpose purpose,
                                 Duration ttl,
                                 String urlPath,
                                 String emailType,
                                 String subject,
                                 BiFunction<String, String, String> renderEmail) {
        String plaintextToken = generatePlaintextToken();
        String tokenHash = VerificationTokenHasher.sha256Hex(plaintextToken);
        Instant now = Instant.now(clock);

        verificationTokenPort.save(new VerificationTokenData(
                tokenHash, user.getId(), purpose, now.plus(ttl), null));

        // Tema C review, M1: render + send are guarded together so a renderer failure gets
        // the same "never fail the business operation" treatment BestEffortEmailSender
        // already gives the send step alone — see class javadoc for why this must live
        // here rather than in each caller. The token above is already saved and returned
        // regardless of what happens next.
        String actionUrl = appBaseUrl + urlPath + "?token=" + plaintextToken;
        try {
            String htmlBody = renderEmail.apply(user.getDisplayName(), actionUrl);
            emailSender.send(emailType, new SendEmailCommand(user.getEmail(), subject, htmlBody));
        } catch (RuntimeException e) {
            // Tema C post-review MINOR: log the userId, not the email — this codebase's
            // minimal-PII log policy (established for audit logging in Tema E) applies to
            // ERROR-level logs too, not just audit trails specifically.
            log.error("Failed to render/send {} email to user {}: {}", emailType, user.getId(), e.getMessage(), e);
        }

        return tokenHash;
    }

    private String generatePlaintextToken() {
        byte[] randomBytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
