package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * @param displayName   mirrors the JWT {@code name} claim so the frontend top-bar menu can
 *                       read it straight from this response instead of decoding the access
 *                       token. {@code null} for legacy users with no display name set yet,
 *                       and always {@code null} on {@code /auth/refresh} responses (see
 *                       {@code RefreshUseCase} — the refresh-token record doesn't carry it).
 * @param emailVerified  mirrors the JWT {@code email_verified} claim (Sword & Shield B7),
 *                       reflecting current verification state at issuance time — including
 *                       on {@code /auth/refresh}, which re-fetches the user rather than
 *                       trusting a value baked into the refresh-token record.
 */
public record TokenResponseDto(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken,
        long refreshExpiresIn,
        String displayName,
        boolean emailVerified
) {
}
