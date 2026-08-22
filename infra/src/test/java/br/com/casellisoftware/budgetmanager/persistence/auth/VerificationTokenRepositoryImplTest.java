package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@Import(VerificationTokenRepositoryImpl.class)
class VerificationTokenRepositoryImplTest extends AbstractMongoIntegrationTest {

    private static final String TOKEN_HASH = "test-token-hash";
    private static final String USER_ID = "user-1";
    private static final Instant EXPIRES_AT =
            Instant.now().plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private VerificationTokenRepositoryImpl repository;

    // -----------------------------------------------------------------------
    // save + findByTokenHash
    // -----------------------------------------------------------------------

    @Test
    void save_thenFindByTokenHash_returnsCorrectData() {
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        Optional<VerificationTokenData> found = repository.findByTokenHash(TOKEN_HASH);

        assertThat(found).isPresent();
        assertThat(found.get().tokenHash()).isEqualTo(TOKEN_HASH);
        assertThat(found.get().userId()).isEqualTo(USER_ID);
        assertThat(found.get().purpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(found.get().expiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(found.get().consumedAt()).isNull();
    }

    @Test
    void findByTokenHash_unknownHash_returnsEmpty() {
        assertThat(repository.findByTokenHash("unknown-hash")).isEmpty();
    }

    // -----------------------------------------------------------------------
    // markConsumed (Sword & Shield B5)
    // -----------------------------------------------------------------------

    @Test
    void markConsumed_existingToken_setsConsumedAtAndPreservesOtherFields() {
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        Instant consumedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        repository.markConsumed(TOKEN_HASH, consumedAt);

        VerificationTokenData found = repository.findByTokenHash(TOKEN_HASH).orElseThrow();
        assertThat(found.consumedAt()).isEqualTo(consumedAt);
        assertThat(found.userId()).isEqualTo(USER_ID);
        assertThat(found.purpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(found.expiresAt()).isEqualTo(EXPIRES_AT);
    }

    @Test
    void markConsumed_unknownTokenHash_noException() {
        repository.markConsumed("unknown-hash", Instant.now()); // must not throw
    }

    // -----------------------------------------------------------------------
    // deleteAllByUserId
    // -----------------------------------------------------------------------

    @Test
    void deleteAllByUserId_removesAllTokensForUser_leavesOtherUsersIntact() {
        repository.save(new VerificationTokenData(
                "hash-1", USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-2", USER_ID, TokenPurpose.PASSWORD_RESET, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-other-user", "user-2", TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        repository.deleteAllByUserId(USER_ID);

        assertThat(repository.findByTokenHash("hash-1")).isEmpty();
        assertThat(repository.findByTokenHash("hash-2")).isEmpty();
        assertThat(repository.findByTokenHash("hash-other-user")).isPresent();
    }

    @Test
    void deleteAllByUserId_unknownUser_noException() {
        repository.deleteAllByUserId("ghost-user"); // must not throw
    }

    // -----------------------------------------------------------------------
    // deleteByUserIdAndPurpose
    // -----------------------------------------------------------------------

    @Test
    void deleteByUserIdAndPurpose_removesOnlyMatchingUserAndPurpose() {
        repository.save(new VerificationTokenData(
                "hash-match", USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-same-user-different-purpose", USER_ID, TokenPurpose.PASSWORD_RESET, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-different-user-same-purpose", "user-2", TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        repository.deleteByUserIdAndPurpose(USER_ID, TokenPurpose.EMAIL_VERIFICATION);

        assertThat(repository.findByTokenHash("hash-match")).isEmpty();
        assertThat(repository.findByTokenHash("hash-same-user-different-purpose")).isPresent();
        assertThat(repository.findByTokenHash("hash-different-user-same-purpose")).isPresent();
    }

    @Test
    void deleteByUserIdAndPurpose_noMatch_noExceptionAndLeavesOthersIntact() {
        repository.save(new VerificationTokenData(
                "hash-untouched", USER_ID, TokenPurpose.PASSWORD_RESET, EXPIRES_AT, null));

        repository.deleteByUserIdAndPurpose(USER_ID, TokenPurpose.ACCOUNT_DELETION); // must not throw

        assertThat(repository.findByTokenHash("hash-untouched")).isPresent();
    }

    // -----------------------------------------------------------------------
    // deleteByUserIdAndPurposeExcept (Sword & Shield Tema B review, M2)
    // -----------------------------------------------------------------------

    @Test
    void deleteByUserIdAndPurposeExcept_removesMatchingTokens_exceptExcludedOne() {
        repository.save(new VerificationTokenData(
                "hash-old", USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-new", USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-same-user-different-purpose", USER_ID, TokenPurpose.PASSWORD_RESET, EXPIRES_AT, null));
        repository.save(new VerificationTokenData(
                "hash-different-user", "user-2", TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        repository.deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.EMAIL_VERIFICATION, "hash-new");

        assertThat(repository.findByTokenHash("hash-old")).isEmpty();
        assertThat(repository.findByTokenHash("hash-new")).isPresent();
        assertThat(repository.findByTokenHash("hash-same-user-different-purpose")).isPresent();
        assertThat(repository.findByTokenHash("hash-different-user")).isPresent();
    }

    @Test
    void deleteByUserIdAndPurposeExcept_noOtherTokens_noExceptionAndExcludedSurvives() {
        repository.save(new VerificationTokenData(
                "hash-only", USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        repository.deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.EMAIL_VERIFICATION, "hash-only");

        assertThat(repository.findByTokenHash("hash-only")).isPresent();
    }

    // -----------------------------------------------------------------------
    // tryConsume (Sword & Shield Tema B review, M1 — atomic compare-and-swap)
    // -----------------------------------------------------------------------

    @Test
    void tryConsume_unconsumedToken_returnsTrueAndSetsConsumedAt() {
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));
        Instant consumedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);

        boolean won = repository.tryConsume(
                TOKEN_HASH, TokenPurpose.EMAIL_VERIFICATION, consumedAt, consumedAt);

        assertThat(won).isTrue();
        VerificationTokenData found = repository.findByTokenHash(TOKEN_HASH).orElseThrow();
        assertThat(found.consumedAt()).isEqualTo(consumedAt);
        assertThat(found.userId()).isEqualTo(USER_ID);
        assertThat(found.purpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(found.expiresAt()).isEqualTo(EXPIRES_AT);
    }

    @Test
    void tryConsume_alreadyConsumedToken_returnsFalseAndDoesNotOverwriteConsumedAt() {
        Instant firstConsumedAt = Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.MILLIS);
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, firstConsumedAt));

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        boolean won = repository.tryConsume(TOKEN_HASH, TokenPurpose.EMAIL_VERIFICATION, now, now);

        assertThat(won).isFalse();
        assertThat(repository.findByTokenHash(TOKEN_HASH).orElseThrow().consumedAt())
                .isEqualTo(firstConsumedAt);
    }

    @Test
    void tryConsume_unknownTokenHash_returnsFalse_noException() {
        Instant now = Instant.now();
        boolean won = repository.tryConsume(
                "unknown-hash", TokenPurpose.EMAIL_VERIFICATION, now, now); // must not throw

        assertThat(won).isFalse();
    }

    /**
     * Sword &amp; Shield Tema C post-review, MAJOR 1: proves the PORT itself — not just
     * the calling use case — rejects an expired token. A token is populated directly in
     * the repository with {@code expiresAt} already in the past, then {@code tryConsume}
     * is called directly (bypassing any use-case-level pre-check) with a {@code now} after
     * that expiry. Before this fix, {@code tryConsume}'s CAS filter didn't look at
     * {@code expiresAt} at all, so this exact call would have returned {@code true} and
     * consumed an expired token — safe only because every current caller happened to
     * pre-check expiry first. This test proves the gate is safe by construction, not by
     * caller discipline.
     */
    @Test
    void tryConsume_expiredToken_rejectedByPortItself_regardlessOfCallerPreCheck() {
        Instant past = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.PASSWORD_RESET, past, null));

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        boolean won = repository.tryConsume(TOKEN_HASH, TokenPurpose.PASSWORD_RESET, now, now);

        assertThat(won).isFalse();
        assertThat(repository.findByTokenHash(TOKEN_HASH).orElseThrow().consumedAt()).isNull();
    }

    /**
     * Sword &amp; Shield Tema C post-review, MAJOR 1: proves the PORT itself rejects a
     * token whose {@code purpose} doesn't match the one requested, independent of any
     * use-case-level pre-check. A token is saved as {@code EMAIL_VERIFICATION} and
     * {@code tryConsume} is called directly requesting {@code PASSWORD_RESET} — the CAS
     * filter must reject it and leave the token unconsumed.
     */
    @Test
    void tryConsume_wrongPurpose_rejectedByPortItself_regardlessOfCallerPreCheck() {
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        boolean won = repository.tryConsume(TOKEN_HASH, TokenPurpose.PASSWORD_RESET, now, now);

        assertThat(won).isFalse();
        assertThat(repository.findByTokenHash(TOKEN_HASH).orElseThrow().consumedAt()).isNull();
    }

    /**
     * Required regression test for M1: a genuine concurrency race, not a sequential
     * "call twice" test (that's {@link #tryConsume_alreadyConsumedToken_returnsFalseAndDoesNotOverwriteConsumedAt},
     * which proves replay-after-completion, not the race itself). Two threads race
     * {@code tryConsume} on the SAME still-unconsumed token hash, synchronized via a
     * {@link CountDownLatch} so both call {@code tryConsume} as close to simultaneously
     * as the JVM allows. Against a real MongoDB (Testcontainers, not a mock), Mongo's
     * {@code findAndModify} is document-level atomic, so exactly one thread must observe
     * {@code true} and the other {@code false} — never both true (double-consume) and
     * never both false (the token silently unconsumable).
     */
    @Test
    void tryConsume_concurrentRaceOnSameToken_exactlyOneWinner() throws Exception {
        repository.save(new VerificationTokenData(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null));

        int threadCount = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger(0);

        try {
            List<Future<Boolean>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threadCount; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    Instant attemptNow = Instant.now().truncatedTo(ChronoUnit.MILLIS);
                    boolean won = repository.tryConsume(
                            TOKEN_HASH, TokenPurpose.EMAIL_VERIFICATION, attemptNow, attemptNow);
                    if (won) {
                        winners.incrementAndGet();
                    }
                    return won;
                }));
            }

            ready.await(5, TimeUnit.SECONDS);
            go.countDown(); // release all threads at once
            for (Future<Boolean> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdown();
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(repository.findByTokenHash(TOKEN_HASH).orElseThrow().consumedAt()).isNotNull();
    }
}
