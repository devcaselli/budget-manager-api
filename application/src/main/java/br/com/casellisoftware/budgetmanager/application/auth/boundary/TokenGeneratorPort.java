package br.com.casellisoftware.budgetmanager.application.auth.boundary;

public interface TokenGeneratorPort {

    /**
     * Generates a signed access token for the given user.
     *
     * @param userId      subject of the token
     * @param email       carried as the {@code email} claim
     * @param displayName carried as the standard OIDC {@code name} claim when present.
     *                    {@code null} or blank omits the claim entirely — implementations
     *                    must not emit {@code name: null} or an empty string, since a
     *                    missing claim is the idiomatic JWT representation of "no value"
     *                    (relevant for legacy users backfilled with a null display name).
     */
    TokenOutput generate(String userId, String email, String displayName);
}
