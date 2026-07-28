package br.com.casellisoftware.budgetmanager.installment;

import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardRepository;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.persistence.bullet.BulletDocument;
import br.com.casellisoftware.budgetmanager.persistence.creditcard.CreditCardDocument;
import br.com.casellisoftware.budgetmanager.persistence.expense.ExpenseDocument;
import br.com.casellisoftware.budgetmanager.persistence.installment.InstallmentDocument;
import br.com.casellisoftware.budgetmanager.persistence.payment.PaymentDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscription.SubscriptionDocument;
import br.com.casellisoftware.budgetmanager.persistence.subscriptioncharge.SubscriptionChargeDocument;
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
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end proof of {@code GET /installments/wallet/{walletId}/export} against a
 * real MongoDB (Testcontainers), exercising both query sources
 * ({@code findByWalletContext} and {@code findFinishedByWalletContext}) at once.
 *
 * <p>Unlike {@link InstallmentControllerTest}, which mocks the boundaries, this test
 * seeds real documents through the domain repositories and asserts on the raw CSV
 * body returned over MockMvc — this is the only test that would catch the two query
 * criteria diverging or a DONE/PENDING tagging mistake.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class InstallmentExportEndToEndTest {

    private static final Class<?>[] DOCUMENT_TYPES = {
            BulletDocument.class,
            CreditCardDocument.class,
            ExpenseDocument.class,
            InstallmentDocument.class,
            PaymentDocument.class,
            SubscriptionChargeDocument.class,
            SubscriptionDocument.class,
            WalletDocument.class
    };

    private static final String OTHER_OWNER_ID = "other-owner";

    @Container
    @ServiceConnection
    static final MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MongoOperations mongoOperations;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InstallmentRepository installmentRepository;

    @Autowired
    private CreditCardRepository creditCardRepository;

    @BeforeEach
    void setUp() {
        for (Class<?> documentType : DOCUMENT_TYPES) {
            mongoOperations.remove(new Query(), documentType);
        }
    }

    @Test
    void exportByWalletId_combinesActiveAndFinishedInstallments_withCorrectTaggingAndCardNames() throws Exception {
        String walletId = createWallet("Export Wallet", "2026-07-01", "2026-07");

        CreditCard nubank = creditCardRepository.save(CreditCard.create("Nubank"));
        CreditCard inter = creditCardRepository.save(CreditCard.create("Inter"));

        // Active (pending): sourceWalletId == walletId guarantees inclusion in
        // findByWalletContext's "source wallet" branch regardless of date math.
        Installment activeNubank = installmentRepository.save(Installment.create(
                "Notebook", null, Money.of(new BigDecimal("6000.00")), Money.of(new BigDecimal("1000.00")),
                6, LocalDate.of(2026, 5, 10), nubank.getId(), null, walletId,
                YearMonth.of(2026, 5), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        Installment activeInter = installmentRepository.save(Installment.create(
                "Phone", null, Money.of(new BigDecimal("3000.00")), Money.of(new BigDecimal("500.00")),
                6, LocalDate.of(2026, 6, 1), inter.getId(), null, walletId,
                YearMonth.of(2026, 6), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        // Finished (done): lastInstallmentDate < 2026-07, owner-scoped (findFinishedByWalletContext
        // has no walletId filter at all -- see InstallmentRepository#findFinishedByWalletContext Javadoc).
        // sourceWalletId intentionally left null (standalone) here; a *different* wallet of the same
        // owner is covered separately below by the dedicated owner-scope guard test.
        Installment finishedNubank = installmentRepository.save(Installment.create(
                "Old TV", null, Money.of(new BigDecimal("1200.00")), Money.of(new BigDecimal("600.00")),
                2, LocalDate.of(2026, 1, 5), nubank.getId(), null, null,
                YearMonth.of(2026, 1), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        Installment finishedInter = installmentRepository.save(Installment.create(
                "Old Chair", null, Money.of(new BigDecimal("400.00")), Money.of(new BigDecimal("200.00")),
                2, LocalDate.of(2026, 2, 1), inter.getId(), null, null,
                YearMonth.of(2026, 2), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        // Dangling credit card reference: creditCardId is @NotBlank/non-null-enforced in the domain
        // constructor (Installment.java:52, requireNonBlank), so a literal null creditCardId cannot be
        // constructed. Substituting a nonexistent credit card id is the real equivalent scenario
        // already used in Task 3 -- the CSV cell must render empty either way.
        Installment danglingCard = installmentRepository.save(Installment.create(
                "Orphan Card Purchase", null, Money.of(new BigDecimal("3000.00")), Money.of(new BigDecimal("500.00")),
                6, LocalDate.of(2026, 6, 15), "nonexistent-credit-card-id", null, walletId,
                YearMonth.of(2026, 6), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        // Escaping: description with comma + quotes, details with a line break.
        Installment escaped = installmentRepository.save(Installment.create(
                "Compra \"grande\", parcelada", "Line one\nLine two",
                Money.of(new BigDecimal("900.00")), Money.of(new BigDecimal("150.00")),
                6, LocalDate.of(2026, 6, 20), nubank.getId(), null, walletId,
                YearMonth.of(2026, 6), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        // Deleted: must not appear.
        Installment toDelete = installmentRepository.save(Installment.create(
                "Deleted Item", null, Money.of(new BigDecimal("1800.00")), Money.of(new BigDecimal("300.00")),
                6, LocalDate.of(2026, 6, 25), nubank.getId(), null, walletId,
                YearMonth.of(2026, 6), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        installmentRepository.save(toDelete.delete(Clock.systemUTC()));

        // Another owner entirely: must not appear (multi-tenant isolation).
        installmentRepository.save(Installment.create(
                "Other Owner Purchase", null, Money.of(new BigDecimal("4200.00")), Money.of(new BigDecimal("700.00")),
                6, LocalDate.of(2026, 5, 1), nubank.getId(), null, walletId,
                YearMonth.of(2026, 5), FlagEnum.NONE, Clock.systemUTC(), OTHER_OWNER_ID));

        MvcResult result = mockMvc.perform(get("/installments/wallet/{walletId}/export", walletId))
                .andExpect(status().isOk())
                .andReturn();

        String csv = result.getResponse().getContentAsString();
        // NOTE: csv.lines() is not record-safe here -- the escaped row's "details" field embeds
        // a literal '\n' (per the task's escaping scenario), so plain line-splitting over-counts
        // physical lines vs. logical CSV records. Row-level assertions below therefore operate on
        // csv.lines() only for the simple (non-escaped) rows, and separately on a quote-aware
        // extraction for the escaped row (see extractEscapedRow/parseCsvLine).
        List<String> lines = csv.lines().toList();

        // 1 header + 6 rows (2 active + 2 finished + 1 dangling-card + 1 escaped, the last of
        // which spans 2 physical lines because of its embedded newline) = 8 physical lines.
        // The deleted and other-owner installments must not appear.
        assertThat(lines).hasSize(8);
        assertThat(lines.get(0)).isEqualTo(
                "Name,Total Amount,Installment Count,Installment Value,Purchase Date,Last Installment Date,Credit Card,Notes,Status");

        String activeNubankLine = findLineFor(lines, "Notebook");
        String activeInterLine = findLineFor(lines, "Phone");
        String finishedNubankLine = findLineFor(lines, "Old TV");
        String finishedInterLine = findLineFor(lines, "Old Chair");
        String danglingCardLine = findLineFor(lines, "Orphan Card Purchase");

        // Tagging: active rows are PENDING, finished rows are DONE.
        assertThat(activeNubankLine).endsWith(",PENDING");
        assertThat(activeInterLine).endsWith(",PENDING");
        assertThat(finishedNubankLine).endsWith(",DONE");
        assertThat(finishedInterLine).endsWith(",DONE");

        // Credit card name resolution: proves the batch mapping is correct per-row, not just that it runs.
        assertThat(activeNubankLine).contains(",Nubank,");
        assertThat(activeInterLine).contains(",Inter,");
        assertThat(finishedNubankLine).contains(",Nubank,");
        assertThat(finishedInterLine).contains(",Inter,");

        // Dangling/nonexistent credit card id -> empty CSV cell (name unresolved), not an error.
        assertThat(danglingCardLine).isEqualTo("Orphan Card Purchase,3000.00,6,500.00,2026-06-15,11/2026,,,PENDING");

        // Escaped row: still parses to exactly 9 fields despite embedded comma/quotes/newline.
        String escapedRow = extractEscapedRow(csv);
        List<String> fields = parseCsvLine(escapedRow);
        assertThat(fields).hasSize(9);
        assertThat(fields.get(0)).isEqualTo("Compra \"grande\", parcelada");
        assertThat(fields.get(7)).isEqualTo("Line one\nLine two");
        assertThat(fields.get(8)).isEqualTo("PENDING");
    }

    @Test
    void exportByWalletId_withCreditCardFilter_reducesResultInBothActiveAndFinishedSources() throws Exception {
        String walletId = createWallet("Filter Wallet", "2026-07-01", "2026-07");

        CreditCard nubank = creditCardRepository.save(CreditCard.create("Nubank"));
        CreditCard inter = creditCardRepository.save(CreditCard.create("Inter"));

        installmentRepository.save(Installment.create(
                "Active Nubank", null, Money.of(new BigDecimal("3000.00")), Money.of(new BigDecimal("500.00")),
                6, LocalDate.of(2026, 5, 10), nubank.getId(), null, walletId,
                YearMonth.of(2026, 5), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        installmentRepository.save(Installment.create(
                "Active Inter", null, Money.of(new BigDecimal("1800.00")), Money.of(new BigDecimal("300.00")),
                6, LocalDate.of(2026, 6, 1), inter.getId(), null, walletId,
                YearMonth.of(2026, 6), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        installmentRepository.save(Installment.create(
                "Finished Nubank", null, Money.of(new BigDecimal("1200.00")), Money.of(new BigDecimal("600.00")),
                2, LocalDate.of(2026, 1, 5), nubank.getId(), null, null,
                YearMonth.of(2026, 1), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));
        installmentRepository.save(Installment.create(
                "Finished Inter", null, Money.of(new BigDecimal("400.00")), Money.of(new BigDecimal("200.00")),
                2, LocalDate.of(2026, 2, 1), inter.getId(), null, null,
                YearMonth.of(2026, 2), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        MvcResult unfiltered = mockMvc.perform(get("/installments/wallet/{walletId}/export", walletId))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(unfiltered.getResponse().getContentAsString().lines().toList()).hasSize(5); // header + 4

        MvcResult filtered = mockMvc.perform(get("/installments/wallet/{walletId}/export", walletId)
                        .param("creditCardId", nubank.getId()))
                .andExpect(status().isOk())
                .andReturn();
        List<String> filteredLines = filtered.getResponse().getContentAsString().lines().toList();

        // header + Active Nubank + Finished Nubank only -- proves the filter is applied to
        // BOTH the active (findByWalletContext) and finished (findFinishedByWalletContext) sources.
        assertThat(filteredLines).hasSize(3);
        assertThat(filteredLines).anyMatch(line -> line.startsWith("Active Nubank,"));
        assertThat(filteredLines).anyMatch(line -> line.startsWith("Finished Nubank,"));
        assertThat(filteredLines).noneMatch(line -> line.startsWith("Active Inter,"));
        assertThat(filteredLines).noneMatch(line -> line.startsWith("Finished Inter,"));
    }

    /**
     * Guard test for finding #1 (see {@link InstallmentRepository#findFinishedByWalletContext(YearMonth, String,
     * br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder, String)} Javadoc): the
     * "done" source is owner-scoped, NOT wallet-scoped. A finished installment tied to a completely
     * different wallet of the SAME owner still appears in this wallet's export.
     *
     * <p>This test exists to freeze the decision, not celebrate it -- it is deliberate, mirrors the
     * existing {@code /finished} endpoint exactly, and must NOT be "fixed" by adding wallet scoping.
     * Doing so would silently break parity with the {@code /finished} screen, which callers already
     * depend on. See the Javadoc on the port method for the full rationale.</p>
     */
    @Test
    void exportByWalletId_finishedInstallmentFromDifferentWalletOfSameOwner_stillAppears_asDocumentedTradeoff() throws Exception {
        String exportWalletId = createWallet("Export Wallet", "2026-07-01", "2026-07");
        String otherWalletId = createWallet("Other Wallet Same Owner", "2026-01-01", "2026-01");

        CreditCard nubank = creditCardRepository.save(CreditCard.create("Nubank"));

        // Finished installment sourced from a DIFFERENT wallet (otherWalletId), same owner ("legacy").
        installmentRepository.save(Installment.create(
                "Cross-Wallet Finished Item", null, Money.of(new BigDecimal("800.00")), Money.of(new BigDecimal("400.00")),
                2, LocalDate.of(2026, 1, 5), nubank.getId(), null, otherWalletId,
                YearMonth.of(2026, 1), FlagEnum.NONE, Clock.systemUTC(), Installment.LEGACY_OWNER_ID));

        MvcResult result = mockMvc.perform(get("/installments/wallet/{walletId}/export", exportWalletId))
                .andExpect(status().isOk())
                .andReturn();

        String csv = result.getResponse().getContentAsString();
        assertThat(csv).contains("Cross-Wallet Finished Item");
        assertThat(csv).contains("Cross-Wallet Finished Item,800.00,2,400.00,2026-01-05,02/2026,Nubank,,DONE");
    }

    private String createWallet(String description, String startDate, String effectiveMonth) throws Exception {
        return extractId(mockMvc.perform(post("/wallets")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "%s",
                                  "budget": 10000.00,
                                  "startDate": "%s",
                                  "closedDate": null,
                                  "closed": false,
                                  "effectiveMonth": "%s",
                                  "state": "PRODUCTION"
                                }
                                """.formatted(description, startDate, effectiveMonth)))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String extractId(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private static String findLineFor(List<String> lines, String descriptionPrefix) {
        return lines.stream()
                .filter(line -> line.startsWith(descriptionPrefix + ","))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No CSV line found starting with: " + descriptionPrefix));
    }

    private static String extractEscapedRow(String csv) {
        // The escaped description opens with a quote (since it contains a comma+quotes),
        // so the row starts with `"Compra ""grande"""...` and spans until the matching closing
        // quote followed by the field separator/newline structure. We locate it by its unique marker.
        int start = csv.indexOf("\"Compra");
        assertThat(start).as("escaped row not found in CSV").isGreaterThanOrEqualTo(0);
        // Splitting the whole CSV by lines is unsafe here because the escaped details field
        // embeds a literal newline. Instead, take the substring from the marker to the next
        // ",PENDING\n" or ",DONE\n" terminator, whichever comes first -- this row is PENDING
        // (its sourceWalletId matches the export wallet), but we don't assume it is the LAST
        // PENDING row in the output, only that its own terminator is the next status marker
        // after the "Compra marker, which holds regardless of overall row ordering.
        int pendingEnd = csv.indexOf(",PENDING\n", start);
        int doneEnd = csv.indexOf(",DONE\n", start);
        int statusEnd = (pendingEnd == -1) ? doneEnd
                : (doneEnd == -1) ? pendingEnd
                : Math.min(pendingEnd, doneEnd);
        assertThat(statusEnd).as("end of escaped row not found").isGreaterThanOrEqualTo(0);
        String terminator = statusEnd == pendingEnd ? ",PENDING" : ",DONE";
        return csv.substring(start, statusEnd + terminator.length());
    }

    /**
     * Minimal RFC-4180-style CSV line parser sufficient for this test's assertions
     * (handles quoted fields containing commas, escaped double-quotes, and embedded newlines).
     */
    private static List<String> parseCsvLine(String line) {
        List<String> fields = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(c);
                }
            }
        }
        fields.add(current.toString());
        return fields;
    }
}
