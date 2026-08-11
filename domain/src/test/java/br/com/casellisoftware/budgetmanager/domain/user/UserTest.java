package br.com.casellisoftware.budgetmanager.domain.user;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-08-11T10:15:30Z"), ZoneOffset.UTC);

    // -----------------------------------------------------------------------
    // create()
    // -----------------------------------------------------------------------

    @Test
    void create_validInput_returnsUserWithDefaults() {
        User user = User.create("user@example.com", "hash", null, FIXED_CLOCK);

        assertThat(user.getEmail()).isEqualTo("user@example.com");
        assertThat(user.getPasswordHash()).isEqualTo("hash");
        assertThat(user.getDisplayName()).isNull();
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getTotpSecret()).isNull();
        assertThat(user.getRecoveryCodeHashes()).isNull();
        assertThat(user.getId()).isNotBlank();
    }

    @Test
    void create_usesInjectedClock_deterministicCreatedAt() {
        User user = User.create("user@example.com", "hash", null, FIXED_CLOCK);

        assertThat(user.getCreatedAt())
                .isEqualTo(LocalDateTime.ofInstant(Instant.parse("2026-08-11T10:15:30Z"), ZoneOffset.UTC));
    }

    @Test
    void create_withDisplayName_setsIt() {
        User user = User.create("user@example.com", "hash", "Victor", FIXED_CLOCK);

        assertThat(user.getDisplayName()).isEqualTo("Victor");
    }

    @Test
    void create_nullClock_throwsNPE() {
        assertThatNullPointerException()
                .isThrownBy(() -> User.create("user@example.com", "hash", null, null))
                .withMessage("clock must not be null");
    }

    @Test
    void create_blankEmail_throwsIllegalArgument() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> User.create("  ", "hash", null, FIXED_CLOCK));
    }

    // -----------------------------------------------------------------------
    // Canonical constructor invariants
    //
    // create()'s own guards (above) only exercise the email/clock checks on the
    // "new user" path. The canonical constructor is also invoked directly by
    // UserPersistenceMapper on every read from Mongo — its own null/blank guards
    // had no test anywhere in the codebase (every other call site in the tree
    // happens to pass valid data). Closing that gap here, per A11.
    // -----------------------------------------------------------------------

    @Test
    void constructor_nullId_throwsNPE() {
        assertThatNullPointerException()
                .isThrownBy(() -> new User(null, "user@example.com", "hash",
                        LocalDateTime.now(), null, false, null, null))
                .withMessage("id must not be null");
    }

    @Test
    void constructor_nullPasswordHash_throwsNPE() {
        assertThatNullPointerException()
                .isThrownBy(() -> new User("id-1", "user@example.com", null,
                        LocalDateTime.now(), null, false, null, null))
                .withMessage("passwordHash must not be null");
    }

    @Test
    void constructor_blankPasswordHash_throwsIllegalArgument() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new User("id-1", "user@example.com", "   ",
                        LocalDateTime.now(), null, false, null, null));
    }

    @Test
    void constructor_nullCreatedAt_throwsNPE() {
        assertThatNullPointerException()
                .isThrownBy(() -> new User("id-1", "user@example.com", "hash",
                        null, null, false, null, null))
                .withMessage("createdAt must not be null");
    }

    // -----------------------------------------------------------------------
    // withX(...) copy semantics
    // -----------------------------------------------------------------------

    @Test
    void withDisplayName_returnsCopyWithNewValue_doesNotMutateOriginal() {
        User original = User.create("user@example.com", "hash", null, FIXED_CLOCK);

        User updated = original.withDisplayName("New Name");

        assertThat(updated.getDisplayName()).isEqualTo("New Name");
        assertThat(original.getDisplayName()).isNull();
        assertThat(updated.getId()).isEqualTo(original.getId());
    }

    @Test
    void withEmailVerified_returnsCopyWithNewValue_doesNotMutateOriginal() {
        User original = User.create("user@example.com", "hash", null, FIXED_CLOCK);

        User updated = original.withEmailVerified(true);

        assertThat(updated.isEmailVerified()).isTrue();
        assertThat(original.isEmailVerified()).isFalse();
    }

    @Test
    void withTotpSecret_returnsCopyWithNewValue_doesNotMutateOriginal() {
        User original = User.create("user@example.com", "hash", null, FIXED_CLOCK);

        User updated = original.withTotpSecret("secret");

        assertThat(updated.getTotpSecret()).isEqualTo("secret");
        assertThat(original.getTotpSecret()).isNull();
    }

    @Test
    void withRecoveryCodeHashes_returnsCopyWithNewValue_doesNotMutateOriginal() {
        User original = User.create("user@example.com", "hash", null, FIXED_CLOCK);
        List<String> hashes = List.of("hash1", "hash2");

        User updated = original.withRecoveryCodeHashes(hashes);

        assertThat(updated.getRecoveryCodeHashes()).containsExactly("hash1", "hash2");
        assertThat(original.getRecoveryCodeHashes()).isNull();
    }

    @Test
    void withX_preservesOtherFields() {
        User original = User.create("user@example.com", "hash", "Victor", FIXED_CLOCK)
                .withEmailVerified(true)
                .withTotpSecret("secret")
                .withRecoveryCodeHashes(List.of("h1"));

        User updated = original.withDisplayName("Updated Name");

        assertThat(updated.getEmail()).isEqualTo(original.getEmail());
        assertThat(updated.getPasswordHash()).isEqualTo(original.getPasswordHash());
        assertThat(updated.getCreatedAt()).isEqualTo(original.getCreatedAt());
        assertThat(updated.isEmailVerified()).isTrue();
        assertThat(updated.getTotpSecret()).isEqualTo("secret");
        assertThat(updated.getRecoveryCodeHashes()).containsExactly("h1");
    }

    // -----------------------------------------------------------------------
    // recoveryCodeHashes immutability (MAJOR fix, Opus review of Tema A)
    //
    // Proven auth-bypass primitive: recoveryCodeHashes backs 2FA recovery codes
    // (Tema D). If the list is stored/returned by reference, an attacker path or a
    // careless caller can inject a recovery-code hash into the aggregate's internal
    // state after construction, without going through any domain invariant.
    // -----------------------------------------------------------------------

    @Test
    void constructor_mutatingOriginalListAfterConstruction_doesNotAffectInternalState() {
        List<String> original = new ArrayList<>(List.of("hash1", "hash2"));
        User user = new User("id-1", "user@example.com", "hash", LocalDateTime.now(),
                null, false, null, original);

        original.add("injected-hash");
        original.remove("hash1");

        assertThat(user.getRecoveryCodeHashes()).containsExactly("hash1", "hash2");
    }

    @Test
    void getRecoveryCodeHashes_returnedListIsUnmodifiable() {
        User user = new User("id-1", "user@example.com", "hash", LocalDateTime.now(),
                null, false, null, List.of("hash1"));

        assertThatThrownBy(() -> user.getRecoveryCodeHashes().add("injected-hash"))
                .isInstanceOf(UnsupportedOperationException.class);
        // Confirm the attempted injection did not silently succeed either way.
        assertThat(user.getRecoveryCodeHashes()).containsExactly("hash1");
    }

    @Test
    void constructor_nullRecoveryCodeHashes_staysNull() {
        User user = new User("id-1", "user@example.com", "hash", LocalDateTime.now(),
                null, false, null, null);

        assertThat(user.getRecoveryCodeHashes()).isNull();
    }

    @Test
    void withRecoveryCodeHashes_mutatingOriginalListAfterCall_doesNotAffectInternalState() {
        User original = User.create("user@example.com", "hash", null, FIXED_CLOCK);
        List<String> hashes = new ArrayList<>(List.of("hash1"));

        User updated = original.withRecoveryCodeHashes(hashes);
        hashes.add("injected-hash");

        assertThat(updated.getRecoveryCodeHashes()).containsExactly("hash1");
    }

    // -----------------------------------------------------------------------
    // equals/hashCode (id-based identity, unchanged by new fields)
    // -----------------------------------------------------------------------

    @Test
    void equals_sameId_equalRegardlessOfOtherFields() {
        User a = new User("id-1", "a@example.com", "hashA", LocalDateTime.now(), "A", false, null, null);
        User b = new User("id-1", "b@example.com", "hashB", LocalDateTime.now(), "B", true, "secret", List.of("h"));

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
    }
}
