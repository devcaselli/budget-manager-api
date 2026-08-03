package br.com.casellisoftware.budgetmanager.application.viewer.boundary;

import br.com.casellisoftware.budgetmanager.application.viewer.usecase.SubscriptionViewerOutput;

public interface FindSubscriptionViewerBoundary {

    SubscriptionViewerOutput execute(String subscriptionId, String ownerId);
}
