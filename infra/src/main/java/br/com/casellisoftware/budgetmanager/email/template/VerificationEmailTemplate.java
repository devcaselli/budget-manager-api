package br.com.casellisoftware.budgetmanager.email.template;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;

import java.util.Map;

/**
 * Renders the email-verification email sent right after registration (Sword &amp; Shield
 * task B4) — the first of the three real emails {@link WelcomeEmailExample} said would
 * come later ({@code WelcomeEmailExample} itself remains an unused proof-of-mechanism, not
 * reused here per its own javadoc warning).
 *
 * <p>Implements {@link EmailContentRendererPort} so {@code application}-layer use cases
 * (e.g. {@code RegisterUserUseCase}) can obtain rendered HTML without depending on {@code
 * infra}. Composition follows the same escaped-value/raw-fragment split as {@link
 * WelcomeEmailExample}: {@code displayName} is user-supplied and must be escaped, the CTA
 * button markup is already-rendered HTML and must not be escaped again.</p>
 */
public final class VerificationEmailTemplate implements EmailContentRendererPort {

    private static final String EMAIL_TITLE = "Confirm your email";

    private static final String BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>Thanks for signing up for Budget Manager. Please confirm your email address
            to finish setting up your account.</p>
            ${ctaButton}
            <p>This link expires in 24 hours. If you did not create this account, you can
            safely ignore this email.</p>
            """;

    /**
     * Fallback used when {@code displayName} is {@code null} or blank, mirroring how
     * {@code AuthRestMapper}/{@code User} already treat {@code displayName} as optional
     * (Sword &amp; Shield A4).
     */
    private static final String DEFAULT_GREETING_NAME = "there";

    @Override
    public String renderVerificationEmail(String displayName, String verificationUrl) {
        String greetingName = (displayName == null || displayName.isBlank())
                ? DEFAULT_GREETING_NAME
                : displayName;
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Confirm email", verificationUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                BODY_TEMPLATE,
                Map.of("displayName", greetingName),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell(EMAIL_TITLE, body);
    }
}
