package br.com.casellisoftware.budgetmanager.application.tag.boundary;

public interface PatchTagBoundary {
    TagOutput execute(String id, PatchTagInput patch, String ownerId);
}
