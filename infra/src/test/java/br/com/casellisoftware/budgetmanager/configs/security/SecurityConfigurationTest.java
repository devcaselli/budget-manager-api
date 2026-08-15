package br.com.casellisoftware.budgetmanager.configs.security;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = SecurityConfigurationTest.DummyController.class,
        properties = {
                "app.security.enabled=true",
                "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:8080/realms/budgetmanager",
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:8080/realms/budgetmanager/protocol/openid-connect/certs",
                "spring.security.oauth2.resourceserver.jwt.audiences=budgetmanager-api"
        }
)
@Import({
        SecurityConfiguration.class,
        AuthenticatedUserArgumentResolver.class,
        AuthenticatedUserResolver.class,
        MdcAuthenticationFilter.class,
        SecurityConfigurationTest.DummyController.class
})
class SecurityConfigurationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void secureEndpoint_withoutToken_returns401ProblemDetail() throws Exception {
        mockMvc.perform(get("/secure"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Authentication required"));
    }

    @Test
    void secureEndpoint_preflightFromAngularDefaultOrigin_returnsCorsHeaders() throws Exception {
        mockMvc.perform(options("/secure")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
    }

    @Test
    void secureEndpoint_withJwt_injectsAuthenticatedUserFromSubject() throws Exception {
        mockMvc.perform(get("/secure")
                        .with(jwt().jwt(jwt -> jwt
                                .subject("user-123")
                                .audience(List.of("budgetmanager-api")))))
                .andExpect(status().isOk())
                .andExpect(content().string("user-123"));
    }

    /**
     * /auth/register is on the public filter chain which has no oauth2ResourceServer.
     * A stale or malformed Authorization header must be silently ignored — not rejected with 401.
     */
    @Test
    void authRegister_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/register")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(401));
    }

    /**
     * Sword &amp; Shield B9 — the same "genuinely reachable without a JWT" proof as
     * {@link #authRegister_withStaleAuthorizationHeader_isNotRejectedWith401}, extended to
     * the other 3 new/changed public paths this epic's Tema B added
     * ({@code SecurityConfiguration}'s public-matcher list). Without a request actually
     * hitting the real {@code oauth2ResourceServer}-backed filter chain and coming back
     * non-401, "this path is in the permitAll list" is only proven by reading the
     * matcher list — not by an assertion that a request genuinely got past it. No
     * {@code AuthController} bean exists in this slice context (only
     * {@code SecurityConfiguration} + supporting security beans are imported), so a
     * request that genuinely got past the security chain falls through Spring MVC's
     * "no handler" resolution ({@code NoResourceFoundException}) into this slice's
     * still-active {@code GlobalExceptionHandler} (a {@code @RestControllerAdvice},
     * auto-detected by {@code @WebMvcTest} regardless of the explicit {@code @Import}
     * list), whose catch-all {@code @ExceptionHandler(Exception.class)} converts it to
     * {@code 500} — the point under test is exclusively "did the security layer let
     * this through", identical in spirit to the pre-existing {@code /auth/register}
     * test above.
     *
     * <p>m2 (Tema B review, minor): asserts the real expected status ({@code 500}, per
     * the above — verified empirically, not assumed; an earlier draft of this fix
     * assumed {@code 404} and that assumption was wrong) rather than the original bare
     * {@code isNotEqualTo(401)}, which would also silently pass if the path were
     * removed/renamed from the matcher list and rejected as 404 (a genuine Spring
     * Security {@code AccessDeniedException} path, or the authenticated chain's 401,
     * would still fail this assertion, so the tightened check still catches the
     * regression class m2 was written for).</p>
     */
    @Test
    void authToken_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/token")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void authVerifyEmail_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/verify-email")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void authResendVerification_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    /**
     * Sword &amp; Shield C6: same "genuinely reachable without a JWT" proof, extended to
     * the two Tema C endpoints. This test would have caught the {@code
     * /auth/reset-password} gap found during C6 (see {@link SecurityConfiguration}'s
     * public-chain javadoc) — before the fix, this request landed on the fully
     * authenticated chain and got a real {@code 401}, failing this assertion.
     */
    @Test
    void authForgotPassword_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/forgot-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    /**
     * Sword &amp; Shield C6: proves {@code /auth/reset-password} is reachable without a
     * JWT. Found missing from {@link SecurityConfiguration}'s public matcher list while
     * verifying C6's task-brief instruction to confirm this endpoint's path-normalization
     * coverage — without this fix, this test fails with a real {@code 401} instead of the
     * expected {@code 500} (no {@code AuthController} bean in this slice, so a request
     * that genuinely gets past the security chain falls through to a 404-turned-500 via
     * the catch-all exception handler, same as every other public-chain test above).
     */
    @Test
    void authResetPassword_withStaleAuthorizationHeader_isNotRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth/reset-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    /**
     * Sword &amp; Shield Tema B review, C1 (CRITICAL): the reviewer proved
     * {@code /auth//resend-verification} (doubled inner slash) is routed to the real
     * controller by Spring's router, but used to fall through the old exact-string
     * {@code securityMatcher(String...)} list — landing on the fully-authenticated
     * chain instead, meaning a garbage bearer token got a 401 where the equivalent
     * canonical path (permitAll, no oauth2ResourceServer registered) would not. Proves
     * the doubled-slash variant now gets the SAME public-chain treatment as its
     * canonical counterpart above (same {@code 500}, per {@link
     * #authToken_withStaleAuthorizationHeader_isNotRejectedWith401}'s javadoc) —
     * genuinely reachable through the real filter chain without a valid JWT, not
     * bounced to the authenticated chain's 401.
     */
    @Test
    void authResendVerification_doubledSlashVariant_getsSamePublicChainTreatment_notRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth//resend-verification")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    /**
     * Sword &amp; Shield C6: same doubled-slash bypass proof, extended to the two Tema C
     * endpoints — completes the path-normalization coverage verification this task's
     * brief explicitly asked for (endpoints must be reachable via the SAME normalized
     * matching mechanism proven correct for B's endpoints, not just present in the
     * rate-limit map).
     */
    @Test
    void authForgotPassword_doubledSlashVariant_getsSamePublicChainTreatment_notRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth//forgot-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void authResetPassword_doubledSlashVariant_getsSamePublicChainTreatment_notRejectedWith401() throws Exception {
        mockMvc.perform(post("/auth//reset-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer stale-or-invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError());
    }

    @RestController
    static class DummyController {

        @GetMapping("/secure")
        String secure(AuthenticatedUser user) {
            return user.ownerId();
        }
    }
}
