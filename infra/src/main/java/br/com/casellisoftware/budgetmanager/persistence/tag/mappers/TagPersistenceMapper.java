package br.com.casellisoftware.budgetmanager.persistence.tag.mappers;

import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.persistence.tag.TagDocument;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(config = ProjectMapper.class)
public interface TagPersistenceMapper {

    @Mapping(target = "version", ignore = true)
    TagDocument toDocument(Tag tag);

    @Mapping(target = "version", source = "version")
    TagDocument toDocument(Tag tag, Long version);

    default Tag toDomain(TagDocument document) {
        if (document == null) {
            return null;
        }
        return Tag.rebuild(
                document.getId(),
                document.getOwnerId(),
                document.getName(),
                document.getParentId(),
                document.isDeleted(),
                document.getDeletedAt()
        );
    }
}
