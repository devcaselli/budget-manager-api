package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareInput;
import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareQuotaInput;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Isolated unit test for the resolver — the whole point of extracting it out
 * of {@code SaveShareUseCase} (Task 2) is that "a request on the child is a
 * request on the parcelamento" becomes testable on its own.
 */
@ExtendWith(MockitoExtension.class)
class ShareTargetResolverTest {

    private static final String OWNER = "owner-1";

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentRepository installmentRepository;

    private ShareTargetResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new ShareTargetResolver(expenseRepository, installmentRepository);
    }

    @Test
    void resolve_whenSourceTypeIsNotExpense_returnsUnchangedTarget() {
        ShareInput input = new ShareInput(
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "installment-1",
                new BigDecimal("1000.00"),
                "BRL",
                new BigDecimal("500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new BigDecimal("500.00"))),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        assertThat(target.sourceType()).isEqualTo(ShareSourceType.INSTALLMENT);
        assertThat(target.sourceId()).isEqualTo("installment-1");
        assertThat(target.originSourceType()).isNull();
        assertThat(target.originSourceId()).isNull();
    }

    @Test
    void resolve_whenExpenseHasNoInstallmentId_returnsUnchangedTarget() {
        Expense plainExpense = new Expense(
                "expense-1", "wallet-1", "card-1", "Notebook",
                Money.of("100.00"), Money.of("100.00"),
                LocalDate.of(2026, 5, 10), List.of(), FlagEnum.NONE,
                false, null, OWNER
        );
        when(expenseRepository.findById("expense-1", OWNER)).thenReturn(Optional.of(plainExpense));

        ShareInput input = new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new BigDecimal("100.00"),
                "BRL",
                new BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new BigDecimal("60.00"))),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        assertThat(target.sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(target.sourceId()).isEqualTo("expense-1");
        assertThat(target.totalAmount()).isEqualByComparingTo("100.00");
        assertThat(target.originSourceType()).isNull();
    }

    @Test
    void resolve_whenExpenseIsInstallmentChild_resolvesToInstallmentWithOriginProvenance() {
        Expense installmentChild = new Expense(
                "expense-child-1", "wallet-set", "card-1", "Purchase",
                Money.of("1000.00"), Money.of("1000.00"),
                LocalDate.of(2026, 8, 24), List.of(), FlagEnum.NONE,
                false, "installment-1", OWNER
        );
        Installment installment = fromExpenseInstallment();
        when(expenseRepository.findById("expense-child-1", OWNER)).thenReturn(Optional.of(installmentChild));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.of(installment));

        // 50/50 split expressed in installment terms (totalAmount = 1000 = installmentValue)
        ShareInput input = new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                "expense-child-1",
                new BigDecimal("1000.00"),
                "BRL",
                new BigDecimal("500.00"),
                List.of(new ShareQuotaInput("payer-1", null, new BigDecimal("500.00"))),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        assertThat(target.sourceType()).isEqualTo(ShareSourceType.INSTALLMENT);
        assertThat(target.sourceId()).isEqualTo("installment-1");
        assertThat(target.originSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(target.originSourceId()).isEqualTo("expense-child-1");
        // Reconstructed by ratio: totalAmount := originalValue (5000.00), direct from source
        assertThat(target.totalAmount()).isEqualByComparingTo("5000.00");
        // ownerShare by subtraction: 5000.00 - 2500.00 (reconstructed quota) = 2500.00
        assertThat(target.ownerShare()).isEqualByComparingTo("2500.00");
        assertThat(target.quotas()).hasSize(1);
        assertThat(target.quotas().get(0).amount()).isEqualByComparingTo("2500.00");
    }

    @Test
    void resolve_reconstructionWithThreeQuotas_balancesExactlyBySubtraction() {
        // 3 payers at 1/3 each of a 1000.00 installment (cost=1000, originalValue=5000).
        // Ratios: 333.33/1000.00 recurring -> reconstructed against 5000.00 must still
        // balance exactly because ownerShare is derived by subtraction, not rounded independently.
        Expense installmentChild = new Expense(
                "expense-child-1", "wallet-set", "card-1", "Purchase",
                Money.of("1000.00"), Money.of("1000.00"),
                LocalDate.of(2026, 8, 24), List.of(), FlagEnum.NONE,
                false, "installment-1", OWNER
        );
        Installment installment = fromExpenseInstallment();
        when(expenseRepository.findById("expense-child-1", OWNER)).thenReturn(Optional.of(installmentChild));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.of(installment));

        ShareInput input = new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                "expense-child-1",
                new BigDecimal("1000.00"),
                "BRL",
                BigDecimal.ZERO,
                List.of(
                        new ShareQuotaInput("payer-1", null, new BigDecimal("333.33")),
                        new ShareQuotaInput("payer-2", null, new BigDecimal("333.33")),
                        new ShareQuotaInput("payer-3", null, new BigDecimal("333.34"))
                ),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        BigDecimal quotaSum = target.quotas().stream()
                .map(ResolvedShareTarget.ResolvedShareQuota::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(target.ownerShare().add(quotaSum)).isEqualByComparingTo(target.totalAmount());
    }

    @Test
    void resolve_fullAssignment_ownerRatioZeroAndPayerGetsFullInstallmentValue() {
        // 0/100 split: owner pays nothing, payer covers the whole installment.
        Expense installmentChild = new Expense(
                "expense-child-1", "wallet-set", "card-1", "Purchase",
                Money.of("1000.00"), Money.of("1000.00"),
                LocalDate.of(2026, 8, 24), List.of(), FlagEnum.NONE,
                false, "installment-1", OWNER
        );
        Installment installment = fromExpenseInstallment();
        when(expenseRepository.findById("expense-child-1", OWNER)).thenReturn(Optional.of(installmentChild));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.of(installment));

        ShareInput input = new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                "expense-child-1",
                new BigDecimal("1000.00"),
                "BRL",
                BigDecimal.ZERO,
                List.of(new ShareQuotaInput("payer-1", null, new BigDecimal("1000.00"))),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        assertThat(target.ownerShare()).isEqualByComparingTo("0.00");
        assertThat(target.quotas().get(0).amount()).isEqualByComparingTo("5000.00");
        assertThat(target.totalAmount()).isEqualByComparingTo("5000.00");
    }

    @Test
    void resolve_whenTotalAmountIsZero_throwsIllegalStateWithContext() {
        Expense installmentChild = new Expense(
                "expense-child-1", "wallet-set", "card-1", "Purchase",
                Money.of("1000.00"), Money.of("1000.00"),
                LocalDate.of(2026, 8, 24), List.of(), FlagEnum.NONE,
                false, "installment-1", OWNER
        );
        Installment installment = fromExpenseInstallment();
        when(expenseRepository.findById("expense-child-1", OWNER)).thenReturn(Optional.of(installmentChild));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.of(installment));

        ShareInput input = new ShareInput(
                "wallet-set",
                ShareSourceType.EXPENSE,
                "expense-child-1",
                BigDecimal.ZERO,
                "BRL",
                BigDecimal.ZERO,
                List.of(new ShareQuotaInput("payer-1", null, BigDecimal.ZERO)),
                OWNER
        );

        assertThatThrownBy(() -> resolver.resolve(input))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expense-child-1")
                .hasMessageContaining("installment-1");
    }

    @Test
    void resolve_whenInstallmentIsStandalone_returnsUnchangedTargetDefensively() {
        // Defensive branch: a standalone installment should never have a per-month
        // child, but if it somehow does, don't resolve away from the direct request.
        Expense weirdChild = new Expense(
                "expense-child-1", "wallet-1", "card-1", "Purchase",
                Money.of("100.00"), Money.of("100.00"),
                LocalDate.of(2026, 5, 10), List.of(), FlagEnum.NONE,
                false, "installment-1", OWNER
        );
        Installment standalone = Installment.rebuild(
                "installment-1",
                "Notebook",
                Money.of("1000.00"),
                Money.of("100.00"),
                10,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2027, 2),
                "card-1",
                null,
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE
        );
        when(expenseRepository.findById("expense-child-1", OWNER)).thenReturn(Optional.of(weirdChild));
        when(installmentRepository.findById("installment-1", OWNER)).thenReturn(Optional.of(standalone));

        ShareInput input = new ShareInput(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-child-1",
                new BigDecimal("100.00"),
                "BRL",
                new BigDecimal("40.00"),
                List.of(new ShareQuotaInput("payer-1", null, new BigDecimal("60.00"))),
                OWNER
        );

        ResolvedShareTarget target = resolver.resolve(input);

        assertThat(target.sourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(target.sourceId()).isEqualTo("expense-child-1");
        assertThat(target.originSourceType()).isNull();
    }

    private static Installment fromExpenseInstallment() {
        return Installment.rebuild(
                "installment-1",
                "Purchase",
                null,
                Money.of("5000.00"),
                Money.of("1000.00"),
                5,
                LocalDate.of(2026, 8, 24),
                YearMonth.of(2027, 1),
                "card-1",
                "source-expense-1",
                "wallet-ago",
                YearMonth.of(2026, 9),
                false,
                null,
                FlagEnum.NONE,
                OWNER
        );
    }
}
