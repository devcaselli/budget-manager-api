package br.com.casellisoftware.budgetmanager.rest.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenRevocationPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailInput;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.auth.mappers.AuthRestMapperImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code @WebMvcTest} for {@link AuthController}, focused on Sword & Shield A5: the
 * {@code displayName} field on {@code POST /auth/token}'s response body.
 *
 * <p>Security is disabled via {@code app.security.enabled=false} in
 * {@code infra/src/test/resources/application.yaml}, matching the pattern used by the
 * other {@code @WebMvcTest} controller tests in this module — the public auth endpoints
 * don't require a bearer token anyway.</p>
 */
@WebMvcTest(controllers = AuthController.class)
@Import({GlobalExceptionHandler.class, AuthRestMapperImpl.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterUserBoundary registerUserBoundary;

    @MockitoBean
    private AuthenticateUserBoundary authenticateUserBoundary;

    @MockitoBean
    private RefreshBoundary refreshBoundary;

    @MockitoBean
    private TokenRevocationPort tokenRevocationPort;

    @MockitoBean
    private VerifyEmailBoundary verifyEmailBoundary;

    @MockitoBean
    private ResendVerificationBoundary resendVerificationBoundary;

    @MockitoBean
    private ForgotPasswordBoundary forgotPasswordBoundary;

    private static final String TOKEN_BODY = """
            {"email":"user@example.com","password":"correct horse battery staple"}
            """;

    @Test
    void token_userHasDisplayName_responseIncludesDisplayName() throws Exception {
        when(authenticateUserBoundary.execute(any(AuthInput.class)))
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, "Ada Lovelace", false));

        mockMvc.perform(post("/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TOKEN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(jsonPath("$.displayName").value("Ada Lovelace"));
    }

    @Test
    void token_legacyUserWithNullDisplayName_responseHasNullDisplayName() throws Exception {
        when(authenticateUserBoundary.execute(any(AuthInput.class)))
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, null, false));

        // Unlike the JWT "name" claim (omitted entirely when absent — see
        // JwtTokenGeneratorTest), this is a plain JSON response field: the project
        // does not configure JsonInclude.NON_NULL globally, so a null displayName
        // serializes as "displayName":null here, which is the correct/expected shape
        // for a regular DTO field, not a claims-omission concern.
        mockMvc.perform(post("/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TOKEN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(jsonPath("$.displayName").value(org.hamcrest.Matchers.nullValue()));
    }

    // -----------------------------------------------------------------------
    // B7 — emailVerified field on POST /auth/token's response body
    // -----------------------------------------------------------------------

    @Test
    void token_userEmailVerifiedTrue_responseIncludesEmailVerifiedTrue() throws Exception {
        when(authenticateUserBoundary.execute(any(AuthInput.class)))
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, null, true));

        mockMvc.perform(post("/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TOKEN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void token_userEmailVerifiedFalse_responseIncludesEmailVerifiedFalse() throws Exception {
        when(authenticateUserBoundary.execute(any(AuthInput.class)))
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, null, false));

        // Unlike displayName, emailVerified is a primitive boolean with a real default:
        // it must always be present in the response body as an explicit true/false, never
        // absent or null.
        mockMvc.perform(post("/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TOKEN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-token"))
                .andExpect(jsonPath("$.emailVerified").value(false));
    }

    // -----------------------------------------------------------------------
    // B5 — POST /auth/verify-email
    // -----------------------------------------------------------------------

    @Test
    void verifyEmail_validToken_returnsOkWithEmailVerifiedTrue() throws Exception {
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"a-valid-plaintext-token"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        verify(verifyEmailBoundary).execute(eq(new VerifyEmailInput("a-valid-plaintext-token")));
    }

    @Test
    void verifyEmail_blankToken_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":""}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void verifyEmail_missingTokenField_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void verifyEmail_invalidOrExpiredToken_returns400WithGenericMessage() throws Exception {
        doThrow(new InvalidOrExpiredTokenException()).when(verifyEmailBoundary).execute(any(VerifyEmailInput.class));

        mockMvc.perform(post("/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token":"unknown-or-expired-token"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid or expired token"));
    }

    // -----------------------------------------------------------------------
    // B6 — POST /auth/resend-verification
    // -----------------------------------------------------------------------

    private static final String GENERIC_RESEND_MESSAGE =
            "If an account exists and needs verification, a new email has been sent.";

    @Test
    void resendVerification_alwaysReturnsOkWithGenericMessage() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(GENERIC_RESEND_MESSAGE));

        verify(resendVerificationBoundary).execute(eq(new ResendVerificationInput("user@example.com")));
    }

    /**
     * Even when the boundary throws (it shouldn't per its contract, but this proves the
     * controller does not have any branch-specific handling that could leak which
     * server-side case ran) the point of this test is really just that the response shape
     * is wired identically regardless of boundary outcome for the success path — the
     * boundary itself is what enforces "never throws for not-found/already-verified"
     * (covered by {@code ResendVerificationUseCaseTest}). This test only proves the
     * controller's happy-path response shape/status is exactly the generic one.
     */
    @Test
    void resendVerification_responseBodyHasNoFieldsBeyondGenericMessage() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nonexistent@example.com"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(GENERIC_RESEND_MESSAGE))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void resendVerification_blankEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":""}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resendVerification_malformedEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resendVerification_missingEmailField_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // -----------------------------------------------------------------------
    // C1 — POST /auth/forgot-password
    // -----------------------------------------------------------------------

    private static final String GENERIC_FORGOT_PASSWORD_MESSAGE =
            "If an account exists, a password reset email has been sent.";

    @Test
    void forgotPassword_alwaysReturnsOkWithGenericMessage() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(GENERIC_FORGOT_PASSWORD_MESSAGE));

        verify(forgotPasswordBoundary).execute(eq(new ForgotPasswordInput("user@example.com")));
    }

    /**
     * Same reasoning as {@code resendVerification_responseBodyHasNoFieldsBeyondGenericMessage}:
     * proves the controller's response shape/status is exactly the generic one regardless
     * of which server-side branch the boundary took — anti-enumeration is the boundary's
     * job ({@code ForgotPasswordUseCaseTest}), this only proves the REST layer doesn't leak
     * anything extra.
     */
    @Test
    void forgotPassword_responseBodyHasNoFieldsBeyondGenericMessage() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nonexistent@example.com"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(GENERIC_FORGOT_PASSWORD_MESSAGE))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void forgotPassword_blankEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":""}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void forgotPassword_malformedEmail_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email"}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void forgotPassword_missingEmailField_returns400ValidationError() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
