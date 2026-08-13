package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenGeneratorPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.InvalidCredentialsException;

import java.time.Instant;
import java.util.UUID;

/**
 * Exchanges a valid refresh token for a new access + refresh token pair.
 *
 * <h2>Rotation</h2>
 * <p>The supplied refresh token is deleted before the new one is persisted.
 * Any reuse of the consumed token results in {@link InvalidCredentialsException},
 * which signals a potential theft and forces the client to re-authenticate.</p>
 *
 * <h2>{@code emailVerified} freshness (Sword &amp; Shield B7)</h2>
 * <p>{@link RefreshTokenData} carries only {@code userId}/{@code email} — it predates
 * email verification and cannot hold a point-in-time snapshot of {@code emailVerified}.
 * Rather than bake in a stale value from original login (the way {@code displayName} was
 * deliberately left out of refresh in A5), this use case re-fetches the current
 * {@link User} via {@link UserRepository#findById(String)} and uses its live
 * {@code emailVerified} state for the re-issued token.
 *
 * <p>This is a deliberate deviation from A5's "just omit it" shortcut: {@code emailVerified}
 * gates password-reset/account-deletion elsewhere in this epic's design, so a stale
 * claim is a security-relevant bug, not just a UX nicety like a missing display name.
 * Concretely: a user who logs in unverified, then verifies their email (B5) without
 * their access token expiring, must see {@code emailVerified=true} the next time they
 * refresh — not the stale {@code false} from their original login.</p>
 *
 * <p>If the user has been deleted between the original login and this refresh call, the
 * refresh token is treated as invalid — same outcome as an unknown/expired refresh token.</p>
 */
public class RefreshUseCase implements RefreshBoundary {

    private final RefreshTokenPort refreshTokenPort;
    private final TokenGeneratorPort tokenGenerator;
    private final UserRepository userRepository;
    private final long refreshExpirationSeconds;

    public RefreshUseCase(RefreshTokenPort refreshTokenPort,
                          TokenGeneratorPort tokenGenerator,
                          UserRepository userRepository,
                          long refreshExpirationSeconds) {
        this.refreshTokenPort       = refreshTokenPort;
        this.tokenGenerator         = tokenGenerator;
        this.userRepository         = userRepository;
        this.refreshExpirationSeconds = refreshExpirationSeconds;
    }

    @Override
    public TokenOutput execute(RefreshTokenInput input) {
        RefreshTokenData data = refreshTokenPort.findByToken(input.refreshToken())
                .orElseThrow(InvalidCredentialsException::new);

        // Re-fetch the current user for a fresh emailVerified value — see class javadoc.
        // A refresh token pointing at a user that no longer exists is treated the same
        // as an unknown refresh token.
        User user = userRepository.findById(data.userId())
                .orElseThrow(InvalidCredentialsException::new);

        // Rotate: consume old token before issuing new one.
        // If this delete succeeds but the response never reaches the client,
        // the user must re-login — acceptable trade-off over allowing reuse.
        refreshTokenPort.delete(input.refreshToken());

        // RefreshTokenData does not carry displayName (see RefreshTokenPort javadoc) —
        // enriching the refresh-token record to avoid this is out of scope for Sword &
        // Shield A5. The re-issued access token and response omit the "name" claim/field
        // on refresh; the client already has it from the original /auth/token response.
        // emailVerified, however, comes from the freshly-fetched user (see class javadoc).
        TokenOutput accessTokenOutput = tokenGenerator.generate(
                data.userId(), data.email(), null, user.isEmailVerified());

        String newRefreshToken = UUID.randomUUID().toString();
        Instant newRefreshExpiry = Instant.now().plusSeconds(refreshExpirationSeconds);
        refreshTokenPort.save(newRefreshToken, data.userId(), data.email(), newRefreshExpiry);

        return new TokenOutput(
                accessTokenOutput.accessToken(),
                accessTokenOutput.tokenType(),
                accessTokenOutput.expiresIn(),
                newRefreshToken,
                refreshExpirationSeconds,
                accessTokenOutput.displayName(),
                accessTokenOutput.emailVerified()
        );
    }
}
