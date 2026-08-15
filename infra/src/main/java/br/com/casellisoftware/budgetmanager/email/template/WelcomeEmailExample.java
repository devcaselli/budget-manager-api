package br.com.casellisoftware.budgetmanager.email.template;

import java.util.Map;

/**
 * <b>Example only — not a real feature of the Sword &amp; Shield epic.</b>
 *
 * <p>Exists solely to prove {@link EmailTemplateRenderer} works end-to-end (inner template +
 * shell + CTA button + escaping) as part of Sword &amp; Shield task A8. The three real emails
 * this epic needs — account verification, password reset, account-deletion warning — are
 * <b>not</b> implemented here; they belong to tasks B4, C2, and E1 respectively, and each will
 * define its own inner template composed with {@link EmailTemplateRenderer#renderShell}.</p>
 *
 * <p>Do not wire this into any real registration/notification flow. Do not extend it into one
 * of the three real emails — write a new class for those when B4/C2/E1 are picked up.</p>
 */
public final class WelcomeEmailExample {

    private static final String BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>Welcome to Budget Manager! This is a placeholder email proving the template
            mechanism works — it is not part of any real notification flow.</p>
            ${ctaButton}
            """;

    private WelcomeEmailExample() {
    }

    /**
     * Renders the example welcome email as a full HTML document.
     *
     * <p>Note on composition: {@code displayName} is raw, potentially-hostile user content and
     * must be escaped; {@code ctaButton} is already-rendered, already-escaped HTML (produced by
     * {@link EmailTemplateRenderer#renderCtaButton}) and must <b>not</b> be escaped again (that
     * would double-escape it, e.g. turning {@code &amp;} into {@code &amp;amp;}, and break the
     * markup). {@link EmailTemplateRenderer#renderWithFragments} substitutes both in a single
     * left-to-right pass — {@code displayName} via the escaped-values map, {@code ctaButton} via
     * the raw-fragments map — so an attacker-controlled {@code displayName} that happens to
     * contain a literal marker string can never get re-matched by a later, separate substitution
     * step. Using two sequential {@link String#replace} calls instead would reopen exactly that
     * hazard (documented in detail on {@link EmailTemplateRenderer#renderShell}).</p>
     *
     * @param displayName user-supplied display name (HTML-escaped before rendering)
     * @param ctaUrl      link target for the example call-to-action button
     * @return full rendered HTML document, ready to pass as
     *         {@code SendEmailCommand.htmlBody}
     */
    public static String render(String displayName, String ctaUrl) {
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Open Budget Manager", ctaUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                BODY_TEMPLATE,
                Map.of("displayName", displayName),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell("Welcome to Budget Manager", body);
    }
}
