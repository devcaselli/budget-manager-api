package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * @param displayName the user's display name, mirroring the JWT {@code name} claim so the
 *                     frontend can read it from the HTTP response without decoding the token.
 *                     {@code null} for legacy users with no display name set yet, and always
 *                     {@code null} on {@link br.com.casellisoftware.budgetmanager.application.auth.usecase.RefreshUseCase}'s
 *                     output — {@link RefreshTokenData} does not carry it, and refresh-token
 *                     enrichment is out of scope for this change (see Sword & Shield A5).
 */
public record TokenOutput(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken,
        long refreshExpiresIn,
        String displayName
) {
}
