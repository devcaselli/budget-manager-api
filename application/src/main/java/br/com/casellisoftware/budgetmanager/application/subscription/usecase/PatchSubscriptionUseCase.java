package br.com.casellisoftware.budgetmanager.application.subscription.usecase;

import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.FindCreditCardByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.PatchSubscriptionBoundary;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.PatchSubscriptionInput;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.PatchSubscriptionInputAssembler;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SubscriptionOutput;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SubscriptionOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionPatch;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.exception.SubscriptionNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.YearMonth;
import java.util.Objects;

public class PatchSubscriptionUseCase implements PatchSubscriptionBoundary {

    private static final Logger log = LoggerFactory.getLogger(PatchSubscriptionUseCase.class);

    private final SubscriptionRepository subscriptionRepository;
    private final Clock clock;
    private final TagRepository tagRepository;
    private final FindCreditCardByIdBoundary findCreditCardByIdBoundary;

    public PatchSubscriptionUseCase(SubscriptionRepository subscriptionRepository,
                                    Clock clock,
                                    TagRepository tagRepository,
                                    FindCreditCardByIdBoundary findCreditCardByIdBoundary) {
        this.subscriptionRepository = subscriptionRepository;
        this.clock = clock;
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
        this.findCreditCardByIdBoundary = Objects.requireNonNull(findCreditCardByIdBoundary, "findCreditCardByIdBoundary must not be null");
    }

    @Override
    public SubscriptionOutput execute(PatchSubscriptionInput input) {
        Objects.requireNonNull(input, "input must not be null");
        log.info("Patching subscription id={}", input.id());

        Subscription existing = subscriptionRepository.findById(input.id(), input.ownerId())
                .orElseThrow(() -> new SubscriptionNotFoundException(input.id()));

        // Validate new creditCardId exists and belongs to owner before applying patch
        // (mirrors PatchInstallmentUseCase). An unresolvable id — including an explicit
        // blank string — is rejected here via CreditCardNotFoundException.
        if (input.creditCardId() != null) {
            findCreditCardByIdBoundary.findById(input.creditCardId(), input.ownerId());
        }

        // Validate every tagId exists and belongs to the owner before applying patch (single
        // batched round-trip instead of one existsByIdAndOwner call per tagId).
        if (input.tagIds() != null && !input.tagIds().isEmpty()) {
            var existingIds = tagRepository.findExistingIds(input.tagIds(), input.ownerId());
            for (String tagId : input.tagIds()) {
                if (!existingIds.contains(tagId)) {
                    throw new TagNotFoundException(tagId);
                }
            }
        }

        SubscriptionPatch patch = PatchSubscriptionInputAssembler.toPatch(input, existing.getCurrency());
        YearMonth effectiveMonth = input.effectiveMonth() != null ? input.effectiveMonth() : YearMonth.now(clock);
        Subscription patched = existing.applyPatch(patch, effectiveMonth);
        Subscription saved = subscriptionRepository.save(patched);
        log.info("Subscription patched successfully, id={}", saved.getId());

        return SubscriptionOutputAssembler.from(saved);
    }
}
