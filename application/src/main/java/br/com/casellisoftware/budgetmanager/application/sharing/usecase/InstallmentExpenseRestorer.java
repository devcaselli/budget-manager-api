package br.com.casellisoftware.budgetmanager.application.sharing.usecase;

import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;

import java.time.Clock;
import java.util.Objects;

/**
 * Restores an installment's per-month expense-child to the full
 * {@code installmentValue}, undoing whatever ratio reduction
 * {@code SaveShareUseCase#cascadeInstallmentExpense} previously applied.
 *
 * <p>Extracted from {@code RevertShareUseCase#restoreInstallmentExpense}
 * (byte-for-byte, no logic change) so it can be shared with
 * {@code StopWalletShareUseCase}, which needs the identical restoration when
 * a stop covers the installment's own source month (C7). Single writer for
 * this invariant instead of two divergent copies.</p>
 */
public class InstallmentExpenseRestorer {

    private final InstallmentRepository installmentRepository;
    private final ExpenseRepository expenseRepository;
    private final Clock clock;

    public InstallmentExpenseRestorer(InstallmentRepository installmentRepository,
                                      ExpenseRepository expenseRepository,
                                      Clock clock) {
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Standalone installments (no {@code sourceWalletId}) have no per-month
     * expense — no-op. Otherwise restores the expense-child in-place if found
     * (preserving id, paymentIds, tags and history), or recreates it if it was
     * somehow deleted. Either way the child ends up visible ({@code hidden = false})
     * and at the full {@code installmentValue}.
     */
    public void restore(String installmentId, String ownerId) {
        Installment installment = installmentRepository.findById(installmentId, ownerId)
                .orElseThrow(() -> new InstallmentNotFoundException(installmentId));
        if (installment.getSourceWalletId() == null) {
            return;
        }
        Expense template = expenseRepository.findByInstallmentId(installment.getId(), ownerId).orElse(null);
        if (template != null) {
            // Restore in-place: preserve expense identity (id, payments, history) and
            // simply revert the financial fields to the full installment value.
            Expense restored = template.restoreAmount(installment.getInstallmentValue());
            expenseRepository.save(restored);
            return;
        }
        Expense replacement = Expense.create(
                installment.getSourceWalletId(),
                installment.getCreditCardId(),
                installment.getDescription(),
                installment.getInstallmentValue(),
                installment.getPurchaseDate(),
                installment.getFlag(),
                false,
                installment.getId(),
                ownerId
        );
        expenseRepository.save(replacement);
    }
}
