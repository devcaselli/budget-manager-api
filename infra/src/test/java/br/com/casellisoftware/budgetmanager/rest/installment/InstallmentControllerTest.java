package br.com.casellisoftware.budgetmanager.rest.installment;

import br.com.casellisoftware.budgetmanager.application.installment.boundary.DeleteInstallmentBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.ExportInstallmentsBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.FindInstallmentByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.FindInstallmentsByWalletIdBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportRow;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportStatus;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentOutput;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.PatchInstallmentBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.PatchInstallmentInput;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.SaveStandaloneInstallmentBoundary;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentAlreadyDeletedException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;
import br.com.casellisoftware.budgetmanager.domain.wallet.WalletState;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.installment.dtos.InstallmentResponseDto;
import br.com.casellisoftware.budgetmanager.rest.installment.dtos.PagedInstallmentResponseDto;
import br.com.casellisoftware.budgetmanager.rest.installment.mappers.InstallmentRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InstallmentController.class)
@Import(GlobalExceptionHandler.class)
class InstallmentControllerTest {

    private static final String INSTALLMENTS_PATH = "/installments";
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FindInstallmentByIdBoundary findInstallmentByIdBoundary;

    @MockitoBean
    private FindInstallmentsByWalletIdBoundary findInstallmentsByWalletIdBoundary;

    @MockitoBean
    private DeleteInstallmentBoundary deleteInstallmentBoundary;

    @MockitoBean
    private SaveStandaloneInstallmentBoundary saveStandaloneInstallmentBoundary;

    @MockitoBean
    private PatchInstallmentBoundary patchInstallmentBoundary;

    @MockitoBean
    private ExportInstallmentsBoundary exportInstallmentsBoundary;

    @MockitoBean
    private FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;

    @MockitoBean
    private InstallmentRestMapper mapper;

