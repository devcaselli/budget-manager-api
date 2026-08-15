package br.com.casellisoftware.budgetmanager.application.email.boundary;

/**
 * Outbound port for rendering the HTML body of transactional emails.
 *
 * <p>Exists so use cases in {@code application} (e.g. {@code RegisterUserUseCase}, Sword
 * &amp; Shield B4) can obtain a fully-rendered {@code htmlBody} for {@link SendEmailCommand}
 * without depending on the {@code infra}-owned template mechanism ({@code
 * EmailTemplateRenderer}, task A8): {@code application} depends on {@code domain} only,
 * never on {@code infra} — the same constraint that already forced {@code
 * VerificationTokenPort} to traffic in a boundary record ({@code VerificationTokenData})
 * instead of the {@code infra}-owned {@code VerificationTokenDocument} (Tema B3).</p>
 *
 * <p>One method per real email the epic needs (verification B4, password reset C1,
 * password-changed confirmation C5, account-deletion warning E1). The account-deletion
 * warning is not added yet — added by its own task rather than speculatively stubbed
 * now.</p>
 */
public interface EmailContentRendererPort {

    /**
     * Renders the email-verification email sent right after registration.
     *
     * @param displayName     recipient's display name; may be {@code null} — the
     *                        implementation is responsible for a sensible fallback and for
     *                        HTML-escaping this value, since it is user-supplied at
     *                        registration (Sword &amp; Shield A1/A4) and otherwise an XSS
     *                        vector in the rendered email
     * @param verificationUrl absolute URL the recipient clicks to confirm their email,
     *                        already containing the plaintext token as a query parameter
     * @return the fully-rendered HTML document, ready to pass as {@code
     *         SendEmailCommand.htmlBody()}
     */
    String renderVerificationEmail(String displayName, String verificationUrl);

    /**
     * Renders the password-reset email sent by {@code ForgotPasswordUseCase} (Sword &amp;
     * Shield C1).
     *
     * @param displayName recipient's display name; may be {@code null} — same fallback
     *                     and HTML-escaping obligation as {@link #renderVerificationEmail}
     * @param resetUrl    absolute URL the recipient clicks to reset their password,
     *                     already containing the plaintext token as a query parameter
     * @return the fully-rendered HTML document, ready to pass as {@code
     *         SendEmailCommand.htmlBody()}
     */
    String renderPasswordResetEmail(String displayName, String resetUrl);

    /**
     * Renders the password-changed confirmation email sent by {@code ResetPasswordUseCase}
     * right after a successful {@code /auth/reset-password} (Sword &amp; Shield C5) — the
     * security tripwire that alerts the real account owner if someone else just changed
     * their password. Unlike {@link #renderVerificationEmail} and
     * {@link #renderPasswordResetEmail}, this email carries no action link, URL, or
     * token — it is a plain notification of a fact that already happened, sent after the
     * password change and session revocation are already committed. It must still be
     * actionable: the recipient needs enough information to realize something may be
     * wrong and know what to do next, even though this epic does not yet build a
     * one-click "this wasn't me" recovery flow.
     *
     * @param displayName recipient's display name; may be {@code null} — same fallback and
     *                     HTML-escaping obligation as {@link #renderVerificationEmail}
     * @return the fully-rendered HTML document, ready to pass as {@code
     *         SendEmailCommand.htmlBody()}
     */
    String renderPasswordChangedConfirmation(String displayName);
}
