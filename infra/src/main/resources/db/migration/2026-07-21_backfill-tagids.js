// Feature "Tags" (Phase 1) — cross-cutting tagIds on Installment and Subscription.
//
// Backfills the new `tagIds` field on documents created before this feature existed, so the
// persistence mapper's `document.getTagIds() == null` fallback (Set.of()) doesn't have to run
// on every read. Idempotent: only touches documents where the field doesn't exist yet.

db.installment.updateMany(
  { tagIds: { $exists: false } },
  { $set: { tagIds: [] } }
);

db.subscription.updateMany(
  { tagIds: { $exists: false } },
  { $set: { tagIds: [] } }
);
