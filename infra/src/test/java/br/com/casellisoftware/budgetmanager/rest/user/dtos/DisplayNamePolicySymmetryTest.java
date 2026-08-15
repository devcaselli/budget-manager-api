package br.com.casellisoftware.budgetmanager.rest.user.dtos;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.UserOutput;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.PatchUserProfileUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.RegisterUserUseCase;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.rest.auth.dtos.RegisterRequestDto;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield — support for frontend F-B3, mirroring the discipline {@code
 * PasswordPolicySymmetryTest} established for Tema C7's password-policy drift fix.
 *
 * <p>{@link PatchUserProfileRequestDto#displayName()} was deliberately written to reuse
 * the EXACT same bounds as {@link RegisterRequestDto#displayName()} (min 2, max 50, no
 * control characters, no letters-only regex) — a name accepted at signup must remain
 * changeable later to the same set of values, and vice versa. As with the password
 * case, two independently-authored {@code @Size}/{@code @Pattern} annotations on two
 * unrelated record types cannot be shared via inheritance, so this cross-check by
 * parallel execution against a shared boundary-value table is the mechanism available
 * to catch future drift (e.g. raising registration's minimum without doing the same
 * here, or vice versa).</p>
 *
 * <p><b>Persisted-value regression coverage (review MAJOR fix):</b> the accept/reject
 * comparison above only proves the two DTOs validate a given raw string identically — it
 * does NOT prove the value that ends up PERSISTED matches what was validated. A review
 * found exactly that gap: {@code PatchUserProfileUseCase} used to trim {@code
 * displayName} AFTER {@code @Size(min=2)} had already validated the raw, untrimmed
 * string, so {@code "  A  "} (length 3, passes validation) was silently persisted as
 * {@code "A"} (1 char, under the minimum) — while the register path, which never
 * trimmed at all, persisted the same input as {@code "  A  "} untrimmed. Same input, two
 * different stored outcomes, neither validated against what was actually stored. The
 * fix moved trimming into each DTO's compact constructor, so it runs BEFORE Bean
 * Validation — the validated string and the persisted string are now provably the same
 * string. {@link #paddedWhitespaceInput_persistsIdenticalTrimmedValue_onBothWritePaths}
 * below exercises both use cases end-to-end (DTO construction through {@code
 * UserRepository#save}) to guard against this regression at the layer where it actually
 * lived.</p>
 */
class DisplayNamePolicySymmetryTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    static Stream<String> boundaryDisplayNames() {
        return Stream.of(
                "Jane Doe",                       // valid, comfortably inside bounds
                "Ana",                             // exactly at/near the floor
                "AB",                              // exactly 2 chars (min) — floor
                "A".repeat(50),                    // exactly 50 chars (max) — ceiling
                "A",                               // too short (under 2)
                "A".repeat(51),                    // too long (over 50)
                "",                                 // blank
                "   ",                             // blank after whitespace
                "Jose da Silva-Nunez O'Connor",    // hyphen/apostrophe — must be accepted
                "José da Silva Núñez",             // accented — must be accepted
                "Jane" + (char) 0x00 + "Doe",      // control character — must be rejected
                "Jane" + (char) 0x0A + "Doe"       // newline — must be rejected
        );
    }

    @ParameterizedTest
    @MethodSource("boundaryDisplayNames")
    void sameDisplayNameValue_producesSameAcceptRejectOutcome_onBothDtos(String displayName) {
        RegisterRequestDto registerDto =
                new RegisterRequestDto("user@example.com", "validpassword123", displayName);
        PatchUserProfileRequestDto patchDto = new PatchUserProfileRequestDto(displayName);

        boolean registerDisplayNameRejected = hasViolationOnField(
                validator.validate(registerDto), "displayName");
        boolean patchDisplayNameRejected = hasViolationOnField(
                validator.validate(patchDto), "displayName");

        assertThat(registerDisplayNameRejected)
                .as("displayName value %s must be accepted/rejected identically by "
                        + "RegisterRequestDto.displayName and PatchUserProfileRequestDto.displayName "
                        + "— a mismatch here means the two policies have drifted apart",
                        displayName.isBlank() ? "<blank>" : displayName)
                .isEqualTo(patchDisplayNameRejected);
    }

    private static <T> boolean hasViolationOnField(Set<ConstraintViolation<T>> violations, String field) {
        return violations.stream()
                .map(v -> v.getPropertyPath().toString())
                .anyMatch(field::equals);
    }

    // -----------------------------------------------------------------------
    // Persisted-value symmetry (review MAJOR fix regression test)
    // -----------------------------------------------------------------------

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:00:00Z"), ZoneOffset.UTC);

    static Stream<String> paddedWhitespaceInputs() {
        // Only inputs that remain VALID (>= 2 chars) after trimming — this test proves
        // persisted-value symmetry for accepted input. "  A  " (trims to 1 char, below
        // the min-2 floor) is deliberately covered instead by
        // paddedWhitespaceInput_thatIsSubMinimumLengthAfterTrim_isRejected below, which
        // proves it's rejected at validation time rather than silently persisted short.
        return Stream.of("  Bo  ", "  Bob  ", "   Ana Maria   ");
    }

    /**
     * Reproduces the exact review finding: for a padded-whitespace display name that
     * remains valid after trimming, both write paths must (a) validate the SAME
     * (trimmed) string, and (b) persist that SAME string — not two different values.
     *
     * <p>Verified to actually catch the pre-fix bug: before the fix, {@code
     * RegisterUserUseCase} never trimmed at all, so e.g. {@code "  Bob  "} was persisted
     * untrimmed (7 chars), while {@code PatchUserProfileUseCase} trimmed AFTER
     * validation, persisting {@code "Bob"} (3 chars) for the identical input. Asserting
     * {@code patchPersisted.equals(registerPersisted)} below would have failed pre-fix
     * ({@code "Bob"} vs {@code "  Bob  "}). Post-fix, both DTOs trim in their compact
     * constructor before validation runs, so both use cases receive and persist the
     * identical already-trimmed string.</p>
     */
    @ParameterizedTest
    @MethodSource("paddedWhitespaceInputs")
    void paddedWhitespaceInput_persistsIdenticalTrimmedValue_onBothWritePaths(String rawInput) {
        String expectedTrimmed = rawInput.trim();

        String registerPersisted = persistViaRegisterUseCase(rawInput);
        String patchPersisted = persistViaPatchUseCase(rawInput);

        assertThat(registerPersisted)
                .as("RegisterUserUseCase must persist the trimmed value, not the raw padded input")
                .isEqualTo(expectedTrimmed);
        assertThat(patchPersisted)
                .as("PatchUserProfileUseCase must persist the trimmed value, not the raw padded input")
                .isEqualTo(expectedTrimmed);
        assertThat(patchPersisted)
                .as("Both write paths must persist the IDENTICAL value for the same raw input")
                .isEqualTo(registerPersisted);
        assertThat(patchPersisted.length())
                .as("The persisted value must itself satisfy the min-2 bound that was validated against it")
                .isGreaterThanOrEqualTo(2);
    }

    /**
     * The other half of the original bug: {@code "  A  "} is 5 characters RAW (padding
     * included) — comfortably over the min-2 floor if validated before trimming — but
     * trims to {@code "A"}, 1 character, BELOW the min-2 floor. Pre-fix, {@code
     * PatchUserProfileRequestDto} validated the raw 5-char string (passed), and only
     * {@code PatchUserProfileUseCase} trimmed afterward, silently persisting the
     * under-minimum {@code "A"}. Post-fix, trimming happens in the compact constructor
     * BEFORE {@code @Size(min=2)} runs, so validation sees the true 1-char length and
     * rejects it outright — the exact same rejection must happen for both DTOs, closing
     * the register/patch symmetry gap too.
     */
    @ParameterizedTest
    @ValueSource(strings = {"  A  ", " A "})
    void paddedWhitespaceInput_thatIsSubMinimumLengthAfterTrim_isRejectedOnBothDtos(String rawInput) {
        RegisterRequestDto registerDto =
                new RegisterRequestDto("user@example.com", "validpassword123", rawInput);
        PatchUserProfileRequestDto patchDto = new PatchUserProfileRequestDto(rawInput);

        // The compact constructor must have already trimmed it down to "A" (1 char).
        assertThat(registerDto.displayName()).isEqualTo("A");
        assertThat(patchDto.displayName()).isEqualTo("A");

        assertThat(hasViolationOnField(validator.validate(registerDto), "displayName"))
                .as("RegisterRequestDto must reject a value that is sub-minimum-length AFTER trimming")
                .isTrue();
        assertThat(hasViolationOnField(validator.validate(patchDto), "displayName"))
                .as("PatchUserProfileRequestDto must reject a value that is sub-minimum-length AFTER trimming")
                .isTrue();
    }

    private static String persistViaRegisterUseCase(String rawDisplayName) {
        RegisterRequestDto dto = new RegisterRequestDto("user@example.com", "validpassword123", rawDisplayName);

        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoderPort passwordEncoder = mock(PasswordEncoderPort.class);
        VerificationTokenIssuer verificationTokenIssuer = mock(VerificationTokenIssuer.class);
        when(userRepository.existsByEmail(any())).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        RegisterUserUseCase useCase =
                new RegisterUserUseCase(userRepository, passwordEncoder, FIXED_CLOCK, verificationTokenIssuer);
        UserOutput output = useCase.execute(new RegisterUserInput(dto.email(), "validpassword123", dto.displayName()));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(output.id());
        return captor.getValue().getDisplayName();
    }

    private static String persistViaPatchUseCase(String rawDisplayName) {
        PatchUserProfileRequestDto dto = new PatchUserProfileRequestDto(rawDisplayName);

        UserRepository userRepository = mock(UserRepository.class);
        User existing = new User("user-1", "user@example.com", "hash",
                LocalDateTime.of(2026, 1, 1, 0, 0), "Old Name", true, null, null);
        when(userRepository.findById("user-1")).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        PatchUserProfileUseCase useCase = new PatchUserProfileUseCase(userRepository);
        useCase.execute(new PatchUserProfileInput("user-1", dto.displayName()));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        return captor.getValue().getDisplayName();
    }
}
