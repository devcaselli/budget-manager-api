package br.com.casellisoftware.budgetmanager.application.tag.usecase;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.domain.tag.Tag;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindAllTagsUseCaseTest {

    @Mock
    private TagRepository tagRepository;

    private FindAllTagsUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindAllTagsUseCase(tagRepository);
    }

    @Test
    void execute_returnsFlatListWithParentId() {
        Tag parent = Tag.rebuild("parent-1", "owner-1", "Food", null, false, null);
        Tag child = Tag.rebuild("child-1", "owner-1", "Supermarket", "parent-1", false, null);
        when(tagRepository.findAllByOwner("owner-1")).thenReturn(List.of(parent, child));

        List<TagOutput> outputs = useCase.execute("owner-1");

        assertThat(outputs).extracting(TagOutput::id).containsExactly("parent-1", "child-1");
        assertThat(outputs).extracting(TagOutput::parentId).containsExactly(null, "parent-1");
    }

    @Test
    void execute_ownerWithNoTags_returnsEmptyList() {
        when(tagRepository.findAllByOwner("owner-1")).thenReturn(List.of());

        assertThat(useCase.execute("owner-1")).isEmpty();
    }
}
