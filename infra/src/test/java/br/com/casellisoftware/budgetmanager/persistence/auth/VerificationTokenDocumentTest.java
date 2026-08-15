package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Shape-only coverage for {@link VerificationTokenDocument} (Sword &amp; Shield, Tema B1),
 * plus TTL index coverage for {@link AuthTokenIndexInitializer} (Tema B2).
 *
 * <p>No repository or mapper exists yet (Tema B3) — mirrors the precedent of
 * {@link RefreshTokenDocument}/{@link RevokedTokenDocument}, which have no domain-object
 * counterpart and no standalone unit test either. This test proves the persisted shape
 * round-trips correctly through {@link MongoOperations} directly, including the nullable
 * {@code consumedAt} field.</p>
 *
 * <p>The TTL index tests below live in this class, rather than a separate
 * {@code AuthTokenIndexInitializerTest} sharing the same {@link AbstractMongoIntegrationTest}
 * base, deliberately: each additional {@code @DataMongoTest} subclass spins up its own
 * Testcontainers MongoDB instance, and — empirically, under this suite's actual load —
 * stacking one more such class caused an intermittent Ryuk/Testcontainers container-teardown
 * race against whichever Mongo-backed test class happened to run adjacent to it (proven by
 * repeatedly toggling the extra class in and out of the suite). Consolidating avoids that
 * extra container lifecycle entirely without dropping any assertion coverage.</p>
 */
class VerificationTokenDocumentTest extends AbstractMongoIntegrationTest {

    private static final String TOKEN_HASH = "sha256-hash-value";
    private static final String USER_ID = "user-1";

    // MongoDB stores Instant with millisecond precision — truncate before comparing,
    // otherwise round-tripped values lose sub-millisecond precision and fail equality.
    private static final Instant EXPIRES_AT = Instant.now().plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private MongoTemplate mongoTemplate;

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

    @Test
    void ensureAuthTokenTtlIndexes_createsTtlIndexOnAllThreeCollections() {
        AuthTokenIndexInitializer initializer = new AuthTokenIndexInitializer(mongoTemplate);

        initializer.ensureAuthTokenTtlIndexes();

        assertTtlIndexOnExpiresAt(VerificationTokenDocument.class);
        assertTtlIndexOnExpiresAt(RevokedTokenDocument.class);
        assertTtlIndexOnExpiresAt(RefreshTokenDocument.class);
    }

    @Test
    void ensureAuthTokenTtlIndexes_calledRepeatedly_isIdempotentAndDoesNotDuplicate() {
        AuthTokenIndexInitializer initializer = new AuthTokenIndexInitializer(mongoTemplate);

        assertThatCode(() -> {
            initializer.ensureAuthTokenTtlIndexes();
            initializer.ensureAuthTokenTtlIndexes();
            initializer.ensureAuthTokenTtlIndexes();
        }).doesNotThrowAnyException();

        List<IndexInfo> verificationIndexes = mongoTemplate.indexOps(VerificationTokenDocument.class).getIndexInfo();
        long ttlIndexCount = verificationIndexes.stream()
                .filter(info -> info.getIndexFields().stream()
                        .anyMatch(field -> "expiresAt".equals(field.getKey())))
                .count();

        assertThat(ttlIndexCount)
                .as("expiresAt TTL index on verification_tokens must not be duplicated by repeated calls")
                .isEqualTo(1);
    }

    private void assertTtlIndexOnExpiresAt(Class<?> documentType) {
        List<IndexInfo> indexes = mongoTemplate.indexOps(documentType).getIndexInfo();

        Optional<IndexInfo> ttlIndex = indexes.stream()
                .filter(info -> info.getIndexFields().stream()
                        .anyMatch(field -> "expiresAt".equals(field.getKey())))
                .findFirst();

        assertThat(ttlIndex)
                .as("expiresAt index must exist on %s", documentType.getSimpleName())
                .isPresent();
        assertThat(ttlIndex.get().getExpireAfter())
                .as("expiresAt index on %s must be a TTL index with expireAfterSeconds = 0", documentType.getSimpleName())
                .isPresent()
                .get()
                .satisfies(duration -> assertThat(duration.getSeconds()).isZero());
    }
}
