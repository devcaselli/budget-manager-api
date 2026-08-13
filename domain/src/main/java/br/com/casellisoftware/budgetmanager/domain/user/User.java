package br.com.casellisoftware.budgetmanager.domain.user;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// NOTE (Sword & Shield, Tema A): this aggregate is starting to bundle identity, auth
// credentials, email-verification state, TOTP secret, and recovery codes into one
// class. Accepted for now per the epic plan (one aggregate, one identity concept) —
// revisit if auth-related state keeps growing.
public final class User {

    private final String id;
    private final String email;
    private final String passwordHash;
    private final LocalDateTime createdAt;
    private final String displayName;
    private final boolean emailVerified;
    private final String totpSecret;
    private final List<String> recoveryCodeHashes;

    public User(String id, String email, String passwordHash, LocalDateTime createdAt,
                String displayName, boolean emailVerified, String totpSecret,
                List<String> recoveryCodeHashes) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.email = requireNonBlank(email, "email");
        this.passwordHash = requireNonBlank(passwordHash, "passwordHash");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.displayName = displayName;
        this.emailVerified = emailVerified;
        this.totpSecret = totpSecret;
        this.recoveryCodeHashes = recoveryCodeHashes == null ? null : List.copyOf(recoveryCodeHashes);
    }

    public static User create(String email, String passwordHash, String displayName, Clock clock) {
        requireNonBlank(email, "email");
        requireNonBlank(passwordHash, "passwordHash");
        Objects.requireNonNull(clock, "clock must not be null");
        return new User(UUID.randomUUID().toString(), email, passwordHash,
                LocalDateTime.now(clock), displayName, false, null, null);
    }

    public User withDisplayName(String displayName) {
        return new User(id, email, passwordHash, createdAt, displayName, emailVerified,
                totpSecret, recoveryCodeHashes);
    }

    public User withEmailVerified(boolean emailVerified) {
        return new User(id, email, passwordHash, createdAt, displayName, emailVerified,
                totpSecret, recoveryCodeHashes);
    }

    public User withPasswordHash(String passwordHash) {
        return new User(id, email, passwordHash, createdAt, displayName, emailVerified,
                totpSecret, recoveryCodeHashes);
    }

    public User withTotpSecret(String totpSecret) {
        return new User(id, email, passwordHash, createdAt, displayName, emailVerified,
                totpSecret, recoveryCodeHashes);
    }

    public User withRecoveryCodeHashes(List<String> recoveryCodeHashes) {
        return new User(id, email, passwordHash, createdAt, displayName, emailVerified,
                totpSecret, recoveryCodeHashes);
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public String getTotpSecret() {
        return totpSecret;
    }

    public List<String> getRecoveryCodeHashes() {
        return recoveryCodeHashes;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof User other)) return false;
        return Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    private static String requireNonBlank(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName + " must not be null");
        if (value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value;
    }
}
