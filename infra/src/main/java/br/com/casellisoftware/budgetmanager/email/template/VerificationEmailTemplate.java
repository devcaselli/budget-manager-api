package br.com.casellisoftware.budgetmanager.email.template;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;

import java.util.Map;

/**
 * Renders the two real transactional emails the epic has needed so far — email
 * verification (Sword &amp; Shield task B4) and password reset (Tema C1) — of the three
 * {@link WelcomeEmailExample} said would come later ({@code WelcomeEmailExample} itself
 * remains an unused proof-of-mechanism, not reused here per its own javadoc warning).
 *
 * <p>Implements {@link EmailContentRendererPort} so {@code application}-layer use cases
 * (e.g. {@code RegisterUserUseCase}, {@code ForgotPasswordUseCase}) can obtain rendered
 * HTML without depending on {@code infra}. Composition follows the same
 * escaped-value/raw-fragment split as {@link WelcomeEmailExample}: {@code displayName} is
 * user-supplied and must be escaped, the CTA button markup is already-rendered HTML and
 * must not be escaped again.</p>
 *
 * <h2>Why one class for two templates (Tema C1 judgment call)</h2>
 * <p>Both emails share 100% of their infrastructure (the escaped-name fallback, the CTA
 * button, the shell) and differ only in title/body copy/link path — splitting into two
 * classes now would mean two files each mostly boilerplate, with the actual per-email
 * logic being a handful of lines. Not over-engineered into a per-email-type hierarchy at
 * 2 real templates. Tema C5 (password-changed confirmation email) adds a third; if that
 * lands and the body/constant list here keeps growing, that is the point to reconsider a
 * split — 3 templates in one file starts to earn a restructure that 2 doesn't.</p>
 */
public final class VerificationEmailTemplate implements EmailContentRendererPort {

    private static final String VERIFICATION_EMAIL_TITLE = "Confirm your email";

    private static final String VERIFICATION_BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>Thanks for signing up for Budget Manager. Please confirm your email address
            to finish setting up your account.</p>
            ${ctaButton}
            <p>This link expires in 24 hours. If you did not create this account, you can
            safely ignore this email.</p>
            """;

    private static final String PASSWORD_RESET_EMAIL_TITLE = "Reset your password";

    private static final String PASSWORD_RESET_BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>We received a request to reset your Budget Manager password. Click the
            button below to choose a new one.</p>
            ${ctaButton}
            <p>This link expires in 45 minutes. If you did not request a password reset,
            you can safely ignore this email — your password will not be changed.</p>
            """;

    /**
     * Fallback used when {@code displayName} is {@code null} or blank, mirroring how
     * {@code AuthRestMapper}/{@code User} already treat {@code displayName} as optional
     * (Sword &amp; Shield A4).
     */
    private static final String DEFAULT_GREETING_NAME = "there";

    @Override
    public String renderVerificationEmail(String displayName, String verificationUrl) {
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Confirm email", verificationUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                VERIFICATION_BODY_TEMPLATE,
                Map.of("displayName", greetingName(displayName)),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell(VERIFICATION_EMAIL_TITLE, body);
    }

    @Override
    public String renderPasswordResetEmail(String displayName, String resetUrl) {
        String ctaButton = EmailTemplateRenderer.renderCtaButton("Reset password", resetUrl);
        String body = EmailTemplateRenderer.renderWithFragments(
                PASSWORD_RESET_BODY_TEMPLATE,
                Map.of("displayName", greetingName(displayName)),
                Map.of("ctaButton", ctaButton));
        return EmailTemplateRenderer.renderShell(PASSWORD_RESET_EMAIL_TITLE, body);
    }

    private static String greetingName(String displayName) {
        return (displayName == null || displayName.isBlank()) ? DEFAULT_GREETING_NAME : displayName;
    }
}
