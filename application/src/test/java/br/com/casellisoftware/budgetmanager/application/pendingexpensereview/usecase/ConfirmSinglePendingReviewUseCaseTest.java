package br.com.casellisoftware.budgetmanager.application.pendingexpensereview.usecase;

import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.application.expense.usecase.InstallmentExpenseFactoryCollaborator;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveCreditCardForIngestUseCase;
import br.com.casellisoftware.budgetmanager.application.sync.usecase.ResolveIngestWalletUseCase;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReview;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Currency;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConfirmSinglePendingReviewUseCaseTest {

    private static final String OWNER = "owner-1";
    private static final Currency BRL = Currency.getInstance("BRL");
    private static final LocalDate TODAY = LocalDate.of(2026, 5, 19);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-05-19T15:00:00Z"), ZoneId.of("UTC"));

    @Mock
    private PendingExpenseReviewRepository pendingExpenseReviewRepository;
    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private InstallmentExpenseFactoryCollaborator installmentExpenseFactoryCollaborator;
    @Mock
    private ResolveIngestWalletUseCase resolveWallet;
    @Mock
    private ResolveCreditCardForIngestUseCase resolveCreditCard;

    private ConfirmSinglePendingReviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ConfirmSinglePendingReviewUseCase(
                pendingExpenseReviewRepository, expenseRepository, installmentExpenseFactoryCollaborator,
                resolveWallet, resolveCreditCard, FIXED_CLOCK);
    }

    private PendingExpenseReview review(Integer installmentNumber) {
        PendingExpenseReview base = PendingExpenseReview.create(
                OWNER, "pending-1", "Nubank", "1234", "Nubank",
                BigDecimal.valueOf(100), "BRL", "Merchant", Instant.parse("2026-05-18T20:00:00Z"));
        return installmentNumber == null ? base : base.setInstallmentNumber(installmentNumber);
    }

    private Wallet wallet() {
        return new Wallet("w-1", OWNER, "May Budget",
                Money.of(BigDecimal.valueOf(1000), BRL), Money.of(BigDecimal.valueOf(1000), BRL),
                TODAY, null, false, YearMonth.of(2026, 5), WalletState.PRODUCTION, null);
    }

    private CreditCard card() {
        return new CreditCard("cc-1", "Nubank", OWNER);
    }

    @Test
    void execute_simpleItem_createsExpenseAndMarksConfirmed() {
        PendingExpenseReview review = review(null);
        when(resolveWallet.resolve(OWNER, TODAY)).thenReturn(Optional.of(wallet()));
        when(resolveCreditCard.resolve(OWNER, "Nubank"))
                .thenReturn(new ResolveCreditCardForIngestUseCase.ResolvedCard(card(), false));
        when(expenseRepository.save(any())).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            return new Expense("exp-1", e.getWalletId(), e.getCreditCardId(), e.getName(), e.getCost(),
                    e.getRemaining(), e.getPurchaseDate(), e.getPaymentIds(), e.getFlag(), e.isHidden(),
                    e.getInstallmentId(), e.getOwnerId(), e.getSourcePendingId());
        });

        String expenseId = useCase.execute(OWNER, review);

        assertThat(expenseId).isEqualTo("exp-1");
        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getSourcePendingId()).isEqualTo("pending-1");
        assertThat(captor.getValue().getName()).isEqualTo("Merchant");

        ArgumentCaptor<PendingExpenseReview> reviewCaptor = ArgumentCaptor.forClass(PendingExpenseReview.class);
        verify(pendingExpenseReviewRepository).save(reviewCaptor.capture());
        assertThat(reviewCaptor.getValue().getStatus().name()).isEqualTo("CONFIRMED");
    }

    @Test
    void execute_installmentItem_delegatesToCollaborator() {
        PendingExpenseReview review = review(6);
        when(resolveWallet.resolve(OWNER, TODAY)).thenReturn(Optional.of(wallet()));
        when(resolveCreditCard.resolve(OWNER, "Nubank"))
                .thenReturn(new ResolveCreditCardForIngestUseCase.ResolvedCard(card(), false));
        when(installmentExpenseFactoryCollaborator.create(
                any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), any()))
                .thenReturn(new ExpenseOutput("child-exp-1", "Merchant", BigDecimal.TEN, TODAY,
                        BigDecimal.TEN, "w-1", null, "cc-1", true, 6, java.util.List.of(), FlagEnum.NONE));

        String expenseId = useCase.execute(OWNER, review);

        assertThat(expenseId).isEqualTo("child-exp-1");
        verify(installmentExpenseFactoryCollaborator).create(
                "w-1", YearMonth.of(2026, 5), "cc-1", "Merchant",
                Money.of(BigDecimal.valueOf(100), BRL), review.getPurchaseAt().atZone(ZoneId.of("America/Sao_Paulo")).toLocalDate(),
                FlagEnum.NONE, OWNER, 6, "pending-1");
        verify(expenseRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void execute_noWallet_throws() {
        PendingExpenseReview review = review(null);
        when(resolveWallet.resolve(OWNER, TODAY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(OWNER, review))
                .isInstanceOf(IllegalStateException.class);

        verify(pendingExpenseReviewRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void execute_usesNameOverrideWhenPresent() {
        PendingExpenseReview review = review(null).rename("Custom Name");
        when(resolveWallet.resolve(OWNER, TODAY)).thenReturn(Optional.of(wallet()));
        when(resolveCreditCard.resolve(OWNER, "Nubank"))
                .thenReturn(new ResolveCreditCardForIngestUseCase.ResolvedCard(card(), false));
        when(expenseRepository.save(any())).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            return new Expense("exp-2", e.getWalletId(), e.getCreditCardId(), e.getName(), e.getCost(),
                    e.getRemaining(), e.getPurchaseDate(), e.getPaymentIds(), e.getFlag(), e.isHidden(),
                    e.getInstallmentId(), e.getOwnerId(), e.getSourcePendingId());
        });

        useCase.execute(OWNER, review);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Custom Name");
    }
}
