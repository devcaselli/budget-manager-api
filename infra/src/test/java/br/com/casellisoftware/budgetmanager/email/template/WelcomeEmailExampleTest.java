package br.com.casellisoftware.budgetmanager.email.template;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the example email renders correctly end-to-end. {@link WelcomeEmailExample} itself is
 * not a real epic feature — see its class javadoc — but this coverage is what A8 asks for: a
 * demonstration that {@link EmailTemplateRenderer} composes correctly (inner template + shell +
 * CTA button) when used the way a real email (B4/C2/E1) would use it.
 */
class WelcomeEmailExampleTest {

    @Test
    void render_producesFullHtmlDocumentWithDisplayNameAndCtaLink() {
        String html = WelcomeEmailExample.render("Ana Souza", "https://budgetmanager.test/app");

        assertThat(html)
                .contains("<!DOCTYPE html>")
                .contains("Hi Ana Souza,")
                .contains("Welcome to Budget Manager")
                .contains("href=\"https://budgetmanager.test/app\"")
                .contains("Open Budget Manager");
    }

    @Test
    void render_escapesDisplayNameButKeepsCtaButtonMarkupIntact() {
        String html = WelcomeEmailExample.render("O'Neill & <Co>", "https://budgetmanager.test/app");

        // displayName is escaped...
        assertThat(html).contains("O&#39;Neill &amp; &lt;Co&gt;");
        // ...but the CTA button, composed separately, is not double-escaped.
        assertThat(html)
                .contains("<a href=\"https://budgetmanager.test/app\"")
                .doesNotContain("&amp;lt;")
                .doesNotContain("&amp;amp;");
    }

    @Test
    void render_displayNameContainingCtaButtonMarker_doesNotDuplicateCtaButton() {
        // Regression test: displayName is escaped, but '$', '{', '}' pass through htmlEscape
        // unchanged (not part of the HTML 4.01 entity set), so a displayName literally
        // containing "${ctaButton}" survives escaping intact. WelcomeEmailExample composes the
        // escaped name and the pre-rendered CTA button via
        // EmailTemplateRenderer#renderWithFragments in a single pass specifically so that text
        // can never be re-matched and spliced a second time.
        String trickyName = "x ${ctaButton} y";

        String html = WelcomeEmailExample.render(trickyName, "https://budgetmanager.test/app");

        // The literal marker text survives (escaped) inside the greeting...
        assertThat(html).contains("Hi x ${ctaButton} y,");
        // ...but the actual CTA anchor tag appears exactly once, not twice.
        int anchorCount = html.split("<a href=", -1).length - 1;
        assertThat(anchorCount).isEqualTo(1);
    }
}
