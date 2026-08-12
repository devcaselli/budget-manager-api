package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoOperations;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shape-only coverage for {@link VerificationTokenDocument} (Sword &amp; Shield, Tema B1).
 *
 * <p>No repository or mapper exists yet (Tema B3) — mirrors the precedent of
 * {@link RefreshTokenDocument}/{@link RevokedTokenDocument}, which have no domain-object
 * counterpart and no standalone unit test either. This test proves the persisted shape
 * round-trips correctly through {@link MongoOperations} directly, including the nullable
 * {@code consumedAt} field.</p>
 */
class VerificationTokenDocumentTest extends AbstractMongoIntegrationTest {

    private static final String TOKEN_HASH = "sha256-hash-value";
    private static final String USER_ID = "user-1";

    // MongoDB stores Instant with millisecond precision — truncate before comparing,
    // otherwise round-tripped values lose sub-millisecond precision and fail equality.
    private static final Instant EXPIRES_AT = Instant.now().plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private MongoOperations mongoOperations;

    @Test
    void save_thenFindById_roundTripsAllFieldsWithConsumedAtNull() {
        VerificationTokenDocument document = new VerificationTokenDocument(
                TOKEN_HASH, USER_ID, TokenPurpose.EMAIL_VERIFICATION, EXPIRES_AT, null);

        mongoOperations.save(document);

        VerificationTokenDocument found = mongoOperations.findById(TOKEN_HASH, VerificationTokenDocument.class);

        assertThat(found).isNotNull();
        assertThat(found.getTokenHash()).isEqualTo(TOKEN_HASH);
        assertThat(found.getUserId()).isEqualTo(USER_ID);
        assertThat(found.getPurpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(found.getExpiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(found.getConsumedAt()).isNull();
    }

    @Test
    void save_withConsumedAtSet_roundTrips() {
        Instant consumedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        VerificationTokenDocument document = new VerificationTokenDocument(
                TOKEN_HASH, USER_ID, TokenPurpose.PASSWORD_RESET, EXPIRES_AT, consumedAt);

        mongoOperations.save(document);

        VerificationTokenDocument found = mongoOperations.findById(TOKEN_HASH, VerificationTokenDocument.class);

        assertThat(found).isNotNull();
        assertThat(found.getConsumedAt()).isEqualTo(consumedAt);
        assertThat(found.getPurpose()).isEqualTo(TokenPurpose.PASSWORD_RESET);
    }

    @Test
    void allThreePurposes_persistAndReadBack() {
        for (TokenPurpose purpose : TokenPurpose.values()) {
            String hash = "hash-" + purpose.name();
            mongoOperations.save(new VerificationTokenDocument(hash, USER_ID, purpose, EXPIRES_AT, null));

            VerificationTokenDocument found = mongoOperations.findById(hash, VerificationTokenDocument.class);

            assertThat(found).isNotNull();
            assertThat(found.getPurpose()).isEqualTo(purpose);
        }
    }
}
