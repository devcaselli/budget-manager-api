package br.com.casellisoftware.budgetmanager.application.expense.usecase;

import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.FindCreditCardByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.ExpenseOutputAssembler;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.PatchExpenseBoundary;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.PatchExpenseInput;
import br.com.casellisoftware.budgetmanager.application.expense.boundary.PatchExpenseInputAssembler;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpensePatch;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.Set;

public class PatchExpenseUseCase implements PatchExpenseBoundary {

    private static final Logger log = LoggerFactory.getLogger(PatchExpenseUseCase.class);

    private final ExpenseRepository expenseRepository;
    private final TagRepository tagRepository;
    private final FindCreditCardByIdBoundary findCreditCardByIdBoundary;

    public PatchExpenseUseCase(ExpenseRepository expenseRepository, TagRepository tagRepository,
                               FindCreditCardByIdBoundary findCreditCardByIdBoundary) {
        this.expenseRepository = Objects.requireNonNull(expenseRepository, "expenseRepository must not be null");
        this.tagRepository = Objects.requireNonNull(tagRepository, "tagRepository must not be null");
        this.findCreditCardByIdBoundary = Objects.requireNonNull(
                findCreditCardByIdBoundary, "findCreditCardByIdBoundary must not be null");
    }

    @Override
    public ExpenseOutput execute(PatchExpenseInput input) {
        log.info("Patching expense id={}", input.id());

        Expense existing = expenseRepository.findById(input.id(), input.ownerId())
                .orElseThrow(() -> new ExpenseNotFoundException(input.id()));

        // Validate every tagId exists and belongs to the owner before applying patch (single
        // batched round-trip instead of one existsByIdAndOwner call per tagId).
        Set<String> tagIds = input.tagIds();
        if (tagIds != null && !tagIds.isEmpty()) {
            var existingIds = tagRepository.findExistingIds(tagIds, input.ownerId());
            for (String tagId : tagIds) {
                if (!existingIds.contains(tagId)) {
                    throw new TagNotFoundException(tagId);
                }
            }
        }

        // Never trust the client-supplied creditCardId: confirm it exists and belongs to the
        // owner before applying it. findCreditCardByIdBoundary throws CreditCardNotFoundException
        // for missing/cross-owner ids, mirroring the tagIds defensive check above.
        if (input.creditCardId() != null) {
            findCreditCardByIdBoundary.findById(input.creditCardId(), input.ownerId());
        }

        ExpensePatch patch = PatchExpenseInputAssembler.toPatch(input);
        log.debug("Applying expense patch id={}, fields={}", input.id(), patch.appliedFieldNames());
        Expense patched = existing.patch(patch);

        Expense saved = expenseRepository.save(patched);
        log.info("Expense patched successfully, id={}", saved.getId());

        return ExpenseOutputAssembler.from(saved);
    }
}
