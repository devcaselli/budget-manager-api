package br.com.casellisoftware.budgetmanager.application.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield B6 (email verification) / C1 (password reset) — {@link
 * VerificationTokenIssuer}, extracted from {@code RegisterUserUseCase} (B4) once {@code
 * ResendVerificationUseCase} (B6) became a second caller needing the identical "generate
 * token, save, compose, send" sequence, then generalized in C1 from {@code
 * EmailVerificationTokenIssuer} (hard-coded to {@code EMAIL_VERIFICATION}) once {@code
 * ForgotPasswordUseCase} became a third caller needing the same shape for a different
 * {@link TokenPurpose}. The email-verification tests below were originally in {@code
 * RegisterUserUseCaseTest} (B4), then in the pre-generalization {@code
 * EmailVerificationTokenIssuerTest} (B6) — moved here verbatim in spirit, now exercised
 * via {@link VerificationTokenIssuer#issueAndSendEmailVerification}. The password-reset
 * tests are new for C1, exercising {@link VerificationTokenIssuer#issueAndSendPasswordReset}.
 */
@ExtendWith(MockitoExtension.class)
class VerificationTokenIssuerTest {

    private static final String EMAIL        = "user@example.com";
    private static final String USER_ID      = "user-1";
    private static final String DISPLAY_NAME = "Jane Doe";
    private static final String APP_BASE_URL = "http://localhost:3000";
    private static final String RENDERED_HTML = "<p>rendered</p>";

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:00:00Z"), ZoneOffset.UTC);

    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private EmailPort emailPort;
    @Mock private EmailContentRendererPort emailContentRendererPort;

    private BestEffortEmailSender emailSender;
    private VerificationTokenIssuer issuer;

    @BeforeEach
    void setUp() {
        emailSender = new BestEffortEmailSender(emailPort);
        issuer = new VerificationTokenIssuer(
                verificationTokenPort, emailSender, emailContentRendererPort, FIXED_CLOCK, APP_BASE_URL);
    }

    private void stubHappyPathCollaborators() {
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
    }

    private void stubPasswordResetCollaborators() {
        when(emailContentRendererPort.renderPasswordResetEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
    }

    private User user(String displayName) {
        return new User(USER_ID, EMAIL, "hash", java.time.LocalDateTime.now(), displayName, false, null, null);
    }

    // =========================================================================
    // Email verification (Sword & Shield B6)
    // =========================================================================

    // -----------------------------------------------------------------------
    // Token issuance
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendEmailVerification_savesVerificationTokenWithCorrectPurposeAndTtl() {
        stubHappyPathCollaborators();

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        VerificationTokenData saved = captor.getValue();

        assertThat(saved.purpose()).isEqualTo(TokenPurpose.EMAIL_VERIFICATION);
        assertThat(saved.consumedAt()).isNull();
        assertThat(saved.tokenHash()).isNotBlank();
        // SHA-256 hex digest is always 64 chars
        assertThat(saved.tokenHash()).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(saved.expiresAt()).isEqualTo(Instant.now(FIXED_CLOCK).plus(Duration.ofHours(24)));
    }

    @Test
    void issueAndSendEmailVerification_tokenHashIsBoundToTheGivenUserId() {
        stubHappyPathCollaborators();

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(USER_ID);
    }

    @Test
    void issueAndSendEmailVerification_calledTwice_generatesDifferentTokenHashes() {
        stubHappyPathCollaborators();
        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> firstCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(firstCaptor.capture());
        String firstHash = firstCaptor.getValue().tokenHash();

        reset(verificationTokenPort, emailPort, emailContentRendererPort);
        stubHappyPathCollaborators();
        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> secondCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(secondCaptor.capture());
        // Proves SecureRandom output isn't reused/deterministic across calls.
        assertThat(secondCaptor.getValue().tokenHash()).isNotBlank().isNotEqualTo(firstHash);
    }

    // -----------------------------------------------------------------------
    // Email composition and sending
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendEmailVerification_sendsExactlyOneVerificationEmailToTheUsersAddress() {
        stubHappyPathCollaborators();

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<SendEmailCommand> captor = ArgumentCaptor.forClass(SendEmailCommand.class);
        verify(emailPort, times(1)).send(captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(EMAIL);
        assertThat(captor.getValue().htmlBody()).isEqualTo(RENDERED_HTML);
    }

    @Test
    void issueAndSendEmailVerification_composesVerificationUrlWithConfirmEmailRouteAndPlaintextToken() {
        stubHappyPathCollaborators();

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailContentRendererPort).renderVerificationEmail(anyString(), urlCaptor.capture());
        assertThat(urlCaptor.getValue()).startsWith(APP_BASE_URL + "/confirm-email?token=");

        // The plaintext token embedded in the URL must hash to what was persisted.
        String plaintextToken = urlCaptor.getValue().substring(
                (APP_BASE_URL + "/confirm-email?token=").length());
        assertThat(plaintextToken).isNotBlank();

        ArgumentCaptor<VerificationTokenData> tokenCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(tokenCaptor.capture());
        assertThat(tokenCaptor.getValue().tokenHash()).isEqualTo(VerificationTokenHasher.sha256Hex(plaintextToken));
    }

    @Test
    void issueAndSendEmailVerification_passesDisplayNameToRenderer() {
        stubHappyPathCollaborators();

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        verify(emailContentRendererPort).renderVerificationEmail(eq(DISPLAY_NAME), anyString());
    }

    // -----------------------------------------------------------------------
    // Email failure must not propagate
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendEmailVerification_emailSendFails_tokenIsStillPersisted() {
        stubHappyPathCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
    }

    @Test
    void issueAndSendEmailVerification_emailSendFails_doesNotPropagateException() {
        stubHappyPathCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        assertThatCode(() -> issuer.issueAndSendEmailVerification(user(DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }

    // -----------------------------------------------------------------------
    // Render failure must not propagate either (Tema C review, M1)
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendEmailVerification_renderFails_doesNotPropagateException() {
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString()))
                .thenThrow(new RuntimeException("template engine blew up"));

        assertThatCode(() -> issuer.issueAndSendEmailVerification(user(DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }

    @Test
    void issueAndSendEmailVerification_renderFails_tokenIsStillPersistedAndNoEmailIsSent() {
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString()))
                .thenThrow(new RuntimeException("template engine blew up"));

        issuer.issueAndSendEmailVerification(user(DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
        verify(emailPort, times(0)).send(any(SendEmailCommand.class));
    }

    // =========================================================================
    // Password reset (Sword & Shield C1)
    // =========================================================================

    // -----------------------------------------------------------------------
    // Token issuance
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendPasswordReset_savesTokenWithCorrectPurposeAndTtl() {
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        VerificationTokenData saved = captor.getValue();

        assertThat(saved.purpose()).isEqualTo(TokenPurpose.PASSWORD_RESET);
        assertThat(saved.consumedAt()).isNull();
        assertThat(saved.tokenHash()).hasSize(64).matches("[0-9a-f]{64}");
        // 45 minutes — distinct from email verification's 24h TTL, per the plan doc's
        // 30-60min band for password reset.
        assertThat(saved.expiresAt()).isEqualTo(Instant.now(FIXED_CLOCK).plus(Duration.ofMinutes(45)));
    }

    @Test
    void issueAndSendPasswordReset_tokenHashIsBoundToTheGivenUserId() {
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(USER_ID);
    }

    @Test
    void issueAndSendPasswordReset_calledTwice_generatesDifferentTokenHashes() {
        stubPasswordResetCollaborators();
        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> firstCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(firstCaptor.capture());
        String firstHash = firstCaptor.getValue().tokenHash();

        reset(verificationTokenPort, emailPort, emailContentRendererPort);
        stubPasswordResetCollaborators();
        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> secondCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(secondCaptor.capture());
        assertThat(secondCaptor.getValue().tokenHash()).isNotBlank().isNotEqualTo(firstHash);
    }

    // -----------------------------------------------------------------------
    // Email composition and sending
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendPasswordReset_sendsExactlyOneResetEmailToTheUsersAddress() {
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<SendEmailCommand> captor = ArgumentCaptor.forClass(SendEmailCommand.class);
        verify(emailPort, times(1)).send(captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(EMAIL);
        assertThat(captor.getValue().htmlBody()).isEqualTo(RENDERED_HTML);
    }

    @Test
    void issueAndSendPasswordReset_composesResetUrlWithResetPasswordRouteAndPlaintextToken() {
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailContentRendererPort).renderPasswordResetEmail(anyString(), urlCaptor.capture());
        assertThat(urlCaptor.getValue()).startsWith(APP_BASE_URL + "/reset-password?token=");

        String plaintextToken = urlCaptor.getValue().substring(
                (APP_BASE_URL + "/reset-password?token=").length());
        assertThat(plaintextToken).isNotBlank();

        ArgumentCaptor<VerificationTokenData> tokenCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(tokenCaptor.capture());
        assertThat(tokenCaptor.getValue().tokenHash()).isEqualTo(VerificationTokenHasher.sha256Hex(plaintextToken));
    }

    @Test
    void issueAndSendPasswordReset_passesDisplayNameToRenderer() {
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        verify(emailContentRendererPort).renderPasswordResetEmail(eq(DISPLAY_NAME), anyString());
    }

    @Test
    void issueAndSendPasswordReset_neverCallsVerificationEmailRenderer() {
        // Regression guard against a copy-paste mistake wiring the wrong render method
        // to the wrong purpose.
        stubPasswordResetCollaborators();

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        verify(emailContentRendererPort, times(0)).renderVerificationEmail(anyString(), anyString());
    }

    // -----------------------------------------------------------------------
    // Email failure must not propagate
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendPasswordReset_emailSendFails_tokenIsStillPersisted() {
        stubPasswordResetCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
    }

    @Test
    void issueAndSendPasswordReset_emailSendFails_doesNotPropagateException() {
        stubPasswordResetCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        assertThatCode(() -> issuer.issueAndSendPasswordReset(user(DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }

    // -----------------------------------------------------------------------
    // Render failure must not propagate either (Tema C review, M1)
    //
    // This is the critical case: ForgotPasswordUseCase's anti-enumeration contract
    // depends on issueAndSendPasswordReset never throwing on the verified-and-real
    // branch, since its other two branches (unknown email, unverified email) already
    // return normally with zero side effects. An uncaught renderer failure here would
    // turn into a 500 only on the real branch — a clean account-existence oracle.
    // -----------------------------------------------------------------------

    @Test
    void issueAndSendPasswordReset_renderFails_doesNotPropagateException() {
        when(emailContentRendererPort.renderPasswordResetEmail(anyString(), anyString()))
                .thenThrow(new RuntimeException("template engine blew up"));

        assertThatCode(() -> issuer.issueAndSendPasswordReset(user(DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }

    @Test
    void issueAndSendPasswordReset_renderFails_tokenIsStillPersistedAndNoEmailIsSent() {
        // Confirms the fix guards only the render+send step — token issuance (already
        // committed one line above the guarded block) is unaffected by a render failure.
        when(emailContentRendererPort.renderPasswordResetEmail(anyString(), anyString()))
                .thenThrow(new RuntimeException("template engine blew up"));

        issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
        verify(emailPort, times(0)).send(any(SendEmailCommand.class));
    }

    @Test
    void issueAndSendPasswordReset_renderFails_stillReturnsThePersistedTokenHash() {
        // The returned hash is what ForgotPasswordUseCase passes to
        // deleteByUserIdAndPurposeExcept to preserve the newly-issued token — must still
        // work even when the render step fails.
        when(emailContentRendererPort.renderPasswordResetEmail(anyString(), anyString()))
                .thenThrow(new RuntimeException("template engine blew up"));

        String returnedHash = issuer.issueAndSendPasswordReset(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        assertThat(returnedHash).isEqualTo(captor.getValue().tokenHash());
    }
}
