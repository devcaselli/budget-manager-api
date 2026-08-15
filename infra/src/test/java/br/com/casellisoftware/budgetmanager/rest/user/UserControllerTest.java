package br.com.casellisoftware.budgetmanager.rest.user;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAccountNotFoundException;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileRequestDto;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileResponseDto;
import br.com.casellisoftware.budgetmanager.rest.user.mappers.UserRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code @WebMvcTest} for {@link UserController} — Sword &amp; Shield, support for
 * frontend F-B3. This slice runs with {@code app.security.enabled=false} (this
 * project's default test property, see {@code TestPermitAllSecurityConfiguration}),
 * which stubs {@code AuthenticatedUser} resolution — so it proves the HTTP contract
 * (200/400/404 shapes, boundary wiring) but NOT that the endpoint genuinely requires a
 * JWT. That is proven separately and for real in {@link UserControllerSecurityTest},
 * which boots the real {@code SecurityConfiguration} filter chain — mirroring the
 * "prove reachability via real dispatch, not just presence in a route list" discipline
 * already established by {@code SecurityConfigurationTest} elsewhere in this epic.
 */
@WebMvcTest(controllers = UserController.class)
@Import(GlobalExceptionHandler.class)
class UserControllerTest {

    private static final String PATCH_ME_PATH = "/users/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PatchUserProfileBoundary patchUserProfileBoundary;

    @MockitoBean
    private UserRestMapper mapper;

    @Test
    void patchMe_validPayload_returns200WithFreshDisplayName() throws Exception {
        PatchUserProfileRequestDto request = new PatchUserProfileRequestDto("New Name");
        // TestPermitAllSecurityConfiguration resolves AuthenticatedUser.ownerId() to
        // AuthenticatedUser.LEGACY_OWNER_ID in this slice — asserted via the mapper
        // input capture below rather than assumed.
        PatchUserProfileInput input = new PatchUserProfileInput(
                br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser.LEGACY_OWNER_ID,
                "New Name");
        PatchUserProfileOutput output = new PatchUserProfileOutput("user-1", "New Name");
        PatchUserProfileResponseDto response = new PatchUserProfileResponseDto("user-1", "New Name");

        when(mapper.toPatchUserProfileInput(any(PatchUserProfileRequestDto.class), eq(input.userId())))
                .thenReturn(input);
        when(patchUserProfileBoundary.execute(input)).thenReturn(output);
        when(mapper.toPatchUserProfileResponseDto(output)).thenReturn(response);

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("user-1"))
                .andExpect(jsonPath("$.displayName").value("New Name"));
    }

    @Test
    void patchMe_blankDisplayName_returns400_andBoundaryNeverInvoked() throws Exception {
        String body = """
                {"displayName": "  "}
                """;

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.title").value("Validation failed"));

        verify(patchUserProfileBoundary, never()).execute(any());
    }

    @Test
    void patchMe_tooShortDisplayName_returns400() throws Exception {
        String body = """
                {"displayName": "A"}
                """;

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(patchUserProfileBoundary, never()).execute(any());
    }

    @Test
    void patchMe_tooLongDisplayName_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(new PatchUserProfileRequestDto("A".repeat(51)));

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(patchUserProfileBoundary, never()).execute(any());
    }

    @Test
    void patchMe_userAccountNotFound_returns404() throws Exception {
        PatchUserProfileRequestDto request = new PatchUserProfileRequestDto("New Name");
        PatchUserProfileInput input = new PatchUserProfileInput(
                br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser.LEGACY_OWNER_ID,
                "New Name");

        when(mapper.toPatchUserProfileInput(any(PatchUserProfileRequestDto.class), eq(input.userId())))
                .thenReturn(input);
        when(patchUserProfileBoundary.execute(input))
                .thenThrow(new UserAccountNotFoundException(input.userId()));

        mockMvc.perform(patch(PATCH_ME_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.title").value("User not found"));
    }
}