    @Test
    void findById_whenFound_returns200WithBody() throws Exception {
        InstallmentOutput output = output("inst-1", false, null);
        InstallmentResponseDto response = response("inst-1", false, null);

        when(findInstallmentByIdBoundary.findById("inst-1", "legacy")).thenReturn(output);
        when(mapper.installmentOutputToInstallmentResponseDto(output)).thenReturn(response);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/inst-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("inst-1"))
                .andExpect(jsonPath("$.installmentNumber").value(6))
                .andExpect(jsonPath("$.sourceWalletId").value("wallet-1"))
                .andExpect(jsonPath("$.deleted").value(false));
    }

    @Test
    void findById_whenMissing_returns404() throws Exception {
        when(findInstallmentByIdBoundary.findById("missing", "legacy"))
                .thenThrow(new InstallmentNotFoundException("missing"));

        mockMvc.perform(get(INSTALLMENTS_PATH + "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Installment not found"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void findByWalletId_returnsMappedList() throws Exception {
        InstallmentOutput first = output("inst-1", false, null);
        InstallmentOutput second = output("inst-2", true, LocalDateTime.of(2026, 7, 1, 12, 0));
        InstallmentResponseDto firstResponse = response("inst-1", false, null);
        InstallmentResponseDto secondResponse = response("inst-2", true, LocalDateTime.of(2026, 7, 1, 12, 0));

        PageResult<InstallmentOutput> result = new PageResult<>(List.of(first, second), 0, 20, 2, 1);
        PagedInstallmentResponseDto responsePage = new PagedInstallmentResponseDto(
                List.of(firstResponse, secondResponse), 0, 20, 2, 1);
        when(findInstallmentsByWalletIdBoundary.execute(org.mockito.ArgumentMatchers.eq("wallet-1"), any(), any()))
                .thenReturn(result);
        when(mapper.installmentOutputToInstallmentResponseDto(first)).thenReturn(firstResponse);
        when(mapper.installmentOutputToInstallmentResponseDto(second)).thenReturn(secondResponse);
        when(mapper.toPagedResponse(result)).thenReturn(responsePage);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder("inst-1", "inst-2")));
    }

    @Test
    void findFinishedByWalletId_returnsMappedPage() throws Exception {
        InstallmentOutput first = output("fin-1", false, null);
        InstallmentResponseDto firstResponse = response("fin-1", false, null);

        PageResult<InstallmentOutput> result = new PageResult<>(List.of(first), 0, 20, 1, 1);
        PagedInstallmentResponseDto responsePage = new PagedInstallmentResponseDto(
                List.of(firstResponse), 0, 20, 1, 1);
        when(findInstallmentsByWalletIdBoundary.executeFinished(org.mockito.ArgumentMatchers.eq("wallet-1"), any(), any()))
                .thenReturn(result);
        when(mapper.toPagedResponse(result)).thenReturn(responsePage);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/finished"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", containsInAnyOrder("fin-1")))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(findInstallmentsByWalletIdBoundary).executeFinished(org.mockito.ArgumentMatchers.eq("wallet-1"), any(), org.mockito.ArgumentMatchers.eq("legacy"));
    }

    @Test
    void deleteById_returns204() throws Exception {
        mockMvc.perform(delete(INSTALLMENTS_PATH + "/inst-1"))
                .andExpect(status().isNoContent());

        verify(deleteInstallmentBoundary).execute("inst-1", "legacy");
    }

    @Test
    void deleteById_whenAlreadyDeleted_returns409() throws Exception {
        doThrow(new InstallmentAlreadyDeletedException("inst-1"))
                .when(deleteInstallmentBoundary).execute(org.mockito.ArgumentMatchers.eq("inst-1"), org.mockito.ArgumentMatchers.anyString());

        mockMvc.perform(delete(INSTALLMENTS_PATH + "/inst-1"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Installment already deleted"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void findByWalletId_whenBoundaryFails_propagates404() throws Exception {
        when(findInstallmentsByWalletIdBoundary.execute(org.mockito.ArgumentMatchers.eq("wallet-missing"), any(), any()))
                .thenThrow(new br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException("wallet-missing"));

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Wallet not found"));

        verify(mapper, never()).installmentOutputToInstallmentResponseDto(org.mockito.ArgumentMatchers.any());
    }

    // ---------- GET /installments/wallet/{walletId}/export ----------

    @Test
    void exportByWalletId_returnsCsvAttachment() throws Exception {
        InstallmentExportRow row = new InstallmentExportRow(
                "Notebook",
                new BigDecimal("6000.00"),
                6,
                new BigDecimal("1000.00"),
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 10),
                "Nubank",
                null,
                InstallmentExportStatus.PENDING);
        Wallet wallet = wallet("wallet-1", YearMonth.of(2026, 7));

        when(exportInstallmentsBoundary.execute("wallet-1", null, InstallmentSortOrder.ENDING_SOON, "legacy"))
                .thenReturn(List.of(row));
        when(findWalletDomainByIdBoundary.findById("wallet-1", "legacy")).thenReturn(wallet);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/export"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("installments-2026-07-wallet-1.csv")))
                .andExpect(content().string("""
                        Name,Total Amount,Installment Count,Installment Value,Purchase Date,Last Installment Date,Credit Card,Notes,Status
                        Notebook,6000.00,6,1000.00,2026-05-10,10/2026,Nubank,,PENDING
                        """));
    }

    @Test
    void exportByWalletId_propagatesParamsWithDefaultSort() throws Exception {
        Wallet wallet = wallet("wallet-1", YearMonth.of(2026, 7));

        when(exportInstallmentsBoundary.execute(eq("wallet-1"), eq("cc1"), eq(InstallmentSortOrder.ENDING_SOON), eq("legacy")))
                .thenReturn(List.of());
        when(findWalletDomainByIdBoundary.findById("wallet-1", "legacy")).thenReturn(wallet);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/export")
                        .param("creditCardId", "cc1"))
                .andExpect(status().isOk());

        verify(exportInstallmentsBoundary).execute("wallet-1", "cc1", InstallmentSortOrder.ENDING_SOON, "legacy");
    }

    @Test
    void exportByWalletId_withExplicitSort_propagatesSort() throws Exception {
        Wallet wallet = wallet("wallet-1", YearMonth.of(2026, 7));

        when(exportInstallmentsBoundary.execute(eq("wallet-1"), isNull(), eq(InstallmentSortOrder.ENDING_LATE), eq("legacy")))
                .thenReturn(List.of());
        when(findWalletDomainByIdBoundary.findById("wallet-1", "legacy")).thenReturn(wallet);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/export")
                        .param("sort", "ENDING_LATE"))
                .andExpect(status().isOk());

        verify(exportInstallmentsBoundary).execute("wallet-1", null, InstallmentSortOrder.ENDING_LATE, "legacy");
    }

    @Test
    void exportByWalletId_withInvalidSort_returns400() throws Exception {
        // Updated by RBM-B7 (reserved-budget-migrations epic): GlobalExceptionHandler gained a
        // MethodArgumentTypeMismatchException handler to make an invalid mode=FOO query param
        // on DELETE /reserved-budgets/{id} return 400 instead of 500. That handler is generic
        // (keyed on the Spring exception type, not on any reserved-budget-specific type), so it
        // fixes every enum query-param conversion failure project-wide, this one included. The
        // previous version of this test documented the pre-fix 500 as "existing behavior" —
        // that behavior no longer exists.
        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/export")
                        .param("sort", "NOT_A_SORT"))
                .andExpect(status().isBadRequest());

        verify(exportInstallmentsBoundary, never()).execute(any(), any(), any(), any());
    }

    @Test
    void exportByWalletId_whenWalletFromAnotherOwner_returns404() throws Exception {
        when(exportInstallmentsBoundary.execute("wallet-other", null, InstallmentSortOrder.ENDING_SOON, "legacy"))
                .thenThrow(new WalletNotFoundException("wallet-other"));

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-other/export"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Wallet not found"));

        verify(findWalletDomainByIdBoundary, never()).findById(any(), any());
    }

    @Test
    void exportByWalletId_whenNoInstallments_returns200WithHeaderOnlyCsv() throws Exception {
        Wallet wallet = wallet("wallet-1", YearMonth.of(2026, 7));

        when(exportInstallmentsBoundary.execute("wallet-1", null, InstallmentSortOrder.ENDING_SOON, "legacy"))
                .thenReturn(List.of());
        when(findWalletDomainByIdBoundary.findById("wallet-1", "legacy")).thenReturn(wallet);

        mockMvc.perform(get(INSTALLMENTS_PATH + "/wallet/wallet-1/export"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(
                        "Name,Total Amount,Installment Count,Installment Value,Purchase Date,Last Installment Date,Credit Card,Notes,Status\n"));
    }

    private static Wallet wallet(String id, YearMonth effectiveMonth) {
        return new Wallet(
                id,
                "legacy",
                "Wallet",
                null,
                null,
                null,
                null,
                false,
                effectiveMonth,
                WalletState.PRODUCTION,
                FlagEnum.NONE);
    }

    // ---------- POST /installments ----------

    @Test
    void save_withOriginalValue_returns201WithLocationAndBody() throws Exception {
        InstallmentOutput output = output("inst-new", false, null);
        InstallmentResponseDto responseDto = response("inst-new", false, null);

        when(saveStandaloneInstallmentBoundary.execute(any())).thenReturn(output);
        when(mapper.installmentOutputToInstallmentResponseDto(output)).thenReturn(responseDto);

        String body = """
                {
                    "description": "Notebook",
                    "originalValue": 6000.00,
                    "currency": "BRL",
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1",
                    "sourceEffectiveMonth": "2025-02",
                    "flag": "NONE"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/installments/inst-new"))
                .andExpect(jsonPath("$.id").value("inst-new"));
    }

    @Test
    void save_withInstallmentValue_returns201() throws Exception {
        InstallmentOutput output = output("inst-new2", false, null);
        InstallmentResponseDto responseDto = response("inst-new2", false, null);

        when(saveStandaloneInstallmentBoundary.execute(any())).thenReturn(output);
        when(mapper.installmentOutputToInstallmentResponseDto(output)).thenReturn(responseDto);

        String body = """
                {
                    "description": "Notebook",
                    "installmentValue": 1000.00,
                    "currency": "BRL",
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1",
                    "sourceEffectiveMonth": "2025-02",
                    "flag": "NONE"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void save_missingDescription_returns400() throws Exception {
        String body = """
                {
                    "originalValue": 6000.00,
                    "currency": "BRL",
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1",
                    "sourceEffectiveMonth": "2025-02"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));

        verify(saveStandaloneInstallmentBoundary, never()).execute(any());
    }

    @Test
    void save_missingCurrency_returns400() throws Exception {
        String body = """
                {
                    "description": "Notebook",
                    "originalValue": 6000.00,
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1",
                    "sourceEffectiveMonth": "2025-02"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));

        verify(saveStandaloneInstallmentBoundary, never()).execute(any());
    }

    @Test
    void save_installmentNumberTooLow_returns400() throws Exception {
        String body = """
                {
                    "description": "Notebook",
                    "originalValue": 1000.00,
                    "currency": "BRL",
                    "installmentNumber": 1,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1",
                    "sourceEffectiveMonth": "2025-02"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));

        verify(saveStandaloneInstallmentBoundary, never()).execute(any());
    }

    @Test
    void save_nullSourceEffectiveMonth_returns400() throws Exception {
        String body = """
                {
                    "description": "Notebook",
                    "originalValue": 6000.00,
                    "currency": "BRL",
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc1"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));

        verify(saveStandaloneInstallmentBoundary, never()).execute(any());
    }

    @Test
    void save_creditCardNotFound_returns404() throws Exception {
        when(saveStandaloneInstallmentBoundary.execute(any()))
                .thenThrow(new CreditCardNotFoundException("cc-missing"));

        String body = """
                {
                    "description": "Notebook",
                    "originalValue": 6000.00,
                    "currency": "BRL",
                    "installmentNumber": 6,
                    "purchaseDate": "2025-01-10",
                    "creditCardId": "cc-missing",
                    "sourceEffectiveMonth": "2025-02",
                    "flag": "NONE"
                }
                """;

        mockMvc.perform(post(INSTALLMENTS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("CreditCard not found"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void patch_withTagIds_returns200WithTagsInBody() throws Exception {
        InstallmentOutput output = outputWithTags("inst-1", Set.of("tag-1", "tag-2"));
        InstallmentResponseDto response = responseWithTags("inst-1", Set.of("tag-1", "tag-2"));
        PatchInstallmentInput patchInput = new PatchInstallmentInput(
                "inst-1", null, null, null, null, null, null, null, null, null, Set.of("tag-1", "tag-2"));

        when(mapper.toPatchInput(org.mockito.ArgumentMatchers.eq("inst-1"), any())).thenReturn(patchInput);
        when(patchInstallmentBoundary.execute(any())).thenReturn(output);
        when(mapper.installmentOutputToInstallmentResponseDto(output)).thenReturn(response);

        String body = """
                {
                    "tagIds": ["tag-1", "tag-2"]
                }
                """;

        mockMvc.perform(patch(INSTALLMENTS_PATH + "/inst-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tagIds", containsInAnyOrder("tag-1", "tag-2")));
    }

    @Test
    void patch_withUnknownTagId_returns404() throws Exception {
        PatchInstallmentInput patchInput = new PatchInstallmentInput(
                "inst-1", null, null, null, null, null, null, null, null, null, Set.of("missing-tag"));
        when(mapper.toPatchInput(org.mockito.ArgumentMatchers.eq("inst-1"), any())).thenReturn(patchInput);
        when(patchInstallmentBoundary.execute(any())).thenThrow(new TagNotFoundException("missing-tag"));

        String body = """
                {
                    "tagIds": ["missing-tag"]
                }
                """;

        mockMvc.perform(patch(INSTALLMENTS_PATH + "/inst-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Tag not found"));
    }

    private static InstallmentOutput outputWithTags(String id, Set<String> tagIds) {
        return new InstallmentOutput(
                id,
                "Notebook",
                null,
                new BigDecimal("6000.00"),
                new BigDecimal("1000.00"),
                "BRL",
                6,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 10),
                "cc1",
                "wallet-1",
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                false,
                null,
                null,
                null,
                tagIds
        );
    }

    private static InstallmentResponseDto responseWithTags(String id, Set<String> tagIds) {
        return new InstallmentResponseDto(
                id,
                "Notebook",
                null,
                new BigDecimal("6000.00"),
                new BigDecimal("1000.00"),
                "BRL",
                6,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 10),
                "cc1",
                "wallet-1",
                YearMonth.of(2026, 5),
                false,
                null,
                FlagEnum.NONE,
                false,
                null,
                null,
                null,
                tagIds
        );
    }

    private static InstallmentOutput output(String id, boolean deleted, LocalDateTime deletedAt) {
        return new InstallmentOutput(
                id,
                "Notebook",
                null,
                new BigDecimal("6000.00"),
                new BigDecimal("1000.00"),
                "BRL",
                6,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 10),
                "cc1",
                "wallet-1",
                YearMonth.of(2026, 5),
                deleted,
                deletedAt,
                FlagEnum.NONE
        );
    }

    private static InstallmentResponseDto response(String id, boolean deleted, LocalDateTime deletedAt) {
        return new InstallmentResponseDto(
                id,
                "Notebook",
                null,
                new BigDecimal("6000.00"),
                new BigDecimal("1000.00"),
                "BRL",
                6,
                LocalDate.of(2026, 5, 10),
                YearMonth.of(2026, 10),
                "cc1",
                "wallet-1",
                YearMonth.of(2026, 5),
                deleted,
                deletedAt,
                FlagEnum.NONE,
                false,
                null,
                null,
                null,
                java.util.Set.of()
        );
    }
}
