package br.com.casellisoftware.budgetmanager.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.domain.sync.IngestPendingSource;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpense;
import br.com.casellisoftware.budgetmanager.domain.sync.PendingExpensePage;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.CreditCardDocument;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseDocument;
import br.com.casellisoftware.budgetmanager.persistence.installment.InstallmentDocument;
import br.com.casellisoftware.budgetmanager.persistence.pendingexpensereview.PendingExpenseReviewDocument;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-slice end-to-end coverage for Enhanced Ingest: staging (sync) → review (list/edit/
 * discard) → batch confirm, over real MockMvc + the full app context + Testcontainers Mongo.
 * Mirrors {@code TagsEndToEndTest}'s / {@code InstallmentBusinessRulesEndToEndTest}'s style.
 *
 * <p>{@link IngestPendingSource} (the ingest-api boundary) is {@code @MockitoBean}-stubbed —
 * this is the "ingest-api mockado" the task calls for; there is no HTTP-level stub
 * ({@code WireMock}/{@code RestClient} test stub) elsewhere in this codebase for it, so the
 * port itself is substituted, which exercises every layer downstream of the boundary
 * (exactly what staging→confirm needs).</p>
 *
 * <p><b>Owner isolation:</b> {@code app.security.enabled=false} in the test profile resolves
 * every request to {@code AuthenticatedUser.LEGACY_OWNER_ID} (see
 * {@code TestPermitAllSecurityConfiguration}) — there is no way to simulate a second HTTP
 * caller with a different owner in this MockMvc setup. Cross-owner isolation for
 * {@code PendingExpenseReview} is covered at the repository/use-case unit level instead
 * (see {@code PendingExpenseReviewRepositoryImplTest}, {@code EditPendingReviewUseCaseTest},
 * {@code DiscardPendingReviewUseCaseTest}).</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EnhancedIngestEndToEndTest {

    private static final Class<?>[] DOCUMENT_TYPES = {
            CreditCardDocument.class,
            ExpenseDocument.class,
            InstallmentDocument.class,
            PendingExpenseReviewDocument.class,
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

    @MockitoBean
    private IngestPendingSource ingestPendingSource;

    @BeforeEach
    void setUp() {
        for (Class<?> documentType : DOCUMENT_TYPES) {
            mongoOperations.remove(new Query(), documentType);
        }
    }

    private PendingExpense pending(String id, BigDecimal amount, String merchant, String cardLabel) {
        return new PendingExpense(id, "legacy", "Nubank", "1234", cardLabel,
                amount, "BRL", merchant, Instant.parse("2026-05-18T20:00:00Z"));
    }

    private void stubIngestPage(PendingExpense... items) {
        when(ingestPendingSource.listPending(anyString(), anyInt(), eq(0)))
                .thenReturn(new PendingExpensePage(List.of(items), items.length));
    }

    private String createWallet() throws Exception {
        MvcResult result = mockMvc.perform(post("/wallets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "May Budget",
                                  "budget": 10000.00,
                                  "startDate": "2026-05-01",
                                  "closedDate": null,
                                  "closed": false,
                                  "effectiveMonth": "2026-05",
                                  "state": "PRODUCTION"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result);
    }

    private void createCreditCardMatching(String label) throws Exception {
        mockMvc.perform(post("/credit-cards")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"%s\", \"labels\": [\"%s\"]}".formatted(label, label)))
                .andExpect(status().isCreated());
    }

    private String extractId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    // ---------- Upsert idempotent (CA 2) + no Expense created by sync (CA 1) ----------

    @Test
    void sync_twice_noExpenseCreated_oneStagingRecordPerSourcePendingId() throws Exception {
        stubIngestPage(pending("pend-1", BigDecimal.valueOf(100), "Merchant A", "Nubank"));

        mockMvc.perform(post("/sync/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.created").value(1))
                .andExpect(jsonPath("$.pendingReviews.length()").value(1));

        mockMvc.perform(post("/sync/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.created").value(0))
                .andExpect(jsonPath("$.report.skipped").value(1))
                .andExpect(jsonPath("$.pendingReviews.length()").value(1));

        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        assertNoExpensesExist();
    }

    // ---------- Non-overwrite of edit (CA 3) ----------

    @Test
    void editThenSync_preservesUserEdit() throws Exception {
        stubIngestPage(pending("pend-2", BigDecimal.valueOf(100), "Merchant B", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());

        String id = firstPendingReviewId();

        mockMvc.perform(patch("/pending-reviews/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nameOverride\": \"My Custom Name\", \"installmentNumber\": 3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolvedName").value("My Custom Name"))
                .andExpect(jsonPath("$.installmentNumber").value(3));

        // Same raw pending item served again — merchant unchanged, but if it had changed
        // (e.g. amount), only raw fields would refresh; edits below must survive regardless.
        stubIngestPage(pending("pend-2", BigDecimal.valueOf(100), "Merchant B", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());

        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].resolvedName").value("My Custom Name"))
                .andExpect(jsonPath("$[0].installmentNumber").value(3));
    }

    // ---------- Confirm simple (CA 4/5/6) ----------

    @Test
    void confirmSimpleItem_createsExpenseWithSourcePendingId_marksConfirmed_removedFromListing() throws Exception {
        createWallet();
        createCreditCardMatching("Nubank");
        stubIngestPage(pending("pend-3", BigDecimal.valueOf(150), "Merchant C", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());

        String id = firstPendingReviewId();

        mockMvc.perform(post("/pending-reviews/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\"]}".formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed.length()").value(1))
                .andExpect(jsonPath("$.confirmed[0].pendingExpenseReviewId").value(id))
                .andExpect(jsonPath("$.failed.length()").value(0));

        assertExactlyOneExpenseWithSourcePendingId("pend-3");

        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(ingestPendingSource).markConsumed(anyString(), eq("pend-3"));
    }

    // ---------- Confirm installment (CA 4/5) ----------

    @Test
    void confirmInstallmentItem_createsSourceInstallmentAndChildExpense_allCarrySourcePendingId() throws Exception {
        createWallet();
        createCreditCardMatching("Nubank");
        stubIngestPage(pending("pend-4", BigDecimal.valueOf(600), "Notebook", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());

        String id = firstPendingReviewId();
        mockMvc.perform(patch("/pending-reviews/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"installmentNumber\": 6}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/pending-reviews/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\"]}".formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed.length()").value(1));

        List<ExpenseDocument> expenses = mongoOperations.find(
                new Query(org.springframework.data.mongodb.core.query.Criteria.where("sourcePendingId").is("pend-4")),
                ExpenseDocument.class);
        // source (hidden) + child (visible), total split across 6 installments
        org.assertj.core.api.Assertions.assertThat(expenses).hasSize(2);
        org.assertj.core.api.Assertions.assertThat(expenses).allMatch(e -> "pend-4".equals(e.getSourcePendingId()));

        List<InstallmentDocument> installments = mongoOperations.findAll(InstallmentDocument.class);
        org.assertj.core.api.Assertions.assertThat(installments).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(installments.get(0).getInstallmentNumber()).isEqualTo(6);
        org.assertj.core.api.Assertions.assertThat(installments.get(0).getInstallmentAmount())
                .isEqualByComparingTo(new BigDecimal("100.00"));
    }

    // ---------- Tombstone (CA 7) ----------

    @Test
    void discardThenSync_notRevived() throws Exception {
        stubIngestPage(pending("pend-5", BigDecimal.valueOf(50), "Merchant D", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());

        String id = firstPendingReviewId();
        mockMvc.perform(delete("/pending-reviews/{id}", id))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Same sourcePendingId re-served by ingest-api — must not reappear.
        stubIngestPage(pending("pend-5", BigDecimal.valueOf(50), "Merchant D", "Nubank"));
        mockMvc.perform(post("/sync/ingest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingReviews.length()").value(0));

        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- markConsumed timing (CA 8) ----------

    @Test
    void markConsumed_neverCalledDuringSync_onlyOnConfirm() throws Exception {
        createWallet();
        createCreditCardMatching("Nubank");
        stubIngestPage(pending("pend-6", BigDecimal.valueOf(80), "Merchant E", "Nubank"));

        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());
        verify(ingestPendingSource, never()).markConsumed(anyString(), anyString());

        String id = firstPendingReviewId();
        mockMvc.perform(post("/pending-reviews/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\"]}".formatted(id)))
                .andExpect(status().isOk());

        verify(ingestPendingSource, times(1)).markConsumed(anyString(), eq("pend-6"));
    }

    // ---------- Best-effort partial failure in batch confirm ----------

    @Test
    void confirmBatch_itemWithoutWallet_reportedFailed_doesNotBlockOthers() throws Exception {
        // No wallet created — resolveWallet will fail for every item.
        stubIngestPage(pending("pend-7", BigDecimal.valueOf(40), "Merchant F", "Nubank"));
        mockMvc.perform(post("/sync/ingest")).andExpect(status().isOk());
        String id = firstPendingReviewId();

        mockMvc.perform(post("/pending-reviews/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\"]}".formatted(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed.length()").value(0))
                .andExpect(jsonPath("$.failed.length()").value(1))
                .andExpect(jsonPath("$.failed[0].pendingExpenseReviewId").value(id));

        // item remains PENDING_REVIEW — retryable
        mockMvc.perform(get("/pending-reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        assertNoExpensesExist();
    }

    // ---------- helpers ----------

    private String firstPendingReviewId() throws Exception {
        MvcResult result = mockMvc.perform(get("/pending-reviews")).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get(0).get("id").asText();
    }

    private void assertNoExpensesExist() {
        org.assertj.core.api.Assertions.assertThat(mongoOperations.findAll(ExpenseDocument.class)).isEmpty();
    }

    private void assertExactlyOneExpenseWithSourcePendingId(String sourcePendingId) {
        List<ExpenseDocument> expenses = mongoOperations.find(
                new Query(org.springframework.data.mongodb.core.query.Criteria.where("sourcePendingId").is(sourcePendingId)),
                ExpenseDocument.class);
        org.assertj.core.api.Assertions.assertThat(expenses).hasSize(1);
    }
}
