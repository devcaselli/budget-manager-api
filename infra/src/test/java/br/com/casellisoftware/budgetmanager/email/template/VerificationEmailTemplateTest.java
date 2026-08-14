package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers {@link VerificationEmailTemplate}, the {@code EmailContentRendererPort} facade —
 * proves each render method delegates to the right per-email-type class (Sword &amp;
 * Shield C5 split) and that the three emails stay distinct from one another. Detailed
 * per-email copy/escaping/composition coverage lives in each type's own test class:
 * {@code EmailVerificationTemplateTest}, {@code PasswordResetEmailTemplateTest}, {@code
 * PasswordChangedConfirmationTemplateTest}.
 */
class VerificationEmailTemplateTest {

    private final VerificationEmailTemplate template = new VerificationEmailTemplate();

    @Test
    void renderVerificationEmail_delegatesToEmailVerificationTemplate() {
        String html = template.renderVerificationEmail(
                "Ana", "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Confirm your email").contains("Confirm email");
    }

    @Test
    void renderPasswordResetEmail_delegatesToPasswordResetEmailTemplate() {
        String html = template.renderPasswordResetEmail(
                "Ana", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Reset your password").contains("Reset password");
    }

    @Test
    void renderPasswordChangedConfirmation_delegatesToPasswordChangedConfirmationTemplate() {
        String html = template.renderPasswordChangedConfirmation("Ana");

        assertThat(html).contains("Your password was changed");
    }

    @Test
    void allThreeRenderMethods_produceDistinctTitles() {
        // Regression guard against copy-paste bugs across the three delegating methods —
        // proves none of the three accidentally share a <title>. Checked against the
        // <title> tag specifically (not a loose body substring): the C5 confirmation
        // email's own actionable copy legitimately contains the phrase "Reset your
        // password" ("reset your password again immediately"), so a bare
        // doesNotContain("Reset your password") would be a false positive here.
        String verification = template.renderVerificationEmail(
                "Ana", "https://app.budgetmanager.test/confirm-email?token=abc123");
        String reset = template.renderPasswordResetEmail(
                "Ana", "https://app.budgetmanager.test/reset-password?token=abc123");
        String changed = template.renderPasswordChangedConfirmation("Ana");

        assertThat(verification).contains("<title>Confirm your email</title>");
        assertThat(reset).contains("<title>Reset your password</title>");
        assertThat(changed).contains("<title>Your password was changed</title>");
    }
}
