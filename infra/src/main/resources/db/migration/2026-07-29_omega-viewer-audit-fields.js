// Migration: Omega Viewer — Fase A (Fundação: audit fields + notes)
//
// Backfills the createdAt/updatedAt/details fields added to Expense and
// Subscription (Tasks A1/A3), and the createdAt/updatedAt fields added to
// Installment (Task A4 — details/deletedAt already existed there and are
// already migrated/present from before this feature).
//
// No createdAt backfill: legacy documents get createdAt/updatedAt explicitly
// set to null rather than a value derived from a business date. purchaseDate
// (Expense) and startMonth (Subscription) are not creation dates — backfilling
// from them would fabricate audit data. Confirmed decision, see "Notas de
// decisão" in backend-tasks.md. The persistence mappers read createdAt/
// updatedAt via a plain pass-through (document.getCreatedAt()/getUpdatedAt(),
// no null-fallback default like tagIds/flag/ownerId have), so an explicit
// null and a genuinely absent field deserialize identically to null in the
// domain — this migration sets null explicitly for idempotency-check clarity,
// matching the $exists check.
//
// Idempotent: only documents missing a given field are touched.

db.expenseDocument.updateMany(
  { details: { $exists: false } },
  { $set: { details: null } }
);
db.expenseDocument.updateMany(
  { createdAt: { $exists: false } },
  { $set: { createdAt: null } }
);
db.expenseDocument.updateMany(
  { updatedAt: { $exists: false } },
  { $set: { updatedAt: null } }
);

db.subscription.updateMany(
  { details: { $exists: false } },
  { $set: { details: null } }
);
db.subscription.updateMany(
  { createdAt: { $exists: false } },
  { $set: { createdAt: null } }
);
db.subscription.updateMany(
  { updatedAt: { $exists: false } },
  { $set: { updatedAt: null } }
);

db.installmentDocument.updateMany(
  { createdAt: { $exists: false } },
  { $set: { createdAt: null } }
);
db.installmentDocument.updateMany(
  { updatedAt: { $exists: false } },
  { $set: { updatedAt: null } }
);
