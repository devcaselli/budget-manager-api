package br.com.casellisoftware.budgetmanager.persistence.user;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.AuthenticateUserUseCase;
import br.com.casellisoftware.budgetmanager.configs.security.BCryptPasswordEncoderAdapter;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.persistence.auth.RefreshTokenRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapper;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapperImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sword & Shield A2 — proves the "leave null, don't block login" backfill decision
 * for pre-existing {@code UserDocument}s is actually implemented, not just assumed.
 *
 * <p>A document is inserted directly via {@link MongoOperations}, deliberately
 * bypassing {@link User}/{@link UserPersistenceMapper} construction, so that
 * {@code displayName}, {@code emailVerified}, {@code totpSecret} and
 * {@code recoveryCodeHashes} are genuinely absent from the stored BSON — exactly
 * what a real pre-A1 document looks like in Mongo. Spring Data then has to
 * deserialize that document with no help from application code.</p>
 */
@Import({UserRepositoryImpl.class, UserPersistenceMapperImpl.class, RefreshTokenRepositoryImpl.class})
class LegacyUserBackfillIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String LEGACY_EMAIL    = "legacy-user@example.com";
    private static final String RAW_PASSWORD    = "correct horse battery staple";
    private static final String LEGACY_PASSWORD_HASH =
            new BCryptPasswordEncoder(12).encode(RAW_PASSWORD);

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private UserRepositoryImpl userRepository;

    @Autowired
    private UserMongoRepository userMongoRepository;

    @Autowired
    private RefreshTokenRepositoryImpl refreshTokenRepository;

    // UserDocument is not covered by AbstractMongoIntegrationTest.cleanDatabase()
    // (auth-related collections are cleaned per their own test classes' needs), so
    // this test cleans up its own fixed-id document between runs to avoid a
    // duplicate-key collision from a prior test in this class.
    @BeforeEach
    void cleanUsers() {
        mongoOperations.remove(new Query(), UserDocument.class);
    }

    /**
     * Inserts a document containing ONLY the pre-A1 fields (id/email/passwordHash/
     * createdAt), the same shape every account created before Sword & Shield has in
     * production. The four A1 fields are never set, so Mongo genuinely omits them
     * from the stored BSON rather than persisting them as explicit nulls.
     */
    private String insertLegacyDocument() {
        UserDocument legacy = new UserDocument();
        legacy.setId("legacy-user-1");
        legacy.setEmail(LEGACY_EMAIL);
        legacy.setPasswordHash(LEGACY_PASSWORD_HASH);
        legacy.setCreatedAt(LocalDateTime.of(2025, 1, 1, 0, 0));
        // displayName, emailVerified, totpSecret, recoveryCodeHashes deliberately untouched.
        mongoOperations.insert(legacy);
        return legacy.getId();
    }

    // -----------------------------------------------------------------------
    // (a) Reads without exception, with the documented null/default shape
    // -----------------------------------------------------------------------

    @Test
    void legacyDocument_readsWithoutException_withDocumentedNullDefaults() {
        insertLegacyDocument();

        User user = userRepository.findByEmail(LEGACY_EMAIL).orElseThrow();

        assertThat(user.getEmail()).isEqualTo(LEGACY_EMAIL);
        assertThat(user.getPasswordHash()).isEqualTo(LEGACY_PASSWORD_HASH);
        assertThat(user.getDisplayName()).isNull();
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getTotpSecret()).isNull();
        assertThat(user.getRecoveryCodeHashes()).isNull();
    }

    @Test
    void legacyDocument_rawFetchViaMongoRepository_alsoReadsWithoutException() {
        String id = insertLegacyDocument();

        UserDocument fetched = userMongoRepository.findById(id).orElseThrow();

        assertThat(fetched.getDisplayName()).isNull();
        assertThat(fetched.isEmailVerified()).isFalse();
        assertThat(fetched.getTotpSecret()).isNull();
        assertThat(fetched.getRecoveryCodeHashes()).isNull();
    }

    // -----------------------------------------------------------------------
    // (b) Can authenticate through the real use case despite the nulls
    // -----------------------------------------------------------------------

    private AuthenticateUserUseCase newAuthenticateUseCase() {
        return new AuthenticateUserUseCase(
                userRepository,
                new BCryptPasswordEncoderAdapter(),
                (userId, email, displayName, emailVerified) ->
                        new TokenOutput("access-token", "Bearer", 900, null, 0, displayName, emailVerified),
                refreshTokenRepository,
                604_800L
        );
    }

    @Test
    void legacyUser_authenticatesSuccessfully_despiteNullDisplayNameAndUnverifiedEmail() {
        insertLegacyDocument();

        TokenOutput result = newAuthenticateUseCase().execute(new AuthInput(LEGACY_EMAIL, RAW_PASSWORD));

        assertThat(result.accessToken()).isEqualTo("access-token");
        assertThat(result.refreshToken()).isNotBlank();
        // Sword & Shield A5: a legacy user with displayName=null must not surface a
        // fabricated or empty name — the token output carries null straight through.
        assertThat(result.displayName()).isNull();

        // Prove the refresh token was actually persisted through the real
        // RefreshTokenRepositoryImpl, not just returned in-memory — the full
        // authenticate path, not only the access-token half, works for a legacy user.
        assertThat(refreshTokenRepository.findByToken(result.refreshToken())).isPresent();

        // The property under test: emailVerified=false and displayName=null did not
        // block login. If AuthenticateUserUseCase (or anything it calls) ever starts
        // gating on emailVerified, this assertion is what will catch it.
        User authenticatedUser = userRepository.findByEmail(LEGACY_EMAIL).orElseThrow();
        assertThat(authenticatedUser.isEmailVerified()).isFalse();
        assertThat(authenticatedUser.getDisplayName()).isNull();
    }

    @Test
    void legacyUser_wrongPassword_stillThrowsInvalidCredentials_notBlockedByNullFields() {
        insertLegacyDocument();

        AuthenticateUserUseCase useCase = newAuthenticateUseCase();

        // Sanity check: failure here must come from the wrong password, not from an
        // NPE or exception caused by the legacy document's null fields.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        useCase.execute(new AuthInput(LEGACY_EMAIL, "wrong-password")))
                .isInstanceOf(br.com.casellisoftware.budgetmanager.domain.user.exception.InvalidCredentialsException.class);
    }
}
