package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalPatchTagBoundary implements PatchTagBoundary {

    private final PatchTagBoundary delegate;

    public TransactionalPatchTagBoundary(PatchTagBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public TagOutput execute(String id, PatchTagInput patch, String ownerId) {
        return delegate.execute(id, patch, ownerId);
    }
}
