package br.com.casellisoftware.budgetmanager.application.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Generates an opaque email-verification token, persists its hash, and sends the
 * verification email — the shared shape behind both {@link
 * br.com.casellisoftware.budgetmanager.application.auth.usecase.RegisterUserUseCase}
 * (Sword &amp; Shield B4) and {@link
 * br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase}
 * (B6).
 *
 * <p>Extracted rather than duplicated: both call sites need the exact same four steps
 * (draw a random token, hash it, save it via {@link VerificationTokenPort}, compose and
 * send the email), and a future third caller is plausible (Tema C's password-reset flow
 * shares the same "issue a token, email a link" shape, even though it is a different
 * {@link TokenPurpose}). Keeping this logic in one place means the token format, TTL,
 * and URL/subject conventions can't drift between issuers.</p>
 *
 * <p>Callers decide when to invoke this — e.g. whether a prior unconsumed token must be
 * invalidated first via {@link VerificationTokenPort#deleteByUserIdAndPurpose} is a
 * caller concern (registration never needs to, since no prior token can exist yet;
 * resend always does). This class only issues.</p>
 */
public class EmailVerificationTokenIssuer {

    private static final String EMAIL_TYPE = "EMAIL_VERIFICATION";
    private static final String VERIFICATION_SUBJECT = "Confirm your email";
    private static final Duration VERIFICATION_TOKEN_TTL = Duration.ofHours(24);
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

    public EmailVerificationTokenIssuer(VerificationTokenPort verificationTokenPort,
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
     * Generates a fresh token, persists its hash, and sends the verification email to
     * {@code user}. Does not check for or delete any prior token — see class javadoc.
     *
     * @return the SHA-256 hash of the newly-issued token, as persisted via {@link
     *     VerificationTokenPort#save}. Added for Sword &amp; Shield Tema B review finding
     *     M2: {@code ResendVerificationUseCase} needs this to exclude the just-issued
     *     token when invalidating the user's other {@code EMAIL_VERIFICATION} tokens
     *     (issue-then-delete-others, not delete-then-issue). Callers that don't need it
     *     (e.g. {@code RegisterUserUseCase}, which has no prior token to invalidate) are
     *     free to ignore the return value.
     */
    public String issueAndSend(User user) {
        String plaintextToken = generatePlaintextToken();
        String tokenHash = VerificationTokenHasher.sha256Hex(plaintextToken);
        Instant now = Instant.now(clock);

        verificationTokenPort.save(new VerificationTokenData(
                tokenHash, user.getId(), TokenPurpose.EMAIL_VERIFICATION,
                now.plus(VERIFICATION_TOKEN_TTL), null));

        String verificationUrl = appBaseUrl + "/confirm-email?token=" + plaintextToken;
        String htmlBody = emailContentRenderer.renderVerificationEmail(user.getDisplayName(), verificationUrl);
        emailSender.send(EMAIL_TYPE, new SendEmailCommand(user.getEmail(), VERIFICATION_SUBJECT, htmlBody));

        return tokenHash;
    }

    private String generatePlaintextToken() {
        byte[] randomBytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }
}
