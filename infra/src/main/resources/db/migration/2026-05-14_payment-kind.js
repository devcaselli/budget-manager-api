db.payment.updateMany(
  { kind: { $exists: false } },
  { $set: { kind: "NORMAL", payerId: null, shareId: null, reversal: false, reversedPaymentId: null } }
);

db.payment.createIndex({ ownerId: 1, kind: 1 }, { name: "payment_owner_kind_idx" });
db.payment.createIndex({ shareId: 1 }, { name: "payment_share_idx", sparse: true });
db.payment.createIndex({ payerId: 1 }, { name: "payment_payer_idx", sparse: true });
db.payment.createIndex({ reversedPaymentId: 1 }, { name: "payment_reversed_idx", sparse: true });
