package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.util.Optional;

/**
 * Requests a password-reset email for a user who forgot their password (Sword &amp;
 * Shield C1).
 *
 * <h2>Why the unverified branch is a no-op (not a judgment call — a confirmed decision)</h2>
 * <p>Unlike email verification (soft — login is allowed before confirming), password
 * reset is one of the two flows the epic's confirmed decisions explicitly gate on a
 * confirmed email: "Login antes de confirmar email: Permitido (soft verification) — banner
 * no shell, <strong>só reset de senha e deleção de conta exigem email confirmado</strong>"
 * (README.md, Decisões confirmadas; mirrored in backend-tasks.md §1). Sending a
 * password-reset link to an address that was never confirmed as the account owner's is
 * exactly the case that gate exists to prevent — if the email on file is not genuinely
 * the owner's, letting a reset link go to it is an account-takeover vector, not a
 * legitimate recovery path. This makes {@code emailVerified} a real second branch here,
 * not a cosmetic one, unlike {@code ResendVerificationUseCase} where "already verified"
 * is a no-op for a different reason (nothing left to verify).</p>
 *
 * <h2>Anti-enumeration discipline</h2>
 * <p>The caller-visible outcome is identical (same generic response, see {@code
 * AuthController.forgotPassword}) across all three server-side branches:</p>
 * <ol>
 *   <li>Email doesn't exist — no-op.</li>
 *   <li>Email exists but {@code emailVerified} is {@code false} — no-op; see above.</li>
 *   <li>Email exists and is verified — the real path: issue and send a {@code
 *       PASSWORD_RESET} token, then invalidate any other prior unconsumed one.</li>
 * </ol>
 *
 * <p>This mirrors the precedent set by {@link ResendVerificationUseCase} (Sword &amp;
 * Shield B6): a caller must not be able to distinguish "no such account" from "account not
 * yet verified" from "a real reset email was sent" — any such distinction would let an
 * attacker enumerate registered or verified email addresses. Timing reasoning is identical
 * to {@code ResendVerificationUseCase}'s (single indexed lookup plus, on the real branch,
 * microseconds of extra token-issuance work — not a practically exploitable oracle next to
 * BCrypt's ~200 ms bar already established by {@code RegisterUserUseCase}).</p>
 *
 * <h2>Ordering — issue before delete</h2>
 * <p>Same lesson as Tema B review finding M2 (originally found in {@code
 * ResendVerificationUseCase}, applied here from the start rather than repeating the
 * mistake): issue the new token first, then invalidate prior unconsumed {@code
 * PASSWORD_RESET} tokens via {@link VerificationTokenPort#deleteByUserIdAndPurposeExcept}.
 * A crash between the two steps leaves at worst two valid tokens (never zero), and both
 * remain single-use regardless via {@code tryConsume}'s CAS gate (Tema C3).</p>
 */
public class ForgotPasswordUseCase implements ForgotPasswordBoundary {

    private final UserRepository userRepository;
    private final VerificationTokenPort verificationTokenPort;
    private final VerificationTokenIssuer verificationTokenIssuer;

    public ForgotPasswordUseCase(UserRepository userRepository,
                                  VerificationTokenPort verificationTokenPort,
                                  VerificationTokenIssuer verificationTokenIssuer) {
        this.userRepository = userRepository;
        this.verificationTokenPort = verificationTokenPort;
        this.verificationTokenIssuer = verificationTokenIssuer;
    }

    @Override
    public void execute(ForgotPasswordInput input) {
        Optional<User> maybeUser = userRepository.findByEmail(input.email());
        if (maybeUser.isEmpty()) {
            return;
        }

        User user = maybeUser.get();
        if (!user.isEmailVerified()) {
            return;
        }

        String newTokenHash = verificationTokenIssuer.issueAndSendPasswordReset(user);
        verificationTokenPort.deleteByUserIdAndPurposeExcept(
                user.getId(), TokenPurpose.PASSWORD_RESET, newTokenHash);
    }
}
