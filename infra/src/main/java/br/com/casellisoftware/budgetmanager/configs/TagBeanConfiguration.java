package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.FindAllTagsBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.DeleteTagUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.FindAllTagsUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.PatchTagUseCase;
import br.com.casellisoftware.budgetmanager.application.tag.usecase.SaveTagUseCase;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalDeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalPatchTagBoundary;
import br.com.casellisoftware.budgetmanager.configs.transactional.TransactionalSaveTagBoundary;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class TagBeanConfiguration {

    @Bean
    public SaveTagBoundary saveTagBoundary(TagRepository tagRepository) {
        return new TransactionalSaveTagBoundary(new SaveTagUseCase(tagRepository));
    }

    @Bean
    public PatchTagBoundary patchTagBoundary(TagRepository tagRepository) {
        return new TransactionalPatchTagBoundary(new PatchTagUseCase(tagRepository));
    }

    @Bean
    public FindAllTagsBoundary findAllTagsBoundary(TagRepository tagRepository) {
        return new FindAllTagsUseCase(tagRepository);
    }

    @Bean
    public DeleteTagBoundary deleteTagBoundary(TagRepository tagRepository, Clock clock) {
        return new TransactionalDeleteTagBoundary(new DeleteTagUseCase(tagRepository, clock));
    }
}
