package br.com.casellisoftware.budgetmanager.application.auth.boundary;

import java.time.Instant;
import java.util.Optional;

/**
 * Port for opaque refresh token lifecycle management.
 *
 * <p>Refresh tokens are stored as opaque UUIDs in a TTL-indexed MongoDB collection.
 * Each token is single-use: consuming it immediately invalidates it and the caller
 * is responsible for issuing a replacement.</p>
 */
public interface RefreshTokenPort {

    /**
     * Persists a new refresh token bound to the given user.
     *
     * @param token     the opaque token value (UUID)
     * @param userId    owner of the token
     * @param email     owner's email — carried so the use case can re-issue an access token
     *                  without a database round-trip to the user collection
     * @param expiresAt token expiry instant — used as TTL index target
     */
    void save(String token, String userId, String email, Instant expiresAt);

    /**
     * Looks up a refresh token by its value.
     *
     * <p>Returns {@link Optional#empty()} when the token does not exist or has
     * already been consumed/expired.</p>
     *
     * @implNote Time complexity: O(1) — single indexed document lookup.
     */
    Optional<RefreshTokenData> findByToken(String token);

    /**
     * Deletes a refresh token, rendering it permanently unusable.
     *
     * <p>Must be called before issuing a replacement to enforce single-use semantics.</p>
     */
    void delete(String token);

    /**
     * Deletes every refresh token belonging to the given user — revokes all of that
     * user's active sessions in one call.
     *
     * <p>Added for Sword &amp; Shield Tema C4: a password reset must invalidate every
     * outstanding refresh token for the account, not just the one used in the current
     * request, following the same {@code deleteAllByUserId} naming convention already
     * established by {@link VerificationTokenPort#deleteAllByUserId}. No-op if the user
     * has no refresh tokens — mirrors the dumb-adapter, caller-checks-existence
     * convention used throughout this port ({@link #delete} above).</p>
     *
     * <p>Does NOT revoke already-issued access tokens (JWTs) — those are stateless and
     * self-expire per {@code app.jwt.expiration-seconds} (900s / 15 min in this
     * project). See {@code ResetPasswordUseCase}'s javadoc for the full reasoning on why
     * that window is accepted rather than closed here.</p>
     *
     * @implNote Time complexity: O(log n + k) where n is the collection size and k the
     *     number of matched documents — requires a {@code userId} index on
     *     {@code refresh_tokens} (added alongside this method by
     *     {@code AuthTokenIndexInitializer}); without it this would be an unindexed
     *     O(n) collection scan on a shared, unbounded-growth collection.
     */
    void deleteAllByUserId(String userId);
}
