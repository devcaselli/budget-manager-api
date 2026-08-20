package br.com.casellisoftware.budgetmanager.rest.viewer;

import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletInput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.BulletOutput;
import br.com.casellisoftware.budgetmanager.application.bullet.boundary.SaveBulletBoundary;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.AllocationInput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.ExtraBudgetInput;
import br.com.casellisoftware.budgetmanager.application.extrabudget.boundary.SaveExtraBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetMigrationOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.SaveWalletBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletInput;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.WalletOutput;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.persistence.bullet.BulletDocument;
import br.com.casellisoftware.budgetmanager.persistence.extrabudget.ExtraBudgetDocument;
import br.com.casellisoftware.budgetmanager.persistence.reservedbudget.ReservedBudgetDocument;
import br.com.casellisoftware.budgetmanager.persistence.wallet.WalletDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RBM-B14 — REST integration coverage for {@code GET /viewer/reserved-budget-migrations/{id}}:
 * real Mongo (Testcontainers), real HTTP request (MockMvc), real persisted documents via the
 * production boundaries — no mocks.
 *
 * <p>Fixture setup goes through {@link SaveWalletBoundary}/{@link SaveBulletBoundary}/
 * {@link SaveReservedBudgetBoundary}/{@link CreateReservedBudgetMigrationBoundary} exactly as
 * {@code ReservedBudgetMigrationLifecycleIntegrationTest} (RBM-B12) does — the migration under
 * test is a real {@code ExtraBudget} created by the real use case, not hand-assembled.</p>
 *
 * <p>Owner isolation: see {@code ExpenseViewerControllerIntegrationTest}'s class javadoc for
 * the shared rationale — {@code app.security.enabled=false} resolves every MockMvc request to
 * {@link AuthenticatedUser#LEGACY_OWNER_ID}, so the "belongs to another owner" case is proven
 * by persisting a fixture directly with a different {@code ownerId} via
 * {@link SaveExtraBudgetBoundary}, then hitting the endpoint as the fixed legacy owner.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ReservedBudgetMigrationViewerControllerIntegrationTest {

    private static final String OWNER = AuthenticatedUser.LEGACY_OWNER_ID;
    private static final String OTHER_OWNER = "other-owner";
    private static final YearMonth AUGUST = YearMonth.of(2026, 8);

    private static final Class<?>[] DOCUMENT_TYPES = {
            WalletDocument.class,
            BulletDocument.class,
            ReservedBudgetDocument.class,
            ExtraBudgetDocument.class
    };

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private SaveWalletBoundary saveWalletBoundary;

    @Autowired
    private SaveBulletBoundary saveBulletBoundary;

    @Autowired
    private SaveReservedBudgetBoundary saveReservedBudgetBoundary;

    @Autowired
    private CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary;

    @Autowired
    private DeleteReservedBudgetMigrationBoundary deleteReservedBudgetMigrationBoundary;

    @Autowired
    private SaveExtraBudgetBoundary saveExtraBudgetBoundary;

    private WalletOutput wallet;
    private BulletOutput bullet;
    private ReservedBudgetOutput rb;

    @BeforeEach
    void setUp() {
        for (Class<?> documentType : DOCUMENT_TYPES) {
            mongoOperations.remove(new Query(), documentType);
        }

        wallet = saveWalletBoundary.execute(new WalletInput(
                "August", new BigDecimal("5000.00"), LocalDate.of(2026, 8, 1), null, false, null, null));
        bullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer", new BigDecimal("300.00"), wallet.id(), FlagEnum.NONE, OWNER));
        rb = saveReservedBudgetBoundary.execute(new ReservedBudgetInput(
                "Reserva de viagem", null, new BigDecimal("2000.00"), "BRL",
                AUGUST, FlagEnum.NONE, OWNER));
    }

    @Test
    void findReservedBudgetMigrationViewer_happyPath_returnsFullPayload() throws Exception {
        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));

        mockMvc.perform(get("/viewer/reserved-budget-migrations/{id}", extraBudgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraBudgetId").value(extraBudgetId))
                .andExpect(jsonPath("$.amount").value(500.00))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.effectiveMonth").value("2026-08"))
                .andExpect(jsonPath("$.walletId").value(wallet.id()))
                .andExpect(jsonPath("$.bulletId").value(bullet.id()))
                .andExpect(jsonPath("$.bulletDescription").value("Lazer"))
                .andExpect(jsonPath("$.reverted").value(false))
                .andExpect(jsonPath("$.revertedAt").doesNotExist())
                .andExpect(jsonPath("$.reservedBudgetId").value(rb.id()))
                .andExpect(jsonPath("$.reservedBudgetDescription").value("Reserva de viagem"))
                .andExpect(jsonPath("$.reservedBudgetAmount").value(2000.00))
                .andExpect(jsonPath("$.reservedBudgetRemaining").value(1500.00))
                .andExpect(jsonPath("$.reservedBudgetActive").value(true))
                .andExpect(jsonPath("$.refs.length()").value(1))
                .andExpect(jsonPath("$.refs[0].type").value("RESERVED_BUDGET"))
                .andExpect(jsonPath("$.refs[0].id").value(rb.id()));
    }

    @Test
    void findReservedBudgetMigrationViewer_alreadyReverted_returns200WithRevertedFlags() throws Exception {
        String extraBudgetId = createMigrationAndReturnExtraBudgetId(new BigDecimal("500.00"));
        deleteReservedBudgetMigrationBoundary.execute(rb.id(), extraBudgetId, OWNER);

        mockMvc.perform(get("/viewer/reserved-budget-migrations/{id}", extraBudgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extraBudgetId").value(extraBudgetId))
                .andExpect(jsonPath("$.reverted").value(true))
                .andExpect(jsonPath("$.revertedAt").exists());
    }

    @Test
    void findReservedBudgetMigrationViewer_idDoesNotExist_returns404() throws Exception {
        mockMvc.perform(get("/viewer/reserved-budget-migrations/{id}", "does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("ExtraBudget not found"));
    }

    @Test
    void findReservedBudgetMigrationViewer_extraBudgetIsManual_returns404() throws Exception {
        var manual = saveExtraBudgetBoundary.execute(new ExtraBudgetInput(
                "Extra de fora", wallet.id(), new BigDecimal("100.00"),
                List.of(new AllocationInput(bullet.id(), new BigDecimal("100.00"))), OWNER));

        mockMvc.perform(get("/viewer/reserved-budget-migrations/{id}", manual.id()))
                .andExpect(status().isNotFound());
    }

    @Test
    void findReservedBudgetMigrationViewer_belongsToAnotherOwner_returns404() throws Exception {
        WalletOutput otherWallet = saveWalletBoundary.execute(new WalletInput(
                "August (other)", new BigDecimal("5000.00"), LocalDate.of(2026, 8, 1), null, false, null, null)
                .withOwnerId(OTHER_OWNER));
        BulletOutput otherBullet = saveBulletBoundary.execute(new BulletInput(
                "Lazer (other)", new BigDecimal("300.00"), otherWallet.id(), FlagEnum.NONE, OTHER_OWNER));
        var otherManual = saveExtraBudgetBoundary.execute(new ExtraBudgetInput(
                "Extra de outro owner", otherWallet.id(), new BigDecimal("100.00"),
                List.of(new AllocationInput(otherBullet.id(), new BigDecimal("100.00"))), OTHER_OWNER));

        mockMvc.perform(get("/viewer/reserved-budget-migrations/{id}", otherManual.id()))
                .andExpect(status().isNotFound());
    }

    private String createMigrationAndReturnExtraBudgetId(BigDecimal amount) {
        List<ReservedBudgetMigrationOutput> matching = createReservedBudgetMigrationBoundary.execute(
                        new CreateReservedBudgetMigrationInput(
                                rb.id(), wallet.id(), bullet.id(), amount, null, OWNER))
                .migrations().stream()
                .filter(migration -> migration.amount().compareTo(amount) == 0)
                .toList();
        return matching.getFirst().extraBudgetId();
    }
}
