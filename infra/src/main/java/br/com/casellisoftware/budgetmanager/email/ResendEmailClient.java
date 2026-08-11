package br.com.casellisoftware.budgetmanager.email;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Objects;

/**
 * HTTP adapter for {@link EmailPort} backed by the Resend API ({@code POST /emails}).
 *
 * <p>Uses Spring's {@link RestClient} (synchronous), mirroring the pattern established by
 * {@code HttpPluggyClient}. Unlike Pluggy, Resend authenticates every request with a
 * long-lived API key sent as a static {@code Authorization: Bearer} header — no
 * auth-handshake/token-caching dance is needed, so the header is set once on the injected
 * {@link RestClient} (see {@code ResendBeanConfiguration}) rather than per-request here.</p>
 *
 * <p>Any failure — network error, timeout, or non-2xx response — is translated into an
 * {@link EmailSendException} so callers get a single, provider-agnostic failure signal.
 * This adapter does not decide what callers should do about it (retry, log-and-continue,
 * fail the request, ...); that policy is Sword & Shield task A9.</p>
 */
public class ResendEmailClient implements EmailPort {

    private static final Logger log = LoggerFactory.getLogger(ResendEmailClient.class);

    private final RestClient restClient;
    private final String fromAddress;

    public ResendEmailClient(RestClient restClient, String fromAddress) {
        this.restClient = Objects.requireNonNull(restClient, "restClient must not be null");
        this.fromAddress = Objects.requireNonNull(fromAddress, "fromAddress must not be null");
    }

    @Override
    public void send(SendEmailCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        try {
            SendEmailResponse response = restClient.post()
                    .uri("/emails")
                    .body(new SendEmailRequest(fromAddress, List.of(command.to()), command.subject(), command.htmlBody()))
                    .retrieve()
                    .body(SendEmailResponse.class);

            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new EmailSendException("Resend POST /emails returned no id for recipient=" + command.to());
            }
            log.debug("Email sent via Resend (id={}, to={})", response.id(), command.to());
        } catch (EmailSendException e) {
            // Rethrow as-is: this is our own signal (e.g. the "no id in response" check above),
            // already in its final, caller-facing shape. Must be caught ahead of the broad
            // catch (RuntimeException e) below, or it would get needlessly re-wrapped in another
            // EmailSendException with a misleading "failed unexpectedly" message and a lost
            // original message/stacktrace shape.
            throw e;
        } catch (RestClientResponseException e) {
            throw new EmailSendException(
                    "Resend POST /emails failed with status=" + e.getStatusCode().value()
                            + " for recipient=" + command.to(), e);
        } catch (RestClientException e) {
            // Also covers response-body conversion failures (malformed/unexpected JSON from
            // Resend): RestClient's readWithMessageConverters wraps HttpMessageNotReadableException
            // in a plain RestClientException before it reaches here, so this clause already catches
            // that case (verified empirically via send_onMalformedJsonResponseBody... below).
            throw new EmailSendException(
                    "Resend POST /emails failed (network/timeout/conversion) for recipient=" + command.to(), e);
        } catch (RuntimeException e) {
            // Defense-in-depth: catches anything NOT a RestClientException that RestClient's
            // .retrieve()/.body(...) pipeline could still throw. BestEffortEmailSender (Sword &
            // Shield A9) only swallows EmailSendException by design — anything else takes down the
            // caller's whole business operation, which is exactly what A9's never-fail policy
            // exists to prevent. Translating every unexpected RuntimeException here keeps that
            // policy intact even for failure modes outside RestClientException's hierarchy.
            throw new EmailSendException(
                    "Resend POST /emails failed unexpectedly for recipient=" + command.to(), e);
        }
    }

    // ---- Internal JSON types ----

    record SendEmailRequest(String from, List<String> to, String subject, String html) {
    }

    record SendEmailResponse(String id) {
    }
}
