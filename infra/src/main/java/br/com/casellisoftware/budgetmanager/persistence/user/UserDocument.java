package br.com.casellisoftware.budgetmanager.persistence.user;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Document("users")
public class UserDocument {

    @Id
    private String id;

    @Indexed(unique = true)
    private String email;

    private String passwordHash;

    private LocalDateTime createdAt;

    // Nullable: legacy users have no displayName until they set one on next login
    // (Sword & Shield A2 backfill decision — do not fabricate from email).
    private String displayName;

    // Defaults to false for legacy documents (field absent in the stored document,
    // Spring Data leaves the primitive at its Java default), consistent with soft
    // email verification — legacy users are not blocked from login by this.
    private boolean emailVerified;

    // Nullable. Will be encrypted at rest in Sword & Shield Tema D (D2) — plaintext
    // field for now, no TOTP is issued yet in this task.
    private String totpSecret;

    private List<String> recoveryCodeHashes;
}
