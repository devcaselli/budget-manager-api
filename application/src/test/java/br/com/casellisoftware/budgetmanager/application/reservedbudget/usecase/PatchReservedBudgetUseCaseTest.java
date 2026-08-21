package br.com.casellisoftware.budgetmanager.application.reservedbudget.usecase;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudget;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetAllocation;
import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudget;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLink;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetMigrationCapExceededException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatchReservedBudgetUseCaseTest {

    private static final Currency BRL = Currency.getInstance("BRL");
    private static final YearMonth JUNE = YearMonth.of(2025, 6);
    private static final YearMonth JULY = YearMonth.of(2025, 7);
    private static final String OWNER = "owner-1";
    private static final String WALLET_ID = "wallet-1";
    private static final String BULLET_ID = "bullet-42";

    @Mock
    private ReservedBudgetRepository reservedBudgetRepository;

    @Mock
    private ExtraBudgetRepository extraBudgetRepository;

    @Mock
    private SubscriptionRepositoryStub subscriptionRepository;

    @Mock
    private InstallmentRepositoryStub installmentRepository;

    @Mock
    private ShareRepositoryStub shareRepository;

    @Mock
    private BulletRepository bulletRepository;

    private ReservedBudgetLinkValidationService linkValidationService;
    private ReservedBudgetMigrationQuery migrationQuery;
    private ReservedBudgetConsumptionQuery consumptionQuery;
    private PatchReservedBudgetUseCase useCase;

    @BeforeEach
    void setUp() {
        // System clock = June, to reproduce the reported bug exactly.
        Clock clock = Clock.fixed(LocalDate.of(2025, 6, 15).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        linkValidationService = new ReservedBudgetLinkValidationService(
                subscriptionRepository, installmentRepository, shareRepository,
                new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkCapValidator(),
                extraBudgetRepository);
        migrationQuery = new ReservedBudgetMigrationQuery(extraBudgetRepository);
        consumptionQuery = new ReservedBudgetConsumptionQuery(subscriptionRepository, installmentRepository, shareRepository);
        useCase = new PatchReservedBudgetUseCase(
                reservedBudgetRepository, clock, linkValidationService, migrationQuery, consumptionQuery, bulletRepository);
    }

    private static ReservedBudget rentJune1600() {
        return ReservedBudget.create("Rent", null, BRL, Money.of("1600.00", BRL), JUNE, FlagEnum.NONE, OWNER);
    }

    private static ReservedBudget travelRb2000() {
        return ReservedBudget.create("Reserva de viagem", null, BRL, Money.of("2000.00", BRL), JUNE, FlagEnum.NONE, OWNER);
    }

    private static Subscription subscriptionOf(String amount) {
        return Subscription.create("Streaming", BRL, Money.of(amount, BRL),
                JUNE, SubscriptionState.PRODUCTION, FlagEnum.NONE, OWNER, "cc-test");
    }

    private static Subscription subscription1400() {
        return subscriptionOf("1400.00");
    }

    private static Subscription subscription900() {
        return subscriptionOf("900.00");
    }

    private static ExtraBudget migration(ReservedBudget rb, YearMonth month, String amount) {
        return ExtraBudget.createMigration(
                OWNER, "Migração de " + rb.getDescription(), WALLET_ID, Money.of(amount, BRL),
                List.of(new ExtraBudgetAllocation(BULLET_ID, Money.of(amount, BRL))), rb.getId(), month);
    }

    private void stubMigrationsFor(String rbId, YearMonth month, List<ExtraBudget> migrations) {
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetIds(List.of(rbId), month, OWNER))
                .thenReturn(migrations);
    }

    /**
     * Stubs the <em>singular</em> finder as well. On a real repository the singular form is a
     * {@code default} method delegating to the plural one, so stubbing the plural alone is
     * enough — but a Mockito mock intercepts the default method too and would return an empty
     * list, silently hiding migrations from
     * {@link ReservedBudgetLinkValidationService#validate(ReservedBudget, List, String, YearMonth)},
     * which calls the singular form. Only needed by tests that exercise the links cap guard.
     */
    private void stubMigrationsForBothSeams(String rbId, YearMonth month, List<ExtraBudget> migrations) {
        stubMigrationsFor(rbId, month, migrations);
        when(extraBudgetRepository.findActiveMigrationsByReservedBudgetId(rbId, month, OWNER))
                .thenReturn(migrations);
    }

    private void stubNoMigrations(String rbId, YearMonth month) {
        stubMigrationsFor(rbId, month, List.of());
    }

    private static PatchReservedBudgetInput amountPatch(String id, String amount, YearMonth effectiveMonth) {
        return new PatchReservedBudgetInput(id, null, null, new BigDecimal(amount), FlagEnum.NONE, effectiveMonth, OWNER);
    }

    // ── Pre-existing behavior, must still pass unedited ─────────────────────

    @Test
    void execute_amountChangeWithFutureEffectiveMonth_doesNotAlterEarlierMonth() {
        ReservedBudget existing = rentJune1600();
        when(reservedBudgetRepository.findById(existing.getId(), OWNER)).thenReturn(Optional.of(existing));
        when(reservedBudgetRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        stubNoMigrations(existing.getId(), JULY);

        PatchReservedBudgetInput input = amountPatch(existing.getId(), "1400.00", JULY);

        useCase.execute(input);

        ArgumentCaptor<ReservedBudget> captor = ArgumentCaptor.forClass(ReservedBudget.class);
        verify(reservedBudgetRepository).save(captor.capture());
        ReservedBudget saved = captor.getValue();

        assertThat(saved.resolveAmount(JUNE)).isEqualTo(Money.of("1600.00", BRL));
        assertThat(saved.resolveAmount(JULY)).isEqualTo(Money.of("1400.00", BRL));
        assertThat(saved.getVersions()).hasSize(2);
    }

    @Test
    void execute_amountChangeWithoutEffectiveMonth_fallsBackToClockMonth() {
        ReservedBudget existing = rentJune1600();
        when(reservedBudgetRepository.findById(existing.getId(), OWNER)).thenReturn(Optional.of(existing));
        when(reservedBudgetRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        stubNoMigrations(existing.getId(), JUNE);

        PatchReservedBudgetInput input = amountPatch(existing.getId(), "1400.00", null);

        useCase.execute(input);

        ArgumentCaptor<ReservedBudget> captor = ArgumentCaptor.forClass(ReservedBudget.class);
        verify(reservedBudgetRepository).save(captor.capture());
        ReservedBudget saved = captor.getValue();

        assertThat(saved.resolveAmount(JUNE)).isEqualTo(Money.of("1400.00", BRL));
        assertThat(saved.getVersions()).hasSize(1);
    }

    // ── RBM-B8: migrations guard ─────────────────────────────────────────────

    @Test
    void execute_newAmountAboveMigratedSum_withHeadroom_passes() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubMigrationsFor(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));

        ReservedBudgetOutput output = useCase.execute(amountPatch(rb.getId(), "1500.00", JUNE)); // 1500 >= 500 migrated, plenty of headroom

        verify(reservedBudgetRepository).save(any());
        // RBM-B8 closeout fix: PATCH must return the same populated consumption/migrations
        // contract as every other RB read/write path (fromWithMigrations), not nulls.
        assertThat(output.consumedAmount()).isEqualByComparingTo(BigDecimal.ZERO); // no links on this RB
        assertThat(output.migratedAmount()).isEqualByComparingTo("500.00");
        assertThat(output.remainingAmount()).isEqualByComparingTo("1000.00"); // 1500 ceiling - 500 migrated
        assertThat(output.migrations()).hasSize(1);
    }

    @Test
    void execute_newAmountExactlyEqualsMigratedSum_passes_boundaryIsStrictlyLessThan() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubMigrationsFor(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));

        useCase.execute(amountPatch(rb.getId(), "500.00", JUNE)); // exactly equal to migrated -> must pass

        verify(reservedBudgetRepository).save(any());
    }

    @Test
    void execute_newAmountBelowMigratedSum_throwsMigrationCapExceeded_saveNeverCalled() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        stubMigrationsFor(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));

        assertThatThrownBy(() -> useCase.execute(amountPatch(rb.getId(), "400.00", JUNE)))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetMigrationCapExceededException typed = (ReservedBudgetMigrationCapExceededException) ex;
                    assertThat(typed.getRequested()).isEqualTo(Money.of("500.00", BRL));
                    assertThat(typed.getAvailable()).isEqualTo(Money.of("400.00", BRL));
                });

        verify(reservedBudgetRepository, never()).save(any());
    }

    @Test
    void execute_increasingAmount_neverBlocked_evenWithMigrations() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubMigrationsFor(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));

        useCase.execute(amountPatch(rb.getId(), "3000.00", JUNE));

        verify(reservedBudgetRepository).save(any());
    }

    @Test
    void execute_patchWithoutNewAmount_skipsMigrationsGuard_butStillAssemblesMigrationsInResponse() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubNoMigrations(rb.getId(), JUNE);

        PatchReservedBudgetInput descriptionOnlyPatch = new PatchReservedBudgetInput(
                rb.getId(), "Nova descrição", null, null, null, null, OWNER);

        ReservedBudgetOutput output = useCase.execute(descriptionOnlyPatch);

        // The migrations GUARD (sumFor, gated on patch.newAmount().isPresent()) never ran — but
        // the response is still assembled via fromWithMigrations post-save (this fix's whole
        // point), which calls findFor exactly once. Net effect: exactly one call to the shared
        // repository primitive both methods delegate to, not the guard's call plus the
        // assembly's — proving the guard itself was skipped for a non-amount patch.
        verify(extraBudgetRepository, times(1))
                .findActiveMigrationsByReservedBudgetIds(List.of(rb.getId()), JUNE, OWNER);
        assertThat(output.remainingAmount()).isNotNull();
        assertThat(output.migrations()).isEmpty();
        verify(reservedBudgetRepository).save(any());
    }

    @Test
    void execute_rbWithoutMigrations_behavesIdenticallyToBeforeThisTask() {
        ReservedBudget rb = travelRb2000();
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rb));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubNoMigrations(rb.getId(), JUNE);

        useCase.execute(amountPatch(rb.getId(), "1.00", JUNE)); // would fail if migrated summed > 1.00, but there are none

        verify(reservedBudgetRepository).save(any());
    }

    // ── RBM-B8: guard ordering — migrations checked before links cap ────────

    @Test
    void execute_amountBelowBothMigrationsAndLinks_throwsMigrationExceptionNotLinkException() {
        ReservedBudget rb = travelRb2000();
        ReservedBudgetLink link = new ReservedBudgetLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-1", JUNE);
        ReservedBudget rbWithLink = rb.addLink(link);
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rbWithLink));
        // Migrations alone (500) already exceed the new ceiling (400) -> migration guard fires
        // first, before the link-cap guard even runs (which would also fail, for a different
        // reason, if it ran: links would need to be fetched, which they never are here).
        stubMigrationsFor(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));

        assertThatThrownBy(() -> useCase.execute(amountPatch(rb.getId(), "400.00", JUNE)))
                .isInstanceOf(ReservedBudgetMigrationCapExceededException.class)
                .isNotInstanceOf(ReservedBudgetLinkCapExceededException.class);

        verify(reservedBudgetRepository, never()).save(any());
    }

    // ── RBM-B11 retro-fix: links cap guard must be net of migrations ────────

    /**
     * Regression guard for the second occurrence of the RBM-B4 wiring gap found during RBM-B11:
     * this use case called the 3-arg {@code validate(...)} overload, so the links cap was checked
     * against the RAW ceiling instead of the ceiling net of migrations.
     *
     * <p>Scenario: ceiling 2000 down-edited to 1500, with 500 already migrated and a 1400 link.
     * Guard 1 passes (500 <= 1500). The links guard must then fail, because the real headroom is
     * 1500 - 500 = 1000 and the link wants 1400. Before the fix this silently saved and left the
     * month overcommitted by 400.</p>
     */
    @Test
    void execute_downEdit_linksExceedCeilingNetOfMigrations_throwsLinkCapExceeded_saveNeverCalled() {
        ReservedBudget rb = travelRb2000();
        ReservedBudgetLink link = new ReservedBudgetLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-1", JUNE);
        ReservedBudget rbWithLink = rb.addLink(link);
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rbWithLink));
        stubMigrationsForBothSeams(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));
        when(subscriptionRepository.findAllByIds(List.of("sub-1"), OWNER))
                .thenReturn(java.util.Map.of("sub-1", subscription1400()));
        when(shareRepository.findActiveBySourceIds(
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType.SUBSCRIPTION,
                List.of("sub-1"), OWNER)).thenReturn(java.util.Map.of());

        assertThatThrownBy(() -> useCase.execute(amountPatch(rb.getId(), "1500.00", JUNE)))
                .isInstanceOf(ReservedBudgetLinkCapExceededException.class)
                .satisfies(ex -> {
                    ReservedBudgetLinkCapExceededException typed = (ReservedBudgetLinkCapExceededException) ex;
                    // Effective ceiling is 1500 - 500 migrated = 1000, not the raw 1500.
                    assertThat(typed.getCeiling().amount()).isEqualByComparingTo("1000.00");
                    assertThat(typed.getSum().amount()).isEqualByComparingTo("1400.00");
                });

        verify(reservedBudgetRepository, never()).save(any());
    }

    /**
     * Mirror case: same shape, but the link fits inside the migration-adjusted ceiling
     * (900 <= 1000), so the patch must still succeed. Proves the fix is not a blind block.
     */
    @Test
    void execute_downEdit_linksFitWithinCeilingNetOfMigrations_passes() {
        ReservedBudget rb = travelRb2000();
        ReservedBudgetLink link = new ReservedBudgetLink(ReservedBudgetLinkSourceType.SUBSCRIPTION, "sub-1", JUNE);
        ReservedBudget rbWithLink = rb.addLink(link);
        when(reservedBudgetRepository.findById(rb.getId(), OWNER)).thenReturn(Optional.of(rbWithLink));
        when(reservedBudgetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        stubMigrationsForBothSeams(rb.getId(), JUNE, List.of(migration(rb, JUNE, "500.00")));
        when(subscriptionRepository.findAllByIds(List.of("sub-1"), OWNER))
                .thenReturn(java.util.Map.of("sub-1", subscription900()));
        when(shareRepository.findActiveBySourceIds(
                br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType.SUBSCRIPTION,
                List.of("sub-1"), OWNER)).thenReturn(java.util.Map.of());

        useCase.execute(amountPatch(rb.getId(), "1500.00", JUNE));

        verify(reservedBudgetRepository).save(any());
    }

    // Marker interfaces for typed Mockito mocks (same pattern as CreateReservedBudgetMigrationUseCaseTest).
    private interface SubscriptionRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository { }
    private interface InstallmentRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository { }
    private interface ShareRepositoryStub extends br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository { }
}
