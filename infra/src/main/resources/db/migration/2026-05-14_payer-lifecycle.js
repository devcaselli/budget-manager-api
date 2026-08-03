db.payer.updateMany(
  { type: { $in: ["INDIVIDUAL", "COMPANY", "DEPENDENT", "OTHER"] } },
  { $set: { type: "STANDING", walletId: null } }
);

db.payer.updateMany(
  { type: { $exists: false } },
  { $set: { type: "STANDING", walletId: null } }
);

db.payer.createIndex(
  { ownerId: 1, walletId: 1, deleted: 1 },
  { name: "payer_owner_wallet_idx" }
);

db.payer.createIndex(
  { ownerId: 1, type: 1, deleted: 1 },
  { name: "payer_owner_type_idx" }
);
