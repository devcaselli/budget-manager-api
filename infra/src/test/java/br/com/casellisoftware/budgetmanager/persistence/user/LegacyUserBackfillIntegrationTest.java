package br.com.casellisoftware.budgetmanager.persistence.user;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenHasher;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.AuthenticateUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ForgotPasswordUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.PatchUserProfileUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.RegisterUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ResetPasswordUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.VerifyEmailUseCase;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort;
import br.com.casellisoftware.budgetmanager.configs.security.BCryptPasswordEncoderAdapter;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.exception.InvalidCredentialsException;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAccountNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import br.com.casellisoftware.budgetmanager.persistence.auth.RefreshTokenRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.auth.VerificationTokenRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapper;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapperImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
@Import({UserRepositoryImpl.class, UserPersistenceMapperImpl.class, RefreshTokenRepositoryImpl.class,
        VerificationTokenRepositoryImpl.class})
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

    @Autowired
    private VerificationTokenRepositoryImpl verificationTokenRepository;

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

    // -----------------------------------------------------------------------
    // Sword & Shield B9 — end-to-end email-verification flow against a real Mongo
    // instance.
    //
    // B4/B5/B6's own Obsidian entries explicitly scoped themselves to unit + controller
    // (@WebMvcTest, mocked collaborators) tests, deferring a real Mongo-backed
    // register -> token-persisted -> verify -> emailVerified=true chain. Every individual
    // piece (RegisterUserUseCase, VerifyEmailUseCase, ResendVerificationUseCase,
    // VerificationTokenRepositoryImpl, UserRepositoryImpl) has solid unit/repo-level
    // coverage, but nothing before this proved the pieces are wired together correctly
    // end-to-end against a real database — exactly the class of gap no individual task's
    // own unit tests can catch.
    //
    // Placed in THIS class rather than a new/other @DataMongoTest class: this class
    // already imports UserRepositoryImpl + UserPersistenceMapperImpl and already owns
    // UserDocument cleanup (see cleanUsers() above), so no additional Testcontainers
    // Mongo container is spun up for the whole infra suite (see
    // [[project_mongo_testcontainers_class_count_flake]] in this repo's agent memory —
    // adding a class-count-neutral test here rather than to VerificationTokenRepositoryImplTest
    // avoided a reproducible container-teardown-race regression measured empirically
    // during this task on a memory-constrained host).
    // -----------------------------------------------------------------------

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-13T09:00:00Z"), ZoneOffset.UTC);

    // A trivial fake, not the real BCryptPasswordEncoderAdapter (strength 12, ~200ms/call):
    // this flow test exercises the verification-token chain, never password hashing or
    // matching, so paying BCrypt's real cost buys zero extra coverage here.
    private static final PasswordEncoderPort FAST_PASSWORD_ENCODER = new PasswordEncoderPort() {
        @Override
        public String encode(String rawPassword) {
            return "encoded:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String encodedPassword) {
            return encode(rawPassword).equals(encodedPassword);
        }
    };

    /**
     * Records every {@link SendEmailCommand} handed to it instead of making a real
     * network call — lets the flow test below assert an email was (attempted to be)
     * sent, and pull the plaintext token out of the rendered URL, without any real
     * Resend/HTTP dependency.
     */
    private static final class RecordingEmailPort implements EmailPort {
        final List<SendEmailCommand> sent = new ArrayList<>();

        @Override
        public void send(SendEmailCommand command) {
            sent.add(command);
        }
    }

    /**
     * Runs the submitted task synchronously, on the calling thread, instead of on a real
     * thread pool. Added for Sword &amp; Shield Tema C post-review MAJOR 2: {@link
     * ForgotPasswordUseCase} now submits its token-issuance work to {@link
     * br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort}
     * rather than running it inline. This test asserts on side effects (the recorded sent
     * email, the persisted token) immediately after {@code execute()} returns, which would
     * otherwise race a real background thread — running the task synchronously here keeps
     * the test deterministic while still exercising the real production code path (the
     * production adapter differs only in which thread runs the {@code Runnable}, not in
     * what it does).
     */
    private static final class SynchronousAsyncTaskRunner implements AsyncTaskRunnerPort {
        @Override
        public void execute(Runnable task) {
            task.run();
        }
    }

    private static final class PlainVerificationUrlRenderer implements EmailContentRendererPort {
        @Override
        public String renderVerificationEmail(String displayName, String verificationUrl) {
            // No HTML needed for this test — just carry the URL (and therefore the
            // plaintext token) through untouched so it can be extracted below.
            return verificationUrl;
        }

        @Override
        public String renderPasswordResetEmail(String displayName, String resetUrl) {
            // Not exercised by this flow (register -> resend -> verify); implemented
            // only so this test double satisfies the interface after Tema C1 added
            // the method.
            return resetUrl;
        }

        @Override
        public String renderPasswordChangedConfirmation(String displayName) {
            // Not exercised by this flow; implemented only so this test double satisfies
            // the interface after Tema C5 added the method.
            return "password-changed";
        }
    }

    private static String extractToken(String renderedBody) {
        int idx = renderedBody.indexOf("token=");
        return renderedBody.substring(idx + "token=".length());
    }

    @Test
    void registerThenResendThenVerify_realMongo_endToEndChainWorks() {
        RecordingEmailPort emailPort = new RecordingEmailPort();
        VerificationTokenIssuer issuer = new VerificationTokenIssuer(
                verificationTokenRepository, new BestEffortEmailSender(emailPort),
                new PlainVerificationUrlRenderer(), FIXED_CLOCK, "http://localhost:3000");
        RegisterUserUseCase registerUseCase = new RegisterUserUseCase(
                userRepository, FAST_PASSWORD_ENCODER, FIXED_CLOCK, issuer);
        VerifyEmailUseCase verifyUseCase =
                new VerifyEmailUseCase(verificationTokenRepository, userRepository, FIXED_CLOCK);
        ResendVerificationUseCase resendUseCase =
                new ResendVerificationUseCase(userRepository, verificationTokenRepository, issuer);
        String email = "flow-user@example.com";

        // (1) Register -> user persisted unverified, token genuinely persisted in Mongo
        // (not just returned in-memory).
        registerUseCase.execute(new RegisterUserInput(email, "password123", "Flow User"));

        User registered = userRepository.findByEmail(email).orElseThrow();
        assertThat(registered.isEmailVerified()).isFalse();
        assertThat(emailPort.sent).hasSize(1);
        String originalToken = extractToken(emailPort.sent.get(0).htmlBody());
        String originalHash = VerificationTokenHasher.sha256Hex(originalToken);
        assertThat(verificationTokenRepository.findByTokenHash(originalHash)).isPresent();
        assertThat(verificationTokenRepository.findByTokenHash(originalHash).orElseThrow().purpose())
                .isEqualTo(TokenPurpose.EMAIL_VERIFICATION);

        // (2) Resend -> old token gone from Mongo, a genuinely new one sent and persisted.
        resendUseCase.execute(new ResendVerificationInput(email));

        assertThat(verificationTokenRepository.findByTokenHash(originalHash)).isEmpty();
        assertThat(emailPort.sent).hasSize(2);
        String newToken = extractToken(emailPort.sent.get(1).htmlBody());
        assertThat(newToken).isNotEqualTo(originalToken);
        String newHash = VerificationTokenHasher.sha256Hex(newToken);
        assertThat(verificationTokenRepository.findByTokenHash(newHash)).isPresent();

        // (3) The old (now-deleted) token must not verify either.
        assertThatThrownBy(() -> verifyUseCase.execute(new VerifyEmailInput(originalToken)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        // (4) Verify with the new token -> consumes it through the real use case + real
        // Mongo, and flips the real user's emailVerified through the real repository.
        verifyUseCase.execute(new VerifyEmailInput(newToken));

        User verified = userRepository.findByEmail(email).orElseThrow();
        assertThat(verified.isEmailVerified()).isTrue();
        assertThat(verificationTokenRepository.findByTokenHash(newHash).orElseThrow().consumedAt()).isNotNull();

        // (5) Replay of the same (now-consumed) token must fail — not succeed idempotently.
        assertThatThrownBy(() -> verifyUseCase.execute(new VerifyEmailInput(newToken)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);
    }

    // -----------------------------------------------------------------------
    // Sword & Shield C3/C4 — end-to-end password-reset flow against a real Mongo
    // instance: forgot-password -> reset-password -> old refresh tokens gone -> new
    // login (old password fails, new password succeeds).
    //
    // Placed in this class for the same reason as the B9 flow test above: reuses the
    // already-imported UserRepositoryImpl/RefreshTokenRepositoryImpl/
    // VerificationTokenRepositoryImpl beans and the already-owned UserDocument cleanup,
    // avoiding a class-count-driven Testcontainers teardown race (see
    // [[project_mongo_testcontainers_class_count_flake]]).
    // -----------------------------------------------------------------------

    private static final class PlainPasswordResetUrlRenderer implements EmailContentRendererPort {
        @Override
        public String renderVerificationEmail(String displayName, String verificationUrl) {
            return verificationUrl; // not exercised by this flow
        }

        @Override
        public String renderPasswordResetEmail(String displayName, String resetUrl) {
            return resetUrl;
        }

        @Override
        public String renderPasswordChangedConfirmation(String displayName) {
            // Tema C5 — carry displayName-derived marker text through untouched so the
            // C5 assertion below can prove the confirmation email is genuinely sent
            // through this flow, not just stubbed.
            return "password-changed-confirmation";
        }
    }

    private AuthenticateUserUseCase newAuthenticateUseCaseWithFastEncoder() {
        return new AuthenticateUserUseCase(
                userRepository,
                FAST_PASSWORD_ENCODER,
                (userId, email, displayName, emailVerified) ->
                        new TokenOutput("access-token", "Bearer", 900, null, 0, displayName, emailVerified),
                refreshTokenRepository,
                604_800L
        );
    }

    @Test
    void forgotPasswordThenResetPassword_realMongo_oldRefreshTokensRevoked_newLoginRequiresNewPassword() {
        RecordingEmailPort emailPort = new RecordingEmailPort();
        VerificationTokenIssuer issuer = new VerificationTokenIssuer(
                verificationTokenRepository, new BestEffortEmailSender(emailPort),
                new PlainPasswordResetUrlRenderer(), FIXED_CLOCK, "http://localhost:3000");
        String email = "reset-flow-user@example.com";
        String oldPassword = "old-password-123456";
        String newPassword = "new-password-654321";

        // Register directly as an already-verified user (bypassing the email-verification
        // flow itself, which is B5/B9's concern, not this one) via the real repository, so
        // ForgotPasswordUseCase's emailVerified gate — see its own javadoc — lets the reset
        // flow proceed.
        User verifiedUser = User.create(email, FAST_PASSWORD_ENCODER.encode(oldPassword), "Reset Flow User", FIXED_CLOCK)
                .withEmailVerified(true);
        userRepository.save(verifiedUser);

        AuthenticateUserUseCase authenticateUseCase = newAuthenticateUseCaseWithFastEncoder();

        // (1) Log in with the OLD password before any reset — establishes a real refresh
        // token in Mongo that the reset flow must later revoke.
        TokenOutput preResetLogin = authenticateUseCase.execute(new AuthInput(email, oldPassword));
        assertThat(refreshTokenRepository.findByToken(preResetLogin.refreshToken())).isPresent();

        // (2) Forgot-password -> a genuine PASSWORD_RESET token persisted in real Mongo.
        ForgotPasswordUseCase forgotPasswordUseCase = new ForgotPasswordUseCase(
                userRepository, verificationTokenRepository, issuer, new SynchronousAsyncTaskRunner());
        forgotPasswordUseCase.execute(new ForgotPasswordInput(email));

        assertThat(emailPort.sent).hasSize(1);
        String plaintextResetToken = extractToken(emailPort.sent.get(0).htmlBody());
        String resetTokenHash = VerificationTokenHasher.sha256Hex(plaintextResetToken);
        assertThat(verificationTokenRepository.findByTokenHash(resetTokenHash)).isPresent();
        assertThat(verificationTokenRepository.findByTokenHash(resetTokenHash).orElseThrow().purpose())
                .isEqualTo(TokenPurpose.PASSWORD_RESET);

        // (3) Reset-password -> real use case, real Mongo: consumes the token, re-hashes
        // via the real repository, revokes every refresh token for this user, and (C5)
        // sends the password-changed confirmation email as a final best-effort step.
        ResetPasswordUseCase resetPasswordUseCase = new ResetPasswordUseCase(
                verificationTokenRepository, userRepository, FAST_PASSWORD_ENCODER,
                refreshTokenRepository, new BestEffortEmailSender(emailPort),
                new PlainPasswordResetUrlRenderer(), FIXED_CLOCK);
        resetPasswordUseCase.execute(new ResetPasswordInput(plaintextResetToken, newPassword));

        // (3b) C5 — the confirmation email was genuinely sent through BestEffortEmailSender
        // to the account owner's address, on top of the forgot-password email from step (2).
        assertThat(emailPort.sent).hasSize(2);
        assertThat(emailPort.sent.get(1).to()).isEqualTo(email);
        assertThat(emailPort.sent.get(1).htmlBody()).isEqualTo("password-changed-confirmation");

        // (4) The pre-reset refresh token must be genuinely gone from Mongo — C4's core
        // guarantee, not just returned as revoked in-memory.
        assertThat(refreshTokenRepository.findByToken(preResetLogin.refreshToken())).isEmpty();

        // (5) The reset token itself must now be consumed — a replay must fail.
        assertThatThrownBy(() -> resetPasswordUseCase.execute(new ResetPasswordInput(plaintextResetToken, newPassword)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        // (6) Old password no longer works.
        assertThatThrownBy(() -> authenticateUseCase.execute(new AuthInput(email, oldPassword)))
                .isInstanceOf(InvalidCredentialsException.class);

        // (7) New password works and establishes a fresh, genuinely-persisted refresh
        // token — the account is fully usable again, just not with the old credential
        // or the old sessions.
        TokenOutput postResetLogin = authenticateUseCase.execute(new AuthInput(email, newPassword));
        assertThat(refreshTokenRepository.findByToken(postResetLogin.refreshToken())).isPresent();
    }

    // -----------------------------------------------------------------------
    // Sword & Shield — support for frontend F-B3: PATCH /users/me against a real Mongo
    // instance. Placed in this class for the same reason as the B9/C3-C4 flow tests
    // above: reuses the already-imported UserRepositoryImpl bean and already-owned
    // UserDocument cleanup, avoiding a class-count-driven Testcontainers teardown race
    // (see [[project_mongo_testcontainers_class_count_flake]]).
    // -----------------------------------------------------------------------

    @Test
    void patchUserProfile_realMongo_persistsDisplayNameChange_andLeavesOtherUsersUntouched() {
        User targetUser = User.create(
                "target-user@example.com", FAST_PASSWORD_ENCODER.encode("password123"),
                "Original Name", FIXED_CLOCK);
        userRepository.save(targetUser);

        User otherUser = User.create(
                "other-user@example.com", FAST_PASSWORD_ENCODER.encode("password123"),
                "Untouched Name", FIXED_CLOCK);
        userRepository.save(otherUser);

        PatchUserProfileUseCase useCase = new PatchUserProfileUseCase(userRepository);

        // Trimming now happens upstream, in PatchUserProfileRequestDto's compact
        // constructor, before this use case is ever invoked — so the input here is
        // already trimmed, exactly as it would arrive from the REST layer. See
        // PatchUserProfileUseCase's javadoc / DisplayNamePolicySymmetryTest for why.
        PatchUserProfileOutput output = useCase.execute(
                new PatchUserProfileInput(targetUser.getId(), "Updated Name"));

        assertThat(output.id()).isEqualTo(targetUser.getId());
        assertThat(output.displayName()).isEqualTo("Updated Name");

        // Genuinely persisted, not just returned in-memory.
        User reloaded = userRepository.findById(targetUser.getId()).orElseThrow();
        assertThat(reloaded.getDisplayName()).isEqualTo("Updated Name");
        // Every other field survives the upsert untouched.
        assertThat(reloaded.getEmail()).isEqualTo("target-user@example.com");
        assertThat(reloaded.getPasswordHash()).isEqualTo(targetUser.getPasswordHash());

        // The other user's document is completely unaffected.
        User reloadedOther = userRepository.findById(otherUser.getId()).orElseThrow();
        assertThat(reloadedOther.getDisplayName()).isEqualTo("Untouched Name");
    }

    @Test
    void patchUserProfile_realMongo_staleJwtSubjectForDeletedAccount_throwsUserAccountNotFound() {
        PatchUserProfileUseCase useCase = new PatchUserProfileUseCase(userRepository);

        assertThatThrownBy(() ->
                useCase.execute(new PatchUserProfileInput("deleted-user-id", "New Name")))
                .isInstanceOf(UserAccountNotFoundException.class)
                .hasMessageContaining("deleted-user-id");
    }
}
