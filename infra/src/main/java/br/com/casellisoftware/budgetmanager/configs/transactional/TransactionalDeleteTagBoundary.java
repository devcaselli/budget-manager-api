package br.com.casellisoftware.budgetmanager.configs.transactional;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalDeleteTagBoundary implements DeleteTagBoundary {

    private final DeleteTagBoundary delegate;

    public TransactionalDeleteTagBoundary(DeleteTagBoundary delegate) {
        this.delegate = delegate;
    }

    @Override
    @Transactional
    public void execute(String id, String ownerId) {
        delegate.execute(id, ownerId);
    }
}
