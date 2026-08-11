package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * @param displayName mirrors the JWT {@code name} claim so the frontend top-bar menu can
 *                     read it straight from this response instead of decoding the access
 *                     token. {@code null} for legacy users with no display name set yet,
 *                     and always {@code null} on {@code /auth/refresh} responses (see
 *                     {@code RefreshUseCase} — the refresh-token record doesn't carry it).
 */
public record TokenResponseDto(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken,
        long refreshExpiresIn,
        String displayName
) {
}
