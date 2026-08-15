package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * @param displayName   the user's display name, mirroring the JWT {@code name} claim so the
 *                       frontend can read it from the HTTP response without decoding the token.
 *                       {@code null} for legacy users with no display name set yet, and always
 *                       {@code null} on {@link br.com.casellisoftware.budgetmanager.application.auth.usecase.RefreshUseCase}'s
 *                       output — {@link RefreshTokenData} does not carry it, and refresh-token
 *                       enrichment is out of scope for this change (see Sword & Shield A5).
 * @param emailVerified  mirrors the JWT {@code email_verified} claim, reflecting the user's
 *                       verification state at issuance time (Sword & Shield B7). Unlike
 *                       {@code displayName}, {@link RefreshUseCase} DOES re-fetch the current
 *                       {@code User} to populate this — see that class's javadoc for why a
 *                       security-relevant flag like this one must reflect current truth, not
 *                       truth-at-original-login.
 */
public record TokenOutput(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken,
        long refreshExpiresIn,
        String displayName,
        boolean emailVerified
) {
}
