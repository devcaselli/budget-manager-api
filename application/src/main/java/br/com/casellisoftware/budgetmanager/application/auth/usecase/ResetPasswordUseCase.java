package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenHasher;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;

/**
 * Consumes a plaintext {@code PASSWORD_RESET} token to set a new password and revoke
 * every active session for the account (Sword &amp; Shield C3/C4 — dispatched as one
 * task since C4, session revocation, is the critical security step of the same
 * endpoint C3 builds, not a separable follow-up).
 *
 * <h2>Anti-enumeration discipline</h2>
 * <p>Same discipline as {@link VerifyEmailUseCase} (B5): every rejection path — unknown
 * token hash, expired token, already-consumed token, wrong {@link TokenPurpose} (a
 * token issued for {@code EMAIL_VERIFICATION} or {@code ACCOUNT_DELETION} must not work
 * here) — throws the same {@link InvalidOrExpiredTokenException} with the same generic
 * message. A password-policy violation on {@code newPassword} is a genuinely different
 * kind of 400 (standard Bean Validation failure via {@code @Valid} on the DTO, enforced
 * before this use case is even invoked) — not an anti-enumeration concern, since the
 * caller already holds a token and is mid-reset-flow, not probing for account
 * existence.</p>
 *
 * <h2>Order of operations — why this order, specifically</h2>
 * <ol>
 *   <li><b>Atomically consume the token first</b> via {@link VerificationTokenPort#tryConsume}
 *       (the same Mongo CAS gate {@code VerifyEmailUseCase} uses, from Tema B review M1;
 *       extended in the Tema C post-review MAJOR 1 fix to take {@code purpose} and
 *       {@code now} directly, so the CAS filter itself — not a separate prior read — is
 *       what rejects wrong-purpose or expired tokens). If this fails —
 *       unknown/expired/consumed/wrong-purpose, or a racing loser — reject immediately
 *       and do nothing else: no password change attempted, no sessions touched. This is
 *       the single security-relevant gate the rest of the method is conditioned on; the
 *       read-only pre-check below (via {@code findByTokenHash}) is kept only as a UX
 *       short-circuit for a more specific rejection message, not as the real boundary.</li>
 *   <li><b>Only if the CAS won</b>: look up the user via the consumed token's
 *       {@code userId}, re-hash {@code newPassword} via {@link PasswordEncoderPort}, and
 *       save the user with the new hash.</li>
 *   <li><b>Revoke every refresh token for that user</b> ({@link RefreshTokenPort#deleteAllByUserId},
 *       C4) — in the same request, not a separate follow-up call a client could fail to
 *       make. This must happen after the password is actually changed (so a mid-request
 *       crash between password-save and session-revocation leaves, at worst, a changed
 *       password with still-valid old sessions — recoverable by the user reasoning about
 *       "did my reset actually take" — rather than a revoked session with an unchanged
 *       password, which would be a confusing false "you're logged out" with no visible
 *       cause). Token consumption still happens first regardless, because it is the
 *       step that must never be skippable or replayable — the password/session steps
 *       are ordered relative to each other only after that gate is already won.</li>
 * </ol>
 *
 * <h2>Access-token (JWT) window — deliberate, documented acceptance, not an oversight</h2>
 * <p>This method revokes refresh tokens (long-lived, persisted, and the only artifact
 * capable of minting new access tokens going forward), but does <b>not</b> revoke
 * already-issued access tokens (JWTs) still inside their validity window. Access tokens
 * in this project are stateless — validated by signature alone, not by a database
 * lookup on every request — and expire after {@code app.jwt.expiration-seconds}, 900
 * seconds (15 minutes) in both {@code application-dev.yaml} and
 * {@code application-prod.yaml}. An attacker (or a legitimate second device) holding a
 * still-valid access token issued before this reset keeps working for up to 15 more
 * minutes after the password reset completes, even though the password that produced it
 * is no longer valid and every refresh token is gone.</p>
 *
 * <p>This window is accepted deliberately for this task, not fixed, for two reasons:
 * <ul>
 *   <li>Closing it requires a JWT revocation/blocklist mechanism (e.g. a per-user
 *       "tokens issued before timestamp X are invalid" check on every authenticated
 *       request, or extending the existing {@code jti}-based revocation used by
 *       {@code /auth/logout} to a bulk per-user form) — infrastructure this epic has not
 *       built and which is explicitly out of scope for C3/C4.</li>
 *   <li>15 minutes is the same worst-case exposure window every other stateless-JWT
 *       flow in this codebase already accepts (e.g. {@code /auth/logout} itself only
 *       revokes the one presented {@code jti}, not any other access token the same user
 *       might be holding on another device) — this is consistent with, not a
 *       regression from, the existing security posture.</li>
 * </ul>
 * A future task can close this gap (bulk per-user JWT revocation) if the accepted
 * 15-minute window is later judged unacceptable; until then, the true, current guarantee
 * this endpoint provides is "no NEW session can be established with the old password or
 * old refresh tokens," not "the old password stops working within a database
 * round-trip."</p>
 *
 * <h2>C5 — confirmation email is a notification, not a gate</h2>
 * <p>After the password is changed and every session is revoked, {@link
 * #execute} sends a "your password was changed" confirmation email — the security
 * tripwire that alerts the real account owner if someone else (an attacker who obtained
 * access to the victim's inbox, or exploited some other flow) just reset their password
 * without the owner initiating it. This is added strictly as a 5th, final step: it never
 * gates, rolls back, or delays the already-committed password change and session
 * revocation, the same "never fail the business operation" principle {@link
 * BestEffortEmailSender} exists to enforce for every other outbound email in this epic. If
 * the send itself fails, {@link BestEffortEmailSender} logs it and swallows the exception.
 * Rendering the body happens one line above that call, outside {@code
 * BestEffortEmailSender}'s reach — {@link #execute} wraps both the render and the send in
 * its own {@code catch (RuntimeException)} (C7 audit finding) so a renderer failure gets
 * the identical treatment: logged, swallowed, {@code execute} still returns normally.</p>
 *
 * <p>Unlike {@link ForgotPasswordUseCase} (which goes through {@link
 * br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer} because
 * it must issue a token alongside the email), this confirmation carries no token or URL —
 * it is a plain fact-of-completion notice. {@code VerificationTokenIssuer} is deliberately
 * not used here: forcing a token-issuing abstraction onto an email that issues no token
 * would be the wrong fit. {@link BestEffortEmailSender} is called directly instead, the
 * simplest shape for a "just send an email, no token involved" case.</p>
 */
