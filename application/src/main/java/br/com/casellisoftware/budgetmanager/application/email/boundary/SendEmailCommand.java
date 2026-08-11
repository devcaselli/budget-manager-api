package br.com.casellisoftware.budgetmanager.application.email.boundary;

/**
 * Generic outbound email command. Deliberately provider-agnostic and template-agnostic —
 * callers pass already-rendered HTML, not a template name/payload. Rendering the three
 * concrete email types (verification, password reset, account deletion) is a caller
 * concern (Sword & Shield task A8), not this port's.
 *
 * @param to       recipient email address
 * @param subject  email subject line
 * @param htmlBody fully rendered HTML body
 */
public record SendEmailCommand(String to, String subject, String htmlBody) {

    public SendEmailCommand {
        if (to == null || to.isBlank()) {
            throw new IllegalArgumentException("to must not be blank");
        }
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject must not be blank");
        }
        if (htmlBody == null || htmlBody.isBlank()) {
            throw new IllegalArgumentException("htmlBody must not be blank");
        }
    }
}
