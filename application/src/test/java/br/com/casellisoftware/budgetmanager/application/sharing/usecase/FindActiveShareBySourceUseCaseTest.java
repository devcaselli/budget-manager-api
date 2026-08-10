package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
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
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindActiveShareBySourceUseCaseTest {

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

    private FindActiveShareBySourceUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new FindActiveShareBySourceUseCase(shareRepository, payerRepository,
                expenseRepository, installmentRepository, subscriptionRepository, CLOCK);
    }

    @Test
    void execute_installmentSource_resolvesSourceName() {
        Share share = shareOf(ShareSourceType.INSTALLMENT, "installment-1");
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "installment-1", OWNER))
                .thenReturn(Optional.of(share));
        when(installmentRepository.findById("installment-1", OWNER))
                .thenReturn(Optional.of(installment("installment-1", "Phone")));

        ShareOutput output = useCase.execute(ShareSourceType.INSTALLMENT, "installment-1", OWNER);

        assertThat(output.sourceName()).isEqualTo("Phone");
    }

    @Test
    void execute_sourceNotFound_sourceNameIsNull() {
        Share share = shareOf(ShareSourceType.INSTALLMENT, "installment-1");
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "installment-1", OWNER))
                .thenReturn(Optional.of(share));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.empty());

        ShareOutput output = useCase.execute(ShareSourceType.INSTALLMENT, "installment-1", OWNER);

        assertThat(output.sourceName()).isNull();
    }

    @Test
    void execute_shareNotFound_throws() {
        when(shareRepository.findActiveBySourceId(ShareSourceType.EXPENSE, "missing", OWNER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(ShareSourceType.EXPENSE, "missing", OWNER))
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

    private static Installment installment(String id, String description) {
        return Installment.rebuild(
                id,
                description,
                null,
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2027, 2),
                "card-1",
                "source-expense-1",
                "wallet-1",
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }
}
