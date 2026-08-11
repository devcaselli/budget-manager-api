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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D5 — REST integration coverage for {@code GET /viewer/installments/{id}}: real Mongo
 * (Testcontainers), real HTTP request (MockMvc), real persisted documents — no mocks.
 *
 * <p>See {@code ExpenseViewerControllerIntegrationTest}'s class javadoc for the shared
 * rationale on the query-count assertion mechanism and the owner-isolation testing
 * limitation of MockMvc in this codebase (fixed to {@code LEGACY_OWNER_ID}).</p>
 *
 * <p>Installment-specific coverage: the payment trace is resolved via the installment's
 * <b>child expense</b>, not the installment itself (see {@code FindInstallmentViewerUseCase}'s
 * javadoc) — {@link #findInstallmentViewer_withChildExpense_showsDistinctSourceAndChildRefs()}
 * proves the two navigation refs ("Despesa de origem" vs "Despesa da parcela") are both
 * present and correctly labeled when a from-expense installment has both a source expense and
 * a generated child expense, and {@link #findInstallmentViewer_standalone_hasNoChildExpenseRef()}
 * proves a standalone installment (no child expense) omits the child ref entirely.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(MongoQueryCounterConfiguration.class)
class InstallmentViewerControllerIntegrationTest {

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
    void findInstallmentViewer_happyPath_returnsFullPayload() throws Exception {
        Installment installment = installmentRepository.save(Installment.create(
                "Notebook", Money.of("6000.00"), Money.of("1000.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, null, WALLET_ID,
                YearMonth.now().minusMonths(1), FlagEnum.NONE, Clock.systemDefaultZone(), OWNER));

        Bullet bullet = bulletRepository.save(
                Bullet.create("Eletronicos", Money.of("2000.00"), Money.of("1000.00"), WALLET_ID, FlagEnum.NONE, OWNER));

        Expense childExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Notebook parcela", Money.of("1000.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, installment.getId(), OWNER));

        Payment payment = paymentRepository.save(
                Payment.create(Money.of("1000.00"), Instant.now(), "parcela paga", childExpense.getId(),
                        WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
        expenseRepository.save(childExpense.pay(payment));

        mockMvc.perform(get("/viewer/installments/{id}", installment.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(installment.getId()))
                .andExpect(jsonPath("$.description").value("Notebook"))
                .andExpect(jsonPath("$.installmentNumber").value(6))
                .andExpect(jsonPath("$.creditCardId").value(CREDIT_CARD_ID))
                .andExpect(jsonPath("$.deleted").value(false))
                .andExpect(jsonPath("$.progress.totalInstallments").value(6))
                .andExpect(jsonPath("$.paymentTrace.length()").value(1))
                .andExpect(jsonPath("$.paymentTrace[0].id").value(payment.getId()))
                .andExpect(jsonPath("$.refs.length()").value(1))
                .andExpect(jsonPath("$.refs[0].type").value("EXPENSE"))
                .andExpect(jsonPath("$.refs[0].id").value(childExpense.getId()))
                .andExpect(jsonPath("$.refs[0].label").value("Despesa da parcela"));
    }

    @Test
    void findInstallmentViewer_notFound_returns404() throws Exception {
        mockMvc.perform(get("/viewer/installments/{id}", "does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Installment not found"));
    }

    @Test
    void findInstallmentViewer_belongsToAnotherOwner_returns404() throws Exception {
        Installment otherOwnersInstallment = installmentRepository.save(Installment.create(
                "Not yours", Money.of("1200.00"), Money.of("400.00"), 3,
                LocalDate.now().minusDays(10), CREDIT_CARD_ID, null, WALLET_ID,
                YearMonth.now(), FlagEnum.NONE, Clock.systemDefaultZone(), OTHER_OWNER));

        mockMvc.perform(get("/viewer/installments/{id}", otherOwnersInstallment.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void findInstallmentViewer_withChildExpense_showsDistinctSourceAndChildRefs() throws Exception {
        Expense sourceExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Notebook original purchase", Money.of("6000.00"),
                        LocalDate.now().minusMonths(1), FlagEnum.NONE, false, null, OWNER));

        Installment installment = installmentRepository.save(Installment.create(
                "Notebook", Money.of("6000.00"), Money.of("1000.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, sourceExpense.getId(), WALLET_ID,
                YearMonth.now().minusMonths(1), FlagEnum.NONE, Clock.systemDefaultZone(), OWNER));

        Expense childExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Notebook parcela", Money.of("1000.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, installment.getId(), OWNER));

        mockMvc.perform(get("/viewer/installments/{id}", installment.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refs.length()").value(2))
                .andExpect(jsonPath("$.refs[?(@.label == 'Despesa de origem')].id").value(sourceExpense.getId()))
                .andExpect(jsonPath("$.refs[?(@.label == 'Despesa da parcela')].id").value(childExpense.getId()));
    }

    @Test
    void findInstallmentViewer_standalone_hasNoChildExpenseRef() throws Exception {
        Installment standalone = installmentRepository.save(Installment.create(
                "Standalone plan", Money.of("2400.00"), Money.of("400.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, null, null,
                YearMonth.now().minusMonths(1), FlagEnum.NONE, Clock.systemDefaultZone(), OWNER));

        mockMvc.perform(get("/viewer/installments/{id}", standalone.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refs.length()").value(0))
                .andExpect(jsonPath("$.paymentTrace.length()").value(0));
    }

    /**
     * Same anti-N+1 assertion pattern as {@code ExpenseViewerControllerIntegrationTest} —
     * see that class's javadoc for the full rationale, including why both scenarios pin an
     * active Share: it isolates payment/bullet count as the only variable between the two
     * runs, since adding a Share at all exercises a genuinely new query type ({@code
     * findAllByShareIds}) whose presence would otherwise show up as a false-positive delta.
     * Here the fan-out sits on the installment's child expense, which is where {@code
     * FindInstallmentViewerUseCase} actually resolves the payment trace from.
     */
    @Test
    void findInstallmentViewer_queryCountDoesNotScaleWithPaymentCount() throws Exception {
        Installment smallInstallment = installmentRepository.save(Installment.create(
                "Small plan", Money.of("600.00"), Money.of("100.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, null, WALLET_ID,
                YearMonth.now().minusMonths(1), FlagEnum.NONE, Clock.systemDefaultZone(), OWNER));
        Expense smallChildExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Small plan parcela", Money.of("100.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, smallInstallment.getId(), OWNER));
        Bullet smallBullet = bulletRepository.save(
                Bullet.create("Bullet A", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER));
        Payment onlyPayment = paymentRepository.save(
                Payment.create(Money.of("100.00"), Instant.now(), "single payment", smallChildExpense.getId(),
                        WALLET_ID, smallBullet.getId(), FlagEnum.NONE, OWNER));
        expenseRepository.save(smallChildExpense.pay(onlyPayment));
        shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.INSTALLMENT,
                smallInstallment.getId(),
                Money.of("200.00"),
                Money.of("100.00"),
                List.of(new Share.ShareQuotaAllocation("payer-0", Money.of("100.00"))),
                OWNER,
                Instant.now()
        ));

        queryCounter.reset();
        mockMvc.perform(get("/viewer/installments/{id}", smallInstallment.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTrace.length()").value(1));
        int queryCountForOnePayment = queryCounter.get();

        Installment bigInstallment = installmentRepository.save(Installment.create(
                "Big plan", Money.of("6000.00"), Money.of("1000.00"), 6,
                LocalDate.now().minusMonths(1), CREDIT_CARD_ID, null, WALLET_ID,
                YearMonth.now().minusMonths(1), FlagEnum.NONE, Clock.systemDefaultZone(), OWNER));
        Expense bigChildExpense = expenseRepository.save(
                Expense.create(WALLET_ID, CREDIT_CARD_ID, "Big plan parcela", Money.of("1000.00"),
                        LocalDate.now().minusDays(1), FlagEnum.NONE, false, bigInstallment.getId(), OWNER));

        List<Bullet> bullets = List.of(
                bulletRepository.save(Bullet.create("Bullet B1", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B2", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B3", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B4", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER)),
                bulletRepository.save(Bullet.create("Bullet B5", Money.of("1000.00"), Money.of("900.00"), WALLET_ID, FlagEnum.NONE, OWNER))
        );

        Share share = shareRepository.save(Share.create(
                WALLET_ID,
                ShareSourceType.INSTALLMENT,
                bigInstallment.getId(),
                Money.of("300.00"),
                Money.of("150.00"),
                List.of(new Share.ShareQuotaAllocation("payer-1", Money.of("150.00"))),
                OWNER,
                Instant.now()
        ));

        Expense runningChildExpense = bigChildExpense;
        Payment firstPayment = null;
        for (int i = 0; i < 10; i++) {
            Bullet bullet = bullets.get(i % bullets.size());
            Payment payment;
            if (i == 0) {
                payment = paymentRepository.save(
                        Payment.create(Money.of("50.00"), Instant.now(), "payment " + i, bigChildExpense.getId(),
                                WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
                firstPayment = payment;
            } else if (i == 9) {
                payment = paymentRepository.save(
                        Payment.createReversal(firstPayment, Instant.now(), "reversal", OWNER));
            } else if (i % 3 == 0) {
                payment = paymentRepository.save(
                        Payment.createShared(Money.of("30.00"), Instant.now(), "shared " + i, null,
                                WALLET_ID, bullet.getId(), "payer-" + i, share.getId(), FlagEnum.NONE, OWNER));
            } else {
                payment = paymentRepository.save(
                        Payment.create(Money.of("40.00"), Instant.now(), "payment " + i, bigChildExpense.getId(),
                                WALLET_ID, bullet.getId(), FlagEnum.NONE, OWNER));
            }
            if (payment.getExpenseId() != null) {
                runningChildExpense = expenseRepository.save(runningChildExpense.pay(payment));
            }
        }

        queryCounter.reset();
        mockMvc.perform(get("/viewer/installments/{id}", bigInstallment.getId()))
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
