package br.com.casellisoftware.budgetmanager.rest.user;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.configs.security.AuthenticatedUserArgumentResolver;
import br.com.casellisoftware.budgetmanager.configs.security.AuthenticatedUserResolver;
import br.com.casellisoftware.budgetmanager.configs.security.MdcAuthenticationFilter;
import br.com.casellisoftware.budgetmanager.configs.security.SecurityConfiguration;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileRequestDto;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileResponseDto;
import br.com.casellisoftware.budgetmanager.rest.user.mappers.UserRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sword &amp; Shield — support for frontend F-B3. Boots the REAL {@link
 * SecurityConfiguration} filter chain (unlike {@link UserControllerTest}, which runs
 * with {@code app.security.enabled=false} and a fake {@code AuthenticatedUser}
 * resolver) to genuinely prove {@code PATCH /users/me} is on the authenticated chain
 * and scoped to the caller's own JWT subject — not merely absent from the public-chain
 * matcher list. Mirrors the "prove reachability via real dispatch" discipline
 * {@code SecurityConfigurationTest} established elsewhere in this epic, but exercises
 * the real {@link UserController} instead of a throwaway {@code DummyController}, so
 * this is also the one test in the suite that proves a request WITH NO token is
 * genuinely rejected before ever reaching {@link PatchUserProfileBoundary}, and that
 * the {@code userId} passed to the boundary comes from the JWT's {@code sub} claim —
 * never from any client-suppliable value (this controller accepts none).
 */
@WebMvcTest(
        controllers = UserController.class,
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
        GlobalExceptionHandler.class
})
class UserControllerSecurityTest {

    private static final String PATCH_ME_PATH = "/users/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private PatchUserProfileBoundary patchUserProfileBoundary;

    @MockitoBean
    private UserRestMapper mapper;

    @Test
    void patchMe_withoutToken_returns401_andBoundaryNeverInvoked() throws Exception {
        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PatchUserProfileRequestDto("New Name"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Authentication required"));

        // Genuinely proves the request was short-circuited before any business logic ran:
        // the mapper is what would first touch AuthenticatedUser.ownerId(), so zero
        // mapper interactions is part of the proof, not just zero boundary interactions.
        verifyNoInteractions(patchUserProfileBoundary, mapper);
    }

    @Test
    void patchMe_withValidJwt_scopesToSubjectClaim_notAnyClientSuppliedValue() throws Exception {
        PatchUserProfileInput input = new PatchUserProfileInput("user-from-jwt-subject", "New Name");
        PatchUserProfileOutput output = new PatchUserProfileOutput("user-from-jwt-subject", "New Name");
        PatchUserProfileResponseDto response = new PatchUserProfileResponseDto("user-from-jwt-subject", "New Name");

        when(mapper.toPatchUserProfileInput(any(PatchUserProfileRequestDto.class), eq("user-from-jwt-subject")))
                .thenReturn(input);
        when(patchUserProfileBoundary.execute(input)).thenReturn(output);
        when(mapper.toPatchUserProfileResponseDto(output)).thenReturn(response);

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .with(jwt().jwt(jwt -> jwt
                                .subject("user-from-jwt-subject")
                                .audience(List.of("budgetmanager-api"))))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new PatchUserProfileRequestDto("New Name"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("user-from-jwt-subject"))
                .andExpect(jsonPath("$.displayName").value("New Name"));
    }
}
