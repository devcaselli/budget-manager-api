package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAccountNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield — support for frontend F-B3 ({@code PATCH /users/me}).
 *
 * <p>Bean Validation on {@link br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileRequestDto}
 * already rejects blank/too-short/too-long input before this use case is ever invoked
 * (see {@code UserControllerTest} for that layer) — the use case's own responsibility,
 * covered here, is: find-by-JWT-subject, upsert via {@code save} (there is no
 * separate update method), and translate a missing user into {@link
 * UserAccountNotFoundException} rather than an NPE or a login-flow exception.</p>
 *
 * <p>Trimming of {@code displayName} happens BEFORE this use case runs, in {@code
 * PatchUserProfileRequestDto}'s compact constructor (a review found trimming here, after
 * DTO-level Bean Validation already ran on the raw string, let sub-minimum-length names
 * slip past the {@code @Size(min=2)} bound). This use case now simply persists {@code
 * input.displayName()} verbatim — see {@link
 * br.com.casellisoftware.budgetmanager.rest.user.dtos.DisplayNamePolicySymmetryTest}
 * for the regression coverage proving the persisted value matches what validation saw,
 * on both the register and patch write paths.</p>
 */
@ExtendWith(MockitoExtension.class)
class PatchUserProfileUseCaseTest {

    @Mock
    private UserRepository userRepository;

    private PatchUserProfileUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new PatchUserProfileUseCase(userRepository);
    }

    private static User existingUser(String displayName) {
        return new User("user-1", "user@example.com", "hash",
                LocalDateTime.of(2026, 1, 1, 0, 0), displayName, true, null, null);
    }

    @Test
    void execute_validName_findsPatchesAndSaves() {
        User existing = existingUser("Old Name");
        when(userRepository.findById("user-1")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        PatchUserProfileOutput output = useCase.execute(new PatchUserProfileInput("user-1", "New Name"));

        assertThat(output.id()).isEqualTo("user-1");
        assertThat(output.displayName()).isEqualTo("New Name");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getDisplayName()).isEqualTo("New Name");
        // Every other field must be preserved untouched by the upsert.
        assertThat(captor.getValue().getId()).isEqualTo("user-1");
        assertThat(captor.getValue().getEmail()).isEqualTo("user@example.com");
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("hash");
        assertThat(captor.getValue().isEmailVerified()).isTrue();
    }

    @Test
    void execute_doesNotReTrim_displayNameIsPersistedExactlyAsReceived() {
        // Trimming now happens upstream, in PatchUserProfileRequestDto's compact
        // constructor, before Bean Validation runs — NOT here. This test proves the use
        // case no longer applies its own trim on top (which would be redundant at best,
        // and was the actual source of the original bug: trimming AFTER validation had
        // already passed the raw, untrimmed string).
        User existing = existingUser("Old Name");
        when(userRepository.findById("user-1")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        PatchUserProfileOutput output = useCase.execute(new PatchUserProfileInput("user-1", "Maria Silva"));

        assertThat(output.displayName()).isEqualTo("Maria Silva");
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getDisplayName()).isEqualTo("Maria Silva");
    }

    @Test
    void execute_userNotFound_throwsUserAccountNotFoundException_andDoesNotSave() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new PatchUserProfileInput("missing", "New Name")))
                .isInstanceOf(UserAccountNotFoundException.class)
                .hasMessageContaining("missing");

        verify(userRepository, never()).save(any());
    }
}
