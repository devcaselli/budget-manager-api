// Backfill: wallets persisted with `isClosed: null` (or absent) — caused by
// REST bodies omitting `closed`. Such docs escaped the partial-unique index
// `uniq_active_production_per_month` (filter required `isClosed: false`),
// allowing multiple open PRODUCTION wallets per (ownerId, effectiveMonth).
//
// Steps:
//   1. Normalize `isClosed` to `false` for any null/missing entries.
//   2. Drop the old partial index so Spring Data recreates it with the
//      tolerant `{ $ne: true }` filter on next boot.

db.wallet.updateMany(
  { isClosed: null },
  { $set: { isClosed: false } }
);

db.wallet.updateMany(
  { isClosed: { $exists: false } },
  { $set: { isClosed: false } }
);

db.wallet.dropIndex("uniq_active_production_per_month");
