package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bean-validation coverage for {@link ResetPasswordRequestDto#newPassword()} (Sword &amp;
 * Shield C3) — proves the constraints are byte-for-byte the same policy as
 * {@link RegisterRequestDto#password()} (min 12, max 128, at least one letter and one
 * digit), reused rather than reinvented per the epic plan.
 */
class ResetPasswordRequestDtoTest {

    private static final String VALID_TOKEN = "plaintext-token";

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

    @Test
    void newPassword_valid_hasNoViolations() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "validpassword123");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @Test
    void newPassword_exactlyMinLength_isAccepted() {
        // 12 chars, letter + digit — the documented floor.
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "abcdefghij12");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @Test
    void newPassword_tooShort_isRejected() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "short1");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("newPassword"));
    }

    @Test
    void newPassword_over128Characters_isRejected() {
        String tooLong = "a1".repeat(65); // 130 chars, still letter+digit
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, tooLong);

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("newPassword"));
    }

    @Test
    void newPassword_missingDigit_isRejected() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "onlylettersnodigits");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("newPassword"));
    }

    @Test
    void newPassword_missingLetter_isRejected() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "123456789012");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("newPassword"));
    }

    @Test
    void newPassword_blank_isRejected() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto(VALID_TOKEN, "");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("newPassword"));
    }

    @Test
    void token_blank_isRejected() {
        ResetPasswordRequestDto dto = new ResetPasswordRequestDto("", "validpassword123");

        Set<ConstraintViolation<ResetPasswordRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("token"));
    }
}
