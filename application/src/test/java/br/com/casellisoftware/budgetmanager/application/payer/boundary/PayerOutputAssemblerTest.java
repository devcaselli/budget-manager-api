package br.com.casellisoftware.budgetmanager.application.payer.boundary;

import br.com.casellisoftware.budgetmanager.application.payer.usecase.PayerAmountDue;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 4 (Improvement Shares): {@code activeShareAmount} exposes an
 * explicit, unambiguous name for the share-only value {@code PayerAmountDueCalculator}
 * already computes (via {@code ShareRepository.findActiveByPayerId}) — no new
 * query, no new join. See {@code backend-tasks.md} Task 4 for the full rationale.
 */
class PayerOutputAssemblerTest {

    private static final Payer PAYER = new Payer(
            "payer-1", "owner-1", "Ana", PayerType.STANDING, null, null, LocalDate.of(2026, 5, 10), false);

    @Test
    void from_structuredAmountDue_activeShareAmountEqualsMonthly() {
        PayerAmountDue amountDue = new PayerAmountDue(Money.of("75.00"), Money.of("300.00"));

        PayerOutput output = PayerOutputAssembler.from(PAYER, amountDue);

        assertThat(output.activeShareAmount()).isEqualTo(Money.of("75.00"));
        assertThat(output.activeShareAmount()).isEqualTo(output.monthlyAmount());
        assertThat(output.amountDue()).isEqualTo(Money.of("75.00"));
        assertThat(output.journeyAmount()).isEqualTo(Money.of("300.00"));
    }

    @Test
    void from_structuredAmountDue_noActiveShare_activeShareAmountIsZero() {
        PayerAmountDue amountDue = PayerAmountDue.zero();

        PayerOutput output = PayerOutputAssembler.from(PAYER, amountDue);

        assertThat(output.activeShareAmount()).isEqualTo(Money.zero());
    }

    @Test
    void from_legacyMoneyOverload_activeShareAmountCarriesTheSameValue() {
        // Legacy path (no structured PayerAmountDue on hand) — must still compile
        // and produce a coherent, non-null activeShareAmount rather than regress
        // the callers that use this overload.
        PayerOutput output = PayerOutputAssembler.from(PAYER, Money.of("20.00"));

        assertThat(output.activeShareAmount()).isEqualTo(Money.of("20.00"));
        assertThat(output.amountDue()).isEqualTo(Money.of("20.00"));
        assertThat(output.monthlyAmount()).isEqualTo(Money.of("20.00"));
        assertThat(output.journeyAmount()).isEqualTo(Money.of("20.00"));
    }
}
