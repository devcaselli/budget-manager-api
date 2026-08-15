package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface VerificationTokenMongoRepository extends MongoRepository<VerificationTokenDocument, String> {
    Optional<VerificationTokenDocument> findByTokenHash(String tokenHash);
    void deleteAllByUserId(String userId);
    void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose);

    /**
     * Sword &amp; Shield Tema B review, M2 — deletes every token for {@code userId} +
     * {@code purpose} except the one identified by {@code tokenHash}. Derived-query name
     * follows Spring Data's {@code Not} keyword convention for the excluded id.
     */
    void deleteByUserIdAndPurposeAndTokenHashNot(String userId, TokenPurpose purpose, String tokenHash);
}
