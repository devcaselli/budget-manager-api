package br.com.casellisoftware.budgetmanager.rest.user.dtos;

import br.com.casellisoftware.budgetmanager.rest.auth.dtos.RegisterRequestDto;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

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
}
