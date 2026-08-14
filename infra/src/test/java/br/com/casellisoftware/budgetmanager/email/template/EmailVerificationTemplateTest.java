package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers {@link EmailVerificationTemplate} (Sword &amp; Shield task B4), split out of the
 * former all-in-one {@code VerificationEmailTemplate} at task C5 — see {@link
 * VerificationEmailTemplate}'s javadoc for the split rationale. Mirrors {@code
 * WelcomeEmailExampleTest}'s coverage shape (full-document composition, escaping,
 * double-substitution regression) plus the {@code displayName} fallback specific to this
 * template.
 */
class EmailVerificationTemplateTest {

    @Test
    void render_producesFullHtmlDocumentWithDisplayNameAndCtaLink() {
        String html = EmailVerificationTemplate.render(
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
    void render_nullDisplayName_fallsBackToGenericGreeting() {
        String html = EmailVerificationTemplate.render(
                null, "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_blankDisplayName_fallsBackToGenericGreeting() {
        String html = EmailVerificationTemplate.render(
                "   ", "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_escapesDisplayNameButKeepsCtaButtonMarkupIntact() {
        String html = EmailVerificationTemplate.render(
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
    void render_rejectsNonHttpCtaUrlScheme() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        EmailVerificationTemplate.render("Ana", "javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void render_displayNameContainingCtaButtonMarker_doesNotDuplicateCtaButton() {
        // Regression test, same hazard documented on EmailTemplateRenderer#renderShell: '$',
        // '{', '}' pass through htmlEscape unchanged, so a displayName literally containing
        // "${ctaButton}" survives escaping intact. renderWithFragments substitutes both the
        // escaped name and the pre-rendered CTA button in one pass, so it can never be
        // re-matched and spliced a second time.
        String trickyName = "x ${ctaButton} y";

        String html = EmailVerificationTemplate.render(
                trickyName, "https://app.budgetmanager.test/confirm-email?token=abc123");

        assertThat(html).contains("Hi x ${ctaButton} y,");
        int anchorCount = html.split("<a href=", -1).length - 1;
        assertThat(anchorCount).isEqualTo(1);
    }
}
