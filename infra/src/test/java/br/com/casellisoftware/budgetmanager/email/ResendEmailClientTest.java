package br.com.casellisoftware.budgetmanager.email;

import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
}
