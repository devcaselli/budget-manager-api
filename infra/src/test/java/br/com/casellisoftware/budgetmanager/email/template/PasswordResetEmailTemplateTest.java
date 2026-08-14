package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers {@link PasswordResetEmailTemplate} (Sword &amp; Shield Tema C1), split out of the
 * former all-in-one {@code VerificationEmailTemplate} at task C5 — see {@link
 * VerificationEmailTemplate}'s javadoc for the split rationale. Intentionally mirrors
 * {@link EmailVerificationTemplateTest}'s structure 1:1 — same hazards apply to both
 * templates, since they share the same escaping/composition machinery.
 */
class PasswordResetEmailTemplateTest {

    @Test
    void render_producesFullHtmlDocumentWithDisplayNameAndCtaLink() {
        String html = PasswordResetEmailTemplate.render(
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
    void render_nullDisplayName_fallsBackToGenericGreeting() {
        String html = PasswordResetEmailTemplate.render(
                null, "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_blankDisplayName_fallsBackToGenericGreeting() {
        String html = PasswordResetEmailTemplate.render(
                "   ", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_escapesDisplayNameButKeepsCtaButtonMarkupIntact() {
        String html = PasswordResetEmailTemplate.render(
                "O'Neill & <Co>", "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("O&#39;Neill &amp; &lt;Co&gt;");
        assertThat(html)
                .contains("<a href=\"https://app.budgetmanager.test/reset-password?token=abc123\"")
                .doesNotContain("&amp;lt;")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void render_rejectsNonHttpCtaUrlScheme() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        PasswordResetEmailTemplate.render("Ana", "javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void render_displayNameContainingCtaButtonMarker_doesNotDuplicateCtaButton() {
        String trickyName = "x ${ctaButton} y";

        String html = PasswordResetEmailTemplate.render(
                trickyName, "https://app.budgetmanager.test/reset-password?token=abc123");

        assertThat(html).contains("Hi x ${ctaButton} y,");
        int anchorCount = html.split("<a href=", -1).length - 1;
        assertThat(anchorCount).isEqualTo(1);
    }
}
