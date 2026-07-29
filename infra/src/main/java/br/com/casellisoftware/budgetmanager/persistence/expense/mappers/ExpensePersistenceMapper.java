package br.com.casellisoftware.budgetmanager.persistence.expense.mappers;

import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseDocument;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Currency;
import java.util.Set;

/**
 * MapStruct mapper between {@link Expense} and {@link ExpenseDocument}.
 *
 * <p>{@code toDocument} is fully generated — MapStruct flattens {@link Money}
 * into {@code BigDecimal} + {@code String} fields. {@code toDomain} is a default
 * method because reconstructing {@link Money} from two separate document fields
 * (amount + currency) with a fallback requires logic that MapStruct's declarative
 * model doesn't express cleanly.</p>
 */
@Mapper(config = ProjectMapper.class)
public interface ExpensePersistenceMapper {

    // NOTE: expense.details/createdAt/updatedAt (added in the omega-viewer A1 task) are not yet
    // mapped to ExpenseDocument — that's persistence-layer scope deferred to task A5.
    // unmappedSourcePolicy is relaxed to IGNORE at the method level (instead of the project-wide
    // ERROR) only for these two methods, only to unblock A1; not a semantic decision to drop them.
    @BeanMapping(unmappedSourcePolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "cost", source = "expense.cost.amount")
    @Mapping(target = "remaining", source = "expense.remaining.amount")
    @Mapping(target = "currency", expression = "java(expense.getCost().currency().getCurrencyCode())")
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "creditCardId", source = "expense.creditCardId")
    @Mapping(target = "installmentId", source = "expense.installmentId")
    @Mapping(target = "hidden", source = "expense.hidden")
    ExpenseDocument toDocument(Expense expense);

    // NOTE: see toDocument(Expense) above — same deferred-to-A5 reasoning.
    @BeanMapping(unmappedSourcePolicy = ReportingPolicy.IGNORE)
    @Mapping(target = "cost", source = "expense.cost.amount")
    @Mapping(target = "remaining", source = "expense.remaining.amount")
    @Mapping(target = "currency", expression = "java(expense.getCost().currency().getCurrencyCode())")
    @Mapping(target = "version", source = "version")
    @Mapping(target = "creditCardId", source = "expense.creditCardId")
    @Mapping(target = "installmentId", source = "expense.installmentId")
    @Mapping(target = "hidden", source = "expense.hidden")
    ExpenseDocument toDocument(Expense expense, Long version);

    default Expense toDomain(ExpenseDocument document) {
        Currency currency;
        if (document.getCurrency() == null) {
            log().warn("Document id={} has no currency — falling back to {}",
                    document.getId(), Money.DEFAULT_CURRENCY);
            currency = Money.DEFAULT_CURRENCY;
        } else {
            currency = Currency.getInstance(document.getCurrency());
        }
        return Expense.rebuild(
                document.getId(),
                document.getWalletId(),
                document.getCreditCardId(),
                document.getName(),
                Money.of(document.getCost(), currency),
                Money.of(document.getRemaining(), currency),
                document.getPurchaseDate(),
                document.getPaymentIds(),
                document.getFlag() == null ? FlagEnum.NONE : document.getFlag(),
                document.isHidden(),
                document.getInstallmentId(),
                document.getOwnerId() == null ? Expense.LEGACY_OWNER_ID : document.getOwnerId(),
                document.getSourcePendingId(),
                document.getTagIds() == null ? Set.of() : document.getTagIds(),
                null,
                null,
                null
        );
    }

    private static Logger log() {
        return LoggerFactory.getLogger(ExpensePersistenceMapper.class);
    }
}
