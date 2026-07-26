package br.com.casellisoftware.budgetmanager.rest.sharing.dtos;

import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 3 (Improvement Shares): {@code isAmountConsistent()} mirrors
 * {@code Share.balanceTolerance(int)} — same formula, same coherence with the
 * domain check it previews. See {@code SaveShareUseCaseTest} and
 * {@code ShareTest} for the full worked-example rationale.
 */
class ShareRequestDtoTest {

    @Test
    void isAmountConsistent_exactMatch_isTrue() {
        ShareRequestDto dto = requestOf("100.00", "40.00", List.of(quotaOf("60.00")));

        assertThat(dto.isAmountConsistent()).isTrue();
    }

    @Test
    void isAmountConsistent_threeQuotaPercentageRounding_withinScaledTolerance_isTrue() {
        // 33.33% / 33.33% / 33.34% of 300.00 -> 99.99 + 99.99 + 100.02 = 300.00 exactly.
        ShareRequestDto dto = requestOf("300.00", "0", List.of(
                quotaOf("99.99"), quotaOf("99.99"), quotaOf("100.02")));

        assertThat(dto.isAmountConsistent()).isTrue();
    }

    @Test
    void isAmountConsistent_sevenQuotaWorstCaseRoundingDrift_withinScaledTolerance_isTrue() {
        // 14.2857...% x 7 of 1000.00, each rounded to the cent -> 142.86 x 7 = 1000.02,
        // a 0.02 drift. Old fixed 0.01 tolerance would reject this; scaled tolerance
        // 0.01 * (7+1) = 0.08 accepts it.
        List<ShareQuotaRequestDto> quotas = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            quotas.add(quotaOf("142.86"));
        }
        ShareRequestDto dto = requestOf("1000.00", "0", quotas);

        assertThat(dto.isAmountConsistent()).isTrue();
    }

    @Test
    void isAmountConsistent_genuineTypo_stillFalseDespiteScaledTolerance() {
        // 50.00 + 60.00 = 110.00 vs a 100.00 total -- a real 10.00 mismatch, not
        // rounding drift. Scaled tolerance for 2 quotas is only 0.01*(2+1)=0.03.
        ShareRequestDto dto = requestOf("100.00", "0", List.of(quotaOf("50.00"), quotaOf("60.00")));

        assertThat(dto.isAmountConsistent()).isFalse();
    }

    private static ShareRequestDto requestOf(String totalAmount, String ownerShare, List<ShareQuotaRequestDto> quotas) {
        return new ShareRequestDto(
                "wallet-1",
                ShareSourceType.EXPENSE,
                "expense-1",
                new BigDecimal(totalAmount),
                "BRL",
                new BigDecimal(ownerShare),
                quotas
        );
    }

    private static ShareQuotaRequestDto quotaOf(String amount) {
        return new ShareQuotaRequestDto("payer-1", null, new BigDecimal(amount));
    }
}
