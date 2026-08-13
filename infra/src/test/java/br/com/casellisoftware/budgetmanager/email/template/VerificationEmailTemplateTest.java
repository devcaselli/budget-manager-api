package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers {@link VerificationEmailTemplate} — the email-verification email (Sword &amp;
 * Shield task B4) and the password-reset email (Tema C1), two of the three {@link
 * WelcomeEmailExample} said would come later. Mirrors {@code WelcomeEmailExampleTest}'s
 * coverage shape (full-document composition, escaping, double-substitution regression)
 * plus the {@code displayName} fallback specific to this template. The password-reset
 * tests intentionally mirror the verification tests' structure 1:1 (same hazards apply
 * to both methods, since they share the same escaping/composition machinery).
 */
class VerificationEmailTemplateTest {

    private final VerificationEmailTemplate template = new VerificationEmailTemplate();

    @Test
    void renderVerificationEmail_producesFullHtmlDocumentWithDisplayNameAndCtaLink() {
        String html = template.renderVerificationEmail(
                "Ana Souza", "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html)
                .contains("<!DOCTYPE html>")
                .contains("Hi Ana Souza,")
                .contains("Confirm your email")
                .contains("href=\"https://app.budgetmanager.test/confirm-email?token=abc123\"")
                .contains("Confirm email")
                .contains("expires in 24 hours");
    }

    @Test
    void renderVerificationEmail_nullDisplayName_fallsBackToGenericGreeting() {
        String html = template.renderVerificationEmail(
                null, "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void renderVerificationEmail_blankDisplayName_fallsBackToGenericGreeting() {
        String html = template.renderVerificationEmail(
                "   ", "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void renderVerificationEmail_escapesDisplayNameButKeepsCtaButtonMarkupIntact() {
        String html = template.renderVerificationEmail(
                "O'Neill & <Co>", "https://app.budgetmanager.test/confirm-email?token=abc123");

        // displayName is escaped...
        assertThat(html).contains("O&#39;Neill &amp; &lt;Co&gt;");
        // ...but the CTA button, composed separately, is not double-escaped.
        assertThat(html)
                .contains("<a href=\"https://app.budgetmanager.test/confirm-email?token=abc123\"")
                .doesNotContain("&amp;lt;")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void renderVerificationEmail_rejectsNonHttpCtaUrlScheme() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        template.renderVerificationEmail("Ana", "javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void renderVerificationEmail_displayNameContainingCtaButtonMarker_doesNotDuplicateCtaButton() {
        // Regression test, same hazard documented on EmailTemplateRenderer#renderShell: '$',
        // '{', '}' pass through htmlEscape unchanged, so a displayName literally containing
        // "${ctaButton}" survives escaping intact. renderWithFragments substitutes both the
        // escaped name and the pre-rendered CTA button in one pass, so it can never be
        // re-matched and spliced a second time.
        String trickyName = "x ${ctaButton} y";

        String html = template.renderVerificationEmail(
                trickyName, "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi x ${ctaButton} y,");
        int anchorCount = html.split("<a href=", -1).length - 1;
        assertThat(anchorCount).isEqualTo(1);
    }

    // -----------------------------------------------------------------------
    // Password reset (Tema C1)
    // -----------------------------------------------------------------------

    @Test
    void renderPasswordResetEmail_producesFullHtmlDocumentWithDisplayNameAndCtaLink() {
        String html = template.renderPasswordResetEmail(
                "Ana Souza", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html)
                .contains("<!DOCTYPE html>")
                .contains("Hi Ana Souza,")
                .contains("Reset your password")
                .contains("href=\"https://app.budgetmanager.test/reset-password?token=abc123\"")
                .contains("Reset password")
                .contains("expires in 45 minutes");
    }

    @Test
    void renderPasswordResetEmail_nullDisplayName_fallsBackToGenericGreeting() {
        String html = template.renderPasswordResetEmail(
                null, "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void renderPasswordResetEmail_blankDisplayName_fallsBackToGenericGreeting() {
        String html = template.renderPasswordResetEmail(
                "   ", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void renderPasswordResetEmail_escapesDisplayNameButKeepsCtaButtonMarkupIntact() {
        String html = template.renderPasswordResetEmail(
                "O'Neill & <Co>", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("O&#39;Neill &amp; &lt;Co&gt;");
        assertThat(html)
                .contains("<a href=\"https://app.budgetmanager.test/reset-password?token=abc123\"")
                .doesNotContain("&amp;lt;")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void renderPasswordResetEmail_rejectsNonHttpCtaUrlScheme() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        template.renderPasswordResetEmail("Ana", "javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void renderPasswordResetEmail_displayNameContainingCtaButtonMarker_doesNotDuplicateCtaButton() {
        String trickyName = "x ${ctaButton} y";

        String html = template.renderPasswordResetEmail(
                trickyName, "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi x ${ctaButton} y,");
        int anchorCount = html.split("<a href=", -1).length - 1;
        assertThat(anchorCount).isEqualTo(1);
    }

    @Test
    void renderVerificationAndPasswordResetEmails_haveDistinctTitlesAndCtaLabels() {
        // Regression guard against copy-paste bugs when adding the second template method
        // to the same class — proves the two aren't accidentally sharing a title/CTA.
        String verificationHtml = template.renderVerificationEmail(
                "Ana", "https://app.budgetmanager.test/confirm-email?token=abc123");
        String resetHtml = template.renderPasswordResetEmail(
                "Ana", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(verificationHtml).contains("Confirm email").doesNotContain("Reset password");
        assertThat(resetHtml).contains("Reset password").doesNotContain("Confirm email");
    }
}
