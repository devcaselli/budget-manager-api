db.createCollection("payerDocument");

db.payerDocument.createIndex(
  { ownerId: 1 },
  { name: "payer_owner_idx" }
);

db.payerDocument.createIndex(
  { ownerId: 1, deleted: 1 },
  { name: "payer_owner_deleted_idx" }
);
