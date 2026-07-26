package br.com.casellisoftware.budgetmanager.rest.sharing;

import br.com.casellisoftware.budgetmanager.application.sharing.boundary.ShareOutput;
import br.com.casellisoftware.budgetmanager.application.sharing.usecase.FindAllSharesByOwnerUseCase;
import br.com.casellisoftware.budgetmanager.application.sharing.usecase.FindWalletSharesUseCase;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.Payer;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerRepository;
import br.com.casellisoftware.budgetmanager.domain.payer.PayerType;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareStatus;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.rest.sharing.dtos.ShareResponseDto;
import br.com.casellisoftware.budgetmanager.rest.sharing.mappers.ShareRestMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Task 2 (Improvement Shares) — proves field-for-field parity between the two
 * share-listing endpoints for the same ACTIVE, effective-for-month share:
 * {@code GET /wallets/{id}/shares} ({@link FindWalletSharesUseCase}) and
 * {@code GET /shares} ({@link FindAllSharesByOwnerUseCase}).
 *
 * <p>Both use cases resolve {@code payerNameById} the same way, resolve
 * {@code sourceNameById} via the same {@code ShareSourceNameResolver}, and
 * call the same {@code ShareOutputAssembler.from(share, payerNameById,
 * sourceNameById)} overload — so parity should already hold structurally
 * after Task 1. This test proves it end-to-end through the real
 * {@link ShareRestMapper} (same bean, same {@code toResponse} both
 * controllers use), rather than just asserting it by reading the code, and
 * guards against future regression (e.g. one call-site accidentally
 * switching to a partial assembler overload).</p>
 */
@ExtendWith(MockitoExtension.class)
class ShareEndpointParityTest {

    private static final String OWNER = "legacy";
    private static final String WALLET_ID = "wallet-jun";
    private static final String SUB_ID = "sub-netflix";
    private static final Instant CREATED_AT = Instant.parse("2026-05-01T00:00:00Z");

    @Mock
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private InstallmentRepository installmentRepository;
    @Mock
    private ShareRepository shareRepository;
    @Mock
    private PayerRepository payerRepository;
    @Mock
    private ExpenseRepository expenseRepository;

    private FindWalletSharesUseCase walletSharesUseCase;
    private FindAllSharesByOwnerUseCase allSharesByOwnerUseCase;
    private final ShareRestMapper mapper = new ShareRestMapper();

    @BeforeEach
    void setUp() {
        walletSharesUseCase = new FindWalletSharesUseCase(findWalletDomainByIdBoundary, subscriptionRepository,
                installmentRepository, shareRepository, payerRepository, expenseRepository);
        allSharesByOwnerUseCase = new FindAllSharesByOwnerUseCase(shareRepository, payerRepository,
                expenseRepository, installmentRepository, subscriptionRepository);
    }