public class ResetPasswordUseCase implements ResetPasswordBoundary {

    private static final Logger log = LoggerFactory.getLogger(ResetPasswordUseCase.class);

    private static final String PASSWORD_CHANGED_EMAIL_TYPE = "PASSWORD_CHANGED_CONFIRMATION";
    private static final String PASSWORD_CHANGED_SUBJECT = "Your password was changed";

    private final VerificationTokenPort verificationTokenPort;
    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final RefreshTokenPort refreshTokenPort;
    private final BestEffortEmailSender emailSender;
    private final EmailContentRendererPort emailContentRenderer;
    private final Clock clock;

    public ResetPasswordUseCase(VerificationTokenPort verificationTokenPort,
                                 UserRepository userRepository,
                                 PasswordEncoderPort passwordEncoder,
                                 RefreshTokenPort refreshTokenPort,
                                 BestEffortEmailSender emailSender,
                                 EmailContentRendererPort emailContentRenderer,
                                 Clock clock) {
        this.verificationTokenPort = verificationTokenPort;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenPort = refreshTokenPort;
        this.emailSender = emailSender;
        this.emailContentRenderer = emailContentRenderer;
        this.clock = clock;
    }

    @Override
    public void execute(ResetPasswordInput input) {
        String tokenHash = VerificationTokenHasher.sha256Hex(input.plaintextToken());
        Instant now = Instant.now(clock);

        VerificationTokenData token = verificationTokenPort.findByTokenHash(tokenHash)
                .orElseThrow(InvalidOrExpiredTokenException::new);

        if (token.purpose() != TokenPurpose.PASSWORD_RESET) {
            throw new InvalidOrExpiredTokenException();
        }
        if (token.consumedAt() != null) {
            throw new InvalidOrExpiredTokenException();
        }
        if (token.expiresAt().isBefore(now)) {
            throw new InvalidOrExpiredTokenException();
        }

        User user = userRepository.findById(token.userId())
                .orElseThrow(InvalidOrExpiredTokenException::new);

        // Atomic gate first: only the caller that genuinely wins the compare-and-swap
        // may proceed to change the password and revoke sessions. A racing loser
        // (consumedAt already set by the winner between our read above and this call)
        // is rejected uniformly, with no side effects — same discipline as
        // VerifyEmailUseCase (Tema B review M1). purpose and now are now part of the CAS
        // filter itself (Tema C post-review MAJOR 1) — this call is the real gate against
        // wrong-purpose/expired tokens, not just a consumedAt flip.
        boolean wonRace = verificationTokenPort.tryConsume(
                tokenHash, TokenPurpose.PASSWORD_RESET, now, now);
        if (!wonRace) {
            throw new InvalidOrExpiredTokenException();
        }

        String newPasswordHash = passwordEncoder.encode(input.newPassword());
        userRepository.save(user.withPasswordHash(newPasswordHash));

        // C4 — the critical security step: revoke every active session for this user in
        // the same request, so a client cannot fail to make a separate follow-up call.
        refreshTokenPort.deleteAllByUserId(user.getId());

        // C5 — best-effort notification, sent only after the password change and session
        // revocation above are already committed. Never gates or rolls back those steps;
        // see class javadoc. BestEffortEmailSender only guards the EmailPort#send call
        // itself (catches EmailSendException) — it has no visibility into rendering, which
        // happens here, one line above it. Without this try/catch, a renderer failure would
        // propagate straight out of execute() despite the reset already being fully
        // committed, contradicting this method's own documented guarantee. Caught broadly
        // (RuntimeException) rather than a specific type, since EmailContentRendererPort's
        // contract makes no promise about what a future implementation might throw — the
        // one thing that must never vary is that a confirmation-notification failure cannot
        // surface as a failure of the reset itself. C7 audit finding.
        try {
            String htmlBody = emailContentRenderer.renderPasswordChangedConfirmation(user.getDisplayName());
            emailSender.send(PASSWORD_CHANGED_EMAIL_TYPE,
                    new SendEmailCommand(user.getEmail(), PASSWORD_CHANGED_SUBJECT, htmlBody));
        } catch (RuntimeException e) {
            // Tema C post-review MINOR: log the userId, not the email — this codebase's
            // minimal-PII log policy (established for audit logging in Tema E) applies to
            // ERROR-level logs too, not just audit trails specifically.
            log.error("Failed to render/send {} email to user {}: {}",
                    PASSWORD_CHANGED_EMAIL_TYPE, user.getId(), e.getMessage(), e);
        }
    }
}
