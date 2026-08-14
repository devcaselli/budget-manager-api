package br.com.casellisoftware.budgetmanager.email.template;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;

/**
 * Implements {@link EmailContentRendererPort}, delegating each render method to its own
 * per-email-type template class: {@link EmailVerificationTemplate} (Sword &amp; Shield
 * task B4), {@link PasswordResetEmailTemplate} (Tema C1), and
 * {@link PasswordChangedConfirmationTemplate} (Tema C5).
 *
 * <p>Registered as the single {@code EmailContentRendererPort} {@code @Bean}
 * ({@code ResendBeanConfiguration#emailContentRendererPort}) so {@code application}-layer
 * use cases obtain rendered HTML without depending on {@code infra}, without that bean
 * wiring needing to change as the number of real emails grows — this class's name and
 * no-arg constructor are the stable surface; the per-email-type classes behind it are not
 * part of the port at all.</p>
 *
 * <h2>Why one class per two templates, then a split at three (Tema C5 judgment call)</h2>
 * <p>Through Tema C1, this class held both the verification and password-reset templates
 * directly: at two real templates sharing 100% of their infrastructure (escaped-name
 * fallback, CTA button, shell) and differing only in title/body copy/link path, splitting
 * into two classes would have meant two files each mostly boilerplate. Its own javadoc
 * predicted the tipping point: "Tema C5 ... adds a third; if that lands and the
 * body/constant list here keeps growing, that is the point to reconsider a split." C5's
 * confirmation email is also qualitatively different from the other two, not just a third
 * instance of the same shape — no CTA button, no URL, no token, security-notification copy
 * instead of an action prompt (see {@link PasswordChangedConfirmationTemplate}'s javadoc).
 * That combination — the predicted count reached, plus a real shape difference, not merely
 * more of the same — is what tipped the balance: each email type now gets its own
 * package-private class with only its own copy and composition, and the shared
 * escaping/shell-wrapping machinery ({@link EmailTemplateRenderer}, and the small
 * {@link TemplateGreeting} fallback these three classes all call) stays extracted rather
 * than duplicated across them.</p>
 */
public final class VerificationEmailTemplate implements EmailContentRendererPort {

    @Override
    public String renderVerificationEmail(String displayName, String verificationUrl) {
        return EmailVerificationTemplate.render(displayName, verificationUrl);
    }

    @Override
    public String renderPasswordResetEmail(String displayName, String resetUrl) {
        return PasswordResetEmailTemplate.render(displayName, resetUrl);
    }

    @Override
    public String renderPasswordChangedConfirmation(String displayName) {
        return PasswordChangedConfirmationTemplate.render(displayName);
    }
}
