package br.com.casellisoftware.budgetmanager.email;

import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ResendEmailClientTest {

    private static final String BASE_URL = "http://resend-test";
    private static final String FROM_ADDRESS = "noreply@budgetmanager.test";

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer server;
    private ResendEmailClient client;

    @BeforeEach
    void setUp() {
        restClientBuilder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(restClientBuilder).build();
        client = new ResendEmailClient(restClientBuilder.build(), FROM_ADDRESS);
    }

    @Test
    void send_onSuccess_postsExpectedPayloadAndReturns() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.from").value(FROM_ADDRESS))
                .andExpect(jsonPath("$.to[0]").value("user@example.com"))
                .andExpect(jsonPath("$.subject").value("Confirm your email"))
                .andExpect(jsonPath("$.html").value("<p>hello</p>"))
                .andRespond(withSuccess("{\"id\":\"email-id-1\"}", MediaType.APPLICATION_JSON));

        client.send(new SendEmailCommand("user@example.com", "Confirm your email", "<p>hello</p>"));

        server.verify();
    }

    @Test
    void send_forwardsAuthorizationHeaderSetOnTheInjectedRestClient() {
        // ResendEmailClient does not attach the Authorization header itself — it is set
        // once on the injected RestClient (see ResendBeanConfiguration, which uses
        // defaultHeader for the static Resend API key), unlike HttpPluggyClient which
        // attaches a per-request X-API-KEY obtained via its own auth handshake.
        RestClient.Builder authedBuilder = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader("Authorization", "Bearer re_test_key");
        MockRestServiceServer authedServer = MockRestServiceServer.bindTo(authedBuilder).build();
        ResendEmailClient authedClient = new ResendEmailClient(authedBuilder.build(), FROM_ADDRESS);

        authedServer.expect(once(), requestTo(BASE_URL + "/emails"))
                .andExpect(header("Authorization", "Bearer re_test_key"))
                .andRespond(withSuccess("{\"id\":\"email-id-1\"}", MediaType.APPLICATION_JSON));

        authedClient.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>"));

        authedServer.verify();
    }

    @Test
    void send_onSuccess_withNoContentIdIsStillTreatedAsFailure() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("no id");

        server.verify();
    }

    @Test
    void send_on4xxResponse_throwsEmailSendException() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .body("{\"name\":\"validation_error\",\"message\":\"Invalid `to` field\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.send(new SendEmailCommand("bad-address", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("400");

        server.verify();
    }

    @Test
    void send_on5xxResponse_throwsEmailSendException() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("500");

        server.verify();
    }

    @Test
    void send_onNetworkFailure_throwsEmailSendExceptionWithCause() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(request -> {
                    throw new IOException("connection reset");
                });

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("network/timeout")
                .hasRootCauseInstanceOf(IOException.class);

        server.verify();
    }

    @Test
    void send_onTimeout_throwsEmailSendExceptionWithCause() {
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(request -> {
                    throw new SocketTimeoutException("Read timed out");
                });

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);

        server.verify();
    }

    // ---- MAJOR fix (Opus review of Tema A): malformed Resend response must not escape as a
    // raw, uncaught RuntimeException. The review's underlying concern — HttpMessageNotReadableException
    // / HttpMessageConversionException are NOT subtypes of RestClientException, so a naive
    // catch (RestClientException) could miss them — is real. Empirically (these two tests), on
    // this Spring version RestClient's own readWithMessageConverters step wraps that exception in
    // a plain RestClientException before it reaches ResendEmailClient, so the EXISTING
    // catch (RestClientException e) clause already handles this specific case; the new
    // catch (RuntimeException e) clause is defense-in-depth for any other RuntimeException that is
    // not RestClientException-derived at all (e.g. thrown by a custom interceptor or converter).
    // BestEffortEmailSender (A9) only swallows EmailSendException by design, so any completely
    // uncaught RuntimeException here would still take down the caller's whole business operation
    // — exactly what A9's never-fail policy exists to prevent — which is why the outer
    // catch (RuntimeException e) stays even though it is not exercised by these two tests. ----

    @Test
    void send_onMalformedJsonResponseBody_throwsEmailSendExceptionInsteadOfPropagatingRaw() {
        // A response body that is syntactically invalid JSON forces Spring's real Jackson message
        // converter to throw HttpMessageNotReadableException (wrapping Jackson's own
        // StreamReadException as its cause) while deserializing into SendEmailResponse.
        // RestClient's readWithMessageConverters wraps THAT in a plain RestClientException before
        // ResendEmailClient sees it. Asserting getCause() is HttpMessageNotReadableException (one
        // level up from EmailSendException's RestClientException cause) proves the real
        // Jackson/Spring conversion failure is what triggered this, not a fabricated/mocked one —
        // and that it reaches the caller as EmailSendException rather than escaping raw.
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(withSuccess("{not valid json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("conversion")
                .cause()
                .hasCauseInstanceOf(HttpMessageNotReadableException.class);

        server.verify();
    }

    @Test
    void send_onResponseBodyWithWrongShape_throwsEmailSendException() {
        // A well-formed JSON array where an object is expected also produces a message-conversion
        // failure (HttpMessageNotReadableException wrapping Jackson's MismatchedInputException),
        // exercising the same malformed-response path from a different angle. Confirms it is
        // translated to EmailSendException rather than propagating the raw conversion exception
        // (which is not an EmailSendException, and would bypass BestEffortEmailSender's narrow
        // catch).
        server.expect(once(), requestTo(BASE_URL + "/emails"))
                .andRespond(withSuccess("[1,2,3]", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("conversion")
                .cause()
                .hasCauseInstanceOf(HttpMessageNotReadableException.class);

        server.verify();
    }

    @Test
    void send_onNonRestClientRuntimeExceptionDuringSend_throwsEmailSendException() {
        // Direct proof of the new, previously-missing catch (RuntimeException e) clause itself:
        // a RestClient built with a custom interceptor that throws a plain (non-RestClientException)
        // RuntimeException before any HTTP interaction happens. Before this fix, this exception
        // was not RestClientResponseException, not RestClientException, and would have propagated
        // out of ResendEmailClient.send(...) uncaught — which BestEffortEmailSender (A9) does NOT
        // swallow, by design, taking the whole business operation down with it.
        RestClient.Builder brokenBuilder = RestClient.builder()
                .baseUrl(BASE_URL)
                .requestInterceptor((request, body, execution) -> {
                    throw new IllegalStateException("boom: not a RestClientException at all");
                });
        ResendEmailClient brokenClient = new ResendEmailClient(brokenBuilder.build(), FROM_ADDRESS);

        assertThatThrownBy(() -> brokenClient.send(new SendEmailCommand("user@example.com", "Subject", "<p>hi</p>")))
                .isInstanceOf(EmailSendException.class)
                .hasMessageContaining("unexpectedly")
                .hasCauseInstanceOf(IllegalStateException.class);
    }
}
