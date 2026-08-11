package br.com.casellisoftware.budgetmanager.configs.properties;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResendPropertiesTest {

    private static final String API_KEY = "re_test_api_key";
    private static final String FROM_ADDRESS = "noreply@example.com";
    private static final String BASE_URL = "https://api.resend.com";
    private static final String APP_BASE_URL = "https://budget.example.com";

    @Test
    void validValues_constructsNormally() {
        assertThatNoException().isThrownBy(
                () -> new ResendProperties(API_KEY, FROM_ADDRESS, BASE_URL, APP_BASE_URL));
    }

    @Test
    void nullApiKey_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(null, FROM_ADDRESS, BASE_URL, APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.api-key must not be blank");
    }

    @Test
    void blankApiKey_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties("   ", FROM_ADDRESS, BASE_URL, APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.api-key must not be blank");
    }

    @Test
    void nullFromAddress_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, null, BASE_URL, APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.from-address must not be blank");
    }

    @Test
    void blankFromAddress_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, "   ", BASE_URL, APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.from-address must not be blank");
    }

    @Test
    void nullBaseUrl_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, FROM_ADDRESS, null, APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.base-url must not be blank");
    }

    @Test
    void blankBaseUrl_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, FROM_ADDRESS, "   ", APP_BASE_URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.base-url must not be blank");
    }

    @Test
    void nullAppBaseUrl_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, FROM_ADDRESS, BASE_URL, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.app-base-url must not be blank");
    }

    @Test
    void blankAppBaseUrl_throwsIllegalState() {
        assertThatThrownBy(() -> new ResendProperties(API_KEY, FROM_ADDRESS, BASE_URL, "   "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.resend.app-base-url must not be blank");
    }
}
