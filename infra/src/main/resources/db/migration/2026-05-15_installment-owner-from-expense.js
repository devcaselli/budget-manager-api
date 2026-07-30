// Migration: backfill installment.ownerId from the source expense.
//
// Bug: InstallmentFactory.fromExpense() was calling Installment.create() through
// an overload that defaulted ownerId to "legacy", so installments created via
// POST /expenses (installment=true) carried ownerId="legacy" while the owner
// they belonged to had their real ownerId. As a result SaveShareUseCase could
// not find the installment for the authenticated owner (findById(id, ownerId)
// returned empty) and the share creation failed with InstallmentNotFoundException.
//
// Idempotent: only rewrites docs whose ownerId is "legacy" AND whose source
// expense exists with a non-legacy ownerId. Standalone installments (no
// sourceExpenseId) are left untouched because their ownerId was always set
// correctly via SaveStandaloneInstallmentUseCase.

const affected = db.installment.find(
    { ownerId: "legacy", sourceExpenseId: { $ne: null } },
    { _id: 1, sourceExpenseId: 1 }
).toArray();

print("Found " + affected.length + " legacy-owned installments linked to an expense");

let fixed = 0;
let orphans = 0;
affected.forEach(function (inst) {
    const expense = db.expense.findOne(
        { _id: inst.sourceExpenseId },
        { ownerId: 1 }
    );
    if (!expense || !expense.ownerId || expense.ownerId === "legacy") {
        orphans += 1;
        return;
    }
    db.installment.updateOne(
        { _id: inst._id },
        { $set: { ownerId: expense.ownerId } }
    );
    fixed += 1;
});

print("Fixed " + fixed + " installment(s). Skipped " + orphans + " orphan/legacy expense(s).");
