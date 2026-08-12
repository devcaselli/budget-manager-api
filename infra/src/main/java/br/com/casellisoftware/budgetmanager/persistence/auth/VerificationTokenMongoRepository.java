package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface VerificationTokenMongoRepository extends MongoRepository<VerificationTokenDocument, String> {
    Optional<VerificationTokenDocument> findByTokenHash(String tokenHash);
    void deleteAllByUserId(String userId);
    void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose);
}
