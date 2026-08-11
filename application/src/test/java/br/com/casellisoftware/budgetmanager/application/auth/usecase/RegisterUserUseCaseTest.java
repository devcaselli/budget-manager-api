package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.UserOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterUserUseCaseTest {

    private static final String EMAIL        = "user@example.com";
    private static final String PASSWORD     = "secret123";
    private static final String HASH         = "$2a$12$hashedvalue";
    private static final String DISPLAY_NAME = "Jane Doe";

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:00:00Z"), ZoneOffset.UTC);

    @Mock private UserRepository userRepository;
    @Mock private PasswordEncoderPort passwordEncoder;

    private RegisterUserUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new RegisterUserUseCase(userRepository, passwordEncoder, FIXED_CLOCK);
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

        UserOutput result = useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        assertThat(result.email()).isEqualTo(EMAIL);
        verify(userRepository).save(any(User.class));
    }

    @Test
    void execute_newEmail_passesDisplayNameThroughToCreatedUser() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getDisplayName()).isEqualTo(DISPLAY_NAME);
    }

    @Test
    void execute_newEmail_displayNameWithAccentsHyphensAndSpaces_isAccepted() {
        String accentedName = "José da Silva-Núñez O'Connor";
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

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
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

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

    // -----------------------------------------------------------------------
    // New user — encoder called exactly once
    // -----------------------------------------------------------------------

    @Test
    void execute_newEmail_passwordEncoderCalledExactlyOnce() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(HASH);
        when(userRepository.save(any(User.class))).thenReturn(User.create(EMAIL, HASH, DISPLAY_NAME, FIXED_CLOCK));

        useCase.execute(new RegisterUserInput(EMAIL, PASSWORD, DISPLAY_NAME));

        verify(passwordEncoder).encode(PASSWORD);
    }
}
