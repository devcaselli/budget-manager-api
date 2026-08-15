package br.com.casellisoftware.budgetmanager.domain.user;

import java.util.Optional;

public interface UserRepository {

    /**
     * Persists a new user or overwrites an existing one, keyed by {@link User#getId()}.
     * Mongo's {@code _id} is the persisted key (not {@code email}), so calling this
     * again with the same id performs a full upsert — every field on the returned
     * document is overwritten to match {@code user}. There is no separate update
     * method; this is the one write path for both insert and update.
     */
    User save(User user);

    Optional<User> findByEmail(String email);

    Optional<User> findById(String id);

    boolean existsByEmail(String email);

    /**
     * Deletes the user by id. Idempotent: does not throw if no user with this id
     * exists, mirroring the dumb-adapter convention used by other repositories
     * (e.g. {@code BulletRepositoryImpl#deleteById}) — existence checks and
     * not-found errors are a use case's decision, not the repository's.
     */
    void deleteById(String id);
}
