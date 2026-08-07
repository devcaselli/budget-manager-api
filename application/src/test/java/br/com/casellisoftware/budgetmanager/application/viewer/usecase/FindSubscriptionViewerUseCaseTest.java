package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.subscription.exception.SubscriptionNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindSubscriptionViewerUseCaseTest {

    @Mock
    private SubscriptionRepository subscriptionRepository;

    private FindSubscriptionViewerUseCase useCase() {
        return new FindSubscriptionViewerUseCase(subscriptionRepository);
    }

    @Test
    void execute_notFound_throws() {
        when(subscriptionRepository.findById("sub-1", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase().execute("sub-1", "owner-1"))
                .isInstanceOf(SubscriptionNotFoundException.class);
    }

    @Test
    void execute_mapsFieldsVersionsAndAudit_withNoPaymentTraceConcept() {
        Subscription subscription = Subscription.rebuild(
                "sub-1",
                "streaming",
                Money.DEFAULT_CURRENCY,
                YearMonth.of(2026, 1),
                null,
                SubscriptionState.PRODUCTION,
                List.of(
                        new SubscriptionVersion(YearMonth.of(2026, 1), Money.of("30.00")),
                        new SubscriptionVersion(YearMonth.of(2026, 6), Money.of("35.00"))
                ),
                FlagEnum.NONE,
                "owner-1",
                "cc-1",
                Set.of("tag-1"),
                "some details",
                Instant.parse("2026-01-01T10:00:00Z"),
                Instant.parse("2026-06-01T10:00:00Z")
        );
        when(subscriptionRepository.findById("sub-1", "owner-1")).thenReturn(Optional.of(subscription));

        SubscriptionViewerOutput output = useCase().execute("sub-1", "owner-1");

        assertThat(output.id()).isEqualTo("sub-1");
        assertThat(output.description()).isEqualTo("streaming");
        assertThat(output.currency()).isEqualTo(Money.DEFAULT_CURRENCY.getCurrencyCode());
        assertThat(output.startMonth()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(output.endMonth()).isNull();
        assertThat(output.state()).isEqualTo("PRODUCTION");
        assertThat(output.creditCardId()).isEqualTo("cc-1");
        assertThat(output.details()).isEqualTo("some details");
        assertThat(output.createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
        assertThat(output.updatedAt()).isEqualTo(Instant.parse("2026-06-01T10:00:00Z"));
        assertThat(output.versions()).hasSize(2);
        assertThat(output.versions().get(0).effectiveMonth()).isEqualTo(YearMonth.of(2026, 1));
        assertThat(output.versions().get(0).amount()).isEqualByComparingTo("30.00");
        assertThat(output.versions().get(1).effectiveMonth()).isEqualTo(YearMonth.of(2026, 6));
        assertThat(output.versions().get(1).amount()).isEqualByComparingTo("35.00");
    }
}
