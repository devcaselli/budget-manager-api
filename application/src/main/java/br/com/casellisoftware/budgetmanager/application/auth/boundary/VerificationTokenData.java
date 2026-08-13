package br.com.casellisoftware.budgetmanager.application.auth.boundary;

import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;

import java.time.Instant;

/**
 * Boundary projection for a verification token, carried across
 * {@link VerificationTokenPort} in both directions (save input and find output).
 *
 * <p>Mirrors the persisted shape 1:1 — Tema B1 established verification tokens as
 * document-only, with no richer domain object to project from/to — but is declared in
 * the {@code application} module because the {@code infra}-owned
 * {@code VerificationTokenDocument} type is not visible here: {@code application} depends
 * on {@code domain} only, never on {@code infra} (the dependency runs the other way, same
 * as every other port in this package, e.g. {@link RefreshTokenPort} /
 * {@link RefreshTokenData}).</p>
 */
public record VerificationTokenData(
        String tokenHash,
        String userId,
        TokenPurpose purpose,
        Instant expiresAt,
        Instant consumedAt) {
}
