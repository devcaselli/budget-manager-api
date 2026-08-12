package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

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
}
