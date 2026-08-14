package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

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
 * Sword &amp; Shield C7 — proves {@link RegisterRequestDto#password()} and
 * {@link ResetPasswordRequestDto#newPassword()} are genuinely governed by the SAME
 * password policy, not just two independently-authored constraint sets that happen to
 * currently agree.
 *
 * <p>Both DTOs' javadoc/comments claim the constraints are "copied verbatim" /
 * "byte-for-byte the same policy" (min 12, max 128, at least one letter and one digit),
 * per the epic plan's "reaproveitar, não reinventar" instruction — see {@link
 * ResetPasswordRequestDto}'s class javadoc. Before this test, nothing actually enforced
 * that claim: {@code RegisterRequestDtoTest} and {@code ResetPasswordRequestDtoTest} each
 * validate their own DTO against boundary values chosen independently by whoever wrote
 * that test class. A future edit to one {@code @Pattern}/{@code @Size} (e.g. raising
 * register's minimum to 14 without doing the same for reset, or vice versa) would drift
 * silently — neither existing suite would fail, since each only ever asserts against its
 * own record.</p>
 *
 * <p>This class runs one shared table of boundary values through BOTH DTOs and asserts
 * both settle on the identical pass/fail outcome, closing that drift risk. Bean Validation
 * annotations cannot be shared via inheritance across two unrelated record types, so this
 * cross-check by parallel execution is the mechanism available today — same limitation the
 * DTOs' own javadoc already documents.</p>
 */
class PasswordPolicySymmetryTest {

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

    static Stream<String> boundaryPasswords() {
        return Stream.of(
                "validpassword123",       // valid, comfortably inside bounds
                "abcdefghij12",           // exactly 12 chars (min), letter+digit — floor
                "a1".repeat(64),          // exactly 128 chars (max), letter+digit — ceiling
                "short1",                 // too short (under 12)
                "a1".repeat(65),          // too long (130 chars, over 128)
                "onlylettersnodigits",    // missing digit
                "123456789012",           // missing letter
                "",                       // blank
                " ".repeat(12)            // blank after trim-equivalent whitespace, still 12 chars
        );
    }

    @ParameterizedTest
    @MethodSource("boundaryPasswords")
    void samePasswordValue_producesSameAcceptRejectOutcome_onBothDtos(String password) {
        RegisterRequestDto registerDto =
                new RegisterRequestDto("user@example.com", password, "Jane Doe");
        ResetPasswordRequestDto resetDto =
                new ResetPasswordRequestDto("plaintext-token", password);

        boolean registerPasswordRejected = hasViolationOnField(
                validator.validate(registerDto), "password");
        boolean resetPasswordRejected = hasViolationOnField(
                validator.validate(resetDto), "newPassword");

        assertThat(registerPasswordRejected)
                .as("password value %s must be accepted/rejected identically by "
                        + "RegisterRequestDto.password and ResetPasswordRequestDto.newPassword "
                        + "— a mismatch here means the two policies have drifted apart",
                        password.isBlank() ? "<blank>" : password)
                .isEqualTo(resetPasswordRejected);
    }

    private static <T> boolean hasViolationOnField(Set<ConstraintViolation<T>> violations, String field) {
        return violations.stream()
                .map(v -> v.getPropertyPath().toString())
                .anyMatch(field::equals);
    }
}
