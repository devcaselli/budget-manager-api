package br.com.casellisoftware.budgetmanager.application.sharing.boundary;

import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;

import java.util.Objects;

/**
 * Bundles the three source-type repositories ({@code Expense}/{@code Installment}/
 * {@code Subscription}) needed to resolve a {@link br.com.casellisoftware.budgetmanager.domain.sharing.Share}'s
 * {@code sourceName}.
 *
 * <p>Named-field param object instead of three same-shaped positional
 * repository parameters — the previous {@code ShareOutputAssembler}/
 * {@code ShareSourceNameResolver} signatures made it possible to silently
 * transpose {@code installmentRepository}/{@code subscriptionRepository} at
 * a call site (same type shape, adjacent position) without the compiler
 * catching it. Grouping them here removes that risk and gives a single
 * place to extend if a 4th {@code ShareSourceType} is ever added.</p>
 */
public record ShareSourceRepositories(
        ExpenseRepository expenseRepository,
        InstallmentRepository installmentRepository,
        SubscriptionRepository subscriptionRepository
) {

    public ShareSourceRepositories {
        Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        Objects.requireNonNull(subscriptionRepository, "subscriptionRepository must not be null");
    }
}