    @Test
    void walletScopedAndOwnerScoped_sameActiveShare_produceIdenticalShareResponseDto() {
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share share = subscriptionShare();

        // --- wallet-scoped path (GET /wallets/{id}/shares) ---
        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        when(installmentRepository.findActiveAffecting(wallet.getEffectiveMonth(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, share));

        // --- owner-scoped path (GET /shares) ---
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(share));

        // --- shared resolution stubs (both paths hit these) ---
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(subscriptionRepository.findAllByIds(Set.of(SUB_ID), OWNER)).thenReturn(Map.of(SUB_ID, subscription()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        List<ShareOutput> ownerScoped = allSharesByOwnerUseCase.execute(OWNER);

        assertThat(walletScoped).hasSize(1);
        assertThat(ownerScoped).hasSize(1);

        ShareOutput walletOutput = walletScoped.get(0);
        ShareOutput ownerOutput = ownerScoped.get(0);

        // Field-for-field ShareOutput parity, including sourceName (Task 1).
        assertThat(walletOutput).usingRecursiveComparison().isEqualTo(ownerOutput);

        // And the REST-facing shape (same mapper, same method) matches too.
        ShareResponseDto walletResponse = mapper.toResponse(walletOutput);
        ShareResponseDto ownerResponse = mapper.toResponse(ownerOutput);
        assertThat(walletResponse).usingRecursiveComparison().isEqualTo(ownerResponse);

        // Spot-check the fields the acceptance criteria calls out explicitly.
        assertThat(walletResponse.sourceName()).isEqualTo("Netflix").isEqualTo(ownerResponse.sourceName());
        assertThat(walletResponse.quotas().get(0).payerName()).isEqualTo("Mauro")
                .isEqualTo(ownerResponse.quotas().get(0).payerName());
        assertThat(walletResponse.ownerRatio()).isEqualByComparingTo(ownerResponse.ownerRatio());
        assertThat(walletResponse.status()).isEqualTo(ShareStatus.ACTIVE).isEqualTo(ownerResponse.status());
    }

    @Test
    void walletScoped_stoppedFromCurrentMonth_isExcluded_whileOwnerScoped_stillListsIt() {
        // Regression guard for the filter itself (not touched by Task 2, but the
        // acceptance criteria requires proving it still holds): the wallet-scoped
        // endpoint filters ACTIVE + effective-for-month; the owner-scoped endpoint
        // has no such filter (that's the documented, non-blocking follow-up — the
        // frontend filters client-side for its history view). A share stopped from
        // the wallet's current month must disappear from the wallet-scoped list but
        // still appear in the owner-scoped list, proving the two endpoints are
        // deliberately NOT identical in filtering — only in field shape.
        Wallet wallet = wallet(WALLET_ID, YearMonth.of(2026, 6));
        Share stopped = subscriptionShare().stopFrom(YearMonth.of(2026, 6));

        when(findWalletDomainByIdBoundary.findById(WALLET_ID, OWNER)).thenReturn(wallet);
        when(subscriptionRepository.findActiveFor(wallet.getEffectiveMonth(), SubscriptionState.PRODUCTION, OWNER))
                .thenReturn(List.of(subscription()));
        when(installmentRepository.findActiveAffecting(wallet.getEffectiveMonth(), OWNER)).thenReturn(List.of());
        when(shareRepository.findActiveBySourceIds(ShareSourceType.SUBSCRIPTION, List.of(SUB_ID), OWNER))
                .thenReturn(Map.of(SUB_ID, stopped));
        when(shareRepository.findAllByOwner(OWNER)).thenReturn(List.of(stopped));
        when(payerRepository.findAllByIdsIn(Set.of("payer-mauro"), OWNER)).thenReturn(List.of(payer()));
        when(subscriptionRepository.findAllByIds(Set.of(SUB_ID), OWNER)).thenReturn(Map.of(SUB_ID, subscription()));

        List<ShareOutput> walletScoped = walletSharesUseCase.execute(WALLET_ID, OWNER);
        List<ShareOutput> ownerScoped = allSharesByOwnerUseCase.execute(OWNER);

        assertThat(walletScoped).isEmpty();
        assertThat(ownerScoped).hasSize(1);
    }

    private static Wallet wallet(String id, YearMonth month) {
        return new Wallet(
                id,
                "wallet",
                Money.of("1000.00"),
                Money.of("1000.00"),
                LocalDate.of(2026, 5, 1),
                null,
                false,
                month,
                WalletState.PRODUCTION,
                FlagEnum.NONE
        );
    }

    private static Subscription subscription() {
        return Subscription.rebuild(
                SUB_ID,
                "Netflix",
                Currency.getInstance("BRL"),
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(new SubscriptionVersion(YearMonth.of(2026, 5), Money.of("100.00"))),
                FlagEnum.NONE
        );
    }

    private static Share subscriptionShare() {
        return Share.create(
                "wallet-maio",
                ShareSourceType.SUBSCRIPTION,
                SUB_ID,
                Money.of("100.00"),
                Money.of("50.00"),
                List.of(new Share.ShareQuotaAllocation("payer-mauro", Money.of("50.00"))),
                OWNER,
                CREATED_AT
        );
    }

    private static Payer payer() {
        return new Payer("payer-mauro", OWNER, "Mauro", PayerType.STANDING, null, null,
                LocalDate.of(2026, 5, 10), false);
    }
}
