package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import lombok.RequiredArgsConstructor;

import java.util.Optional;

@RequiredArgsConstructor
public class VerificationTokenRepositoryImpl implements VerificationTokenPort {

    private final VerificationTokenMongoRepository mongoRepository;

    @Override
    public void save(VerificationTokenData token) {
        mongoRepository.save(new VerificationTokenDocument(
                token.tokenHash(),
                token.userId(),
                token.purpose(),
                token.expiresAt(),
                token.consumedAt()));
    }

    @Override
    public Optional<VerificationTokenData> findByTokenHash(String tokenHash) {
        return mongoRepository.findByTokenHash(tokenHash).map(this::toData);
    }

    @Override
    public void deleteAllByUserId(String userId) {
        mongoRepository.deleteAllByUserId(userId);
    }

    @Override
    public void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose) {
        mongoRepository.deleteByUserIdAndPurpose(userId, purpose);
    }

    private VerificationTokenData toData(VerificationTokenDocument document) {
        return new VerificationTokenData(
                document.getTokenHash(),
                document.getUserId(),
                document.getPurpose(),
                document.getExpiresAt(),
                document.getConsumedAt());
    }
}
