package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenHasher;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailInput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.time.Clock;
import java.time.Instant;

/**
 * Consumes a plaintext email-verification token (Sword &amp; Shield B5).
 *
 * <h2>Anti-enumeration discipline</h2>
 * <p>Every rejection path — unknown token hash, expired token, already-consumed token,
 * wrong {@link TokenPurpose} — throws the same {@link InvalidOrExpiredTokenException}
 * with the same generic message. This mirrors the {@code InvalidCredentialsException}
 * precedent from Sword &amp; Shield A1/A4: a caller must not be able to distinguish
 * "this token never existed" from "this token already got used by someone else" from
 * "this was a password-reset token, not an email-verification one" — any of those
 * distinctions leaked back to an attacker would aid token-guessing or account probing.</p>
 *
 * <h2>Single-use enforcement</h2>
 * <p>The token is looked up, validated, and then marked consumed via
 * {@link VerificationTokenPort#markConsumed}. There is no compare-and-swap here: a
 * genuine race between two concurrent requests for the same still-valid token could
 * both pass validation before either marks it consumed. Accepted for B5 — the
 * verification link is emailed to one address and normally opened once; closing this
 * race would need either a Mongo findAndModify-style atomic consume or an optimistic
 * lock, neither of which {@link VerificationTokenPort} currently exposes. Flagged as a
 * candidate hardening item, not a blocker for this task.</p>
 */
public class VerifyEmailUseCase implements VerifyEmailBoundary {

    private final VerificationTokenPort verificationTokenPort;
    private final UserRepository userRepository;
    private final Clock clock;

    public VerifyEmailUseCase(VerificationTokenPort verificationTokenPort,
                               UserRepository userRepository,
                               Clock clock) {
        this.verificationTokenPort = verificationTokenPort;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    public void execute(VerifyEmailInput input) {
        String tokenHash = VerificationTokenHasher.sha256Hex(input.plaintextToken());
        Instant now = Instant.now(clock);

        VerificationTokenData token = verificationTokenPort.findByTokenHash(tokenHash)
                .orElseThrow(InvalidOrExpiredTokenException::new);

        if (token.purpose() != TokenPurpose.EMAIL_VERIFICATION) {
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

        userRepository.save(user.withEmailVerified(true));
        verificationTokenPort.markConsumed(tokenHash, now);
    }
}
