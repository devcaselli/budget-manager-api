package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutputAssembler;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentFactory;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNumberPolicy;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Builds an installment-based expense (Expense-source → Installment → Expense-child) from
 * already-resolved primitives, decoupled from any web-scoped input shape.
 *
 * <p>Extracted from {@code InstallmentExpenseSaver} so both the screen's manual save flow
 * (via {@code InstallmentExpenseSaver}, {@code sourcePendingId = null}) and the Enhanced
 * Ingest batch-confirm flow (real {@code sourcePendingId}) share one code path — and one
 * bug fix. {@code InstallmentExpenseSaver.save(...)} used to call the <b>short</b>
 * {@link Expense#create} overload (no {@code sourcePendingId} parameter) on both the source
 * and child expense, so installment-derived expenses never carried their ingest origin. This
 * collaborator uses the <b>long</b> overload (10 args, including {@code sourcePendingId}) on
 * both, matching what the simple (non-installment) sync path already did correctly.</p>
 *
 * <p>Division of the total into per-installment amounts is delegated entirely to
 * {@link InstallmentFactory#fromExpense} — not reimplemented here.</p>
 */
public class InstallmentExpenseFactoryCollaborator {

    private static final Logger log = LoggerFactory.getLogger(InstallmentExpenseFactoryCollaborator.class);

    private final ExpenseRepository expenseRepository;
    private final InstallmentRepository installmentRepository;
    private final Clock clock;

    public InstallmentExpenseFactoryCollaborator(ExpenseRepository expenseRepository,
                                                  InstallmentRepository installmentRepository,
                                                  Clock clock) {
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * Creates the Expense-source, the {@link Installment} (total divided into
     * {@code installmentNumber} parts via {@link InstallmentFactory#fromExpense}), and the
     * Expense-child, all carrying {@code sourcePendingId} (nullable — {@code null} for
     * manually-entered installments from the screen).
     *
     * @param walletId        target wallet id
     * @param effectiveMonth  wallet's effective month, used as the installment's source month
     * @param creditCardId    target credit card id
     * @param name            expense name (same on source and child)
     * @param cost            total cost — divided by {@code installmentNumber}, not a per-installment amount
     * @param purchaseDate    purchase date (same on source and child)
     * @param flag            flag applied to both the source expense and the installment
     * @param ownerId         owner id
     * @param installmentNumber number of installments (validated by {@link InstallmentNumberPolicy})
     * @param sourcePendingId optional ingest-api origin id; {@code null} for screen-originated installments
     */
    public ExpenseOutput create(String walletId,
                                YearMonth effectiveMonth,
                                String creditCardId,
                                String name,
                                Money cost,
                                LocalDate purchaseDate,
                                FlagEnum flag,
                                String ownerId,
                                int installmentNumber,
                                String sourcePendingId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(effectiveMonth, "effectiveMonth must not be null");
        Objects.requireNonNull(creditCardId, "creditCardId must not be null");
        Objects.requireNonNull(cost, "cost must not be null");
        Objects.requireNonNull(purchaseDate, "purchaseDate must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");
        InstallmentNumberPolicy.validate(installmentNumber);

        Expense sourceExpense = expenseRepository.save(Expense.create(
                walletId,
                creditCardId,
                name,
                cost,
                purchaseDate,
                flag,
                true,
                null,
                ownerId,
                sourcePendingId,
                null,
                clock
        ));

        Installment installment = InstallmentFactory.fromExpense(
                sourceExpense,
                installmentNumber,
                effectiveMonth,
                flag,
                clock
        );
        Installment savedInstallment = installmentRepository.save(installment);

        Expense childExpense = Expense.create(
                walletId,
                creditCardId,
                name,
                savedInstallment.getInstallmentValue(),
                purchaseDate,
                flag,
                false,
                savedInstallment.getId(),
                ownerId,
                sourcePendingId,
                null,
                clock
        );
        Expense savedChildExpense = expenseRepository.save(childExpense);

        log.info("Installment expense created expenseId={} installmentId={} sourceExpenseId={} number={} sourcePendingId={}",
                savedChildExpense.getId(), savedInstallment.getId(),
                sourceExpense.getId(), savedInstallment.getInstallmentNumber(), sourcePendingId);

        return ExpenseOutputAssembler.from(savedChildExpense, savedInstallment.getInstallmentNumber());
    }
}
