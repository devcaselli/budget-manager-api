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
 * <p>Sword &amp; Shield Tema B review finding M1: {@link VerificationTokenPort#tryConsume}
 * is the authoritative, atomic gate — a Mongo {@code findAndModify}-style
 * compare-and-swap that sets {@code consumedAt} ONLY WHERE it is still {@code null}.
 * The token is validated (purpose/expiry) first via a plain read, but the actual
 * single-use enforcement happens at the {@code tryConsume} call: only then is the
 * user's {@code emailVerified} flipped, and only if {@code tryConsume} reports it won
 * the race. Two simultaneous requests for the same token can both pass the initial
 * read-only validation, but at most one of them can win {@code tryConsume} — the loser
 * gets the same {@link InvalidOrExpiredTokenException} as any other rejection path,
 * preserving anti-enumeration discipline even under a race. This was a plain
 * fetch-then-resave with no CAS before this fix (see {@code B5}'s original javadoc,
 * preserved in {@link VerificationTokenPort#markConsumed}'s own javadoc) — accepted at
 * the time partly on the assumption that rate-limiting made the race hard to exploit;
 * Tema B review finding C1 showed that assumption didn't hold (the rate limiter itself
 * had a bypass), so this is now closed for real rather than re-documented as accepted
 * risk.</p>
 *
 * <h2>Purpose/expiry now part of the atomic gate (Tema C post-review MAJOR 1)</h2>
 * <p>{@link VerificationTokenPort#tryConsume} now takes {@code purpose} and {@code now}
 * directly, folding both checks into the same CAS filter that already guarded
 * {@code consumedAt}. The read-only checks below (lines checking {@code token.purpose()}
 * and {@code token.expiresAt()}) are kept as a pure UX short-circuit — a faster, more
 * specific rejection before attempting the write — but are no longer the security
 * boundary; {@code tryConsume} itself now rejects a wrong-purpose or expired token even
 * if this pre-check were skipped entirely.</p>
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

        // Atomic gate first: only the caller that genuinely wins the compare-and-swap
        // may proceed to flip emailVerified. A racing loser (consumedAt already set by
        // the winner between our read above and this call) is rejected uniformly. purpose
        // and now are now part of the CAS filter itself (Tema C post-review MAJOR 1) —
        // this call is the real gate, not just a consumedAt flip.
        boolean wonRace = verificationTokenPort.tryConsume(
                tokenHash, TokenPurpose.EMAIL_VERIFICATION, now, now);
        if (!wonRace) {
            throw new InvalidOrExpiredTokenException();
        }

        userRepository.save(user.withEmailVerified(true));
    }
}
