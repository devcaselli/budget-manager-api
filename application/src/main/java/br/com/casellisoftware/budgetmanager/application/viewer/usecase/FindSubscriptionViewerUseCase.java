package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.application.viewer.boundary.FindSubscriptionViewerBoundary;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.subscription.exception.SubscriptionNotFoundException;

import java.util.Objects;

/**
 * Builds the Omega Viewer's Subscription detail screen: the subscription's own fields, its
 * version history, and audit fields.
 *
 * <p>No payment-trace section by design — {@code Subscription} has no link to
 * {@code Payment}/{@code Expense} (see {@link SubscriptionViewerOutput}'s javadoc). Confirmed
 * with the product owner during the Omega Viewer planning; not a gap to fill later.</p>
 */
public class FindSubscriptionViewerUseCase implements FindSubscriptionViewerBoundary {

    private final SubscriptionRepository subscriptionRepository;

    public FindSubscriptionViewerUseCase(SubscriptionRepository subscriptionRepository) {
        this.subscriptionRepository = Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
    }

    @Override
    public SubscriptionViewerOutput execute(String subscriptionId, String ownerId) {
        Objects.requireNonNull(subscriptionId, "subscriptionId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Subscription subscription = subscriptionRepository.findById(subscriptionId, ownerId)
                .orElseThrow(() -> new SubscriptionNotFoundException(subscriptionId));

        return new SubscriptionViewerOutput(
                subscription.getId(),
                subscription.getDescription(),
                subscription.getCurrency().getCurrencyCode(),
                subscription.getStartMonth(),
                subscription.getEndMonth(),
                subscription.getState().name(),
                subscription.getCreditCardId(),
                subscription.getFlag(),
                subscription.getDetails(),
                subscription.getCreatedAt(),
                subscription.getUpdatedAt(),
                subscription.getVersions().stream()
                        .map(this::toVersionView)
                        .toList()
        );
    }

    private SubscriptionVersionView toVersionView(SubscriptionVersion version) {
        return new SubscriptionVersionView(version.effectiveMonth(), version.amount().amount());
    }
}
