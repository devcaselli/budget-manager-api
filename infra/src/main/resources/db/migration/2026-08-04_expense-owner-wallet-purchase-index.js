// Fix: Expense pagination silently truncating results beyond page 0.
//
// findByWalletId (both overloads) paginated with PageRequest but no Sort, so
// MongoDB's "natural" storage order was used — which is not stable and can
// change after any document rewrite (e.g. an update touching an unrelated
// field). A wallet with 111 non-hidden expenses in a single month lost its
// last 11 items from the listing after storage reorder. Fixed in
// ExpenseRepositoryImpl#findByWalletId by adding
// Sort.by(Sort.Direction.ASC, "purchaseDate", "id") — id is the tiebreaker
// for expenses sharing the same purchaseDate, guaranteeing a total order.
//
// This index supports that sort + the existing {ownerId, walletId} filter
// so the paginated query does not require an in-memory sort.
//
// createIndex is idempotent by nature: a no-op if an index with this name
// and definition already exists.
//
// NOTE: expense_owner_wallet_idx ({ownerId: 1, walletId: 1}), created in an
// earlier migration, is a strict prefix of this new index and is therefore
// redundant for query planning purposes going forward. It is intentionally
// NOT dropped here — confirm in production (via index usage stats) that the
// new index is actually serving the relevant queries before removing the
// old one. That is a decision for a human to make after observing real
// metrics, not something to automate in a migration.

db.expenseDocument.createIndex(
  { ownerId: 1, walletId: 1, purchaseDate: 1, _id: 1 },
  { name: "expense_owner_wallet_purchase_idx" }
);
