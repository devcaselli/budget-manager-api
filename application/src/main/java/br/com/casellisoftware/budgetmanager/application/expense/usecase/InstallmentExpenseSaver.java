package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseInput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNumberPolicy;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;

import java.util.Objects;

/**
 * Screen-facing entry point for saving an installment expense: unpacks the web-scoped
 * {@link Wallet}/{@link ExpenseInput} pair into the primitives
 * {@link InstallmentExpenseFactoryCollaborator} needs, always passing
 * {@code sourcePendingId = null} (installments created from the screen have no ingest
 * origin). Delegates the actual Expense-source/Installment/Expense-child creation to the
 * collaborator — see its Javadoc for the {@code sourcePendingId} bug this extraction fixed.
 */
public class InstallmentExpenseSaver {

    private final InstallmentExpenseFactoryCollaborator collaborator;

    public InstallmentExpenseSaver(InstallmentExpenseFactoryCollaborator collaborator) {
        this.collaborator = Objects.requireNonNull(collaborator, "collaborator must not be null");
    }

    public ExpenseOutput save(Wallet wallet, ExpenseInput input) {
        Objects.requireNonNull(wallet, "wallet must not be null");
        Objects.requireNonNull(input, "input must not be null");

        Integer installmentNumber = Objects.requireNonNull(
                input.installmentNumber(),
                "installmentNumber must not be null when installment is true"
        );
        InstallmentNumberPolicy.validate(installmentNumber);

        return collaborator.create(
                wallet.getId(),
                wallet.getEffectiveMonth(),
                input.creditCardId(),
                input.name(),
                Money.of(input.cost(), wallet.getBudget().currency()),
                input.purchaseDate(),
                input.flag(),
                input.ownerId(),
                installmentNumber,
                null
        );
    }
}
