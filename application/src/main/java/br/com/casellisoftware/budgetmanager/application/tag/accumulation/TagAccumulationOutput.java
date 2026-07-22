package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

import java.util.List;
import java.util.Objects;

public record TagAccumulationOutput(String walletId, List<TagAccumulationEntry> entries) {

    public TagAccumulationOutput {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(entries, "entries must not be null");
        entries = List.copyOf(entries);
    }
}
