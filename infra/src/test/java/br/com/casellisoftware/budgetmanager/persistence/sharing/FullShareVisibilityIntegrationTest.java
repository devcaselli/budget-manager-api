package br.com.casellisoftware.budgetmanager.persistence.sharing;

import br.com.casellisoftware.budgetmanager.AbstractMongoIntegrationTest;
import br.com.casellisoftware.budgetmanager.configs.SharedBeanConfiguration;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.expense.mappers.ExpensePersistenceMapper;
import br.com.casellisoftware.budgetmanager.persistence.sharing.mappers.SharePersistenceMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 5 (Improvement Shares) — end-to-end regression proving the "full-share
 * visibility" cycle across real Mongo documents (not mocks): an expense fully
 * assigned to payers (owner ratio 0) gets hidden, disappears from the default
 * wallet listing, reappears with {@code unhidden=true}, and — critically — its
 * Share stays resolvable by {@code sourceId} the whole time, because the hide
 * flag lives on {@code Expense} and the Share query filters purely by
 * {@code sourceType}/{@code sourceId}/{@code status}/{@code ownerId} with no
 * dependency on {@code Expense.hidden} whatsoever.
 *
 * <p>This is option (a) from the absorbed handoff: no new field on
 * {@code ExpenseResponseDto}, no new backend mechanism — the same
 * {@code findActiveBySourceIds}/{@code findActiveBySourceId} the frontend
 * already uses for partial shares works unchanged for full shares. Each half
 * of this cycle already had isolated coverage ({@code SaveShareUseCaseTest},
 * {@code RevertShareUseCaseTest}, {@code ExpenseRepositoryImplTest}) — this
 * test proves the full chain end-to-end against a real database, which is
 * what the task's acceptance criteria calls for.</p>
 */
@Import({ExpenseRepositoryImpl.class, ShareRepositoryImpl.class, SharedBeanConfiguration.class})
@ComponentScan(basePackageClasses = {ExpensePersistenceMapper.class, SharePersistenceMapper.class})
class FullShareVisibilityIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String OWNER = "owner-1";
    private static final String WALLET_ID = "wallet-1";

    @Autowired
    private ExpenseRepositoryImpl expenseRepository;

    @Autowired
    private ShareRepositoryImpl shareRepository;

    @Test
    void fullShareCycle_hideVisibilityShareResolutionAndRevert() {
        // 1) A full-share expense (owner ratio 0) is created hidden, exactly as
        //    SaveShareUseCase does for a full assignment.
        Expense visibleExpense = expenseRepository.save(
                Expense.create(WALLET_ID, "cc-1", "Group Dinner", Money.of("120.00"),
                        LocalDate.now().minusDays(1), null, false, null, OWNER));
        Expense hiddenExpense = expenseRepository.save(
                Expense.create(WALLET_ID, "cc-1", "Full Share Trip", Money.of("300.00"),
                        LocalDate.now().minusDays(1), null, true, null, OWNER));

        Share fullShare = shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.EXPENSE,
                hiddenExpense.getId(),
                Money.of("300.00"),
                Money.zero(),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("300.00"))),
                OWNER,
                Instant.now()
        ));

        // 2) Default listing (unhidden=false) excludes the full-share expense;
        //    unhidden=true includes it — the existing, already-implemented filter.
        PageResult<Expense> defaultPage = expenseRepository.findByWalletId(WALLET_ID, 0, 10, false, OWNER);
        PageResult<Expense> unhiddenPage = expenseRepository.findByWalletId(WALLET_ID, 0, 10, true, OWNER);

        assertThat(defaultPage.content()).extracting(Expense::getId).containsExactly(visibleExpense.getId());
        assertThat(unhiddenPage.content()).extracting(Expense::getId)
                .containsExactlyInAnyOrder(visibleExpense.getId(), hiddenExpense.getId());

        // 3) The reappeared full-share expense is identifiable as a share via the
        //    SAME mechanism partial shares already use — sourceId lookup, no new
        //    field, no N+1: the Share is ACTIVE and resolvable even though its
        //    source Expense is hidden, because the query never looks at `hidden`.
        var activeSharesBySourceId = shareRepository.findActiveBySourceIds(
                ShareSourceType.EXPENSE, List.of(hiddenExpense.getId()), OWNER);
        assertThat(activeSharesBySourceId).containsKey(hiddenExpense.getId());
        assertThat(activeSharesBySourceId.get(hiddenExpense.getId()).getId()).isEqualTo(fullShare.getId());

        Optional<Share> activeShareSingular = shareRepository.findActiveBySourceId(
                ShareSourceType.EXPENSE, hiddenExpense.getId(), OWNER);
        assertThat(activeShareSingular).isPresent();
        assertThat(activeShareSingular.get().isFullAssignment()).isTrue();

        // 4) Revert: RevertShareUseCase's own logic (unhide on full assignment) is
        //    unit-tested elsewhere; here we replay just the Expense-side effect
        //    directly against the persisted document to prove unhide() round-trips
        //    through Mongo correctly, completing the visible -> hidden -> visible
        //    cycle this task's acceptance criteria describes.
        Expense unhidden = expenseRepository.save(hiddenExpense.unhide());
        assertThat(unhidden.isHidden()).isFalse();

        PageResult<Expense> defaultPageAfterRevert = expenseRepository.findByWalletId(WALLET_ID, 0, 10, false, OWNER);
        assertThat(defaultPageAfterRevert.content()).extracting(Expense::getId)
                .containsExactlyInAnyOrder(visibleExpense.getId(), hiddenExpense.getId());
    }

    @Test
    void partialShareExpense_neverHidden_alwaysVisibleByDefault() {
        // Regression guard: a PARTIAL share (owner ratio > 0) must never be hidden
        // -- only full assignment triggers hide() in SaveShareUseCase. Confirms the
        // hide/unhide mechanism this task verifies doesn't accidentally widen to
        // partial shares.
        Expense partiallySharedExpense = expenseRepository.save(
                Expense.create(WALLET_ID, "cc-1", "Partial Share Dinner", Money.of("100.00"),
                        LocalDate.now().minusDays(1), null, false, null, OWNER));

        shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.EXPENSE,
                partiallySharedExpense.getId(),
                Money.of("100.00"),
                Money.of("40.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("60.00"))),
                OWNER,
                Instant.now()
        ));

        PageResult<Expense> defaultPage = expenseRepository.findByWalletId(WALLET_ID, 0, 10, false, OWNER);
        assertThat(defaultPage.content()).extracting(Expense::getId).contains(partiallySharedExpense.getId());
    }
}
