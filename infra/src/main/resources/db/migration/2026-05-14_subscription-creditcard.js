// Migration: Powerful Payments — Pilar 4 (Subscription + CreditCard)
//
// Adds `creditCardId` to existing subscription documents. Sets to null for
// pre-feature documents (rebuild path accepts null for back-compat); new
// subscriptions created via the REST API must provide a non-blank creditCardId
// enforced by the domain factory.
//
// Idempotent: only documents missing the field are touched.
db.subscription.updateMany(
  { creditCardId: { $exists: false } },
  { $set: { creditCardId: null } }
);

// Index to back DeleteCreditCardByIdUseCase.existsActiveByCreditCardId and
// future read paths that filter by credit card scope.
db.subscription.createIndex(
  { ownerId: 1, creditCardId: 1 },
  { name: "subscription_owner_creditcard_idx" }
);
