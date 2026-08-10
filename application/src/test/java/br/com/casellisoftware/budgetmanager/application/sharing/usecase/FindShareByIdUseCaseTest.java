package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareNotFoundException;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindShareByIdUseCaseTest {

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

    private FindShareByIdUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindShareByIdUseCase(shareRepository, payerRepository,
                expenseRepository, installmentRepository, subscriptionRepository, CLOCK);
    }

    @Test
    void execute_expenseShare_resolvesSourceName() {
        Share share = shareOf(ShareSourceType.EXPENSE, "expense-1");
        when(shareRepository.findById("share-1", OWNER)).thenReturn(Optional.of(share));
        when(expenseRepository.findById("expense-1", OWNER)).thenReturn(Optional.of(expense("expense-1", "Notebook")));

        ShareOutput output = useCase.execute("share-1", OWNER);

        assertThat(output.sourceName()).isEqualTo("Notebook");
    }

    @Test
    void execute_sourceNotFound_sourceNameIsNull() {
        Share share = shareOf(ShareSourceType.EXPENSE, "expense-1");
        when(shareRepository.findById("share-1", OWNER)).thenReturn(Optional.of(share));
        when(expenseRepository.findById("expense-1", OWNER)).thenReturn(Optional.empty());

        ShareOutput output = useCase.execute("share-1", OWNER);

        assertThat(output.sourceName()).isNull();
    }

    @Test
    void execute_shareNotFound_throws() {
        when(shareRepository.findById("missing", OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("missing", OWNER))
                .isInstanceOf(ShareNotFoundException.class);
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
}
