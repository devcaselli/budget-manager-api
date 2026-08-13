package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Persisted opaque verification token — backs email verification, password reset, and
 * account deletion confirmation flows (Sword &amp; Shield, Tema B/C/E). A single
 * collection discriminated by {@link #purpose} is used instead of three, since all three
 * purposes share an identical lifecycle (opaque, single-use, TTL, user-scoped).
 *
 * <p>Only the SHA-256 hash of the token is ever stored — never the raw value — mirroring
 * the reset-token hashing decision documented in the epic plan. Token generation/hashing
 * is out of scope here (Tema B4); this document only defines the persisted shape.</p>
 *
 * <p>A TTL index on {@code expiresAt} (expireAfterSeconds = 0) removes expired documents
 * automatically, following the same pattern as {@link RefreshTokenDocument} and
 * {@link RevokedTokenDocument}. Index is created by {@link AuthTokenIndexInitializer}
 * at startup (Tema B2).</p>
 */
@Document(collection = "verification_tokens")
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class VerificationTokenDocument {

    /** SHA-256 hash of the opaque token value — used as the document identifier. */
    @Id
    private String tokenHash;

    private String userId;

    private TokenPurpose purpose;

    /** Token expiry — TTL index target field (added in Tema B2). */
    private Instant expiresAt;

    /** Instant the token was consumed, or {@code null} if not yet consumed. */
    private Instant consumedAt;
}
