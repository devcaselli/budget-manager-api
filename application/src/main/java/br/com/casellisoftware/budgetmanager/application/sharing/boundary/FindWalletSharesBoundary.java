package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import java.util.List;

public interface FindWalletSharesBoundary {

    /**
     * ACTIVE shares effective for the given wallet's month, across all three source
     * types (EXPENSE, SUBSCRIPTION, INSTALLMENT).
     *
     * <p>SUBSCRIPTION/INSTALLMENT shares recur across monthly wallets, so a share
     * created in an earlier wallet still surfaces here — until stopped at or before
     * this month (see {@code Share#isEffectiveFor}). EXPENSE shares are wallet-local
     * (an {@code Expense.walletId} never changes) so they only ever surface for the
     * one wallet they were created in — including full-share (hidden) expenses,
     * whose Share stays resolvable regardless of the source Expense's visibility
     * (Improvement Shares Task 5).</p>
     *
     * <p><b>History:</b> earlier versions of this contract excluded EXPENSE shares
     * entirely, reasoning "wallet-local, not returned here" — true as a fact about
     * Expense, but not a valid reason to omit them from a wallet's share screen.
     * Fixed in Improvement Shares Task 6 (2026-07-26) after Task 2 proved field
     * parity with {@code GET /shares} but not content parity — the wallet-scoped
     * endpoint was silently missing every EXPENSE-sourced share, including the
     * ones created via the app's most-used sharing entry point.</p>
     */
    List<ShareOutput> execute(String walletId, String ownerId);
}
