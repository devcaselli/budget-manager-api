package br.com.casellisoftware.budgetmanager.persistence.tag;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import br.com.casellisoftware.budgetmanager.persistence.tag.mappers.TagPersistenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * Dumb adapter: maps entity ↔ document and delegates to Spring Data.
 * No business decisions, no domain exceptions, no input validation.
 */
@Repository
@RequiredArgsConstructor
public class TagRepositoryImpl implements TagRepository {

    private final TagMongoRepository mongoRepository;
    private final TagPersistenceMapper mapper;
    private final MongoOperations mongoOperations;

    @Override
    public Tag save(Tag tag) {
        Long version = mongoRepository.findById(tag.getId())
                .map(TagDocument::getVersion)
                .orElse(null);
        TagDocument saved = mongoRepository.save(mapper.toDocument(tag, version));
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<Tag> findById(String id) {
        return mongoRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Tag> findById(String id, String ownerId) {
        return mongoRepository.findByIdAndOwnerIdAndDeletedFalse(id, ownerId).map(mapper::toDomain);
    }

    @Override
    public List<Tag> findAllByOwner(String ownerId) {
        return mongoRepository.findAllByOwnerIdAndDeletedFalse(ownerId)
                .stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public boolean existsChildOf(String id, String ownerId) {
        return mongoRepository.existsByParentIdAndOwnerIdAndDeletedFalse(id, ownerId);
    }

    @Override
    public Set<String> findExistingIds(Collection<String> ids, String ownerId) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return mongoRepository.findAllByIdInAndOwnerIdAndDeletedFalse(ids, ownerId)
                .stream()
                .map(TagDocument::getId)
                .collect(Collectors.toSet());
    }

    @Override
    public void markChildrenDeleted(String parentId, String ownerId, LocalDateTime deletedAt) {
        Query query = Query.query(where("parentId").is(parentId)
                .and("ownerId").is(ownerId)
                .and("deleted").is(false));
        Update update = Update.update("deleted", true).set("deletedAt", deletedAt);
        mongoOperations.updateMulti(query, update, TagDocument.class);
    }

    @Override
    public boolean existsSiblingWithName(String name, String parentId, String ownerId, String excludeId) {
        Criteria criteria = where("ownerId").is(ownerId)
                .and("parentId").is(parentId)
                .and("deleted").is(false)
                .and("name").regex(Pattern.compile("^" + Pattern.quote(name) + "$", Pattern.CASE_INSENSITIVE));
        if (excludeId != null) {
            criteria = criteria.and("id").ne(excludeId);
        }
        return mongoOperations.exists(Query.query(criteria), TagDocument.class);
    }
}
