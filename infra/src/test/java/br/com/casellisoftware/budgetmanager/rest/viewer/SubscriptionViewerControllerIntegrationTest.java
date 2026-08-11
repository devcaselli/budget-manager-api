package br.com.casellisoftware.budgetmanager.rest.viewer;

import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.CreditCardDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscription.SubscriptionDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscriptioncharge.SubscriptionChargeDocument;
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
import java.time.YearMonth;
import java.util.Currency;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D5 — REST integration coverage for {@code GET /viewer/subscriptions/{id}}: real Mongo
 * (Testcontainers), real HTTP request (MockMvc), real persisted documents — no mocks.
 *
 * <p>See {@code ExpenseViewerControllerIntegrationTest}'s class javadoc for the shared
 * rationale on owner-isolation testing limitations of MockMvc in this codebase.</p>
 *
 * <p>No query-count/anti-N+1 test here by design: {@code FindSubscriptionViewerUseCase} issues
 * exactly one {@code findById} and has no {@code PaymentTraceResolver} fan-out to guard against
 * — {@link #findSubscriptionViewer_hasNoPaymentTraceSection()} instead locks in the deliberate
 * absence of a payment-trace section (confirmed with product per that use case's javadoc: a
 * {@code Subscription} has no link to {@code Payment}/{@code Expense}), so the JSON contract
 * doesn't silently grow one back.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(MongoQueryCounterConfiguration.class)
class SubscriptionViewerControllerIntegrationTest {

    private static final String OWNER = br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser.LEGACY_OWNER_ID;
    private static final String OTHER_OWNER = "other-owner";
    private static final String CREDIT_CARD_ID = "cc-1";

    private static final Class<?>[] DOCUMENT_TYPES = {
            CreditCardDocument.class,
            SubscriptionDocument.class,
            SubscriptionChargeDocument.class
    };

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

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
    void findSubscriptionViewer_happyPath_returnsFullPayload() throws Exception {
        Subscription subscription = subscriptionRepository.save(Subscription.create(
                "Streaming service", Currency.getInstance("BRL"), Money.of("39.90"),
                YearMonth.now().minusMonths(2), SubscriptionState.PRODUCTION, FlagEnum.NONE,
                OWNER, CREDIT_CARD_ID, "premium plan", Clock.systemDefaultZone()));

        mockMvc.perform(get("/viewer/subscriptions/{id}", subscription.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(subscription.getId()))
                .andExpect(jsonPath("$.description").value("Streaming service"))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.state").value("PRODUCTION"))
                .andExpect(jsonPath("$.creditCardId").value(CREDIT_CARD_ID))
                .andExpect(jsonPath("$.details").value("premium plan"))
                .andExpect(jsonPath("$.versions.length()").value(1))
                .andExpect(jsonPath("$.versions[0].amount").value(39.90));
    }

    @Test
    void findSubscriptionViewer_notFound_returns404() throws Exception {
        mockMvc.perform(get("/viewer/subscriptions/{id}", "does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Subscription not found"));
    }

    @Test
    void findSubscriptionViewer_belongsToAnotherOwner_returns404() throws Exception {
        Subscription otherOwnersSubscription = subscriptionRepository.save(Subscription.create(
                "Not yours", Currency.getInstance("BRL"), Money.of("19.90"),
                YearMonth.now(), SubscriptionState.PRODUCTION, FlagEnum.NONE,
                OTHER_OWNER, CREDIT_CARD_ID, null, Clock.systemDefaultZone()));

        mockMvc.perform(get("/viewer/subscriptions/{id}", otherOwnersSubscription.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void findSubscriptionViewer_hasNoPaymentTraceSection() throws Exception {
        Subscription subscription = subscriptionRepository.save(Subscription.create(
                "No payment trace by design", Currency.getInstance("BRL"), Money.of("9.90"),
                YearMonth.now(), SubscriptionState.PRODUCTION, FlagEnum.NONE,
                OWNER, CREDIT_CARD_ID, null, Clock.systemDefaultZone()));

        mockMvc.perform(get("/viewer/subscriptions/{id}", subscription.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTrace").doesNotExist());
    }
}
