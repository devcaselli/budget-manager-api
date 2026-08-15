package br.com.casellisoftware.budgetmanager.domain.email;

/**
 * Thrown when an outbound email fails to be sent — network failure, timeout, or a
 * non-2xx response from the email provider (Resend).
 *
 * <p>Signals the failure to the caller in a provider-agnostic way; deciding what to do
 * about it (retry, log-and-continue, fail the enclosing use case, ...) is the caller's
 * responsibility, not this exception's.</p>
 */
public class EmailSendException extends RuntimeException {

    public EmailSendException(String message) {
        super(message);
    }

    public EmailSendException(String message, Throwable cause) {
        super(message, cause);
    }
}
