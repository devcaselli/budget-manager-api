package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers {@link PasswordChangedConfirmationTemplate} (Sword &amp; Shield C5) — the
 * security tripwire email sent after a successful {@code /auth/reset-password}. Mirrors
 * {@link EmailVerificationTemplateTest}/{@link PasswordResetEmailTemplateTest}'s escaping
 * and shell-wrapping coverage, minus everything CTA/URL-specific: this template takes no
 * URL argument and renders no button, so there is no CTA scheme-validation or
 * button-duplication hazard to cover here.
 */
class PasswordChangedConfirmationTemplateTest {

    @Test
    void render_producesFullHtmlDocumentWithDisplayNameAndActionableCopy() {
        String html = PasswordChangedConfirmationTemplate.render("Ana Souza");

        assertThat(html)
                .contains("<!DOCTYPE html>")
                .contains("Hi Ana Souza,")
                .contains("Your password was changed")
                // Actionable, not just informational: names what to do if this wasn't the
                // recipient.
                .contains("If you did not request this change")
                .contains("Forgot password?");
    }

    @Test
    void render_containsNoCtaButtonOrLink() {
        // This email carries no action link/token/URL — unlike the other two templates,
        // it must not render an <a> tag at all.
        String html = PasswordChangedConfirmationTemplate.render("Ana Souza");

        assertThat(html).doesNotContain("<a href=");
    }

    @Test
    void render_nullDisplayName_fallsBackToGenericGreeting() {
        String html = PasswordChangedConfirmationTemplate.render(null);

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_blankDisplayName_fallsBackToGenericGreeting() {
        String html = PasswordChangedConfirmationTemplate.render("   ");

        assertThat(html).contains("Hi there,");
    }

    @Test
    void render_escapesDisplayName() {
        String html = PasswordChangedConfirmationTemplate.render("O'Neill & <Co>");

        assertThat(html)
                .contains("O&#39;Neill &amp; &lt;Co&gt;")
                .doesNotContain("&amp;lt;")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void render_rendersWithinSharedEmailShell() {
        String html = PasswordChangedConfirmationTemplate.render("Ana");

        assertThat(html)
                .contains("<title>Your password was changed</title>")
                .contains("Budget Manager");
    }
}
