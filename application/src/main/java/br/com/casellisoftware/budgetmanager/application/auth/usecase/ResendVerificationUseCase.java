package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.EmailVerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.util.Optional;

/**
 * Requests a fresh email-verification email for a user who did not get, or lost, the
 * original one (Sword &amp; Shield B6).
 *
 * <h2>Anti-enumeration discipline</h2>
 * <p>The caller-visible outcome is identical (same generic response, see {@code
 * AuthController.resendVerification}) across all three server-side branches:</p>
 * <ol>
 *   <li>Email doesn't exist — no-op.</li>
 *   <li>Email exists but {@code emailVerified} is already {@code true} — no-op; there is
 *       nothing left to verify, and re-sending would only leak "this address already has
 *       a verified account" if timing or side effects differed from branch 1.</li>
 *   <li>Email exists and is unverified — the real path: invalidate any prior unconsumed
 *       {@code EMAIL_VERIFICATION} token, then issue and send a new one.</li>
 * </ol>
 *
 * <p>This mirrors the precedent set by {@code RegisterUserUseCase}'s duplicate-email
 * branch and {@code VerifyEmailUseCase}'s uniform-rejection discipline (both Sword &amp;
 * Shield A1/A4/B5): a caller must not be able to distinguish "no such account" from
 * "account already verified" from "account got a real resend" — any of those
 * distinctions would let an attacker enumerate registered or verified email addresses.</p>
 *
 * <h2>Timing</h2>
 * <p>Unlike {@code RegisterUserUseCase}'s BCrypt-hashing timing side-channel (~200 ms,
 * closed with a dummy {@code encode} call), no branch here does anything remotely as
 * expensive. {@link UserRepository#findByEmail} is a single indexed Mongo lookup whose
 * cost does not materially differ between a hit and a miss, and branches 2 and 3 add at
 * most one more indexed lookup/delete plus (branch 3 only) a {@code SecureRandom} draw
 * and a SHA-256 digest — microseconds, not the hundreds of milliseconds that make BCrypt
 * a practical timing oracle. No dummy work is added for branches 1/2 to equalize against
 * branch 3's extra token-issuance work; the existing timing-safety bar on this project is
 * "comparable", and index-lookup-vs-index-lookup-plus-microseconds does not clear the bar
 * for being a practically exploitable oracle. If this judgment changes (e.g. token
 * issuance grows more expensive), revisit by mirroring {@code RegisterUserUseCase}'s
 * dummy-work pattern.</p>
 *
 * <h2>Known gap — no rate limiting</h2>
 * <p>This endpoint has no rate limiting yet (Tema B8). It is a <strong>higher-value abuse
 * target than {@code /auth/verify-email} itself</strong>: an attacker can hammer it to
 * spam a victim's inbox with verification emails, or — even with the generic response —
 * use response timing across many requests to try to statistically distinguish branch 3
 * (real resend, extra work) from branches 1/2 (no-op). B8 rate-limiting this endpoint is
 * more urgent than for most other public endpoints.</p>
 */
public class ResendVerificationUseCase implements ResendVerificationBoundary {

    private final UserRepository userRepository;
    private final VerificationTokenPort verificationTokenPort;
    private final EmailVerificationTokenIssuer verificationTokenIssuer;

    public ResendVerificationUseCase(UserRepository userRepository,
                                      VerificationTokenPort verificationTokenPort,
                                      EmailVerificationTokenIssuer verificationTokenIssuer) {
        this.userRepository = userRepository;
        this.verificationTokenPort = verificationTokenPort;
        this.verificationTokenIssuer = verificationTokenIssuer;
    }

    @Override
    public void execute(ResendVerificationInput input) {
        Optional<User> maybeUser = userRepository.findByEmail(input.email());
        if (maybeUser.isEmpty()) {
            return;
        }

        User user = maybeUser.get();
        if (user.isEmailVerified()) {
            return;
        }

        verificationTokenPort.deleteByUserIdAndPurpose(user.getId(), TokenPurpose.EMAIL_VERIFICATION);
        verificationTokenIssuer.issueAndSend(user);
    }
}
