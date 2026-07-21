package br.com.casellisoftware.budgetmanager.application.tag.boundary;

import br.com.casellisoftware.budgetmanager.domain.tag.Tag;

public final class TagOutputAssembler {

    private TagOutputAssembler() {
    }

    public static TagOutput from(Tag tag) {
        return new TagOutput(tag.getId(), tag.getName(), tag.getParentId());
    }
}
