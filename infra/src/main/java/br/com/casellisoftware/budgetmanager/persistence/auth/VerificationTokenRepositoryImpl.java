package br.com.casellisoftware.budgetmanager.persistence.auth;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.Optional;

@RequiredArgsConstructor
public class VerificationTokenRepositoryImpl implements VerificationTokenPort {

    private final VerificationTokenMongoRepository mongoRepository;
    private final MongoTemplate mongoTemplate;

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
    public boolean tryConsume(String tokenHash, TokenPurpose purpose, Instant now, Instant consumedAt) {
        // Sword & Shield Tema B review, M1 — atomic compare-and-swap via Mongo's
        // findAndModify: the query filters on consumedAt == null, so only a document
        // that is STILL unconsumed at the instant Mongo evaluates the filter gets
        // updated. Two concurrent callers racing on the same tokenHash cannot both
        // match — the second call's query simply finds nothing (the first call's write
        // already flipped consumedAt to non-null), so at most one caller ever observes
        // a non-null returned document. This is the same guarantee a WHERE-clause-gated
        // UPDATE gives in SQL; findAndModify is Mongo's equivalent atomic primitive.
        //
        // Tema C post-review MAJOR 1: purpose and expiresAt are now part of the SAME
        // atomic filter, not validated separately by the caller beforehand. This closes
        // the window where a token could cross expiresAt between a caller's read-only
        // pre-check and this call, and makes wrong-purpose consumption impossible by
        // construction rather than by caller discipline — see VerificationTokenPort
        // javadoc.
        Query query = Query.query(Criteria.where("tokenHash").is(tokenHash)
                .and("consumedAt").isNull()
                .and("purpose").is(purpose)
                .and("expiresAt").gt(now));
        Update update = Update.update("consumedAt", consumedAt);

        VerificationTokenDocument updated = mongoTemplate.findAndModify(
                query, update, FindAndModifyOptions.options().returnNew(false),
                VerificationTokenDocument.class);

        return updated != null;
    }

    @Override
    @Deprecated
    public void markConsumed(String tokenHash, Instant consumedAt) {
        // No standalone partial-update method on VerificationTokenMongoRepository — save()
        // already performs a full upsert keyed by tokenHash (the @Id), same convention as
        // UserRepositoryImpl#save, so fetch-then-resave is the minimal extension rather than
        // adding a new Spring Data derived-update method for a single field.
        //
        // Deprecated (see VerificationTokenPort#markConsumed javadoc) — not atomic, kept
        // only for callers that don't need single-use enforced under concurrency. Prefer
        // tryConsume for anything security-relevant.
        mongoRepository.findByTokenHash(tokenHash).ifPresent(document ->
                mongoRepository.save(new VerificationTokenDocument(
                        document.getTokenHash(),
                        document.getUserId(),
                        document.getPurpose(),
                        document.getExpiresAt(),
                        consumedAt)));
    }

    @Override
    public void deleteAllByUserId(String userId) {
        mongoRepository.deleteAllByUserId(userId);
    }

    @Override
    public void deleteByUserIdAndPurpose(String userId, TokenPurpose purpose) {
        mongoRepository.deleteByUserIdAndPurpose(userId, purpose);
    }

    @Override
    public void deleteByUserIdAndPurposeExcept(String userId, TokenPurpose purpose, String excludeTokenHash) {
        mongoRepository.deleteByUserIdAndPurposeAndTokenHashNot(userId, purpose, excludeTokenHash);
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
