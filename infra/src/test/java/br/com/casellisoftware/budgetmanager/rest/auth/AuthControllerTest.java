package br.com.casellisoftware.budgetmanager.rest.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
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

    private static final String TOKEN_BODY = """
            {"email":"user@example.com","password":"correct horse battery staple"}
            """;

    @Test
    void token_userHasDisplayName_responseIncludesDisplayName() throws Exception {
        when(authenticateUserBoundary.execute(any(AuthInput.class)))
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, "Ada Lovelace"));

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
                .thenReturn(new TokenOutput("access-token", "Bearer", 900, "refresh-token", 604_800, null));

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
}
