package br.com.casellisoftware.budgetmanager.tag;

import br.com.casellisoftware.budgetmanager.persistence.bullet.BulletDocument;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.CreditCardDocument;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseDocument;
import br.com.casellisoftware.budgetmanager.persistence.installment.InstallmentDocument;
import br.com.casellisoftware.budgetmanager.persistence.payment.PaymentDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscription.SubscriptionDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscriptioncharge.SubscriptionChargeDocument;
import br.com.casellisoftware.budgetmanager.persistence.tag.TagDocument;
import br.com.casellisoftware.budgetmanager.persistence.wallet.WalletDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-slice end-to-end coverage for Tags Fase 2 Task 2 (tag accumulation) plus the Task 1
 * Expense {@code tagIds} PATCH pipeline built alongside it. Mirrors
 * {@code TagsEndToEndTest}'s style (real MockMvc over the full app context + Testcontainers
 * Mongo, no auth header — single implicit/legacy owner in the test profile).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TagAccumulationEndToEndTest {

    private static final Class<?>[] DOCUMENT_TYPES = {
            BulletDocument.class,
            CreditCardDocument.class,
            ExpenseDocument.class,
            InstallmentDocument.class,
            PaymentDocument.class,
            SubscriptionChargeDocument.class,
            SubscriptionDocument.class,
            TagDocument.class,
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
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        for (Class<?> documentType : DOCUMENT_TYPES) {
            mongoOperations.remove(new Query(), documentType);
        }
    }

    @Test
    void expensePatch_assignsAndClearsTagIds_reflectsInGet() throws Exception {
        String tagId = createTag("Food", null);

        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Lunch",
                                  "cost": 50.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s"
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());

        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(tagId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds.length()").value(1));

        mockMvc.perform(get("/expenses/wallet/{walletId}", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(expenseId))
                .andExpect(jsonPath("$.content[0].tagIds[0]").value(tagId));

        // Clearing tagIds via PATCH {tagIds: []} must remove the expense from accumulation.
        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": []}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds.length()").value(0));

        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0));
    }

    @Test
    void accumulation_crossSourceSameTag_sumsCorrectlyWithBreakdown() throws Exception {
        String tagId = createTag("Casa", null);
        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Lunch",
                                  "cost": 50.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s"
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(tagId)))
                .andExpect(status().isOk());

        // Standalone installment (sourceWalletId=null -> source month is inclusive, so a
        // 2-parcel installment sourced in 2026-05 affects the 2026-05 wallet directly, unlike
        // a from-expense installment whose first parcel materializes the month after).
        String installmentId = extractId(mockMvc.perform(post("/installments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Notebook",
                                  "installmentValue": 1000.00,
                                  "currency": "BRL",
                                  "installmentNumber": 2,
                                  "purchaseDate": "2026-05-10",
                                  "creditCardId": "%s",
                                  "sourceEffectiveMonth": "2026-05"
                                }
                                """.formatted(creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/installments/{id}", installmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(tagId)))
                .andExpect(status().isOk());

        String subscriptionId = extractId(mockMvc.perform(post("/subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Streaming",
                                  "amount": 25.00,
                                  "currency": "BRL",
                                  "effectiveMonth": "2026-05",
                                  "state": "PRODUCTION",
                                  "creditCardId": "%s"
                                }
                                """.formatted(creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/subscriptions/{id}", subscriptionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"creditCardId": "%s", "tagIds": ["%s"]}
                                """.formatted(creditCardId, tagId)))
                .andExpect(status().isOk());

        // Expense 50.00 + Installment parcel 1000.00 (2000/2) + Subscription 25.00 = 1075.00
        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.walletId").value(walletId))
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].tagId").value(tagId))
                .andExpect(jsonPath("$.entries[0].total").value(1075.00))
                .andExpect(jsonPath("$.entries[0].breakdown.EXPENSE").value(50.00))
                .andExpect(jsonPath("$.entries[0].breakdown.INSTALLMENT").value(1000.00))
                .andExpect(jsonPath("$.entries[0].breakdown.SUBSCRIPTION").value(25.00));
    }

    @Test
    void accumulation_fromExpenseInstallmentChild_doesNotDoubleCountOrLeakIntoExpenseSource() throws Exception {
        // Regression for the java-arch 2026-07-23 review finding: POST /expenses with
        // installment=true materializes BOTH an Expense-child (hidden=false, installmentId set,
        // cost = one parcel) AND an Installment covering the same purchase. Tagging the
        // Expense-child (the natural UI gesture, since it's the taggable item the user sees in
        // the Expenses list) must NOT surface as an EXPENSE-source contribution — that value
        // belongs to the Installment source, which (being sourced FROM this same wallet/month)
        // doesn't even affect this wallet until the month after purchase.
        String tagId = createTag("Tech", null);
        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Notebook",
                                  "cost": 2000.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s",
                                  "installment": true,
                                  "installmentNumber": 2
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());

        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(tagId)))
                .andExpect(status().isOk());

        // The Expense-child's own cost (one parcel, 1000.00) must NOT surface in accumulation —
        // it belongs to the Installment source, and the Installment itself doesn't reach the May
        // wallet (from-expense installments exclude their own source month; the parcel is billed
        // starting the month after purchase).
        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0));
    }

    @Test
    void accumulation_taggedWithSubtag_parentDoesNotInheritChildTotal_noRollup() throws Exception {
        String parentId = createTag("Casa", null);
        String childId = createTag("Mercado", parentId);
        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Compras",
                                  "cost": 80.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s"
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(childId)))
                .andExpect(status().isOk());

        // Only the child tag gets an entry — no rollup means the parent contributes nothing
        // and is not synthesized into the response when it has no directly-tagged items.
        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].tagId").value(childId))
                .andExpect(jsonPath("$.entries[0].total").value(80.00));
    }

    @Test
    void accumulation_unknownWallet_returns404() throws Exception {
        mockMvc.perform(get("/tags/accumulation").param("walletId", "does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Wallet not found"));
    }

    // ─── helpers ─────────────────────────────────────────────────────────────

    private String createTag(String name, String parentId) throws Exception {
        String body = parentId == null
                ? "{\"name\": \"%s\"}".formatted(name)
                : "{\"name\": \"%s\", \"parentId\": \"%s\"}".formatted(name, parentId);
        return extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String createCreditCard(String name) throws Exception {
        return extractId(mockMvc.perform(post("/credit-cards")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"%s\"}".formatted(name)))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String createWallet(String effectiveMonth, double budget) throws Exception {
        return extractId(mockMvc.perform(post("/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Wallet %s",
                                  "budget": %s,
                                  "startDate": "%s-01",
                                  "closedDate": null,
                                  "closed": false,
                                  "effectiveMonth": "%s",
                                  "state": "PRODUCTION"
                                }
                                """.formatted(effectiveMonth, budget, effectiveMonth, effectiveMonth)))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String extractId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
