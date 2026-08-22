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
     * {@code consumedAt}, but ONLY if it is not already consumed, matches the given
     * {@code purpose}, AND has not yet expired as of {@code now} — an atomic (Mongo
     * {@code findAndModify}-style) compare-and-swap on
     * {@code {tokenHash, consumedAt == null, purpose, expiresAt > now}}, not a
     * read-then-write.
     *
     * <p>Added for Sword &amp; Shield Tema B review finding M1: {@link #markConsumed}
     * below is a plain fetch-then-resave with no CAS, so two concurrent callers can both
     * observe {@code consumedAt == null}, both pass validation, and both "win" — the
     * second write silently clobbers the first's {@code consumedAt}. Callers that need
     * single-use enforced under concurrency (i.e. anything gating a security-relevant
     * side effect on "this token has never been consumed before") must use this method
     * as the authoritative gate, not {@link #findByTokenHash} + a manual
     * {@code consumedAt != null} check followed by {@link #markConsumed}.</p>
     *
     * <p>Extended for Sword &amp; Shield Tema C post-review (2 MAJOR fix round, finding
     * MAJOR 1): {@code purpose} and {@code expiresAt} used to be validated only by a
     * separate, non-atomic read performed by the caller BEFORE calling this method (see
     * {@code ResetPasswordUseCase}/{@code VerifyEmailUseCase}'s original javadoc). That
     * left a real, if narrow, race window — a token could cross {@code expiresAt} between
     * the caller's read and this call, and nothing in this method's signature stopped a
     * wrong-purpose token from being consumed; it only worked because every existing
     * caller remembered to pre-check. Folding both checks into the CAS filter itself makes
     * this method the sole, genuinely-by-construction security gate its javadoc already
     * claimed to be — a future caller (e.g. Tema E's {@code ACCOUNT_DELETION} flow) cannot
     * silently reintroduce the race by forgetting a pre-check, because there is no longer
     * a pre-check to forget. Callers should still perform the equivalent read-only checks
     * before calling this method purely for UX (a specific, timely rejection message) —
     * that pre-check is no longer a security boundary, only a short-circuit.</p>
     *
     * @param now the instant against which {@code expiresAt} is compared — SHOULD come
     *     from the caller's injected {@link java.time.Clock}, never a raw
     *     {@code Instant.now()}, so tests can control it deterministically.
     * @return {@code true} if this call was the one that consumed the token (i.e. it was
     *     found, unconsumed, of the given {@code purpose}, not yet expired as of
     *     {@code now}, and is now marked consumed by this call); {@code false} otherwise —
     *     the hash doesn't exist, was already consumed, has the wrong purpose, or has
     *     expired. Callers cannot and should not distinguish those {@code false} cases
     *     from the return value alone — same anti-enumeration discipline as {@link
     *     br.com.casellisoftware.budgetmanager.application.auth.usecase.VerifyEmailUseCase}.
     */
    boolean tryConsume(String tokenHash, TokenPurpose purpose, Instant now, Instant consumedAt);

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
     *
     * @deprecated Not atomic — a plain fetch-then-resave, vulnerable to the concurrent
     *     double-consume race described in {@link #tryConsume}. Kept only because no
     *     remaining caller in this codebase still uses it for a security-relevant gate
     *     (Tema B review M1 moved {@link
     *     br.com.casellisoftware.budgetmanager.application.auth.usecase.VerifyEmailUseCase}
     *     onto {@link #tryConsume}); do not introduce a new caller of this method for
     *     anything that needs single-use enforced under concurrency.
     */
    @Deprecated
    void markConsumed(String tokenHash, Instant consumedAt);

    /**
     * Deletes every verification token belonging to the given user, regardless of
     * {@link TokenPurpose}.
     *
     * <p>Not yet consumed by any use case — reserved for Tema E (account deletion).</p>
     *
     * @implNote Time complexity: O(log n + k) where n is the collection size and k the
     *     number of matched documents — backed by the compound {@code {userId, purpose}}
     *     index created by {@code AuthTokenIndexInitializer} (Sword &amp; Shield Tema B
     *     review finding M3; before that index existed this was an unindexed O(n)
     *     collection scan on the shared {@code verification_tokens} collection).
     */
    void deleteAllByUserId(String userId);

    /**
     * Deletes every verification token belonging to the given user that matches the
     * given purpose, leaving tokens of other purposes (and other users' tokens) intact.
     *
     * <p>Not yet consumed by any use case — reserved for Tema B4+, to invalidate any
     * prior unconsumed token of the same purpose when a new one is issued.</p>
     *
     * @implNote Time complexity: O(log n + k) — see {@link #deleteAllByUserId}'s
     *     {@code @implNote}; same compound index covers this query too.
     */
    void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose);

    /**
     * Deletes every verification token belonging to the given user that matches the
     * given purpose, EXCEPT the one identified by {@code excludeTokenHash}, leaving
     * tokens of other purposes/users (and the excluded token itself) intact.
     *
     * <p>Added for Sword &amp; Shield Tema B review finding M2: {@link
     * br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase}
     * used to delete-then-issue, leaving a window with zero valid tokens if the process
     * died between the two steps. Reordering to issue-then-delete-others (via this
     * method) means the new token always exists in Mongo before any old one is removed —
     * worst case on a crash is a brief window with two valid tokens (the new one plus a
     * stale one that should have been invalidated), never zero. Both tokens remain
     * single-use regardless, so the extra window is strictly safer than the alternative,
     * not merely equally safe.</p>
     *
     * @implNote Time complexity: O(log n + k) — see {@link #deleteAllByUserId}'s
     *     {@code @implNote}; same compound index covers this query too (the
     *     {@code tokenHash} exclusion is an equality filter on the document {@code @Id},
     *     applied after the index narrows to the user+purpose matches).
     */
    void deleteByUserIdAndPurposeExcept(String userId, TokenPurpose purpose, String excludeTokenHash);
}
