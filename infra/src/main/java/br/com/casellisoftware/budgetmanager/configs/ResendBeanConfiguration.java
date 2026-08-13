package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.configs.properties.ResendProperties;
import br.com.casellisoftware.budgetmanager.email.ResendEmailClient;
import br.com.casellisoftware.budgetmanager.email.template.VerificationEmailTemplate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Wires the Resend email adapter. Mirrors {@code PluggyBeanConfiguration}'s shape:
 * a single {@link RestClient} bean pre-configured with the provider base URL and
 * auth header, injected into the HTTP adapter.
 *
 * <p>Unlike Pluggy (short-lived apiKey obtained via a backend handshake), Resend uses a
 * single long-lived API key sent as a static {@code Authorization: Bearer} header — set
 * once here via {@link RestClient.Builder#defaultHeader}, so {@link ResendEmailClient}
 * does not need to attach it per-request.</p>
 */
@Configuration
@EnableConfigurationProperties(ResendProperties.class)
public class ResendBeanConfiguration {

    /**
     * Connect timeout: Resend is a third-party HTTP API off the request thread's critical
     * path (see A9 — email failures never block the caller's own operation), so a short
     * connect timeout is safe and fails fast on DNS/network issues instead of hanging.
     */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /**
     * Read timeout: generous enough for Resend's API to render/queue an email server-side
     * under normal load, short enough to not tie up a request thread indefinitely if Resend
     * is degraded.
     */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    public EmailPort emailPort(ResendProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        requestFactory.setReadTimeout((int) READ_TIMEOUT.toMillis());

        RestClient restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.apiKey())
                .requestFactory(requestFactory)
                .build();

        return new ResendEmailClient(restClient, properties.fromAddress());
    }

    /**
     * Best-effort wrapper around {@link EmailPort} (task A9) — future use cases (B4
     * verification email, C2 reset email, E1 deletion-warning email) should inject this
     * instead of {@link EmailPort} directly, so the "never fail the operation because
     * email delivery failed" policy stays in one place.
     */
    @Bean
    public BestEffortEmailSender bestEffortEmailSender(EmailPort emailPort) {
        return new BestEffortEmailSender(emailPort);
    }

    /**
     * Renders the email-verification email (task B4). Registered here, alongside the
     * other Resend/email beans, rather than in {@code UserBeanConfiguration} — this class
     * is the one place that already wires the "compose HTML for a real email" concern.
     */
    @Bean
    public EmailContentRendererPort emailContentRendererPort() {
        return new VerificationEmailTemplate();
    }
}
