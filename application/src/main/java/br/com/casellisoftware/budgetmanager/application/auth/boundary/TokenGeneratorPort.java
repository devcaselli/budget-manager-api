package br.com.casellisoftware.budgetmanager.application.auth.boundary;

public interface TokenGeneratorPort {

    /**
     * Generates a signed access token for the given user.
     *
     * @param userId        subject of the token
     * @param email         carried as the {@code email} claim
     * @param displayName   carried as the standard OIDC {@code name} claim when present.
     *                      {@code null} or blank omits the claim entirely — implementations
     *                      must not emit {@code name: null} or an empty string, since a
     *                      missing claim is the idiomatic JWT representation of "no value"
     *                      (relevant for legacy users backfilled with a null display name).
     * @param emailVerified carried as the {@code email_verified} claim. Unlike
     *                      {@code displayName} this is a primitive {@code boolean} with a
     *                      real default ({@code false}) — never null — so implementations
     *                      must always emit this claim, never omit it (contrast with the
     *                      "omit when null/blank" rule for {@code displayName}).
     */
    TokenOutput generate(String userId, String email, String displayName, boolean emailVerified);
}
