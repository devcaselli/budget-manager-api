package br.com.casellisoftware.budgetmanager.application.tag.accumulation;

public interface TagAccumulationBoundary {

    TagAccumulationOutput execute(String walletId, String ownerId);
}
