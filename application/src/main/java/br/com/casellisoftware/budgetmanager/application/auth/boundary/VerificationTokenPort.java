package br.com.casellisoftware.budgetmanager.application.auth.boundary;

import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.time.Instant;
import java.util.Optional;

/**
 * Port for opaque verification token persistence — backs email verification, password
 * reset, and account deletion confirmation flows (Sword &amp; Shield, Tema B/C/E).
 *
 * <p>Traffics in {@link VerificationTokenData} rather than the {@code infra}-owned
 * {@code VerificationTokenDocument}: {@code application} depends on {@code domain} only
 * and cannot see {@code infra} types, so the boundary record mirrors the persisted shape
 * 1:1 — the same pattern already used by {@link RefreshTokenPort} /
 * {@link RefreshTokenData}, since Tema B1 established verification tokens as
 * document-only with no richer domain object to project from/to.</p>
 *
 * <p>Token generation and hashing are out of scope for this port (Tema B4); this only
 * defines the persistence capability.</p>
 */
public interface VerificationTokenPort {

    /**
     * Persists a verification token. Overwrites any existing token with the same
     * {@code tokenHash}.
     */
    void save(VerificationTokenData token);

    /**
     * Looks up a verification token by its hash.
     *
     * <p>Returns {@link Optional#empty()} when no token with that hash exists. Callers
     * are responsible for checking expiry/consumption state on the returned data.</p>
     *
     * @implNote Time complexity: O(1) — single indexed document lookup ({@code tokenHash}
     *     is the document {@code @Id}).
     */
    Optional<VerificationTokenData> findByTokenHash(String tokenHash);

    /**
     * Marks the token identified by {@code tokenHash} as consumed, stamping
     * {@code consumedAt}. Enforces single-use: once consumed, {@link #findByTokenHash}
     * still returns the token (callers must check {@code consumedAt != null} themselves,
     * same as they already must check {@code expiresAt}), but it can never be consumed
     * again in a way that would silently overwrite an earlier {@code consumedAt}.
     *
     * <p>No-op if {@code tokenHash} does not exist — mirrors the dumb-adapter,
     * caller-checks-existence convention used by {@code deleteAllByUserId} /
     * {@code deleteByUserIdAndPurpose} above (Sword &amp; Shield B5, email verification).</p>
     */
    void markConsumed(String tokenHash, Instant consumedAt);

    /**
     * Deletes every verification token belonging to the given user, regardless of
     * {@link TokenPurpose}.
     *
     * <p>Not yet consumed by any use case — reserved for Tema E (account deletion).</p>
     */
    void deleteAllByUserId(String userId);

    /**
     * Deletes every verification token belonging to the given user that matches the
     * given purpose, leaving tokens of other purposes (and other users' tokens) intact.
     *
     * <p>Not yet consumed by any use case — reserved for Tema B4+, to invalidate any
     * prior unconsumed token of the same purpose when a new one is issued.</p>
     */
    void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose);
}
