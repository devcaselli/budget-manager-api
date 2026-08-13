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
 * Sword &amp; Shield B6 — {@link EmailVerificationTokenIssuer}, extracted from {@code
 * RegisterUserUseCase} (B4) once {@code ResendVerificationUseCase} (B6) became a second
 * caller needing the identical "generate token, save, compose, send" sequence. These
 * tests were originally in {@code RegisterUserUseCaseTest} (B4) and moved here verbatim
 * in spirit — same assertions, now against the extracted class directly.
 */
@ExtendWith(MockitoExtension.class)
class EmailVerificationTokenIssuerTest {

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
    private EmailVerificationTokenIssuer issuer;

    @BeforeEach
    void setUp() {
        emailSender = new BestEffortEmailSender(emailPort);
        issuer = new EmailVerificationTokenIssuer(
                verificationTokenPort, emailSender, emailContentRendererPort, FIXED_CLOCK, APP_BASE_URL);
    }

    private void stubHappyPathCollaborators() {
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
    }

    private User user(String displayName) {
        return new User(USER_ID, EMAIL, "hash", java.time.LocalDateTime.now(), displayName, false, null, null);
    }

    // -----------------------------------------------------------------------
    // Token issuance
    // -----------------------------------------------------------------------

    @Test
    void issueAndSend_savesVerificationTokenWithCorrectPurposeAndTtl() {
        stubHappyPathCollaborators();

        issuer.issueAndSend(user(DISPLAY_NAME));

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
    void issueAndSend_tokenHashIsBoundToTheGivenUserId() {
        stubHappyPathCollaborators();

        issuer.issueAndSend(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(USER_ID);
    }

    @Test
    void issueAndSend_calledTwice_generatesDifferentTokenHashes() {
        stubHappyPathCollaborators();
        issuer.issueAndSend(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> firstCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(firstCaptor.capture());
        String firstHash = firstCaptor.getValue().tokenHash();

        reset(verificationTokenPort, emailPort, emailContentRendererPort);
        stubHappyPathCollaborators();
        issuer.issueAndSend(user(DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> secondCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(secondCaptor.capture());
        // Proves SecureRandom output isn't reused/deterministic across calls.
        assertThat(secondCaptor.getValue().tokenHash()).isNotBlank().isNotEqualTo(firstHash);
    }

    // -----------------------------------------------------------------------
    // Email composition and sending
    // -----------------------------------------------------------------------

    @Test
    void issueAndSend_sendsExactlyOneVerificationEmailToTheUsersAddress() {
        stubHappyPathCollaborators();

        issuer.issueAndSend(user(DISPLAY_NAME));

        ArgumentCaptor<SendEmailCommand> captor = ArgumentCaptor.forClass(SendEmailCommand.class);
        verify(emailPort, times(1)).send(captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(EMAIL);
        assertThat(captor.getValue().htmlBody()).isEqualTo(RENDERED_HTML);
    }

    @Test
    void issueAndSend_composesVerificationUrlWithConfirmEmailRouteAndPlaintextToken() {
        stubHappyPathCollaborators();

        issuer.issueAndSend(user(DISPLAY_NAME));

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
    void issueAndSend_passesDisplayNameToRenderer() {
        stubHappyPathCollaborators();

        issuer.issueAndSend(user(DISPLAY_NAME));

        verify(emailContentRendererPort).renderVerificationEmail(eq(DISPLAY_NAME), anyString());
    }

    // -----------------------------------------------------------------------
    // Email failure must not propagate
    // -----------------------------------------------------------------------

    @Test
    void issueAndSend_emailSendFails_tokenIsStillPersisted() {
        stubHappyPathCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        issuer.issueAndSend(user(DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
    }

    @Test
    void issueAndSend_emailSendFails_doesNotPropagateException() {
        stubHappyPathCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        assertThatCode(() -> issuer.issueAndSend(user(DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }
}
