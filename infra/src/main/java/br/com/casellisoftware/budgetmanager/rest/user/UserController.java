package br.com.casellisoftware.budgetmanager.rest.user;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileRequestDto;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileResponseDto;
import br.com.casellisoftware.budgetmanager.rest.user.mappers.UserRestMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Owns {@code /users/*}-shaped endpoints that act on the caller's own account —
 * distinct from {@link br.com.casellisoftware.budgetmanager.rest.auth.AuthController},
 * which owns credential/session lifecycle (register, login, refresh, logout,
 * verification, password reset). Sword &amp; Shield — support for frontend F-B3.
 *
 * <p>Every endpoint here is on the fully-authenticated security chain (see {@code
 * SecurityConfiguration}'s {@code filterChain} bean — this controller's paths are
 * deliberately absent from the public-chain matcher list). The target user is always
 * {@code AuthenticatedUser.ownerId()}, resolved server-side from the JWT's {@code sub}
 * claim by {@code AuthenticatedUserArgumentResolver} — there is no client-suppliable
 * user id anywhere on this controller, unlike the owner-scoped-by-parameter pattern
 * other controllers (e.g. {@code PayerController}) use for resources that have an id
 * distinct from the caller.</p>
 */
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

    private final PatchUserProfileBoundary patchUserProfileBoundary;
    private final UserRestMapper mapper;

    /**
     * Changes the caller's own display name. 200 response echoes the fresh
     * {@code displayName} so the frontend can update its in-memory session
     * immediately, without a full re-login (F-B3's own criterion — see
     * {@code frontend-tasks.md}).
     */
    @PatchMapping("/me")
    public ResponseEntity<PatchUserProfileResponseDto> patchMe(
            @Valid @RequestBody PatchUserProfileRequestDto request,
            AuthenticatedUser authenticatedUser) {
        PatchUserProfileOutput output = patchUserProfileBoundary.execute(
                mapper.toPatchUserProfileInput(request, authenticatedUser.ownerId()));
        return ResponseEntity.ok(mapper.toPatchUserProfileResponseDto(output));
    }
}
