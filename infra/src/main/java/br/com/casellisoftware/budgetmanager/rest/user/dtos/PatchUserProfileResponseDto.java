package br.com.casellisoftware.budgetmanager.rest.user.dtos;

/**
 * Response body for {@code PATCH /users/me} (Sword &amp; Shield — support for frontend
 * F-B3). Echoes the fresh {@code displayName} so the frontend can update its
 * in-memory session ({@code currentUserSubject.next}) directly from this response,
 * without a full re-login or waiting on the next token refresh.
 */
public record PatchUserProfileResponseDto(String id, String displayName) {
}
