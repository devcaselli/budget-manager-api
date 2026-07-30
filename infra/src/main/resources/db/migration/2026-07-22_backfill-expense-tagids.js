// Feature "Tags" (Fase 2) — tagIds on Expense (third taggable aggregate, after
// Installment/Subscription in Fase 1 — see 2026-07-21_backfill-tagids.js).
//
// Backfills the new `tagIds` field on expense documents created before this feature existed,
// so the persistence mapper's `document.getTagIds() == null` fallback (Set.of()) doesn't have
// to run on every read. Idempotent: only touches documents where the field doesn't exist yet.
//
// Collection name fix (found during Omega Viewer Theme-1 review, unrelated to that feature):
// this originally targeted `db.expense`, which is not a real collection — Spring Data derives
// `expenseDocument` from the bare `@Document` annotation on ExpenseDocument.java. Since this
// script had never actually run against real data (silent no-op), it is corrected here to
// target `db.expenseDocument` with no other behavior change.

db.expenseDocument.updateMany(
  { tagIds: { $exists: false } },
  { $set: { tagIds: [] } }
);
