// One-shot Mongo migration for the Installments feature rollout.
// Wipes the existing `expense` collection because the new `creditCardId`
// field is mandatory and the existing PREVIEW/REVIEW data was test-only.
//
// Safety contract:
// 1. Run only with BUDGET_ALLOW_WIPE=staging (or another pre-agreed fingerprint).
// 2. Always create a backup collection before dropping.
// 3. Emit host + count for operator traceability.
//
// Verification plan:
// 1. Set BUDGET_ALLOW_WIPE=staging on the mongo-shell session.
// 2. Expect printed line "Preparing expenseDocument wipe on host=...".
// 3. Confirm `expenseDocument_backup_2026_05_11` exists after run.
// 4. Rollback: db.expenseDocument_backup_2026_05_11.aggregate([{$out: "expenseDocument"}]).

const expectedFingerprint = "staging";
const actualFingerprint = process.env.BUDGET_ALLOW_WIPE;

if (actualFingerprint !== expectedFingerprint) {
    throw new Error(
        "Refusing to drop expenseDocument without BUDGET_ALLOW_WIPE=" + expectedFingerprint
                + ". Current value: " + actualFingerprint
    );
}

const count = db.expenseDocument.countDocuments();
const host = db.serverStatus().host;
print("Preparing expenseDocument wipe on host=" + host + " count=" + count);

if (count > 0) {
    db.expenseDocument.aggregate([
        {$match: {}},
        {$out: "expenseDocument_backup_2026_05_11"}
    ]);
    print("Backup created: expenseDocument_backup_2026_05_11");
}

db.expenseDocument.drop();
print("expenseDocument dropped on host=" + host + " count=" + count);
