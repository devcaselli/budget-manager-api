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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-slice end-to-end coverage for the Tags feature (Phase 1): tag hierarchy CRUD via HTTP,
 * assignment to Installment/Subscription via their existing PATCH pipeline, and logical-delete
 * cascade to direct subtags. Mirrors {@code InstallmentBusinessRulesEndToEndTest}'s style
 * (real MockMvc over the full app context + Testcontainers Mongo).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TagsEndToEndTest {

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
    void tagHierarchy_rejectsThirdLevel() throws Exception {
        String parentId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Food"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").doesNotExist())
                .andReturn());

        String subtagId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Supermarket",
                                  "parentId": "%s"
                                }
                                """.formatted(parentId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(parentId))
                .andReturn());

        // Attempting a 3rd hierarchy level (child of a subtag) must be rejected with 422.
        mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Deep",
                                  "parentId": "%s"
                                }
                                """.formatted(subtagId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Tag hierarchy violation"))
                .andExpect(jsonPath("$.correlationId").exists());

        mockMvc.perform(get("/tags"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void assignTags_toInstallmentAndSubscription_reflectsInGet() throws Exception {
        String parentId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Food\"}"))
                .andExpect(status().isCreated())
                .andReturn());
        String subtagId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Supermarket", "parentId": "%s"}
                                """.formatted(parentId)))
                .andExpect(status().isCreated())
                .andReturn());

        String creditCardId = extractId(mockMvc.perform(post("/credit-cards")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Nubank"}
                                """))
                .andExpect(status().isCreated())
                .andReturn());

        String walletId = extractId(mockMvc.perform(post("/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Wallet May",
                                  "budget": 10000.00,
                                  "startDate": "2026-05-01",
                                  "closedDate": null,
                                  "closed": false,
                                  "effectiveMonth": "2026-05",
                                  "state": "PRODUCTION"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn());

        extractId(mockMvc.perform(post("/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Notebook",
                                  "cost": 6000.00,
                                  "purchaseDate": "2026-05-10",
                                  "walletId": "%s",
                                  "creditCardId": "%s",
                                  "installment": true,
                                  "installmentNumber": 6
                                }
                                """.formatted(walletId, creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());
        String installmentId = extractFirstId(mockMvc.perform(get("/installments/wallet/{walletId}", walletId))
                        .andExpect(status().isOk())
                        .andReturn());

        String subscriptionId = extractId(mockMvc.perform(post("/subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Streaming",
                                  "amount": 55.90,
                                  "currency": "BRL",
                                  "effectiveMonth": "2026-05",
                                  "state": "PRODUCTION",
                                  "creditCardId": "%s"
                                }
                                """.formatted(creditCardId)))
                .andExpect(status().isCreated())
                .andReturn());

        mockMvc.perform(patch("/installments/{id}", installmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tagIds": ["%s", "%s"]}
                                """.formatted(parentId, subtagId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds.length()").value(2));

        mockMvc.perform(get("/installments/{id}", installmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds", containsInAnyOrder(parentId, subtagId)));

        mockMvc.perform(patch("/subscriptions/{id}", subscriptionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"creditCardId": "%s", "tagIds": ["%s", "%s"]}
                                """.formatted(creditCardId, parentId, subtagId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds.length()").value(2));

        mockMvc.perform(get("/subscriptions/{id}", subscriptionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds", containsInAnyOrder(parentId, subtagId)));
    }

    @Test
    void deleteTag_cascadesToDirectSubtags_andLeavesOrphanedItemReferenceIntact() throws Exception {
        String parentId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Food\"}"))
                .andExpect(status().isCreated())
                .andReturn());
        String subtagId = extractId(mockMvc.perform(post("/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Supermarket", "parentId": "%s"}
                                """.formatted(parentId)))
                .andExpect(status().isCreated())
                .andReturn());

        String creditCardId = extractId(mockMvc.perform(post("/credit-cards")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Nubank\"}"))
                .andExpect(status().isCreated())
                .andReturn());

        String subscriptionId = extractId(mockMvc.perform(post("/subscriptions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Streaming",
                                  "amount": 55.90,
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
                                """.formatted(creditCardId, parentId)))
                .andExpect(status().isOk());

        // Delete the parent tag: direct subtag must cascade to logical delete.
        mockMvc.perform(delete("/tags/{id}", parentId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/tags"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Orphaned reference: the subscription still carries the deleted tagId in its tagIds
        // set. Accepted as out-of-scope for Phase 1 (reverse cleanup is a follow-up).
        mockMvc.perform(get("/subscriptions/{id}", subscriptionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds", contains(parentId)));
    }

    private String extractId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String extractFirstId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("content").get(0).get("id").asText();
    }
}
