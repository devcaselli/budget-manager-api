// Fix: same silent-truncation pagination bug as expense_owner_wallet_purchase_idx
// (see 2026-08-04_expense-owner-wallet-purchase-index.js), but in findByCreditCardId
// (both overloads) — used by FindCreditCardExpensesUseCase and
// FindCreditCardChargesUseCase. Those queries paginated with PageRequest but no
// Sort, relying on MongoDB's "natural" storage order, which is not guaranteed
// stable and can silently drop items from later pages after a document rewrite.
//
// Fixed in ExpenseRepositoryImpl#findByCreditCardId by adding
// Sort.by(Sort.Direction.ASC, "purchaseDate", "id") — id is the tiebreaker for
// expenses sharing the same purchaseDate, guaranteeing a total order.
//
// This index supports that sort + the existing {ownerId, creditCardId} filter so
// the paginated query does not require an in-memory sort (MongoDB aborts in-memory
// sorts above 32MB — without this index, adding the Sort would trade a silent data
// loss bug for a runtime error on credit cards with many expenses).
//
// createIndex is idempotent by nature: a no-op if an index with this name and
// definition already exists.
//
// NOTE: expense_owner_credit_card_idx ({ownerId: 1, creditCardId: 1}), created in
// an earlier migration, is a strict prefix of this new index and is therefore
// redundant for query planning purposes going forward. It is intentionally NOT
// dropped here — same two-phase migration rationale as
// expense_owner_wallet_purchase_idx: confirm via $indexStats.accesses that this
// new index is serving the relevant queries (ops > 0) and the old one is not
// (ops == 0) for at least one full billing cycle, then drop the old index in a
// separate migration. Do not automate the drop here.

db.expenseDocument.createIndex(
  { ownerId: 1, creditCardId: 1, purchaseDate: 1, _id: 1 },
  { name: "expense_owner_credit_card_purchase_idx" }
);
