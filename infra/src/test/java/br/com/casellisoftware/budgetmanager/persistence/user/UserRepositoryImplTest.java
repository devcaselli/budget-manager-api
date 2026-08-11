package br.com.casellisoftware.budgetmanager.persistence.user;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapperImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sword & Shield A3 — integration coverage for the {@code UserRepository} port
 * extensions: {@code findById}, {@code deleteById}, and the {@code save} upsert
 * path (no separate {@code update} method — see {@link UserRepository} javadoc
 * for why: {@code save} overwrites by Mongo {@code _id} already).
 */
@Import({UserRepositoryImpl.class, UserPersistenceMapperImpl.class})
class UserRepositoryImplTest extends AbstractMongoIntegrationTest {

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private UserRepositoryImpl userRepository;

    // UserDocument is not covered by AbstractMongoIntegrationTest.cleanDatabase()
    // (see project_mongo_slice_test_imports memory) — clean locally to avoid
    // duplicate-key collisions between tests in this class.
    @BeforeEach
    void cleanUsers() {
        mongoOperations.remove(new Query(), UserDocument.class);
    }

    private User newUser(String id, String email) {
        return new User(id, email, "hashed-password", LocalDateTime.of(2026, 1, 1, 10, 0),
                "Display Name", false, null, null);
    }

    // -----------------------------------------------------------------------
    // findById
    // -----------------------------------------------------------------------

    @Test
    void findById_returnsUser_whenPresent() {
        User saved = userRepository.save(newUser("user-1", "user1@example.com"));

        Optional<User> found = userRepository.findById(saved.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo("user-1");
        assertThat(found.get().getEmail()).isEqualTo("user1@example.com");
        assertThat(found.get().getDisplayName()).isEqualTo("Display Name");
    }

    @Test
    void findById_returnsEmpty_whenNotFound() {
        Optional<User> found = userRepository.findById("does-not-exist");

        assertThat(found).isEmpty();
    }

    // -----------------------------------------------------------------------
    // deleteById
    // -----------------------------------------------------------------------

    @Test
    void deleteById_removesUser_whenExists() {
        userRepository.save(newUser("user-2", "user2@example.com"));

        userRepository.deleteById("user-2");

        assertThat(userRepository.findById("user-2")).isEmpty();
    }

    @Test
    void deleteById_isIdempotent_whenUserDoesNotExist() {
        // Repository-level deleteById does not throw for a missing id — "not found"
        // is a use case decision (see DeleteExpenseByIdUseCase convention), not a
        // repository-layer error. This mirrors BulletRepositoryImpl#deleteById.
        userRepository.deleteById("does-not-exist");
    }

    // -----------------------------------------------------------------------
    // save() as upsert (update path) — no separate update() method needed
    // -----------------------------------------------------------------------

    @Test
    void save_overwritesExistingDocument_whenCalledAgainWithSameId() {
        User original = userRepository.save(newUser("user-3", "user3@example.com"));

        User updated = original.withDisplayName("Updated Name").withEmailVerified(true)
                .withTotpSecret("totp-secret").withRecoveryCodeHashes(List.of("hash1", "hash2"));
        userRepository.save(updated);

        User reloaded = userRepository.findById("user-3").orElseThrow();
        assertThat(reloaded.getDisplayName()).isEqualTo("Updated Name");
        assertThat(reloaded.isEmailVerified()).isTrue();
        assertThat(reloaded.getTotpSecret()).isEqualTo("totp-secret");
        assertThat(reloaded.getRecoveryCodeHashes()).containsExactly("hash1", "hash2");
        assertThat(reloaded.getEmail()).isEqualTo("user3@example.com");

        // No duplicate document was created — the update overwrote the original by _id.
        assertThat(mongoOperations.findAll(UserDocument.class)).hasSize(1);
    }

    @Test
    void save_updateKeepingSameEmail_doesNotTriggerUniqueIndexViolation() {
        User original = userRepository.save(newUser("user-4", "user4@example.com"));

        // Same email as before, only a non-unique field changes — must not collide
        // with the unique index on UserDocument.email (it's a self-overwrite by _id).
        userRepository.save(original.withDisplayName("Changed Name"));

        User reloaded = userRepository.findById("user-4").orElseThrow();
        assertThat(reloaded.getDisplayName()).isEqualTo("Changed Name");
        assertThat(reloaded.getEmail()).isEqualTo("user4@example.com");
    }
}
