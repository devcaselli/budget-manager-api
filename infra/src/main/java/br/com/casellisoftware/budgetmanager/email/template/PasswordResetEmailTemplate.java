package br.com.casellisoftware.budgetmanager.email.template;

import java.util.Map;

/**
 * Renders the password-reset email sent by {@code ForgotPasswordUseCase} (Sword &amp;
 * Shield Tema C1).
 *
 * <p>Split out of the former all-in-one {@code VerificationEmailTemplate} at task C5 — see
 * {@link VerificationEmailTemplate}'s javadoc for the split rationale. This class owns only
 * the password-reset copy; the shared escaping/shell mechanism it composes with lives in
 * {@link EmailTemplateRenderer}.</p>
 */
final class PasswordResetEmailTemplate {

    private static final String TITLE = "Reset your password";

    private static final String BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>We received a request to reset your Budget Manager password. Click the
            button below to choose a new one.</p>
            ${ctaButton}
            <p>This link expires in 45 minutes. If you did not request a password reset,
            you can safely ignore this email — your password will not be changed.</p>
            """;

    private PasswordResetEmailTemplate() {
    }

    static String render(String displayName, String resetUrl) {
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Reset password", resetUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                BODY_TEMPLATE,
                Map.of("displayName", TemplateGreeting.resolve(displayName)),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell(TITLE, body);
    }
}
