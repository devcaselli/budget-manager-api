package br.com.casellisoftware.budgetmanager.persistence.tag;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document("tag")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@CompoundIndexes({
        @CompoundIndex(name = "tag_owner_deleted_idx", def = "{'ownerId': 1, 'deleted': 1}"),
        @CompoundIndex(name = "tag_owner_parent_idx", def = "{'ownerId': 1, 'parentId': 1}")
})
public class TagDocument {

    @Id
    private String id;

    private String ownerId;
    private String name;
    private String parentId;
    private boolean deleted;
    private LocalDateTime deletedAt;

    @Version
    private Long version;
}
