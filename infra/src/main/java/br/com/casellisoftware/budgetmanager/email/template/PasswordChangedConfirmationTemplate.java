package br.com.casellisoftware.budgetmanager.email.template;

import java.util.Map;

/**
 * Renders the password-changed confirmation email sent by {@code ResetPasswordUseCase}
 * right after a successful {@code /auth/reset-password} (Sword &amp; Shield C5).
 *
 * <p>The security tripwire the plan doc calls out by name ("o tripwire que avisa uma
 * vítima que um atacante entrou" — backend-tasks.md, Tema C): if an attacker who somehow
 * obtained access to the victim's inbox (or exploited some other flow) resets the
 * password, this is the victim's only signal that something happened, since they never
 * initiated the reset themselves. Sent as a plain best-effort notification after the
 * password change and session revocation are already committed — see {@code
 * ResetPasswordUseCase}'s javadoc for why the send itself must never gate or roll back
 * those already-completed steps.</p>
 *
 * <p>Unlike {@link EmailVerificationTemplate} and {@link PasswordResetEmailTemplate}, this
 * email has no CTA button, link, or token — there is nothing to click, only something to
 * know. The copy is written to be actionable despite that: it names what happened, states
 * plainly that the recipient should act immediately if they did not request it, and gives
 * a concrete next step (reset the password again, since that also revokes every session
 * again) rather than leaving the reader with information but no path forward. A one-click
 * "this wasn't me" / account-lock flow is not built by this epic; the concrete next step
 * offered here is limited to what already exists.</p>
 */
final class PasswordChangedConfirmationTemplate {

    private static final String TITLE = "Your password was changed";

    private static final String BODY_TEMPLATE = """
            <p>Hi ${displayName},</p>
            <p>This is a confirmation that the password for your Budget Manager account was
            just changed, and every active session was signed out as a result.</p>
            <p><strong>If you made this change, no further action is needed.</strong></p>
            <p><strong>If you did not request this change,</strong> your account may be
            compromised. Reset your password again immediately using the "Forgot password?"
            link on the sign-in page — this will invalidate the password an attacker may now
            know and sign out any session they opened. If you are unable to regain access
            this way, contact support right away.</p>
            """;

    private PasswordChangedConfirmationTemplate() {
    }

    static String render(String displayName) {
        String body = EmailTemplateRenderer.render(
                BODY_TEMPLATE,
                Map.of("displayName", TemplateGreeting.resolve(displayName)));
        return EmailTemplateRenderer.renderShell(TITLE, body);
    }
}
