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
 * <p>One method per real email the epic needs (verification B4, password reset C2,
 * account-deletion warning E1); only the first is added here, others are added by their
 * own tasks rather than speculatively stubbed now.</p>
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
}
