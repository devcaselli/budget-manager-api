package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailInput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield B5 — {@link VerifyEmailUseCase}.
 *
 * <p>Each rejection path (unknown token, wrong purpose, already consumed, expired) gets
 * its own test proving the use case actually checks that specific condition, even though
 * all four surface the same {@link InvalidOrExpiredTokenException} — the anti-enumeration
 * discipline this class documents in its javadoc.</p>
 */
@ExtendWith(MockitoExtension.class)
class VerifyEmailUseCaseTest {

    private static final String PLAINTEXT_TOKEN = "plaintext-token-value";
    private static final String USER_ID = "user-1";

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-12T10:00:00Z"), ZoneOffset.UTC);

    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private UserRepository userRepository;

    private VerifyEmailUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new VerifyEmailUseCase(verificationTokenPort, userRepository, FIXED_CLOCK);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private VerificationTokenData validToken() {
        return new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
    }

    private User unverifiedUser() {
        return new User(USER_ID, "user@example.com", "hash",
                java.time.LocalDateTime.now(), "Jane Doe", false, null, null);
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void execute_validToken_marksUserEmailVerifiedAndTokenConsumed() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenPort.tryConsume(
                sha256Hex(PLAINTEXT_TOKEN), TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK), Instant.now(FIXED_CLOCK)))
                .thenReturn(true);

        useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().isEmailVerified()).isTrue();
        assertThat(userCaptor.getValue().getId()).isEqualTo(USER_ID);

        verify(verificationTokenPort).tryConsume(
                sha256Hex(PLAINTEXT_TOKEN), TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK), Instant.now(FIXED_CLOCK));
    }

    @Test
    void execute_validToken_hashesPlaintextTokenBeforeLookup_neverLooksUpByPlaintext() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);

        useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN));

        verify(verificationTokenPort).findByTokenHash(sha256Hex(PLAINTEXT_TOKEN));
        verify(verificationTokenPort, never()).findByTokenHash(PLAINTEXT_TOKEN);
    }

    @Test
    void execute_validToken_usesInjectedClockNotSystemClock_forConsumedAtStamp() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);

        useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN));

        verify(verificationTokenPort).tryConsume(
                eq(sha256Hex(PLAINTEXT_TOKEN)), eq(TokenPurpose.EMAIL_VERIFICATION),
                eq(Instant.parse("2026-08-12T10:00:00Z")), eq(Instant.parse("2026-08-12T10:00:00Z")));
    }

    // -----------------------------------------------------------------------
    // M1 (Tema B review) — tryConsume loses the CAS race
    // -----------------------------------------------------------------------

    /**
     * Proves tryConsume's boolean return is the authoritative gate: even when the
     * initial read-only validation passes (token found, right purpose, unconsumed,
     * unexpired), a false from tryConsume — meaning some other caller won the atomic
     * compare-and-swap first — must still reject with the same generic exception and
     * must NOT flip the user's emailVerified flag.
     */
    @Test
    void execute_validationPassesButTryConsumeLosesRace_throwsInvalidOrExpiredToken_doesNotVerifyUser() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenPort.tryConsume(
                sha256Hex(PLAINTEXT_TOKEN), TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK), Instant.now(FIXED_CLOCK)))
                .thenReturn(false);

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
    }

    // -----------------------------------------------------------------------
    // Unknown token
    // -----------------------------------------------------------------------

    @Test
    void execute_unknownTokenHash_throwsInvalidOrExpiredToken() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------
    // Expired token
    // -----------------------------------------------------------------------

    @Test
    void execute_expiredToken_throwsInvalidOrExpiredToken_doesNotVerifyOrConsume() {
        VerificationTokenData expired = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK).minus(Duration.ofMinutes(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------
    // Already-consumed token
    // -----------------------------------------------------------------------

    @Test
    void execute_alreadyConsumedToken_throwsInvalidOrExpiredToken_replayFails() {
        VerificationTokenData consumed = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)),
                Instant.now(FIXED_CLOCK).minus(Duration.ofMinutes(5)));
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(consumed));

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------
    // Wrong purpose
    // -----------------------------------------------------------------------

    @Test
    void execute_wrongPurpose_passwordReset_throwsInvalidOrExpiredToken() {
        VerificationTokenData wrongPurpose = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.PASSWORD_RESET,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(wrongPurpose));

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }

    @Test
    void execute_wrongPurpose_accountDeletion_throwsInvalidOrExpiredToken() {
        VerificationTokenData wrongPurpose = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.ACCOUNT_DELETION,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(wrongPurpose));

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------
    // User missing (token valid but referenced user gone)
    // -----------------------------------------------------------------------

    @Test
    void execute_validTokenButUserNoLongerExists_throwsInvalidOrExpiredToken() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new VerifyEmailInput(PLAINTEXT_TOKEN)))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
    }
}
