package br.com.casellisoftware.budgetmanager.application.tag.boundary;

public interface DeleteTagBoundary {
    void execute(String id, String ownerId);
}
