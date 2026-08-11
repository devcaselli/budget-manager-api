package br.com.casellisoftware.budgetmanager.rest.viewer;

import br.com.casellisoftware.budgetmanager.domain.bullet.Bullet;
import br.com.casellisoftware.budgetmanager.domain.bullet.BulletRepository;
import br.com.casellisoftware.budgetmanager.domain.expense.Expense;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.payment.Payment;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.sharing.Share;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareRepository;
import br.com.casellisoftware.budgetmanager.domain.sharing.ShareSourceType;
import br.com.casellisoftware.budgetmanager.persistence.bullet.BulletDocument;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.CreditCardDocument;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseDocument;
import br.com.casellisoftware.budgetmanager.persistence.installment.InstallmentDocument;
import br.com.casellisoftware.budgetmanager.persistence.payment.PaymentDocument;
import br.com.casellisoftware.budgetmanager.persistence.sharing.ShareDocument;
import br.com.casellisoftware.budgetmanager.persistence.wallet.WalletDocument;
import br.com.casellisoftware.budgetmanager.support.MongoQueryCounter;
import br.com.casellisoftware.budgetmanager.support.MongoQueryCounterConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D5 — REST integration coverage for {@code GET /viewer/expenses/{id}}: real Mongo
 * (Testcontainers), real HTTP request (MockMvc), real persisted documents — no mocks.
 *
 * <p>The central goal of this suite (not incidental) is locking in {@link
 * br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceResolver}'s
 * "no N+1" guarantee with a real query count: {@link #findExpenseViewer_queryCountDoesNotScaleWithPaymentCount()}
 * proves the same Mongo command count for 1 payment vs 10+ payments/bullets/shares.</p>
 *
 * <p>Owner isolation: {@code app.security.enabled=false} resolves every MockMvc request to
 * {@code AuthenticatedUser.LEGACY_OWNER_ID} (see {@code TestPermitAllSecurityConfiguration}) —
 * there is no way to simulate a second HTTP caller with a different owner here. The
 * "belongs to another owner" 404 case is proven by persisting the fixture directly with a
 * different {@code ownerId} via the repository, then hitting the endpoint as the fixed legacy
 * caller — mirrors {@code EnhancedIngestEndToEndTest}'s documented approach.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(MongoQueryCounterConfiguration.class)
class ExpenseViewerControllerIntegrationTest {

    private static final String OWNER = br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser.LEGACY_OWNER_ID;
    private static final String OTHER_OWNER = "other-owner";
    private static final String WALLET_ID = "wallet-1";
    private static final String CREDIT_CARD_ID = "cc-1";

    private static final Class<?>[] DOCUMENT_TYPES = {
            BulletDocument.class,
            CreditCardDocument.class,
            ExpenseDocument.class,
            InstallmentDocument.class,
            PaymentDocument.class,
            ShareDocument.class,
            WalletDocument.class
    };

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private InstallmentRepository installmentRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private BulletRepository bulletRepository;

    @Autowired
    private ShareRepository shareRepository;

    @Autowired
    private MongoQueryCounter queryCounter;

    @BeforeEach
    void setUp() {
        for (Class<?> documentType : DOCUMENT_TYPES) {
            mongoOperations.remove(new Query(), documentType);
        }
        queryCounter.reset();
    }

    @Test
    void findExpenseViewer_happyPath_returnsFullPayload() throws Exception {
        Expense expense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Groceries", Money.of("150.00"),
                        LocalDate.now().minusDays(2), FlagEnum.NONE, false, null, OWNER));

        Bullet bullet = bulletRepository.save(
                Bullet.create("Food", Money.of("500.00"), Money.of("350.00"), WALLET_ID, FlagEnum.NONE, OWNER));

        Payment payment = paymentRepository.save(
                Payment.create(Money.of("150.00"), Instant.now(), "paid in full", expense.getId(),
                        WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
        expenseRepository.save(expense.pay(payment));

        mockMvc.perform(get("/viewer/expenses/{id}", expense.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(expense.getId()))
                .andExpect(jsonPath("$.name").value("Groceries"))
                .andExpect(jsonPath("$.cost").value(150.00))
                .andExpect(jsonPath("$.walletId").value(WALLET_ID))
                .andExpect(jsonPath("$.creditCardId").value(CREDIT_CARD_ID))
                .andExpect(jsonPath("$.hidden").value(false))
                .andExpect(jsonPath("$.paymentTrace.length()").value(1))
                .andExpect(jsonPath("$.paymentTrace[0].id").value(payment.getId()))
                .andExpect(jsonPath("$.paymentTrace[0].bulletId").value(bullet.getId()))
                .andExpect(jsonPath("$.paymentTrace[0].bulletDescription").value("Food"))
                .andExpect(jsonPath("$.paymentTrace[0].reversal").value(false))
                .andExpect(jsonPath("$.refs.length()").value(0));
    }

    @Test
    void findExpenseViewer_notFound_returns404() throws Exception {
        mockMvc.perform(get("/viewer/expenses/{id}", "does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Expense not found"));
    }

    @Test
    void findExpenseViewer_belongsToAnotherOwner_returns404() throws Exception {
        Expense otherOwnersExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Not yours", Money.of("50.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, null, OTHER_OWNER));

        mockMvc.perform(get("/viewer/expenses/{id}", otherOwnersExpense.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void findExpenseViewer_withInstallmentLink_showsNavigationRef() throws Exception {
        Installment installment = installmentRepository.save(Installment.create(
                "Notebook", Money.of("6000.00"), Money.of("1000.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, null, WALLET_ID,
                java.time.YearMonth.now(), FlagEnum.NONE, java.time.Clock.systemDefaultZone(), OWNER));

        Expense linkedExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Notebook installment", Money.of("1000.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, installment.getId(), OWNER));

        mockMvc.perform(get("/viewer/expenses/{id}", linkedExpense.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refs.length()").value(1))
                .andExpect(jsonPath("$.refs[0].type").value("INSTALLMENT"))
                .andExpect(jsonPath("$.refs[0].id").value(installment.getId()));
    }

    @Test
    void findExpenseViewer_withoutInstallmentLink_showsNoNavigationRef() throws Exception {
        Expense plainExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Standalone", Money.of("80.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, null, OWNER));

        mockMvc.perform(get("/viewer/expenses/{id}", plainExpense.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refs.length()").value(0));
    }

    /**
     * The central assertion of this task: {@link
     * br.com.casellisoftware.budgetmanager.application.viewer.usecase.PaymentTraceResolver}
     * issues a fixed number of Mongo commands regardless of how many payments/bullets/shares
     * are attached to the expense — proof of batch resolution, not per-payment lookups.
     *
     * <p>Both scenarios have an active Share (so every query <b>type</b> {@code
     * PaymentTraceResolver} can issue — expense-scoped payments, share-scoped payments,
     * bullet batch resolution, share batch resolution — fires in both), which isolates
     * payment/bullet <b>count</b> as the only variable: scenario A has 1 payment/1 bullet,
     * scenario B has 10 payments (5 distinct bullets, one reversed, some share-sourced) on a
     * different expense in the same suite run. Both must produce the identical Mongo command
     * count for the same GET request — if {@code PaymentTraceResolver} regressed to a
     * per-payment/per-bullet loop, scenario B's count would be strictly greater than
     * scenario A's. (An earlier version of this test omitted the Share from scenario A and
     * saw a false-positive-looking +1 in scenario B — that delta was {@code
     * findAllByShareIds} firing for the first time, a new query <i>type</i> from adding a
     * Share at all, not an N+1 from payment count — hence pinning the Share in both.)</p>
     */
    @Test
    void findExpenseViewer_queryCountDoesNotScaleWithPaymentCount() throws Exception {
        Expense smallExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Small", Money.of("500.00"),
                        LocalDate.now().minusDays(5), FlagEnum.NONE, false, null, OWNER));
        Bullet smallBullet = bulletRepository.save(
                Bullet.create("Bullet A", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER));
        Payment onlyPayment = paymentRepository.save(
                Payment.create(Money.of("100.00"), Instant.now(), "single payment", smallExpense.getId(),
                        WALLET_ID, smallBullet.getId(), FlagEnum.NONE, OWNER));
        expenseRepository.save(smallExpense.pay(onlyPayment));
        shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.EXPENSE,
                smallExpense.getId(),
                Money.of("200.00"),
                Money.of("100.00"),
                List.of(new Share.ShareQuotaAllocation("payer-0", Money.of("100.00"))),
                OWNER,
                Instant.now()
        ));

        queryCounter.reset();
        mockMvc.perform(get("/viewer/expenses/{id}", smallExpense.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTrace.length()").value(1));
        int queryCountForOnePayment = queryCounter.get();

        // Scenario B — same shape of request, far more relational fan-out underneath.
        Expense bigExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Big", Money.of("5000.00"),
                        LocalDate.now().minusDays(5), FlagEnum.NONE, false, null, OWNER));

        List<Bullet> bullets = List.of(
                bulletRepository.save(Bullet.create("Bullet B1", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B2", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B3", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B4", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B5", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER))
        );

        Share share = shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.EXPENSE,
                bigExpense.getId(),
                Money.of("300.00"),
                Money.of("150.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("150.00"))),
                OWNER,
                Instant.now()
        ));

        Expense runningExpense = bigExpense;
        Payment firstPayment = null;
        for (int i = 0; i < 10; i++) {
            Bullet bullet = bullets.get(i % bullets.size());
            Payment payment;
            if (i == 0) {
                payment = paymentRepository.save(
                        Payment.create(Money.of("50.00"), Instant.now(), "payment " + i, bigExpense.getId(),
                                WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
                firstPayment = payment;
            } else if (i == 9) {
                // A reversal of the first payment — exercises the reversedPaymentIds branch.
                payment = paymentRepository.save(
                        Payment.createReversal(firstPayment, Instant.now(), "reversal", OWNER));
            } else if (i % 3 == 0) {
                // Share-sourced payer payment carrying shareId but no expenseId (the exact
                // shape PaymentTraceResolver's javadoc calls out as the union's second source).
                payment = paymentRepository.save(
                        Payment.createShared(Money.of("30.00"), Instant.now(), "shared " + i, null,
                                WALLET_ID, bullet.getId(), "payer-" + i, share.getId(), FlagEnum.NONE, OWNER));
            } else {
                payment = paymentRepository.save(
                        Payment.create(Money.of("40.00"), Instant.now(), "payment " + i, bigExpense.getId(),
                                WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
            }
            if (payment.getExpenseId() != null) {
                runningExpense = expenseRepository.save(runningExpense.pay(payment));
            }
        }

        queryCounter.reset();
        mockMvc.perform(get("/viewer/expenses/{id}", bigExpense.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTrace.length()").value(10));
        int queryCountForTenPayments = queryCounter.get();

        org.assertj.core.api.Assertions.assertThat(queryCountForTenPayments)
                .as("Mongo command count must not scale with payment/bullet/share fan-out — "
                        + "%d commands for 1 payment vs %d commands for 10 payments+5 bullets+1 share",
                        queryCountForOnePayment, queryCountForTenPayments)
                .isEqualTo(queryCountForOnePayment);
    }
}
