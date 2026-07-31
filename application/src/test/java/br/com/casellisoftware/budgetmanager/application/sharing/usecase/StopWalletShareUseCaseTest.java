package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StopWalletShareUseCaseTest {

    private static final String OWNER = "owner-1";
    private static final String WALLET_ID = "wallet-jun";
    private static final String SHARE_ID = "share-1";

    @Mock
    private ShareRepository shareRepository;
    @Mock
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private InstallmentExpenseRestorer installmentExpenseRestorer;

    private StopWalletShareUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new StopWalletShareUseCase(shareRepository, findWalletDomainByIdBoundary,
                installmentRepository, installmentExpenseRestorer);
    }

    @Test
    void execute_stopsShareFromWalletMonth() {
        Wallet junWallet = wallet(YearMonth.of(2026, 6));
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(junWallet);
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(subscriptionShare()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        ArgumentCaptor<Share> captor = ArgumentCaptor.forClass(Share.class);
        verify(shareRepository).save(captor.capture());
        assertThat(captor.getValue().getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 6));
    }

    @Test
    void execute_whenShareMissing_throws() {
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 6)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(WALLET_ID, SHARE_ID, OWNER))
                .isInstanceOf(ShareNotFoundException.class);
    }

    // ---------- Task 9 (C7): stop at/before the installment's source month ----------
    // Fixture: from-expense installment R$5000/5x, installmentValue=1000,
    // sourceEffectiveMonth=2026-09, share INSTALLMENT 50/50 already applied.

    private static final String INSTALLMENT_ID = "installment-1";

    @Test
    void stopNoMesFonte_restauraFilhaAoValorIntegral() {
        // Wallet == sourceEffectiveMonth (2026-09). Central C7 test.
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 9)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(installmentShare()));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        ArgumentCaptor<Share> shareCaptor = ArgumentCaptor.forClass(Share.class);
        verify(shareRepository).save(shareCaptor.capture());
        assertThat(shareCaptor.getValue().getStatus().name()).isEqualTo("ACTIVE");
        assertThat(shareCaptor.getValue().getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 9));
        verify(installmentExpenseRestorer).restore(INSTALLMENT_ID, OWNER);
    }

    @Test
    void stopAntesDoMesFonte_restauraIgualmente() {
        // Wallet < sourceEffectiveMonth (2026-08 < 2026-09). Predicate is <=, not ==.
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 8)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(installmentShare()));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verify(installmentExpenseRestorer).restore(INSTALLMENT_ID, OWNER);
    }

    @Test
    void stopDepoisDoMesFonte_naoTocaNaFilha() {
        // Wallet > sourceEffectiveMonth (2026-10 > 2026-09) — legitimately shared
        // source month must stay untouched. Regression guard.
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 10)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(installmentShare()));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verifyNoInteractions(installmentExpenseRestorer);
    }

    @Test
    void stopEmParcelamentoStandalone_naoTocaEmExpenseNenhuma() {
        // sourceWalletId == null -> hasPerMonthExpense() false. Stop at the
        // (still populated) sourceEffectiveMonth must not touch any expense.
        Installment standalone = Installment.rebuild(
                INSTALLMENT_ID,
                "Notebook",
                Money.of("5000.00"),
                Money.of("1000.00"),
                5,
                LocalDate.of(2026, 9, 1),
                YearMonth.of(2027, 1),
                "card-1",
                null,
                YearMonth.of(2026, 9),
                false,
                null,
                FlagEnum.NONE
        );
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 9)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(installmentShare()));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(standalone));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verifyNoInteractions(installmentExpenseRestorer);
    }

    @Test
    void stopEmShareDeSubscription_naoTocaEmExpenseNenhuma() {
        // SUBSCRIPTION source: no Installment lookup, no expense write.
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 9)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(subscriptionShare()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verify(installmentRepository, never()).findById(any(), any());
        verifyNoInteractions(installmentExpenseRestorer);
    }

    @Test
    void segundoStopEmMesPosterior_naoRestauraFilha() {
        // Share already stopped at 2026-09 (earliest-wins). A second stop from a
        // later wallet (2026-11) is a stopFrom no-op (returns `this`) and must NOT
        // trigger a restore — otherwise a second click in a later wallet would
        // undo the child even though nothing changed about the share.
        Share alreadyStopped = installmentShare().stopFrom(YearMonth.of(2026, 9));
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 11)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(alreadyStopped));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verify(shareRepository).save(alreadyStopped);
        verifyNoInteractions(installmentExpenseRestorer);
    }

    @Test
    void stopNoMesFonteDepoisDeShareCriadoPelaFilha_preservaProvenienciaERestauraFilha() {
        // C7 x C4 crossing: share created via the child entry point (origin*
        // populated), stopped at the source month. Same final state as test 1,
        // plus origin* must survive stopFrom's field-by-field reconstruction.
        Share shareFromChild = Share.create(
                "wallet-set",
                ShareSourceType.INSTALLMENT,
                INSTALLMENT_ID,
                Money.of("5000.00"),
                Money.of("2500.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("2500.00"))),
                OWNER,
                Instant.parse("2026-08-24T00:00:00Z"),
                ShareSourceType.EXPENSE,
                "expense-child-1"
        );
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 9)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(shareFromChild));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        ArgumentCaptor<Share> shareCaptor = ArgumentCaptor.forClass(Share.class);
        verify(shareRepository).save(shareCaptor.capture());
        assertThat(shareCaptor.getValue().getOriginSourceType()).isEqualTo(ShareSourceType.EXPENSE);
        assertThat(shareCaptor.getValue().getOriginSourceId()).isEqualTo("expense-child-1");
        assertThat(shareCaptor.getValue().getStoppedFromMonth()).isEqualTo(YearMonth.of(2026, 9));
        verify(installmentExpenseRestorer).restore(INSTALLMENT_ID, OWNER);
    }

    @Test
    void stopNoMesFonte_chamaOMesmoRestorerQueORevert() {
        // Symmetry assert: stop-at-source-month and revert must reach the child
        // through the exact same InstallmentExpenseRestorer.restore(installmentId,
        // ownerId) call — proving the Task 8 extraction didn't diverge the two
        // paths. (RevertShareUseCase's own call is asserted in RevertShareUseCaseTest;
        // here we assert this use case reaches the same collaborator with the same
        // arguments a revert would.)
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet(YearMonth.of(2026, 9)));
        when(shareRepository.findById(SHARE_ID, OWNER)).thenReturn(Optional.of(installmentShare()));
        when(installmentRepository.findById(INSTALLMENT_ID, OWNER)).thenReturn(Optional.of(fromExpenseInstallment()));

        useCase.execute(WALLET_ID, SHARE_ID, OWNER);

        verify(installmentExpenseRestorer).restore(INSTALLMENT_ID, OWNER);
    }

    private static Installment fromExpenseInstallment() {
        return Installment.rebuild(
                INSTALLMENT_ID,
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

    private static Share installmentShare() {
        return new Share(
                SHARE_ID,
                OWNER,
                "wallet-set",
                ShareSourceType.INSTALLMENT,
                INSTALLMENT_ID,
                Money.of("5000.00"),
                Money.of("2500.00"),
                new BigDecimal("0.50000000"),
                List.of(new br.com.casellisoftware.budgetmanager.domain.sharing.ShareQuota(
                        "payer-1", new BigDecimal("0.50000000"), List.of())),
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus.ACTIVE,
                List.of(),
                Instant.parse("2026-08-24T00:00:00Z"),
                null,
                null
        );
    }

    private static Wallet wallet(YearMonth month) {
        return new Wallet(
                WALLET_ID,
                "wallet",
                Money.of("1000.00"),
                Money.of("1000.00"),
                LocalDate.of(2026, 5, 1),
                null,
                false,
                month,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }

    private static Share subscriptionShare() {
        return Share.create(
                "wallet-maio",
                ShareSourceType.SUBSCRIPTION,
                "sub-1",
                Money.of("100.00"),
                Money.of("50.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("50.00"))),
                OWNER,
                Instant.parse("2026-05-01T00:00:00Z")
        );
    }
}
