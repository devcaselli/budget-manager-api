package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.UserOutput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterUserUseCaseTest {

    private static final String EMAIL        = "user@example.com";
    private static final String PASSWORD     = "secret123";
    private static final String HASH         = "$2a$12$hashedvalue";
    private static final String DISPLAY_NAME = "Jane Doe";
    private static final String APP_BASE_URL = "http://localhost:3000";
    private static final String RENDERED_HTML = "<p>rendered</p>";

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:00:00Z"), ZoneOffset.UTC);

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoderPort passwordEncoder;
    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private EmailPort emailPort;
    @Mock private EmailContentRendererPort emailContentRendererPort;

    private BestEffortEmailSender emailSender;
    private RegisterUserUseCase useCase;

    @BeforeEach
    void setUp() {
        emailSender = new BestEffortEmailSender(emailPort);
        useCase = new RegisterUserUseCase(userRepository, passwordEncoder, FIXED_CLOCK,
                verificationTokenPort, emailSender, emailContentRendererPort, APP_BASE_URL);
    }

    private void stubHappyPathCollaborators() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void execute_newEmail_createsAndReturnsUser() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        User saved = User.create(EMAIL, HASH, DISPLAY_NAME, FIXED_CLOCK);
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);

        UserOutput result = useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        assertThat(result.email()).isEqualTo(EMAIL);
        verify(userRepository).save(any(User.class));
    }

    @Test
    void execute_newEmail_passesDisplayNameThroughToCreatedUser() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getDisplayName()).isEqualTo(DISPLAY_NAME);
    }

    @Test
    void execute_newEmail_displayNameWithAccentsHyphensAndSpaces_isAccepted() {
        String accentedName = "José da Silva-Núñez O'Connor";
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, accentedName));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getDisplayName()).isEqualTo(accentedName);
    }

    // -----------------------------------------------------------------------
    // Account enumeration prevention
    // -----------------------------------------------------------------------

    @Test
    void execute_existingEmail_throwsUserAlreadyExists_notRevealingEmail() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class)
                // Message must NOT contain the email — prevents enumeration via exception
                .hasMessageNotContaining(EMAIL)
                .hasMessage("Registration failed");
    }

    @Test
    void execute_existingEmail_stillCallsPasswordEncoderForTimingParity() {
        // BCrypt takes ~200ms. Skipping encode() on the "already exists" path
        // would allow enumeration via response latency. Encoder must always run.
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(passwordEncoder).encode(PASSWORD);
    }

    @Test
    void execute_existingEmail_neverPersistsUser() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void execute_existingEmail_passwordEncoderCalledExactlyOnce() {
        // Exactly one encode call — not zero (timing bypass) and not two (double work)
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(passwordEncoder).encode(PASSWORD);
    }

    /**
     * A4 added a new field (displayName) flowing into {@code User.create(...)} on the
     * success path only. This test proves that addition did not reintroduce the timing
     * side-channel A1 closed: encode() is invoked the same number of times (once) on both
     * the "new email" and "already exists" branches, regardless of displayName being present.
     * A real-clock elapsed-time comparison would be flaky in CI, so the actual timing-safety
     * guarantee is enforced structurally (same call count, same call site) rather than by
     * asserting on wall-clock duration.
     */
    @Test
    void execute_bothBranches_invokeEncoderExactlyOnce_regardlessOfDisplayNamePresence() {
        // Branch 1: new email, with displayName
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        verify(passwordEncoder, times(1)).encode(PASSWORD);

        // Branch 2: duplicate email, with displayName — encoder must still run exactly once
        reset(userRepository, passwordEncoder);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verify(passwordEncoder, times(1)).encode(PASSWORD);
        verify(userRepository, never()).save(any());
    }

    /**
     * B4 mirror of the encoder-call-count discipline above, applied to the new
     * verification-token/email side effects: on the success branch the token port and the
     * email port are invoked exactly once; on the duplicate-email branch they are never
     * invoked at all. Unlike password hashing, this is not a timing-parity requirement —
     * SecureRandom + SHA-256 is negligible next to BCrypt (see class javadoc) — but a
     * correctness/no-side-effect-leak requirement: sending a verification email or minting
     * a token for an account that already exists has no legitimate purpose and must never
     * happen.
     */
    @Test
    void execute_bothBranches_tokenAndEmailSideEffects_onlyOnSuccessBranch() {
        // Branch 1: new email — token saved once, email sent once
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
        verify(emailPort, times(1)).send(any(SendEmailCommand.class));

        // Branch 2: duplicate email — neither token nor email side effect occurs
        reset(userRepository, passwordEncoder, verificationTokenPort, emailPort, emailContentRendererPort);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);

        assertThatThrownBy(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .isInstanceOf(UserAlreadyExistsException.class);

        verifyNoInteractions(verificationTokenPort);
        verifyNoInteractions(emailPort);
        verifyNoInteractions(emailContentRendererPort);
    }

    // -----------------------------------------------------------------------
    // New user — encoder called exactly once
    // -----------------------------------------------------------------------

    @Test
    void execute_newEmail_passwordEncoderCalledExactlyOnce() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        verify(passwordEncoder).encode(PASSWORD);
    }

    // -----------------------------------------------------------------------
    // B4 — verification token issuance
    // -----------------------------------------------------------------------

    @Test
    void execute_newEmail_savesVerificationTokenWithCorrectPurposeAndTtl() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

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
    void execute_newEmail_tokenHashIsBoundToTheSavedUserId() {
        User saved = User.create(EMAIL, HASH, DISPLAY_NAME, FIXED_CLOCK);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> captor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(captor.capture());
        assertThat(captor.getValue().userId()).isEqualTo(saved.getId());
    }

    @Test
    void execute_calledTwiceWithDifferentUsers_generatesDifferentTokenHashes() {
        stubHappyPathCollaborators();
        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> firstCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(firstCaptor.capture());
        String firstHash = firstCaptor.getValue().tokenHash();

        reset(userRepository, passwordEncoder, verificationTokenPort, emailPort, emailContentRendererPort);
        String otherEmail = "other@example.com";
        when(userRepository.existsByEmail(otherEmail)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
        useCase.execute(new RegisterUserInput(otherEmail, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<VerificationTokenData> secondCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(secondCaptor.capture());
        // Proves SecureRandom output isn't reused/deterministic across calls.
        assertThat(secondCaptor.getValue().tokenHash()).isNotBlank().isNotEqualTo(firstHash);
    }

    // -----------------------------------------------------------------------
    // B4 — verification email composition and sending
    // -----------------------------------------------------------------------

    @Test
    void execute_newEmail_sendsExactlyOneVerificationEmailToTheRegisteredAddress() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<SendEmailCommand> captor = ArgumentCaptor.forClass(SendEmailCommand.class);
        verify(emailPort, times(1)).send(captor.capture());
        assertThat(captor.getValue().to()).isEqualTo(EMAIL);
        assertThat(captor.getValue().htmlBody()).isEqualTo(RENDERED_HTML);
    }

    @Test
    void execute_newEmail_composesVerificationUrlWithConfirmEmailRouteAndPlaintextToken() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailContentRendererPort).renderVerificationEmail(anyString(), urlCaptor.capture());
        assertThat(urlCaptor.getValue()).startsWith(APP_BASE_URL + "/confirm-email?token=");

        // The plaintext token embedded in the URL must hash to what was persisted.
        String plaintextToken = urlCaptor.getValue().substring(
                (APP_BASE_URL + "/confirm-email?token=").length());
        assertThat(plaintextToken).isNotBlank();

        ArgumentCaptor<VerificationTokenData> tokenCaptor = ArgumentCaptor.forClass(VerificationTokenData.class);
        verify(verificationTokenPort).save(tokenCaptor.capture());
        assertThat(tokenCaptor.getValue().tokenHash()).isEqualTo(sha256Hex(plaintextToken));
    }

    @Test
    void execute_newEmail_passesDisplayNameToRenderer() {
        stubHappyPathCollaborators();

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        verify(emailContentRendererPort).renderVerificationEmail(eq(DISPLAY_NAME), anyString());
    }

    // -----------------------------------------------------------------------
    // B4 — email failure must not fail registration
    // -----------------------------------------------------------------------

    @Test
    void execute_emailSendFails_userIsStillCreatedAndResponseReturnedNormally() {
        User saved = User.create(EMAIL, HASH, DISPLAY_NAME, FIXED_CLOCK);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenReturn(saved);
        when(emailContentRendererPort.renderVerificationEmail(anyString(), anyString())).thenReturn(RENDERED_HTML);
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        UserOutput result = useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        assertThat(result.email()).isEqualTo(EMAIL);
        verify(userRepository, times(1)).save(any(User.class));
        // The token is still persisted even though the send failed — B6's resend flow
        // relies on a token existing to resend against; only the mail delivery itself
        // is best-effort, not the token issuance that precedes it.
        verify(verificationTokenPort, times(1)).save(any(VerificationTokenData.class));
    }

    @Test
    void execute_emailSendFails_doesNotPropagateException() {
        stubHappyPathCollaborators();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(any(SendEmailCommand.class));

        assertThatCode(() -> useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME)))
                .doesNotThrowAnyException();
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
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
}
