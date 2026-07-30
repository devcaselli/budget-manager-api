db.createCollection("share");

db.share.createIndex(
  { ownerId: 1 },
  { name: "share_owner_idx" }
);

db.share.createIndex(
  { sourceType: 1, sourceId: 1, status: 1 },
  {
    name: "share_source_idx",
    unique: true,
    partialFilterExpression: { status: "ACTIVE" }
  }
);

db.share.createIndex(
  { "quotas.payerId": 1, status: 1 },
  { name: "share_payer_idx" }
);
