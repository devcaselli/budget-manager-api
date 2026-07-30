// Feature "Tags" (Fase 2) — tagIds on Expense (third taggable aggregate, after
// Installment/Subscription in Fase 1 — see 2026-07-21_backfill-tagids.js).
//
// Backfills the new `tagIds` field on expense documents created before this feature existed,
// so the persistence mapper's `document.getTagIds() == null` fallback (Set.of()) doesn't have
// to run on every read. Idempotent: only touches documents where the field doesn't exist yet.

db.expense.updateMany(
  { tagIds: { $exists: false } },
  { $set: { tagIds: [] } }
);
