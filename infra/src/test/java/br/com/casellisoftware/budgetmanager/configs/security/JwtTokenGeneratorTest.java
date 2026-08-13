package br.com.casellisoftware.budgetmanager.configs.security;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenOutput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtTokenGeneratorTest {

    private static final String ISSUER   = "test-issuer";
    private static final long   EXP_SECS = 3600L;
    private static final String USER_ID  = "user-123";
    private static final String EMAIL    = "user@example.com";

    @Mock private JwtEncoder jwtEncoder;

    private JwtTokenGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new JwtTokenGenerator(jwtEncoder, ISSUER, EXP_SECS);
    }

    @Test
    void generate_includesJtiClaimAsUuid() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        generator.generate(USER_ID, EMAIL, null, false);

        verify(jwtEncoder).encode(captor.capture());
        String jti = captor.getValue().getClaims().getId();
        assertThat(jti).isNotNull();
        UUID parsed = UUID.fromString(jti); // valid UUID — throws if malformed
        assertThat(parsed).isInstanceOf(UUID.class);
    }

    @Test
    void generate_jtiIsUniquePerCall() {
        stubEncoder("token-1");
        ArgumentCaptor<JwtEncoderParameters> captor1 = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        generator.generate(USER_ID, EMAIL, null, false);
        verify(jwtEncoder).encode(captor1.capture());
        String jti1 = captor1.getValue().getClaims().getId();

        stubEncoder("token-2");
        ArgumentCaptor<JwtEncoderParameters> captor2 = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        generator.generate(USER_ID, EMAIL, null, false);
        verify(jwtEncoder, org.mockito.Mockito.times(2)).encode(captor2.capture());
        String jti2 = captor2.getValue().getClaims().getId();

        assertThat(jti1).isNotEqualTo(jti2);
    }

    @Test
    void generate_returnsCorrectTokenOutput() {
        stubEncoder("signed-token");

        TokenOutput output = generator.generate(USER_ID, EMAIL, null, false);

        assertThat(output.accessToken()).isEqualTo("signed-token");
        assertThat(output.tokenType()).isEqualTo("Bearer");
        assertThat(output.expiresIn()).isEqualTo(EXP_SECS);
    }

    // -----------------------------------------------------------------------
    // A5 — "name" claim: present when displayName is set, omitted when null/blank
    // -----------------------------------------------------------------------

    @Test
    void generate_displayNamePresent_includesNameClaim() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        generator.generate(USER_ID, EMAIL, "Ada Lovelace", false);

        verify(jwtEncoder).encode(captor.capture());
        String nameClaim = captor.getValue().getClaims().getClaim("name");
        assertThat(nameClaim).isEqualTo("Ada Lovelace");
    }

    @Test
    void generate_displayNamePresent_returnsItInTokenOutput() {
        stubEncoder("signed-token");

        TokenOutput output = generator.generate(USER_ID, EMAIL, "Ada Lovelace", false);

        assertThat(output.displayName()).isEqualTo("Ada Lovelace");
    }

    @Test
    void generate_displayNameNull_omitsNameClaimEntirely_tokenStillValid() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        TokenOutput output = generator.generate(USER_ID, EMAIL, null, false);

        verify(jwtEncoder).encode(captor.capture());
        // Claim must be entirely absent — not "name": null and not "name": "" —
        // so containsKey against the raw claims map is the correct assertion here,
        // not a null-value check.
        assertThat(captor.getValue().getClaims().getClaims()).doesNotContainKey("name");
        assertThat(output.accessToken()).isEqualTo("signed-token");
        assertThat(output.displayName()).isNull();
    }

    @Test
    void generate_displayNameBlank_omitsNameClaimEntirely() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        generator.generate(USER_ID, EMAIL, "   ", false);

        verify(jwtEncoder).encode(captor.capture());
        assertThat(captor.getValue().getClaims().getClaims()).doesNotContainKey("name");
    }

    @Test
    void generate_displayNamePresent_doesNotAffectOtherStandardClaims() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        generator.generate(USER_ID, EMAIL, "Ada Lovelace", false);

        verify(jwtEncoder).encode(captor.capture());
        var claims = captor.getValue().getClaims();
        String emailClaim = claims.getClaim("email");
        String issuerClaim = claims.getClaim("iss");
        assertThat(claims.getSubject()).isEqualTo(USER_ID);
        assertThat(issuerClaim).isEqualTo(ISSUER);
        assertThat(emailClaim).isEqualTo(EMAIL);
    }

    // -----------------------------------------------------------------------
    // B7 — "email_verified" claim: always present, reflects the passed-in value
    // -----------------------------------------------------------------------

    @Test
    void generate_emailVerifiedTrue_includesClaimAsTrue() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        TokenOutput output = generator.generate(USER_ID, EMAIL, null, true);

        verify(jwtEncoder).encode(captor.capture());
        Boolean claim = captor.getValue().getClaims().getClaim("email_verified");
        assertThat(claim).isTrue();
        assertThat(output.emailVerified()).isTrue();
    }

    @Test
    void generate_emailVerifiedFalse_includesClaimAsFalse_neverOmitted() {
        stubEncoder("signed-token");
        ArgumentCaptor<JwtEncoderParameters> captor = ArgumentCaptor.forClass(JwtEncoderParameters.class);

        TokenOutput output = generator.generate(USER_ID, EMAIL, null, false);

        verify(jwtEncoder).encode(captor.capture());
        // Unlike "name", "email_verified" is a boolean with a real default — it must
        // always be present in the claims map, even when false.
        assertThat(captor.getValue().getClaims().getClaims()).containsKey("email_verified");
        Boolean claim = captor.getValue().getClaims().getClaim("email_verified");
        assertThat(claim).isFalse();
        assertThat(output.emailVerified()).isFalse();
    }

    private void stubEncoder(String tokenValue) {
        Jwt stubJwt = new Jwt(
                tokenValue,
                Instant.now(),
                Instant.now().plusSeconds(EXP_SECS),
                Map.of("alg", "RS256"),
                Map.of("sub", USER_ID)
        );
        when(jwtEncoder.encode(any())).thenReturn(stubJwt);
    }
}
