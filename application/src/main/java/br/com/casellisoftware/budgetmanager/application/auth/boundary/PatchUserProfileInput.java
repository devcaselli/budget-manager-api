package br.com.casellisoftware.budgetmanager.application.auth.boundary;

import java.util.Objects;

/**
 * Sword &amp; Shield — support for frontend F-B3: {@code PATCH /users/me}. The trimmed
 * display name to apply to the caller's own account. {@code userId} always comes from
 * the authenticated JWT's subject claim — never from client input — so there is no
 * separate "target user" concept here, unlike {@code PayerPatchInput}'s owner-scoped
 * pattern.
 */
public record PatchUserProfileInput(String userId, String displayName) {

    public PatchUserProfileInput {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
    }
}
