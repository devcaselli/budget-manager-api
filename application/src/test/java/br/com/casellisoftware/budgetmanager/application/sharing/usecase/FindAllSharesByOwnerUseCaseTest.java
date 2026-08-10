package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindAllSharesByOwnerUseCaseTest {

    private static final String OWNER = "owner-1";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ShareRepository shareRepository;
    @Mock
    private PayerRepository payerRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private SubscriptionRepository subscriptionRepository;

    private FindAllSharesByOwnerUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindAllSharesByOwnerUseCase(shareRepository, payerRepository,
                expenseRepository, installmentRepository, subscriptionRepository, CLOCK);
    }

    @Test
    void execute_noShares_returnsEmptyList_noResolverIO() {
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of());

        List<ShareOutput> result = useCase.execute(OWNER);

        assertThat(result).isEmpty();
        verify(payerRepository, never()).findAllByIdsIn(any(), any());
        verify(expenseRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void execute_expenseAndInstallmentShares_resolvesSourceNamesInBatchByType() {
        Share expenseShare = shareOf(ShareSourceType.EXPENSE, "expense-1");
        Share installmentShare = shareOf(ShareSourceType.INSTALLMENT, "installment-1");
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(expenseShare, installmentShare));
        when(payerRepository.findAllByIdsIn(Set.of("payer-1"), OWNER))
                .thenReturn(List.of(new Payer("payer-1", OWNER, "Maria", PayerType.STANDING, null, null,
                        LocalDate.of(2026, 5, 10), false)));
        when(expenseRepository.findAllByIds(Set.of("expense-1"), OWNER))
                .thenReturn(Map.of("expense-1", expense("expense-1", "Notebook")));
        when(installmentRepository.findAllByIds(Set.of("installment-1"), OWNER))
                .thenReturn(Map.of("installment-1", installment("installment-1", "Phone")));

        List<ShareOutput> result = useCase.execute(OWNER);

        assertThat(result).hasSize(2);
        assertThat(result).extracting(ShareOutput::sourceName).containsExactlyInAnyOrder("Notebook", "Phone");

        // exactly 1 batch call per source type present, none for the absent type
        verify(expenseRepository, times(1)).findAllByIds(any(), any());
        verify(installmentRepository, times(1)).findAllByIds(any(), any());
        verify(subscriptionRepository, never()).findAllByIds(any(), any());
    }

    @Test
    void execute_sourceNotFound_sourceNameIsNull() {
        Share share = shareOf(ShareSourceType.EXPENSE, "expense-1");
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(share));
        when(payerRepository.findAllByIdsIn(Set.of("payer-1"), OWNER)).thenReturn(List.of());
        when(expenseRepository.findAllByIds(Set.of("expense-1"), OWNER)).thenReturn(Map.of());

        List<ShareOutput> result = useCase.execute(OWNER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).sourceName()).isNull();
    }

    private static Share shareOf(ShareSourceType sourceType, String sourceId) {
        return Share.create(
                "wallet-1",
                sourceType,
                sourceId,
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                OWNER,
                Instant.parse("2026-05-14T12:00:00Z")
        );
    }

    private static Expense expense(String id, String name) {
        return new Expense(
                id,
                "wallet-1",
                "card-1",
                name,
                Money.of("100.00"),
                Money.of("100.00"),
                LocalDate.of(2026, 5, 10),
                List.of(),
                FlagEnum.NONE,
                false,
                null,
                OWNER
        );
    }

    private static Installment installment(String id, String description) {
        return Installment.rebuild(
                id,
                description,
                null,
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                java.time.YearMonth.of(2027, 2),
                "card-1",
                "source-expense-1",
                "wallet-1",
                java.time.YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }
}
