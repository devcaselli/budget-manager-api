package br.com.casellisoftware.budgetmanager.domain.wallet;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.IllegalWalletStateTransitionException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Regression coverage for state transitions applied via {@link Wallet#patch(WalletPatch)},
 * as opposed to {@link WalletStateTransitionTest} which exercises {@link Wallet#transitionTo}
 * in isolation. These tests specifically cover the case where {@code state} and {@code closed}
 * change together in a single patch — the scenario that previously triggered a false-negative
 * 422 because the transition guard validated against the pre-patch {@code closed} value.
 */
class WalletPatchStateTransitionTest {

    private Wallet wallet(WalletState state, boolean closed, LocalDate closedDate) {
        return new Wallet("w1", "monthly",
                Money.of("100.00"), Money.of("100.00"),
                LocalDate.of(2026, 5, 1), closedDate, closed,
                YearMonth.of(2026, 5), state, FlagEnum.NONE);
    }

    @Test
    void productionOpen_patchStateReviewAndClosedTrue_succeeds() {
        Wallet open = wallet(WalletState.PRODUCTION, false, null);
        LocalDate closedDate = LocalDate.of(2026, 5, 31);

        WalletPatch patch = WalletPatch.empty()
                .withState(WalletState.REVIEW)
                .withClosed(true)
                .withClosedDate(closedDate);

        Wallet result = open.patch(patch);

        assertThat(result.getState()).isEqualTo(WalletState.REVIEW);
        assertThat(result.getClosed()).isTrue();
        assertThat(result.getClosedDate()).isEqualTo(closedDate);
    }

    @Test
    void productionOpen_patchStateReviewOnly_stillThrows() {
        Wallet open = wallet(WalletState.PRODUCTION, false, null);

        WalletPatch patch = WalletPatch.empty().withState(WalletState.REVIEW);

        assertThatThrownBy(() -> open.patch(patch))
                .isInstanceOf(IllegalWalletStateTransitionException.class);
    }

    @Test
    void productionAlreadyClosed_patchStateReviewOnly_succeeds() {
        Wallet closed = wallet(WalletState.PRODUCTION, true, null);

        WalletPatch patch = WalletPatch.empty().withState(WalletState.REVIEW);

        Wallet result = closed.patch(patch);

        assertThat(result.getState()).isEqualTo(WalletState.REVIEW);
        assertThat(result.getClosed()).isTrue();
    }

    @Test
    void productionOpen_patchStateReviewAndClosedFalse_throws() {
        Wallet open = wallet(WalletState.PRODUCTION, false, null);

        // Explicit closed=false in the patch must win over the (irrelevant) pre-existing
        // value too — proves the patched value drives validation in both directions.
        WalletPatch patch = new WalletPatch(
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(false),
                Optional.of(WalletState.REVIEW));

        assertThatThrownBy(() -> open.patch(patch))
                .isInstanceOf(IllegalWalletStateTransitionException.class);
    }

    @Test
    void production_patchStatePreviewAndClosedTrue_stillThrows() {
        Wallet wallet = wallet(WalletState.PRODUCTION, false, null);

        WalletPatch patch = WalletPatch.empty()
                .withState(WalletState.PREVIEW)
                .withClosed(true);

        assertThatThrownBy(() -> wallet.patch(patch))
                .isInstanceOf(IllegalWalletStateTransitionException.class);
    }

    @Test
    void review_patchStateProductionAndClosedTrue_stillThrows_terminal() {
        Wallet review = wallet(WalletState.REVIEW, true, null);

        WalletPatch patch = WalletPatch.empty()
                .withState(WalletState.PRODUCTION)
                .withClosed(true);

        assertThatThrownBy(() -> review.patch(patch))
                .isInstanceOf(IllegalWalletStateTransitionException.class);
    }

    @Test
    void preview_patchStateProduction_succeeds_closedUntouched() {
        Wallet preview = wallet(WalletState.PREVIEW, false, null);

        WalletPatch patch = WalletPatch.empty().withState(WalletState.PRODUCTION);

        Wallet result = preview.patch(patch);

        assertThat(result.getState()).isEqualTo(WalletState.PRODUCTION);
        assertThat(result.getClosed()).isFalse();
    }
}
