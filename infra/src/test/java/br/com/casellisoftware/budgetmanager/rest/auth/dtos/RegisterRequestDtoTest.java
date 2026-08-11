package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bean-validation coverage for {@link RegisterRequestDto#displayName()} (Sword & Shield A4).
 * Only size and control-character constraints apply — no "letters only" regex, since real
 * names legitimately contain accents, hyphens, spaces and apostrophes.
 */
class RegisterRequestDtoTest {

    private static final String VALID_EMAIL    = "user@example.com";
    private static final String VALID_PASSWORD = "secret123456";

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
    void displayName_valid_hasNoViolations() {
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, "Jane Doe");

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Jose da Silva-Nunez O'Connor", "Mary Jane", "Anne-Marie", "Ana"})
    void displayName_withHyphensSpacesApostrophes_isAccepted(String displayName) {
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, displayName);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @Test
    void displayName_withAccentedCharacters_isAccepted() {
        String accented = "José da Silva Núñez";
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, accented);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   "})
    void displayName_blank_isRejected(String displayName) {
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, displayName);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }

    @Test
    void displayName_null_isRejected() {
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, null);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }

    @Test
    void displayName_singleCharacter_isRejectedBySizeConstraint() {
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, "A");

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }

    @Test
    void displayName_over50Characters_isRejectedBySizeConstraint() {
        String tooLong = "A".repeat(51);
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, tooLong);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }

    @Test
    void displayName_containingNullControlCharacter_isRejected() {
        String withControlChar = "Jane" + (char) 0x00 + "Doe";
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, withControlChar);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }

    @Test
    void displayName_containingNewlineOrTab_isRejected() {
        String withNewlineAndTab = "Jane" + (char) 0x0A + "Doe" + (char) 0x09 + "Smith";
        RegisterRequestDto dto = new RegisterRequestDto(VALID_EMAIL, VALID_PASSWORD, withNewlineAndTab);

        Set<ConstraintViolation<RegisterRequestDto>> violations = validator.validate(dto);

        assertThat(violations)
                .extracting(ConstraintViolation::getPropertyPath)
                .anyMatch(path -> path.toString().equals("displayName"));
    }
}
