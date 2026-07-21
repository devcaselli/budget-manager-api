package br.com.casellisoftware.budgetmanager.application.tag.boundary;

import java.util.List;

public interface FindAllTagsBoundary {
    List<TagOutput> execute(String ownerId);
}
