package br.com.casellisoftware.budgetmanager.persistence.tag;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface TagMongoRepository extends MongoRepository<TagDocument, String> {

    Optional<TagDocument> findByIdAndOwnerId(String id, String ownerId);

    List<TagDocument> findAllByOwnerIdAndDeletedFalse(String ownerId);
}
