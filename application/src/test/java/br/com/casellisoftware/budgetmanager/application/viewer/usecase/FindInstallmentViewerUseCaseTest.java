package br.com.casellisoftware.budgetmanager.application.viewer.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.viewer.ViewerRefType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindInstallmentViewerUseCaseTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-07-15T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private ShareRepository shareRepository;
    @Mock
    private PaymentTraceResolver paymentTraceResolver;

    private FindInstallmentViewerUseCase useCase() {
        return new FindInstallmentViewerUseCase(installmentRepository, expenseRepository, shareRepository, paymentTraceResolver, FIXED_CLOCK);
    }

    @Test
    void execute_notFound_throws() {
        when(installmentRepository.findById("inst-1", "owner-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase().execute("inst-1", "owner-1"))
                .isInstanceOf(InstallmentNotFoundException.class);
    }

    @Test
    void execute_fromExpenseInstallment_hasBothRefsDistinctlyLabeled_andPaymentTraceViaChildExpense() {
        Installment installment = fromExpenseInstallment();
        when(installmentRepository.findById("inst-1", "owner-1")).thenReturn(Optional.of(installment));

        Expense childExpense = Expense.rebuild(
                "child-exp-1", "wallet-1", "cc-1", "Notebook",
                Money.of(new BigDecimal("1000.00")), Money.of(new BigDecimal("1000.00")),
                LocalDate.of(2026, 6, 1), List.of(), FlagEnum.NONE, false,
                "inst-1", "owner-1", null, java.util.Set.of(), null, null, null
        );
        when(expenseRepository.findByInstallmentId("inst-1", "owner-1")).thenReturn(Optional.of(childExpense));
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-1", "owner-1")).thenReturn(Optional.empty());
        when(paymentTraceResolver.resolve("child-exp-1", List.of(), "owner-1")).thenReturn(List.of());

        InstallmentViewerOutput output = useCase().execute("inst-1", "owner-1");

        assertThat(output.refs()).hasSize(2);
        assertThat(output.refs()).anySatisfy(ref -> {
            assertThat(ref.type()).isEqualTo(ViewerRefType.EXPENSE);
            assertThat(ref.id()).isEqualTo("source-exp-1");
            assertThat(ref.label()).isEqualTo("Despesa de origem");
        });
        assertThat(output.refs()).anySatisfy(ref -> {
            assertThat(ref.type()).isEqualTo(ViewerRefType.EXPENSE);
            assertThat(ref.id()).isEqualTo("child-exp-1");
            assertThat(ref.label()).isEqualTo("Despesa da parcela");
        });
        // Two refs, both EXPENSE type, but distinct ids/labels -> never confusable as the same object.
        assertThat(output.refs().get(0).id()).isNotEqualTo(output.refs().get(1).id());

        verify(paymentTraceResolver).resolve("child-exp-1", List.of(), "owner-1");
        verify(paymentTraceResolver, never()).resolve("inst-1", List.of(), "owner-1");
    }

    @Test
    void execute_activeShareOnInstallment_passesShareIdToPaymentTraceResolver() {
        Installment installment = fromExpenseInstallment();
        when(installmentRepository.findById("inst-1", "owner-1")).thenReturn(Optional.of(installment));

        Expense childExpense = Expense.rebuild(
                "child-exp-1", "wallet-1", "cc-1", "Notebook",
                Money.of(new BigDecimal("1000.00")), Money.of(new BigDecimal("1000.00")),
                LocalDate.of(2026, 6, 1), List.of(), FlagEnum.NONE, false,
                "inst-1", "owner-1", null, java.util.Set.of(), null, null, null
        );
        Share share = new Share(
                "share-77",
                "owner-1",
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "inst-1",
                Money.of("1000.00"),
                Money.of("1000.00"),
                new BigDecimal("0.5"),
                List.of(new ShareQuota("payer-a", new BigDecimal("0.5"), List.of())),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-10T09:00:00Z"),
                null,
                null
        );
        when(expenseRepository.findByInstallmentId("inst-1", "owner-1")).thenReturn(Optional.of(childExpense));
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-1", "owner-1")).thenReturn(Optional.of(share));
        when(paymentTraceResolver.resolve("child-exp-1", List.of("share-77"), "owner-1")).thenReturn(List.of());

        useCase().execute("inst-1", "owner-1");

        verify(paymentTraceResolver).resolve("child-exp-1", List.of("share-77"), "owner-1");
    }

    @Test
    void execute_noChildExpenseYet_emptyPaymentTraceAndSingleRef() {
        Installment installment = fromExpenseInstallment();
        when(installmentRepository.findById("inst-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("inst-1", "owner-1")).thenReturn(Optional.empty());
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-1", "owner-1")).thenReturn(Optional.empty());
        when(paymentTraceResolver.resolve(null, List.of(), "owner-1")).thenReturn(List.of());

        InstallmentViewerOutput output = useCase().execute("inst-1", "owner-1");

        assertThat(output.paymentTrace()).isEmpty();
        assertThat(output.refs()).hasSize(1);
        assertThat(output.refs().get(0).label()).isEqualTo("Despesa de origem");
        verify(paymentTraceResolver).resolve(null, List.of(), "owner-1");
    }

    @Test
    void execute_standaloneInstallment_hasNoExpenseRefs() {
        Installment installment = standaloneInstallment();
        when(installmentRepository.findById("inst-2", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("inst-2", "owner-1")).thenReturn(Optional.empty());
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-2", "owner-1")).thenReturn(Optional.empty());
        when(paymentTraceResolver.resolve(null, List.of(), "owner-1")).thenReturn(List.of());

        InstallmentViewerOutput output = useCase().execute("inst-2", "owner-1");

        assertThat(output.refs()).isEmpty();
    }

    @Test
    void execute_standaloneInstallment_withActiveShare_paymentTraceResolvedViaShareIdOnly() {
        // M1 fix: standalone installments (no child expense) can still be shared directly.
        // The share lookup must run and the resolver must be called with expenseId=null +
        // the active share id, so share-sourced payer payments (expenseId=null) surface.
        Installment installment = standaloneInstallment();
        when(installmentRepository.findById("inst-2", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("inst-2", "owner-1")).thenReturn(Optional.empty());

        Share share = new Share(
                "share-88",
                "owner-1",
                "wallet-1",
                ShareSourceType.INSTALLMENT,
                "inst-2",
                Money.of("1000.00"),
                Money.of("1000.00"),
                new BigDecimal("0.5"),
                List.of(new ShareQuota("payer-a", new BigDecimal("0.5"), List.of())),
                ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-05-10T09:00:00Z"),
                null,
                null
        );
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-2", "owner-1")).thenReturn(Optional.of(share));

        PaymentTraceLine line = new PaymentTraceLine(
                "payment-1", Money.of("500.00"), Instant.parse("2026-06-01T10:00:00Z"),
                null, null, false, false, List.of("payer-a"),
                br.com.casellisoftware.budgetmanager.domain.payment.PaymentKind.SHARED
        );
        when(paymentTraceResolver.resolve(null, List.of("share-88"), "owner-1")).thenReturn(List.of(line));

        InstallmentViewerOutput output = useCase().execute("inst-2", "owner-1");

        assertThat(output.paymentTrace()).hasSize(1);
        assertThat(output.paymentTrace().get(0).id()).isEqualTo("payment-1");
        verify(paymentTraceResolver).resolve(null, List.of("share-88"), "owner-1");
    }

    @Test
    void execute_includesProgressComputedAtClockMonth() {
        Installment installment = fromExpenseInstallment();
        when(installmentRepository.findById("inst-1", "owner-1")).thenReturn(Optional.of(installment));
        when(expenseRepository.findByInstallmentId("inst-1", "owner-1")).thenReturn(Optional.empty());
        when(shareRepository.findActiveBySourceId(ShareSourceType.INSTALLMENT, "inst-1", "owner-1")).thenReturn(Optional.empty());
        when(paymentTraceResolver.resolve(null, List.of(), "owner-1")).thenReturn(List.of());

        InstallmentViewerOutput output = useCase().execute("inst-1", "owner-1");

        // source=May 2026, FIXED_CLOCK=July 2026 -> parcel index 3 (May=1,Jun=2,Jul=3), 2 paid.
        assertThat(output.progress().paidInstallments()).isEqualTo(2);
        assertThat(output.progress().totalInstallments()).isEqualTo(6);
    }

    private static Installment fromExpenseInstallment() {
        return Installment.create(
                "Notebook",
                Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                "source-exp-1",
                "wallet-1",
                YearMonth.of(2026, 5),
                FlagEnum.NONE
        );
    }

    private static Installment standaloneInstallment() {
        return Installment.create(
                "Notebook",
                Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")),
                6,
                LocalDate.of(2026, 5, 10),
                "cc1",
                null,
                null,
                YearMonth.of(2026, 5),
                FlagEnum.NONE
        );
    }
}
