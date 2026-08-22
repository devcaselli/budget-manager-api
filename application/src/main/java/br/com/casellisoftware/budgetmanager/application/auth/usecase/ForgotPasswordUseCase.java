package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
 * attacker enumerate registered or verified email addresses.</p>
 *
 * <h2>Timing — async dispatch closes the oracle (Tema C post-review, MAJOR 2)</h2>
 * <p>Branch 3 (verified user) used to call {@link
 * VerificationTokenIssuer#issueAndSendPasswordReset} synchronously — a real, blocking HTTP
 * call to Resend — before returning, while branches 1 and 2 return immediately after a
 * single indexed {@code findByEmail}. That is a genuinely different, and measurable, timing
 * profile between branches: unlike {@code RegisterUserUseCase}, where BCrypt's ~200 ms cost
 * runs on every path and flattens the timing signal, here only the real branch paid the
 * network cost, making it a real (if narrow) account-existence-plus-verification-status
 * oracle. This is now fixed, not merely documented as accepted risk: token issuance and the
 * subsequent invalidation of prior tokens are submitted to {@link AsyncTaskRunnerPort} and
 * {@code execute} returns immediately after submission, before the Resend call — or
 * anything else in that submitted task — actually runs. This collapses the dominant timing
 * term across all three branches (all now return after O(1) indexed work) and is desirable
 * independent of the security angle: a slow or unstable Resend call no longer adds latency
 * to a response the caller receives regardless of what Resend does.</p>
 *
 * <h2>Ordering — issue before delete, now inside the async task</h2>
 * <p>Same lesson as Tema B review finding M2 (originally found in {@code
 * ResendVerificationUseCase}, applied here from the start rather than repeating the
 * mistake): issue the new token first, then invalidate prior unconsumed {@code
 * PASSWORD_RESET} tokens via {@link VerificationTokenPort#deleteByUserIdAndPurposeExcept}.
 * A crash between the two steps leaves at worst two valid tokens (never zero), and both
 * remain single-use regardless via {@code tryConsume}'s CAS gate (Tema C3). Both steps now
 * run inside the same submitted task, off the calling thread, preserving this exact
 * ordering — only the fact that {@code execute} no longer waits for them changed.</p>
 */
public class ForgotPasswordUseCase implements ForgotPasswordBoundary {

    private static final Logger log = LoggerFactory.getLogger(ForgotPasswordUseCase.class);

    private final UserRepository userRepository;
    private final VerificationTokenPort verificationTokenPort;
    private final VerificationTokenIssuer verificationTokenIssuer;
    private final AsyncTaskRunnerPort asyncTaskRunner;

    public ForgotPasswordUseCase(UserRepository userRepository,
                                  VerificationTokenPort verificationTokenPort,
                                  VerificationTokenIssuer verificationTokenIssuer,
                                  AsyncTaskRunnerPort asyncTaskRunner) {
        this.userRepository = userRepository;
        this.verificationTokenPort = verificationTokenPort;
        this.verificationTokenIssuer = verificationTokenIssuer;
        this.asyncTaskRunner = asyncTaskRunner;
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

        // Tema C post-review MAJOR 2: submitted, not awaited — execute() returns as soon
        // as this task is handed off, before the Resend call inside issueAndSendPasswordReset
        // runs, so this branch's response time no longer depends on that call's latency.
        // Failures inside the task are caught and logged here rather than propagated,
        // since nothing is listening by the time they could occur — the caller already
        // has its response.
        asyncTaskRunner.execute(() -> {
            try {
                String newTokenHash = verificationTokenIssuer.issueAndSendPasswordReset(user);
                verificationTokenPort.deleteByUserIdAndPurposeExcept(
                        user.getId(), TokenPurpose.PASSWORD_RESET, newTokenHash);
            } catch (RuntimeException e) {
                log.error("Failed to issue/send password reset token for user {}: {}",
                        user.getId(), e.getMessage(), e);
            }
        });
    }
}
