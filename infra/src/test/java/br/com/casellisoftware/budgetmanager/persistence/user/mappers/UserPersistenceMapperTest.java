package br.com.casellisoftware.budgetmanager.persistence.user.mappers;

import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.persistence.user.UserDocument;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UserPersistenceMapperTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:15:30Z"), ZoneOffset.UTC);

    private final UserPersistenceMapper mapper = new UserPersistenceMapper() {};

    @Test
    void toDocument_nullUser_returnsNull() {
        assertThat(mapper.toDocument(null)).isNull();
    }

    @Test
    void toDomain_nullDocument_returnsNull() {
        assertThat(mapper.toDomain(null)).isNull();
    }

    @Test
    void toDocument_copiesAllFieldsIncludingNewOnes() {
        User user = User.create("user@example.com", "hash", "Victor", FIXED_CLOCK)
                .withEmailVerified(true)
                .withTotpSecret("totp-secret")
                .withRecoveryCodeHashes(List.of("h1", "h2"));

        UserDocument document = mapper.toDocument(user);

        assertThat(document.getId()).isEqualTo(user.getId());
        assertThat(document.getEmail()).isEqualTo(user.getEmail());
        assertThat(document.getPasswordHash()).isEqualTo(user.getPasswordHash());
        assertThat(document.getCreatedAt()).isEqualTo(user.getCreatedAt());
        assertThat(document.getDisplayName()).isEqualTo("Victor");
        assertThat(document.isEmailVerified()).isTrue();
        assertThat(document.getTotpSecret()).isEqualTo("totp-secret");
        assertThat(document.getRecoveryCodeHashes()).containsExactly("h1", "h2");
    }

    @Test
    void roundTrip_domainToDocumentToDomain_preservesState() {
        User original = User.create("user@example.com", "hash", "Victor", FIXED_CLOCK)
                .withEmailVerified(true)
                .withTotpSecret("totp-secret")
                .withRecoveryCodeHashes(List.of("h1", "h2"));

        User roundTripped = mapper.toDomain(mapper.toDocument(original));

        assertThat(roundTripped.getId()).isEqualTo(original.getId());
        assertThat(roundTripped.getEmail()).isEqualTo(original.getEmail());
        assertThat(roundTripped.getPasswordHash()).isEqualTo(original.getPasswordHash());
        assertThat(roundTripped.getCreatedAt()).isEqualTo(original.getCreatedAt());
        assertThat(roundTripped.getDisplayName()).isEqualTo(original.getDisplayName());
        assertThat(roundTripped.isEmailVerified()).isEqualTo(original.isEmailVerified());
        assertThat(roundTripped.getTotpSecret()).isEqualTo(original.getTotpSecret());
        assertThat(roundTripped.getRecoveryCodeHashes()).isEqualTo(original.getRecoveryCodeHashes());
    }

    @Test
    void toDomain_legacyDocumentWithNullNewFields_mapsToNullableDefaults() {
        // Simulates a pre-Sword&Shield UserDocument fetched from Mongo: new fields
        // absent, Spring Data leaves displayName/totpSecret/recoveryCodeHashes null
        // and emailVerified at its primitive default (false).
        UserDocument legacy = new UserDocument();
        legacy.setId("legacy-id");
        legacy.setEmail("legacy@example.com");
        legacy.setPasswordHash("legacy-hash");
        legacy.setCreatedAt(java.time.LocalDateTime.now(FIXED_CLOCK));

        User user = mapper.toDomain(legacy);

        assertThat(user.getDisplayName()).isNull();
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getTotpSecret()).isNull();
        assertThat(user.getRecoveryCodeHashes()).isNull();
    }
}
