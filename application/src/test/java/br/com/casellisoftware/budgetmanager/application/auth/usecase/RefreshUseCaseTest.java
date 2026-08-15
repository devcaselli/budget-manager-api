package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenGeneratorPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.InvalidCredentialsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshUseCaseTest {

    private static final String OLD_REFRESH = "old-refresh-uuid";
    private static final String USER_ID     = "user-1";
    private static final String EMAIL       = "user@example.com";
    private static final long   REFRESH_EXP = 604800L;

    @Mock private RefreshTokenPort refreshTokenPort;
    @Mock private TokenGeneratorPort tokenGenerator;
    @Mock private UserRepository userRepository;

    private RefreshUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new RefreshUseCase(refreshTokenPort, tokenGenerator, userRepository, REFRESH_EXP);
    }

    /** Fixture user with a given emailVerified state; other fields are irrelevant here. */
    private User user(boolean emailVerified) {
        return new User(USER_ID, EMAIL, "hash", LocalDateTime.of(2026, 1, 1, 0, 0),
                null, emailVerified, null, null);
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void execute_validRefreshToken_returnsNewTokenPair() {
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(false)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, false))
                .thenReturn(new TokenOutput("new-access", "Bearer", 900, null, 0, null, false));

        TokenOutput result = useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        assertThat(result.accessToken()).isEqualTo("new-access");
        assertThat(result.refreshToken()).isNotBlank();
        assertThat(result.refreshToken()).isNotEqualTo(OLD_REFRESH);
        assertThat(result.refreshExpiresIn()).isEqualTo(REFRESH_EXP);
    }

    // -----------------------------------------------------------------------
    // Rotation — old token consumed before new one issued
    // -----------------------------------------------------------------------

    @Test
    void execute_validRefreshToken_deletesOldTokenBeforeIssuingNew() {
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(false)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, false))
                .thenReturn(new TokenOutput("access", "Bearer", 900, null, 0, null, false));

        useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        verify(refreshTokenPort).delete(OLD_REFRESH);
    }

    @Test
    void execute_validRefreshToken_savesNewRefreshToken() {
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(false)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, false))
                .thenReturn(new TokenOutput("access", "Bearer", 900, null, 0, null, false));

        useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        // new token saved with correct userId and email
        verify(refreshTokenPort).save(anyString(), eq(USER_ID), eq(EMAIL), any());
    }

    @Test
    void execute_validRefreshToken_newRefreshTokenIsUuid() {
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(false)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, false))
                .thenReturn(new TokenOutput("access", "Bearer", 900, null, 0, null, false));
        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);

        useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        verify(refreshTokenPort).save(tokenCaptor.capture(), any(), any(), any());
        assertThat(java.util.UUID.fromString(tokenCaptor.getValue())).isInstanceOf(java.util.UUID.class);
    }

    // -----------------------------------------------------------------------
    // Invalid / unknown refresh token
    // -----------------------------------------------------------------------

    @Test
    void execute_unknownRefreshToken_throwsInvalidCredentials() {
        when(refreshTokenPort.findByToken(OLD_REFRESH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new RefreshTokenInput(OLD_REFRESH)))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void execute_unknownRefreshToken_neverIssuesNewToken() {
        when(refreshTokenPort.findByToken(OLD_REFRESH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new RefreshTokenInput(OLD_REFRESH)))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(tokenGenerator, never()).generate(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(refreshTokenPort, never()).save(any(), any(), any(), any());
        verify(refreshTokenPort, never()).delete(anyString());
    }

    // -----------------------------------------------------------------------
    // B7 — emailVerified freshness: refresh re-fetches the current User rather
    // than trusting a value baked into RefreshTokenData (which doesn't carry it).
    // -----------------------------------------------------------------------

    @Test
    void execute_userCurrentlyVerified_passesTrueToTokenGenerator_evenThoughOriginalSessionWasUnverified() {
        // Simulates: user logged in unverified, later verified their email (B5), then
        // refreshes — the ORIGINAL RefreshTokenData predates verification and carries no
        // emailVerified info at all, but the CURRENT User record now has it true. The new
        // access token must reflect the current, not the stale, state.
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(true)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, true))
                .thenReturn(new TokenOutput("access", "Bearer", 900, null, 0, null, true));

        TokenOutput result = useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        verify(tokenGenerator).generate(USER_ID, EMAIL, null, true);
        assertThat(result.emailVerified()).isTrue();
    }

    @Test
    void execute_userStillUnverified_passesFalseToTokenGenerator() {
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(false)));
        when(tokenGenerator.generate(USER_ID, EMAIL, null, false))
                .thenReturn(new TokenOutput("access", "Bearer", 900, null, 0, null, false));

        TokenOutput result = useCase.execute(new RefreshTokenInput(OLD_REFRESH));

        verify(tokenGenerator).generate(USER_ID, EMAIL, null, false);
        assertThat(result.emailVerified()).isFalse();
    }

    @Test
    void execute_userLookupFailsById_throwsInvalidCredentials_andNeverIssuesToken() {
        // Refresh token is structurally valid but points at a user that no longer
        // exists (e.g. account deleted between original login and this refresh call).
        when(refreshTokenPort.findByToken(OLD_REFRESH))
                .thenReturn(Optional.of(new RefreshTokenData(USER_ID, EMAIL)));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(new RefreshTokenInput(OLD_REFRESH)))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(tokenGenerator, never()).generate(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(refreshTokenPort, never()).save(any(), any(), any(), any());
        // The old refresh token must not be consumed/deleted either — the client can
        // still retry or the operator can investigate; deleting it would just burn a
        // structurally valid token for no benefit.
        verify(refreshTokenPort, never()).delete(anyString());
    }
}
