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
    void accumulation_fromExpenseInstallmentChild_sourceMonthCountsChild_monthAfterCountsInstallmentNotChild() throws Exception {
        // Bugfix regression (diagnosed 2026-07-23, "CT VET" production case): POST /expenses with
        // installment=true materializes BOTH an Expense-child (hidden=false, installmentId set,
        // cost = one parcel) AND an Installment covering the same purchase. The Installment itself
        // doesn't affect the SOURCE wallet/month (from-expense installments bill starting the
        // month after purchase) — so in that source month, the Expense-child's own tag now counts
        // the value (the fix). One month later, the Installment starts billing and the
        // Expense-child must stop counting — the original anti-double-count guarantee, proven
        // end-to-end so it can never silently regress.
        String childTagId = createTag("Vet", null);
        String installmentTagId = createTag("Simone", null);
        String creditCardId = createCreditCard("Nubank");
        String sourceWalletId = createWallet("2026-05", 10000.00);
        String monthAfterWalletId = createWallet("2026-06", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "CT VET",
                                  "cost": 350.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s",
                                  "installment": true,
                                  "installmentNumber": 2
                                }
                                """.formatted(sourceWalletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());

        mockMvc.perform(patch("/expenses/{id}", expenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(childTagId)))
                .andExpect(status().isOk());

        // Tag the Installment itself (the "Simone" tag) with a different tag than the child.
        // GET /installments/wallet/{walletId} includes source-wallet-linked installments
        // (sourceWalletId == walletId) even though the installment doesn't bill this wallet yet.
        MvcResult installmentsResult = mockMvc.perform(get("/installments/wallet/{walletId}", sourceWalletId)
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andReturn();
        String installmentId = objectMapper.readTree(installmentsResult.getResponse().getContentAsString())
                .get("content").get(0).get("id").asText();
        mockMvc.perform(patch("/installments/{id}", installmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(installmentTagId)))
                .andExpect(status().isOk());

        // Source month (2026-05): the Installment doesn't affect this wallet yet (from-expense
        // source month is exclusive) -> only the child's tag ("Vet") counts the parcel (175.00);
        // the Installment's tag ("Simone") must NOT appear.
        mockMvc.perform(get("/tags/accumulation").param("walletId", sourceWalletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].tagId").value(childTagId))
                .andExpect(jsonPath("$.entries[0].total").value(175.00))
                .andExpect(jsonPath("$.entries[0].breakdown.EXPENSE").value(175.00));

        // Month after source (2026-06): the Installment now bills -> only its tag ("Simone")
        // counts the parcel; the child's tag ("Vet") must NOT appear (anti-double-count,
        // end-to-end proof that the original filter's purpose still holds).
        mockMvc.perform(get("/tags/accumulation").param("walletId", monthAfterWalletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].tagId").value(installmentTagId))
                .andExpect(jsonPath("$.entries[0].total").value(175.00))
                .andExpect(jsonPath("$.entries[0].breakdown.INSTALLMENT").value(175.00));
    }

    @Test
    void accumulation_taggedOnlyOnSubtag_parentInheritsWithoutManualDoubleTagging() throws Exception {
        // Fase 3: tagging an item ONLY on the subtag rolls up into the parent automatically —
        // directTotal=0 on the parent, inheritedTotal == the subtag's total, no manual double-tag
        // needed. The subtag keeps its own isolated entry, unchanged from Fase 2.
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

        MvcResult result = mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        var json = objectMapper.readTree(body);
        var entries = json.get("entries");
        tools.jackson.databind.JsonNode parentEntry = null;
        tools.jackson.databind.JsonNode childEntry = null;
        for (tools.jackson.databind.JsonNode e : entries) {
            if (e.get("tagId").asText().equals(parentId)) {
                parentEntry = e;
            } else if (e.get("tagId").asText().equals(childId)) {
                childEntry = e;
            }
        }
        org.assertj.core.api.Assertions.assertThat(parentEntry).isNotNull();
        org.assertj.core.api.Assertions.assertThat(childEntry).isNotNull();
        org.assertj.core.api.Assertions.assertThat(parentEntry.get("directTotal").asDouble()).isEqualTo(0.00);
        org.assertj.core.api.Assertions.assertThat(parentEntry.get("inheritedTotal").asDouble()).isEqualTo(80.00);
        org.assertj.core.api.Assertions.assertThat(parentEntry.get("total").asDouble()).isEqualTo(80.00);
        org.assertj.core.api.Assertions.assertThat(childEntry.get("total").asDouble()).isEqualTo(80.00);
        org.assertj.core.api.Assertions.assertThat(childEntry.get("directTotal").asDouble()).isEqualTo(80.00);
        org.assertj.core.api.Assertions.assertThat(childEntry.get("inheritedTotal").asDouble()).isEqualTo(0.00);
    }

    @Test
    void accumulation_directOnParentPlusSubtag_totalsDirectPlusInherited() throws Exception {
        String parentId = createTag("Casa", null);
        String childId = createTag("Mercado", parentId);
        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String directExpenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Aluguel",
                                  "cost": 50.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s"
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/expenses/{id}", directExpenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(parentId)))
                .andExpect(status().isOk());

        String childExpenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Compras",
                                  "cost": 120.00,
                                  "purchaseDate": "2026-05-11",
                                  "walletId": "%s",
                                  "creditCardId": "%s"
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        mockMvc.perform(patch("/expenses/{id}", childExpenseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s"]}
                                """.formatted(childId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].directTotal".formatted(parentId)).value(50.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].inheritedTotal".formatted(parentId)).value(120.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].total".formatted(parentId)).value(170.00));
    }

    @Test
    void accumulation_crossSourceUnderSubtag_inheritsAggregateOfAllThreeSources() throws Exception {
        // Cross-source (Expense + Installment + Subscription) all tagged on the subtag — the
        // parent's inheritedTotal must reflect the subtag's already-aggregated directTotal
        // (50 + 1000 + 25 = 1075), confirming the rollup composes correctly with cross-source sums.
        String parentId = createTag("Transporte", null);
        String childId = createTag("Uber", parentId);
        String creditCardId = createCreditCard("Nubank");
        String walletId = createWallet("2026-05", 10000.00);

        String expenseId = extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Corrida",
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
                                """.formatted(childId)))
                .andExpect(status().isOk());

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
                                """.formatted(childId)))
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
                                """.formatted(creditCardId, childId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/tags/accumulation").param("walletId", walletId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].directTotal".formatted(parentId)).value(0.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].inheritedTotal".formatted(parentId)).value(1075.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].total".formatted(parentId)).value(1075.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].total".formatted(childId)).value(1075.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].breakdown.EXPENSE".formatted(childId)).value(50.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].breakdown.INSTALLMENT".formatted(childId)).value(1000.00))
                .andExpect(jsonPath("$.entries[?(@.tagId=='%s')].breakdown.SUBSCRIPTION".formatted(childId)).value(25.00));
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
