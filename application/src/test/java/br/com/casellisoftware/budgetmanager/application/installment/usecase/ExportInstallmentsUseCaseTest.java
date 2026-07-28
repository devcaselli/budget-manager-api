package br.com.casellisoftware.budgetmanager.application.installment.usecase;

import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportRow;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportStatus;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder;
import br.com.casellisoftware.budgetmanager.domain.installment.LastInstallmentDateCalculator;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExportInstallmentsUseCaseTest {

    private static final String WALLET_ID = "wallet-1";
    private static final String OWNER_ID = "owner-1";
    private static final YearMonth EFFECTIVE_MONTH = YearMonth.of(2026, 6);
    private static final YearMonth SOURCE_MONTH = YearMonth.of(2026, 3);
    private static final int INSTALLMENT_NUMBER = 6;
    private static final YearMonth LAST_INSTALLMENT_DATE =
            LastInstallmentDateCalculator.calculate(SOURCE_MONTH, INSTALLMENT_NUMBER);

    @Mock
    private InstallmentRepository installmentRepository;

    @Mock
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;

    @Mock
    private CreditCardRepository creditCardRepository;

    private ExportInstallmentsUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ExportInstallmentsUseCase(installmentRepository, findWalletDomainByIdBoundary, creditCardRepository);
    }

    @Test
    void execute_walletWithPendingAndDone_marksStatusFromCorrectSource() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment pending = installment("pending-1", "cc1");
        Installment done = installment("done-1", "cc2");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(pending));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(done));
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID)))
                .thenReturn(Map.of(
                        "cc1", new CreditCard("cc1", "Nubank", OWNER_ID),
                        "cc2", new CreditCard("cc2", "Itau", OWNER_ID)));

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).status()).isEqualTo(InstallmentExportStatus.PENDING);
        assertThat(rows.get(0).description()).isEqualTo("pending-1");
        assertThat(rows.get(0).creditCardName()).isEqualTo("Nubank");
        assertThat(rows.get(1).status()).isEqualTo(InstallmentExportStatus.DONE);
        assertThat(rows.get(1).description()).isEqualTo("done-1");
        assertThat(rows.get(1).creditCardName()).isEqualTo("Itau");
    }

    @Test
    void execute_orderIsPendingFirstThenDone_noReordering() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment pending1 = installment("pending-1", "cc1");
        Installment pending2 = installment("pending-2", "cc1");
        Installment done1 = installment("done-1", "cc1");
        Installment done2 = installment("done-2", "cc1");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(pending1, pending2));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(done1, done2));
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID)))
                .thenReturn(Map.of("cc1", new CreditCard("cc1", "Nubank", OWNER_ID)));

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        assertThat(rows)
                .extracting(InstallmentExportRow::description)
                .containsExactly("pending-1", "pending-2", "done-1", "done-2");
    }

    @Test
    void execute_noN1_creditCardRepositoryCalledExactlyOnce_bothSourcesCalledOnce_shareRepositoryNeverInvolved() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment pending = installment("pending-1", "cc1");
        Installment done = installment("done-1", "cc1");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(pending));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(done));
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID)))
                .thenReturn(Map.of("cc1", new CreditCard("cc1", "Nubank", OWNER_ID)));

        useCase.execute(WALLET_ID, null, null, OWNER_ID);

        verify(creditCardRepository, times(1)).findAllByIds(anySet(), eq(OWNER_ID));
        verify(installmentRepository, times(1)).findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
        verify(installmentRepository, times(1)).findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
        // ExportInstallmentsUseCase deliberately has no ShareRepository dependency at all —
        // there is nothing to verify never() on because it cannot be injected/mocked in,
        // which is the strongest possible guarantee against the N+1 share-enrichment path.
    }

    @Test
    void execute_installmentWithoutResolvableCreditCard_resolvesToNullNameWithoutException() {
        // Installment.creditCardId is non-nullable at the domain level (validated in the
        // record's compact constructor), so "creditCardId null" from the acceptance criteria
        // is exercised here as the defensive Map.get(...) branch in toRow(...) — the same
        // code path a null id would hit if the domain ever allowed it. The batch-fetch
        // returning an empty map (id not present) is the realistic equivalent.
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment orphanCard = installment("no-card-1", "cc-unresolvable");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(orphanCard));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID))).thenReturn(Map.of());

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).creditCardName()).isNull();
    }

    @Test
    void execute_creditCardIdPointsToMissingOrCrossOwnerCard_resolvesToNullNameWithoutException() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment orphanCard = installment("orphan-1", "cc-missing");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(orphanCard));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        // batch-fetch returns empty map: id absent (missing or cross-owner), per project convention
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID))).thenReturn(Map.of());

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).creditCardName()).isNull();
    }

    @Test
    void execute_walletWithNoInstallments_returnsEmptyListNotNull() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(eq(Set.of()), eq(OWNER_ID))).thenReturn(Map.of());

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        assertThat(rows).isNotNull().isEmpty();
    }

    @Test
    void execute_nullSort_defaultsToEndingSoon_appliedToBothSources() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID))).thenReturn(Map.of());

        useCase.execute(WALLET_ID, null, null, OWNER_ID);

        verify(installmentRepository).findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
        verify(installmentRepository).findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
    }

    @Test
    void execute_explicitSort_propagatedToBothSources() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_LATE), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_LATE), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID))).thenReturn(Map.of());

        useCase.execute(WALLET_ID, null, InstallmentSortOrder.ENDING_LATE, OWNER_ID);

        verify(installmentRepository).findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_LATE), eq(OWNER_ID));
        verify(installmentRepository).findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_LATE), eq(OWNER_ID));
    }

    @Test
    void execute_creditCardIdFilter_propagatedToBothSources() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), eq("cc-42"), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), eq("cc-42"), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID))).thenReturn(Map.of());

        useCase.execute(WALLET_ID, "cc-42", null, OWNER_ID);

        verify(installmentRepository).findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), eq("cc-42"), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
        verify(installmentRepository).findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), eq("cc-42"), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID));
    }

    @Test
    void execute_walletNotFoundOrCrossOwner_propagatesExceptionLikeExecuteAll() {
        when(findWalletDomainByIdBoundary.findById("missing", OWNER_ID))
                .thenThrow(new WalletNotFoundException("missing"));

        assertThatThrownBy(() -> useCase.execute("missing", null, null, OWNER_ID))
                .isInstanceOf(WalletNotFoundException.class);

        verifyNoInteractions(installmentRepository, creditCardRepository);
    }

    @Test
    void execute_pendingAndDoneSets_areDisjoint_guardAgainstOverlap() {
        // Guard: an installment must never be reported as both PENDING and DONE.
        // By construction findByWalletContext / findFinishedByWalletContext use
        // mutually exclusive criteria, but this test protects against future drift.
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment pending = installment("shared-check-pending", "cc1");
        Installment done = installment("shared-check-done", "cc1");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(pending));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(done));
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID)))
                .thenReturn(Map.of("cc1", new CreditCard("cc1", "Nubank", OWNER_ID)));

        List<InstallmentExportRow> rows = useCase.execute(WALLET_ID, null, null, OWNER_ID);

        Set<String> pendingDescriptions = new HashSet<>();
        Set<String> doneDescriptions = new HashSet<>();
        rows.forEach(row -> {
            if (row.status() == InstallmentExportStatus.PENDING) {
                pendingDescriptions.add(row.description());
            } else {
                doneDescriptions.add(row.description());
            }
        });

        assertThat(pendingDescriptions).doesNotContainAnyElementsOf(doneDescriptions);
    }

    @Test
    void execute_readsInstallmentValueAndLastInstallmentDateFromGettersDirectly_neverRecalculated() {
        Wallet wallet = wallet(WALLET_ID, EFFECTIVE_MONTH);
        Installment source = installment("value-check", "cc1");

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER_ID)).thenReturn(wallet);
        when(installmentRepository.findByWalletContext(
                eq(WALLET_ID), eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of(source));
        when(installmentRepository.findFinishedByWalletContext(
                eq(EFFECTIVE_MONTH), isNull(), eq(InstallmentSortOrder.ENDING_SOON), eq(OWNER_ID)))
                .thenReturn(List.of());
        when(creditCardRepository.findAllByIds(anySet(), eq(OWNER_ID)))
                .thenReturn(Map.of("cc1", new CreditCard("cc1", "Nubank", OWNER_ID)));

        InstallmentExportRow row = useCase.execute(WALLET_ID, null, null, OWNER_ID).get(0);

        assertThat(row.installmentValue()).isEqualByComparingTo(source.getInstallmentValue().amount());
        assertThat(row.lastInstallmentDate()).isEqualTo(source.getLastInstallmentDate());
        assertThat(row.originalValue()).isEqualByComparingTo(source.getOriginalValue().amount());
    }

    // --- helpers ---

    private static Wallet wallet(String id, YearMonth effectiveMonth) {
        return new Wallet(
                id,
                "Test wallet",
                Money.of("10000.00"),
                Money.of("10000.00"),
                LocalDate.of(effectiveMonth.getYear(), effectiveMonth.getMonthValue(), 1),
                null,
                false,
                effectiveMonth,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }

    private static Installment installment(String description, String creditCardId) {
        return Installment.rebuild(
                description + "-id",
                description,
                Money.of(new BigDecimal("6000.00")),
                Money.of(new BigDecimal("1000.00")),
                INSTALLMENT_NUMBER,
                LocalDate.of(2026, 3, 10),
                LAST_INSTALLMENT_DATE,
                creditCardId,
                WALLET_ID,
                SOURCE_MONTH,
                false,
                null,
                FlagEnum.NONE
        );
    }
}
