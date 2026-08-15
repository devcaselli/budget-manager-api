package br.com.casellisoftware.budgetmanager.application.email;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies Sword &amp; Shield's outbound-email failure policy (task A9): sending an email
 * must never fail the business operation that triggered it.
 *
 * <p>Confirmed decision (backend-tasks.md, task A9): a failure to send a verification,
 * password-reset, or account-deletion email must not roll back registration, block a
 * password-reset request, or block a deletion request. Those flows already return a
 * response independent of email delivery (enumeration-safety requires it), and future
 * "resend" endpoints (Temas B/C) exist precisely to cover the gap left by a dropped
 * email. There is no retry queue in v1 — a dropped send is only recoverable through
 * those resend endpoints.</p>
 *
 * <p>This class is the single place that implements that policy. Every future caller of
 * {@link EmailPort} (B4 registration verification email, C2 password-reset email, E1
 * account-deletion warning email) is expected to go through this wrapper instead of
 * calling {@link EmailPort} directly and re-implementing its own try/catch. That keeps
 * the "never fail the operation" rule uniform and in one place, rather than trusting
 * every future use case to remember it independently.</p>
 *
 * <p>On failure, the {@link EmailSendException} is logged at {@code ERROR} with enough
 * context to debug (email type and recipient address) and then swallowed — it never
 * propagates to the caller. Logging at {@code ERROR} is deliberate: a dropped
 * transactional email is an operational problem worth surfacing prominently, even
 * though it must not fail the request. The plan's "alertar" requirement is satisfied by
 * this structured error log; this project has no external alerting infrastructure
 * (confirmed by grep — no Sentry/PagerDuty/webhook alerting exists), and standing one up
 * is out of scope for this task.</p>
 *
 * <p>The email body is never logged — {@link SendEmailCommand#htmlBody()} can carry
 * recipient-specific content (names, links, tokens) and has no place in application
 * logs.</p>
 */
public class BestEffortEmailSender {

    private static final Logger log = LoggerFactory.getLogger(BestEffortEmailSender.class);

    private final EmailPort emailPort;

    public BestEffortEmailSender(EmailPort emailPort) {
        this.emailPort = emailPort;
    }

    /**
     * Sends {@code command} through {@link EmailPort}. If the send fails, the failure is
     * logged and swallowed — this method never throws.
     *
     * @param emailType caller-supplied label identifying the kind of email being sent
     *                  (e.g. {@code "EMAIL_VERIFICATION"}, {@code "PASSWORD_RESET"},
     *                  {@code "ACCOUNT_DELETION_WARNING"}), used only for log context
     * @param command   recipient, subject, and rendered HTML body to send
     */
    public void send(String emailType, SendEmailCommand command) {
        try {
            emailPort.send(command);
        } catch (EmailSendException e) {
            log.error("Failed to send {} email to {}: {}", emailType, command.to(), e.getMessage(), e);
        }
    }
}
