package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.UserOutput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Registers a new user.
 *
 * <h2>Timing-safe design</h2>
 * <p>BCrypt hashing takes ~200 ms. Without countermeasures, an attacker can distinguish
 * "email already registered" (fast path — no hashing) from "registration succeeded"
 * (slow path — hashing) via response latency, enabling account enumeration.
 * To close this side-channel, a dummy {@code encode} call is always made on the
 * "already exists" path so both branches take comparable time.</p>
 *
 * <h2>Email verification (Sword &amp; Shield B4)</h2>
 * <p>On successful registration only, a verification token is generated and an
 * email-verification email is sent. The "already exists" branch does neither: the REST
 * layer's {@code AuthController.register} already swallows {@link
 * UserAlreadyExistsException} and returns an identical response either way, so the
 * response contract this class must protect is response shape/timing, not "no side effect
 * leaks which branch ran" via token generation or email sending — those have no
 * caller-visible effect at all. Sending
 * a verification email on the duplicate-email branch would either leak account existence
 * (if the caller could ever observe it) or spam an existing user's inbox, with no
 * legitimate purpose (Tema B6's resend flow exists for that need instead). Token
 * generation here (a {@link SecureRandom} draw plus a SHA-256 digest) is on the order of
 * microseconds — negligible next to BCrypt's ~200 ms — so, unlike password hashing,
 * skipping it on the duplicate-email branch does not reopen the timing side-channel A1
 * closed; the existing exactly-once encoder-call assertions remain the load-bearing
 * timing-safety proof.</p>
 */
public class RegisterUserUseCase implements RegisterUserBoundary {

    private static final String EMAIL_TYPE = "EMAIL_VERIFICATION";
    private static final String VERIFICATION_SUBJECT = "Confirm your email";
    private static final Duration VERIFICATION_TOKEN_TTL = Duration.ofHours(24);
    private static final int TOKEN_BYTES = 32; // 256 bits

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final Clock clock;
    private final VerificationTokenPort verificationTokenPort;
    private final BestEffortEmailSender emailSender;
    private final EmailContentRendererPort emailContentRenderer;
    private final String appBaseUrl;
    private final SecureRandom secureRandom;

    public RegisterUserUseCase(UserRepository userRepository,
                                PasswordEncoderPort passwordEncoder,
                                Clock clock,
                                VerificationTokenPort verificationTokenPort,
                                BestEffortEmailSender emailSender,
                                EmailContentRendererPort emailContentRenderer,
                                String appBaseUrl) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.verificationTokenPort = verificationTokenPort;
        this.emailSender = emailSender;
        this.emailContentRenderer = emailContentRenderer;
        this.appBaseUrl = appBaseUrl;
        this.secureRandom = new SecureRandom();
    }

    @Override
    public UserOutput execute(RegisterUserInput input) {
        if (userRepository.existsByEmail(input.email())) {
            // Always hash — equalizes response time with the success path and
            // prevents account enumeration via timing differences.
            passwordEncoder.encode(input.rawPassword());
            throw new UserAlreadyExistsException();
        }

        String passwordHash = passwordEncoder.encode(input.rawPassword());
        User user = User.create(input.email(), passwordHash, input.displayName(), clock);
        User saved = userRepository.save(user);

        issueVerificationTokenAndSendEmail(saved);

        return new UserOutput(saved.getId(), saved.getEmail(), saved.getCreatedAt());
    }

    /**
     * Generates a verification token, persists its hash, and sends the verification email.
     *
     * <p>No prior token can exist for a freshly-created user (the duplicate-email guard
     * above makes this the only registration for this {@code userId}), so this
     * intentionally does not call {@code deleteByUserIdAndPurpose} first — that method
     * exists for Tema B6 (resend) to invalidate a previously-issued, still-unconsumed
     * token before issuing a new one, a situation that cannot occur during registration
     * itself.</p>
     */
    private void issueVerificationTokenAndSendEmail(User user) {
        String plaintextToken = generatePlaintextToken();
        String tokenHash = sha256Hex(plaintextToken);
        Instant now = Instant.now(clock);

        verificationTokenPort.save(new VerificationTokenData(
                tokenHash, user.getId(), TokenPurpose.EMAIL_VERIFICATION,
                now.plus(VERIFICATION_TOKEN_TTL), null));

        String verificationUrl = appBaseUrl + "/confirm-email?token=" + plaintextToken;
        String htmlBody = emailContentRenderer.renderVerificationEmail(user.getDisplayName(), verificationUrl);
        emailSender.send(EMAIL_TYPE, new SendEmailCommand(user.getEmail(), VERIFICATION_SUBJECT, htmlBody));
    }

    private String generatePlaintextToken() {
        byte[] randomBytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is a mandatory JDK algorithm (JLS/JCA baseline) — cannot happen at runtime.
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
