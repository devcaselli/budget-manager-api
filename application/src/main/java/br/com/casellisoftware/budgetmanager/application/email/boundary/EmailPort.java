package br.com.casellisoftware.budgetmanager.application.email.boundary;

import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;

/**
 * Outbound port for sending transactional email. Implementations are responsible for
 * talking to whatever email provider is configured (Resend in production) and for
 * translating provider-specific failures into {@link EmailSendException}.
 *
 * <p>This port only knows how to send an already-rendered email — it has no opinion on
 * templates, retry policy, or what a caller should do when sending fails. Those are
 * separate concerns (Sword & Shield tasks A8 and A9).</p>
 */
public interface EmailPort {

    /**
     * Sends an email.
     *
     * @param command recipient, subject, and rendered HTML body
     * @throws EmailSendException if the provider call fails (network, timeout, or
     *                            non-2xx response)
     */
    void send(SendEmailCommand command);
}
