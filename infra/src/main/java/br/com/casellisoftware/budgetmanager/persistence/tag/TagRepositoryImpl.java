package br.com.casellisoftware.budgetmanager.persistence.tag;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import br.com.casellisoftware.budgetmanager.persistence.tag.mappers.TagPersistenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Dumb adapter: maps entity ↔ document and delegates to Spring Data.
 * No business decisions, no domain exceptions, no input validation.
 */
@Repository
@RequiredArgsConstructor
public class TagRepositoryImpl implements TagRepository {

    private final TagMongoRepository mongoRepository;
    private final TagPersistenceMapper mapper;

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
}
