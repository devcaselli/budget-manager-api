// Feature "Reserved Budget" (Phase 1).
//
// A reserved budget is a wallet-agnostic, cross-month slice of the budget: it is born in
// `startMonth` and deducts from every wallet of that month onward (computed at read time by
// ReservedBudgetWalletBalanceCalculator). The reserved amount carries a variation history
// (`versions`: one { effectiveMonth, amount } entry per change). Deletion is logical (`deleted`).
//
// This migration creates the collection and the index backing the active-window query
// `{ ownerId, startMonth <= month, deleted != true }` (ReservedBudgetMongoRepository.findActiveFor).

db.createCollection("reservedBudget");

db.reservedBudget.createIndex(
  { ownerId: 1, startMonth: 1, deleted: 1 },
  { name: "reservedBudget_owner_active_window_idx" }
);
