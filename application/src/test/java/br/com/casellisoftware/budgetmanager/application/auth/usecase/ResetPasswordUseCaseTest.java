package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield C3/C4/C5 — {@link ResetPasswordUseCase}.
 *
 * <p>Structurally mirrors {@code VerifyEmailUseCaseTest} (B5) for the token-validation
 * rejection paths — same anti-enumeration discipline, same "every rejection path must
 * produce zero side effects" proof via {@code verifyNoInteractions} on the collaborators
 * that must never be touched. Adds coverage specific to C3/C4: the new-password re-hash,
 * and — critically — the session-revocation call ({@link RefreshTokenPort#deleteAllByUserId})
 * on the happy path, and its absence on every rejection path. C5 adds coverage for the
 * password-changed confirmation email: sent exactly once, to the correct recipient, via
 * {@link BestEffortEmailSender} (never {@code EmailPort} directly) on the happy path only —
 * absent on every rejection path, same {@code verifyNoInteractions} discipline as the rest
 * of this class.</p>
 */
@ExtendWith(MockitoExtension.class)
class ResetPasswordUseCaseTest {

    private static final String PLAINTEXT_TOKEN = "plaintext-reset-token-value";
    private static final String USER_ID = "user-1";
    private static final String NEW_PASSWORD = "brand-new-password123";
    private static final String NEW_PASSWORD_HASH = "hashed:brand-new-password123";
    private static final String CONFIRMATION_HTML_BODY = "<html>password changed</html>";

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-13T10:00:00Z"), ZoneOffset.UTC);

    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoderPort passwordEncoder;
    @Mock private RefreshTokenPort refreshTokenPort;
    @Mock private BestEffortEmailSender emailSender;
    @Mock private EmailContentRendererPort emailContentRenderer;

    private ResetPasswordUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ResetPasswordUseCase(
                verificationTokenPort, userRepository, passwordEncoder, refreshTokenPort,
                emailSender, emailContentRenderer, FIXED_CLOCK);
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
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.PASSWORD_RESET,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
    }

    private User existingUser() {
        return new User(USER_ID, "user@example.com", "old-hash",
                java.time.LocalDateTime.now(), "Jane Doe", true, null, null);
    }

    private ResetPasswordInput input() {
        return new ResetPasswordInput(PLAINTEXT_TOKEN, NEW_PASSWORD);
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void execute_validToken_reHashesPasswordAndSavesUser() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(sha256Hex(PLAINTEXT_TOKEN), TokenPurpose.PASSWORD_RESET, Instant.now(FIXED_CLOCK), Instant.now(FIXED_CLOCK)))
                .thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().getId()).isEqualTo(USER_ID);
        assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo(NEW_PASSWORD_HASH);
    }

    @Test
    void execute_validToken_consumesTokenAtomically() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        verify(verificationTokenPort).tryConsume(eq(sha256Hex(PLAINTEXT_TOKEN)), eq(TokenPurpose.PASSWORD_RESET), eq(Instant.now(FIXED_CLOCK)), eq(Instant.now(FIXED_CLOCK)));
    }

    @Test
    void execute_validToken_revokesAllRefreshTokensForTheUser() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        verify(refreshTokenPort).deleteAllByUserId(USER_ID);
    }

    @Test
    void execute_validToken_hashesPlaintextTokenBeforeLookup_neverLooksUpByPlaintext() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        verify(verificationTokenPort).findByTokenHash(sha256Hex(PLAINTEXT_TOKEN));
        verify(verificationTokenPort, never()).findByTokenHash(PLAINTEXT_TOKEN);
    }

    /**
     * Order-of-operations proof: token consumption must happen before the password is
     * re-hashed/saved, which must happen before sessions are revoked, which must happen
     * before the C5 confirmation email is sent — matching the class javadoc's documented
     * ordering rationale (the email is a notification of an already-committed fact, sent
     * last).
     */
    @Test
    void execute_validToken_ordersConsumeThenPasswordSaveThenSessionRevocationThenConfirmationEmail() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        InOrder order = inOrder(verificationTokenPort, userRepository, refreshTokenPort, emailSender);
        order.verify(verificationTokenPort).tryConsume(any(), any(), any(), any());
        order.verify(userRepository).save(any());
        order.verify(refreshTokenPort).deleteAllByUserId(USER_ID);
        order.verify(emailSender).send(any(), any());
    }

    // -----------------------------------------------------------------------
    // C5 — password-changed confirmation email
    // -----------------------------------------------------------------------

    @Test
    void execute_validToken_sendsPasswordChangedConfirmationEmailExactlyOnceToCorrectRecipient() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(existingUser().getDisplayName()))
                .thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        ArgumentCaptor<SendEmailCommand> commandCaptor = ArgumentCaptor.forClass(SendEmailCommand.class);
        verify(emailSender, org.mockito.Mockito.times(1)).send(any(), commandCaptor.capture());
        assertThat(commandCaptor.getValue().to()).isEqualTo(existingUser().getEmail());
        assertThat(commandCaptor.getValue().htmlBody()).isEqualTo(CONFIRMATION_HTML_BODY);
    }

    @Test
    void execute_validToken_rendersConfirmationEmailUsingRendererPort_sendsThroughBestEffortSender() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any())).thenReturn(CONFIRMATION_HTML_BODY);

        useCase.execute(input());

        verify(emailContentRenderer).renderPasswordChangedConfirmation(existingUser().getDisplayName());
        verify(emailSender).send(any(), any());
    }

    /**
     * C7 audit finding: {@link BestEffortEmailSender#send} only catches failures raised by
     * {@code EmailPort} inside it — see its own javadoc/{@code catch (EmailSendException)}.
     * It does NOT and cannot protect against {@link EmailContentRendererPort#renderPasswordChangedConfirmation}
     * itself throwing, because that call happens in {@link ResetPasswordUseCase#execute}
     * BEFORE {@code emailSender.send(...)} is ever invoked. Every other test in this class
     * only ever stubbed the renderer to succeed, so nothing previously proved the class
     * javadoc's own claim that the confirmation step "never gates, rolls back, or delays
     * the already-committed password change and session revocation." Before the C7 fix,
     * {@code execute} did not catch this and a renderer failure genuinely propagated to the
     * caller despite the reset already being committed — a real production bug, not just a
     * test gap. Fixed by wrapping the render+send pair in {@code execute}'s own {@code catch
     * (RuntimeException)}. This test proves the fix: forces the renderer to throw and
     * confirms (a) {@code execute} completes normally rather than propagating, and (b) the
     * password change and session revocation already happened regardless.
     */
    @Test
    void execute_confirmationRendererThrows_passwordAndSessionRevocationStillCommitted_failureSwallowed() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(any(), any(), any(), any())).thenReturn(true);
        when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_PASSWORD_HASH);
        when(emailContentRenderer.renderPasswordChangedConfirmation(any()))
                .thenThrow(new RuntimeException("template rendering blew up"));

        assertThatCode(() -> useCase.execute(input())).doesNotThrowAnyException();

        // The password change and session revocation are unaffected by the renderer
        // failure — both collaborators were already called with the right arguments before
        // the throw, proving the reset itself is genuinely committed regardless of what
        // happens to the confirmation email. emailSender is never reached because the
        // renderer throws before the send call, matching the real render-then-send order.
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo(NEW_PASSWORD_HASH);
        verify(refreshTokenPort).deleteAllByUserId(USER_ID);
        verifyNoInteractions(emailSender);
    }

    // -----------------------------------------------------------------------
    // M1-style — tryConsume loses the CAS race
    // -----------------------------------------------------------------------

    @Test
    void execute_validationPassesButTryConsumeLosesRace_throwsInvalidOrExpiredToken_noSideEffects() {
        when(verificationTokenPort.findByTokenHash(sha256Hex(PLAINTEXT_TOKEN)))
                .thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(existingUser()));
        when(verificationTokenPort.tryConsume(sha256Hex(PLAINTEXT_TOKEN), TokenPurpose.PASSWORD_RESET, Instant.now(FIXED_CLOCK), Instant.now(FIXED_CLOCK)))
                .thenReturn(false);

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    // -----------------------------------------------------------------------
    // Unknown token
    // -----------------------------------------------------------------------

    @Test
    void execute_unknownTokenHash_throwsInvalidOrExpiredToken_noSideEffects() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    // -----------------------------------------------------------------------
    // Expired token
    // -----------------------------------------------------------------------

    @Test
    void execute_expiredToken_throwsInvalidOrExpiredToken_noSideEffects() {
        VerificationTokenData expired = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.PASSWORD_RESET,
                Instant.now(FIXED_CLOCK).minus(Duration.ofMinutes(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    // -----------------------------------------------------------------------
    // Already-consumed token
    // -----------------------------------------------------------------------

    @Test
    void execute_alreadyConsumedToken_throwsInvalidOrExpiredToken_replayFails_noSideEffects() {
        VerificationTokenData consumed = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.PASSWORD_RESET,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)),
                Instant.now(FIXED_CLOCK).minus(Duration.ofMinutes(5)));
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(consumed));

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    // -----------------------------------------------------------------------
    // Wrong purpose
    // -----------------------------------------------------------------------

    @Test
    void execute_wrongPurpose_emailVerification_throwsInvalidOrExpiredToken_noSideEffects() {
        VerificationTokenData wrongPurpose = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.EMAIL_VERIFICATION,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(wrongPurpose));

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    @Test
    void execute_wrongPurpose_accountDeletion_throwsInvalidOrExpiredToken_noSideEffects() {
        VerificationTokenData wrongPurpose = new VerificationTokenData(
                sha256Hex(PLAINTEXT_TOKEN), USER_ID, TokenPurpose.ACCOUNT_DELETION,
                Instant.now(FIXED_CLOCK).plus(Duration.ofHours(1)), null);
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(wrongPurpose));

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }

    // -----------------------------------------------------------------------
    // User missing (token valid but referenced user gone)
    // -----------------------------------------------------------------------

    @Test
    void execute_validTokenButUserNoLongerExists_throwsInvalidOrExpiredToken_noSideEffects() {
        when(verificationTokenPort.findByTokenHash(any())).thenReturn(Optional.of(validToken()));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input()))
                .isInstanceOf(InvalidOrExpiredTokenException.class);

        verify(userRepository, never()).save(any());
        verify(verificationTokenPort, never()).tryConsume(any(), any(), any(), any());
        verifyNoInteractions(passwordEncoder);
        verifyNoInteractions(refreshTokenPort);
        verifyNoInteractions(emailSender);
        verifyNoInteractions(emailContentRenderer);
    }
}
