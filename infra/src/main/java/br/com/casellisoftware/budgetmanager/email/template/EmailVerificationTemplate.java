package br.com.casellisoftware.budgetmanager.email.template;

import java.util.Map;

/**
 * Renders the email-verification email sent right after registration (Sword &amp; Shield
 * task B4).
 *
 * <p>Split out of the former all-in-one {@code VerificationEmailTemplate} at task C5, once
 * a third real email (password-changed confirmation) landed there — see
 * {@link VerificationEmailTemplate}'s javadoc for the split rationale. This class owns only
 * the verification-email copy; the shared escaping/shell mechanism it composes with lives
 * in {@link EmailTemplateRenderer}.</p>
 */
final class EmailVerificationTemplate {

    private static final String TITLE = "Confirm your email";

    private static final String BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>Thanks for signing up for Budget Manager. Please confirm your email address
            to finish setting up your account.</p>
            ${ctaButton}
            <p>This link expires in 24 hours. If you did not create this account, you can
            safely ignore this email.</p>
            """;

    private EmailVerificationTemplate() {
    }

    static String render(String displayName, String verificationUrl) {
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Confirm email", verificationUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                BODY_TEMPLATE,
                Map.of("displayName", TemplateGreeting.resolve(displayName)),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell(TITLE, body);
    }
}
