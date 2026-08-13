package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.EmailVerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.UserOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException;

import java.time.Clock;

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
 * email-verification email is sent, via the shared {@link EmailVerificationTokenIssuer}
 * (extracted in B6 once {@link ResendVerificationUseCase} became a second caller needing
 * the identical "generate token, save, compose, send" sequence). The "already exists"
 * branch does neither: the REST layer's {@code AuthController.register} already swallows
 * {@link UserAlreadyExistsException} and returns an identical response either way, so the
 * response contract this class must protect is response shape/timing, not "no side effect
 * leaks which branch ran" via token generation or email sending — those have no
 * caller-visible effect at all. Sending
 * a verification email on the duplicate-email branch would either leak account existence
 * (if the caller could ever observe it) or spam an existing user's inbox, with no
 * legitimate purpose (Tema B6's resend flow exists for that need instead). Token
 * generation here (a {@code SecureRandom} draw plus a SHA-256 digest) is on the order of
 * microseconds — negligible next to BCrypt's ~200 ms — so, unlike password hashing,
 * skipping it on the duplicate-email branch does not reopen the timing side-channel A1
 * closed; the existing exactly-once encoder-call assertions remain the load-bearing
 * timing-safety proof.</p>
 *
 * <p>No prior token can exist for a freshly-created user (the duplicate-email guard above
 * makes this the only registration for this {@code userId}), so this never calls {@code
 * deleteByUserIdAndPurpose} first — that method exists for Tema B6 (resend) to invalidate
 * a previously-issued, still-unconsumed token before issuing a new one, a situation that
 * cannot occur during registration itself.</p>
 */
public class RegisterUserUseCase implements RegisterUserBoundary {

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final Clock clock;
    private final EmailVerificationTokenIssuer verificationTokenIssuer;

    public RegisterUserUseCase(UserRepository userRepository,
                                PasswordEncoderPort passwordEncoder,
                                Clock clock,
                                EmailVerificationTokenIssuer verificationTokenIssuer) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.verificationTokenIssuer = verificationTokenIssuer;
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

        verificationTokenIssuer.issueAndSend(saved);

        return new UserOutput(saved.getId(), saved.getEmail(), saved.getCreatedAt());
    }
}
