package br.com.casellisoftware.budgetmanager.configs.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for the Resend email integration.
 *
 * <p>Bound from {@code app.resend.*} in application YAML. {@code apiKey} is a
 * backend-only secret used to authenticate against the Resend API; it must
 * never be exposed to the frontend nor logged.</p>
 *
 * @param apiKey      Resend API key (secret)
 * @param fromAddress "From" address used on outgoing emails (e.g. {@code noreply@seudominio.com})
 * @param baseUrl     Resend API base URL (e.g. {@code https://api.resend.com})
 * @param appBaseUrl  Frontend base URL, used to build confirmation/reset links (e.g. {@code https://budget.seudominio.com})
 */
@ConfigurationProperties(prefix = "app.resend")
public record ResendProperties(
        String apiKey,
        String fromAddress,
        String baseUrl,
        String appBaseUrl
) {
    public ResendProperties {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("app.resend.api-key must not be blank");
        }
        if (fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalStateException("app.resend.from-address must not be blank");
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("app.resend.base-url must not be blank");
        }
        if (appBaseUrl == null || appBaseUrl.isBlank()) {
            throw new IllegalStateException("app.resend.app-base-url must not be blank");
        }
    }
}
