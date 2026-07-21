package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalSaveTagBoundary implements SaveTagBoundary {

    private final SaveTagBoundary delegate;

    public TransactionalSaveTagBoundary(SaveTagBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public TagOutput execute(TagInput input) {
        return delegate.execute(input);
    }
}
