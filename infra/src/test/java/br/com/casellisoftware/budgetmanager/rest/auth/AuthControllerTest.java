package br.com.casellisoftware.budgetmanager.rest.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenRevocationPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.auth.mappers.AuthRestMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code @WebMvcTest} for {@link AuthController} — Sword &amp; Shield C3/C4, scoped to
 * {@code POST /auth/reset-password}. Validates the HTTP contract: status codes, response
 * shape, and that a password-policy violation is a distinct 400 (standard {@code @Valid}
 * validation-error shape) from an invalid-token 400 ({@link InvalidOrExpiredTokenException}
 * via {@link GlobalExceptionHandler}) — and, critically, that the boundary is never
 * invoked at all when {@code @Valid} rejects the payload first, proving the token cannot
 * be burned by a request that fails only because of a malformed new password.
 */
@WebMvcTest(controllers = AuthController.class)
@Import(GlobalExceptionHandler.class)
class AuthControllerTest {

    private static final String RESET_PASSWORD_PATH = "/auth/reset-password";
    private static final String VALID_TOKEN = "plaintext-reset-token";
    private static final String VALID_NEW_PASSWORD = "brand-new-password123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean private RegisterUserBoundary registerUserBoundary;
    @MockitoBean private AuthenticateUserBoundary authenticateUserBoundary;
    @MockitoBean private RefreshBoundary refreshBoundary;
    @MockitoBean private TokenRevocationPort tokenRevocationPort;
    @MockitoBean private VerifyEmailBoundary verifyEmailBoundary;
    @MockitoBean private ResendVerificationBoundary resendVerificationBoundary;
    @MockitoBean private ForgotPasswordBoundary forgotPasswordBoundary;
    @MockitoBean private ResetPasswordBoundary resetPasswordBoundary;
    @MockitoBean private AuthRestMapper authRestMapper;

    private String requestBody(String token, String newPassword) throws Exception {
        return objectMapper.writeValueAsString(new java.util.LinkedHashMap<>() {{
            put("token", token);
            put("newPassword", newPassword);
        }});
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void resetPassword_validRequest_returns200WithConfirmationMessage() throws Exception {
        mockMvc.perform(post(RESET_PASSWORD_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(VALID_TOKEN, VALID_NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").exists());

        ArgumentCaptor<ResetPasswordInput> captor = ArgumentCaptor.forClass(ResetPasswordInput.class);
        verify(resetPasswordBoundary).execute(captor.capture());
        assertThat(captor.getValue().plaintextToken()).isEqualTo(VALID_TOKEN);
        assertThat(captor.getValue().newPassword()).isEqualTo(VALID_NEW_PASSWORD);
    }

    // -----------------------------------------------------------------------
    // Invalid/expired token -> 400 via InvalidOrExpiredTokenException
    // -----------------------------------------------------------------------

    @Test
    void resetPassword_invalidToken_returns400WithGenericMessage() throws Exception {
        doThrow(new InvalidOrExpiredTokenException()).when(resetPasswordBoundary).execute(any());

        mockMvc.perform(post(RESET_PASSWORD_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(VALID_TOKEN, VALID_NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid or expired token"));
    }

    // -----------------------------------------------------------------------
    // Password-policy violation -> distinct 400, boundary never invoked
    // -----------------------------------------------------------------------

    @Test
    void resetPassword_passwordTooShort_returns400ValidationShape_boundaryNeverInvoked() throws Exception {
        mockMvc.perform(post(RESET_PASSWORD_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(VALID_TOKEN, "short1")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors").exists())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));

        // The core UX guarantee: @Valid rejects before the controller method body runs,
        // so the token is never handed to the use case and therefore never consumed by
        // tryConsume — a typo in the new password must not burn the user's only token.
        verify(resetPasswordBoundary, never()).execute(any());
    }

    @Test
    void resetPassword_passwordMissingDigit_returns400ValidationShape_boundaryNeverInvoked() throws Exception {
        mockMvc.perform(post(RESET_PASSWORD_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody(VALID_TOKEN, "onlylettersnodigits")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"));

        verify(resetPasswordBoundary, never()).execute(any());
    }

    @Test
    void resetPassword_blankToken_returns400ValidationShape_boundaryNeverInvoked() throws Exception {
        mockMvc.perform(post(RESET_PASSWORD_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody("", VALID_NEW_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("token"));

        verify(resetPasswordBoundary, never()).execute(any());
    }
}
