package br.com.casellisoftware.budgetmanager.application.expense.boundary;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public record ExpenseOutput(
        String id,
        String name,
        BigDecimal cost,
        LocalDate purchaseDate,
        BigDecimal remaining,
        String walletId,
        String bulletId,
        String creditCardId,
        boolean installment,
        Integer installmentNumber,
        String installmentId,
        List<String> paymentIds,
        FlagEnum flag,
        Set<String> tagIds,
        String details
) {
    public ExpenseOutput(String id,
                         String name,
                         BigDecimal cost,
                         LocalDate purchaseDate,
                         BigDecimal remaining,
                         String walletId,
                         String bulletId,
                         String creditCardId,
                         boolean installment,
                         Integer installmentNumber,
                         String installmentId,
                         List<String> paymentIds,
                         FlagEnum flag,
                         Set<String> tagIds) {
        this(id, name, cost, purchaseDate, remaining, walletId, bulletId, creditCardId, installment, installmentNumber, installmentId, paymentIds, flag, tagIds, null);
    }

    public ExpenseOutput(String id,
                         String name,
                         BigDecimal cost,
                         LocalDate purchaseDate,
                         String walletId,
                         String creditCardId,
                         BigDecimal remaining,
                         List<String> paymentIds,
                         FlagEnum flag) {
        this(id, name, cost, purchaseDate, remaining, walletId, null, creditCardId, false, null, null, paymentIds, flag, Set.of(), null);
    }

    public ExpenseOutput(String id,
                         String name,
                         BigDecimal cost,
                         LocalDate purchaseDate,
                         BigDecimal remaining,
                         String walletId,
                         String bulletId,
                         String creditCardId,
                         boolean installment,
                         Integer installmentNumber,
                         List<String> paymentIds,
                         FlagEnum flag) {
        this(id, name, cost, purchaseDate, remaining, walletId, bulletId, creditCardId, installment, installmentNumber, null, paymentIds, flag, Set.of(), null);
    }
}
