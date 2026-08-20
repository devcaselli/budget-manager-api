package br.com.casellisoftware.budgetmanager.rest.reservedbudget;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindActiveReservedBudgetsByMonthBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindAllReservedBudgetsBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindReservedBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetVersionOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotActiveInMonthException;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.PagedReservedBudgetResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetLinkResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetMigrationRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetMigrationResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetVersionResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.mappers.ReservedBudgetRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

@WebMvcTest(controllers = ReservedBudgetController.class)
@Import(GlobalExceptionHandler.class)
class ReservedBudgetControllerTest {

    private static final String PATH = "/reserved-budgets";
    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private SaveReservedBudgetBoundary saveReservedBudgetBoundary;

    @MockitoBean
    private PatchReservedBudgetBoundary patchReservedBudgetBoundary;

    @MockitoBean
    private DeleteReservedBudgetBoundary deleteReservedBudgetBoundary;

    @MockitoBean
    private FindReservedBudgetByIdBoundary findReservedBudgetByIdBoundary;

    @MockitoBean
    private FindAllReservedBudgetsBoundary findAllReservedBudgetsBoundary;

    @MockitoBean
    private FindActiveReservedBudgetsByMonthBoundary findActiveReservedBudgetsByMonthBoundary;

    @MockitoBean
    private br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceBoundary linkReservedBudgetSourceBoundary;

    @MockitoBean
    private br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceBoundary unlinkReservedBudgetSourceBoundary;

    @MockitoBean
    private CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary;

    @MockitoBean
    private DeleteReservedBudgetMigrationBoundary deleteReservedBudgetMigrationBoundary;

    @MockitoBean
    private ReservedBudgetRestMapper mapper;

    @Test
    void save_validPayload_returns201WithLocationAndBody() throws Exception {
        ReservedBudgetRequestDto request = new ReservedBudgetRequestDto("Aluguel", "rent", new BigDecimal("2000.00"), "BRL", YearMonth.of(2025, 3));
        ReservedBudgetInput input = new ReservedBudgetInput("Aluguel", "rent", new BigDecimal("2000.00"), "BRL", YearMonth.of(2025, 3), FlagEnum.NONE);
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(mapper.toInput(any(ReservedBudgetRequestDto.class))).thenReturn(input);
        when(saveReservedBudgetBoundary.execute(input)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/reserved-budgets/rb-1"))
                .andExpect(jsonPath("$.id").value("rb-1"))
                .andExpect(jsonPath("$.description").value("Aluguel"))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.startMonth").value("2025-03"))
                .andExpect(jsonPath("$.versions[0].amount").value(2000.00));
    }

    @Test
    void save_invalidPayload_returns400WithFieldErrors() throws Exception {
        String body = """
                {
                    "description": "",
                    "budget": -1,
                    "currency": "BR",
                    "effectiveMonth": null
                }
                """;

        mockMvc.perform(post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("description", "budget", "currency", "effectiveMonth")));

        verify(saveReservedBudgetBoundary, never()).execute(any());
    }

    @Test
    void patch_validPayload_returns200WithBody() throws Exception {
        ReservedBudgetPatchRequestDto request = new ReservedBudgetPatchRequestDto("Aluguel apto", new BigDecimal("1500.00"));
        PatchReservedBudgetInput input = new PatchReservedBudgetInput("rb-1", "Aluguel apto", null, new BigDecimal("1500.00"), FlagEnum.NONE);
        ReservedBudgetOutput output = output("rb-1", "Aluguel apto");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel apto");

        when(mapper.toPatchInput(eq("rb-1"), any(ReservedBudgetPatchRequestDto.class))).thenReturn(input);
        when(patchReservedBudgetBoundary.execute(input)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(patch(PATH + "/rb-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Aluguel apto"));
    }

    @Test
    void findById_whenFound_returns200WithBody() throws Exception {
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(findReservedBudgetByIdBoundary.execute("rb-1", "legacy")).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(get(PATH + "/rb-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("rb-1"));
    }

    @Test
    void findById_withMigrationsAndEndMonth_returnsExactJsonShapeFromSection1Contract() throws Exception {
        // Proves the exact JSON shape from backend-tasks.md section 1: migratedAmount,
        // migrations[] (with all 6 fields), endMonth, skippedMonths — the contract the frontend
        // consumes literally, field names included.
        ReservedBudgetMigrationResponseDto migration = new ReservedBudgetMigrationResponseDto(
                "eb-777", "bullet-42", "Lazer", new BigDecimal("500.00"),
                YearMonth.of(2026, 8), "Migração para Lazer");
        ReservedBudgetResponseDto response = new ReservedBudgetResponseDto(
                "rb-123",
                "Reserva de viagem",
                null,
                "BRL",
                YearMonth.of(2026, 1),
                List.of(new ReservedBudgetVersionResponseDto(YearMonth.of(2026, 1), new BigDecimal("2000.00"))),
                List.of(new ReservedBudgetLinkResponseDto(
                        br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType.SUBSCRIPTION,
                        "sub-9", YearMonth.of(2026, 1))),
                false,
                FlagEnum.NONE,
                new BigDecimal("300.00"),
                new BigDecimal("1200.00"),
                new BigDecimal("500.00"),
                List.of(migration),
                YearMonth.of(2026, 10),
                List.of(YearMonth.of(2026, 9))
        );
        ReservedBudgetOutput output = output("rb-123", "Reserva de viagem");

        when(findReservedBudgetByIdBoundary.execute("rb-123", "legacy")).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(get(PATH + "/rb-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("rb-123"))
                .andExpect(jsonPath("$.consumedAmount").value(300.00))
                .andExpect(jsonPath("$.remainingAmount").value(1200.00))
                .andExpect(jsonPath("$.migratedAmount").value(500.00))
                .andExpect(jsonPath("$.migrations.length()").value(1))
                .andExpect(jsonPath("$.migrations[0].extraBudgetId").value("eb-777"))
                .andExpect(jsonPath("$.migrations[0].bulletId").value("bullet-42"))
                .andExpect(jsonPath("$.migrations[0].bulletDescription").value("Lazer"))
                .andExpect(jsonPath("$.migrations[0].amount").value(500.00))
                .andExpect(jsonPath("$.migrations[0].effectiveMonth").value("2026-08"))
                .andExpect(jsonPath("$.migrations[0].description").value("Migração para Lazer"))
                .andExpect(jsonPath("$.endMonth").value("2026-10"))
                .andExpect(jsonPath("$.skippedMonths.length()").value(1))
                .andExpect(jsonPath("$.skippedMonths[0]").value("2026-09"));
    }

    @Test
    void findById_noMigrations_migratedAmountIsZero_migrationsIsEmptyArray_notNull() throws Exception {
        // Section 1 contract: migratedAmount is 0 (never null) and migrations is [] (never null)
        // when a month was resolved but there is nothing to report — distinct from the paginated
        // list endpoint's null/null when no month was resolved at all.
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(findReservedBudgetByIdBoundary.execute("rb-1", "legacy")).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(get(PATH + "/rb-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.migratedAmount").value(0.00))
                .andExpect(jsonPath("$.migrations").isArray())
                .andExpect(jsonPath("$.migrations.length()").value(0))
                .andExpect(jsonPath("$.endMonth").doesNotExist())
                .andExpect(jsonPath("$.skippedMonths").isArray())
                .andExpect(jsonPath("$.skippedMonths.length()").value(0));
    }

    @Test
    void findById_whenMissing_returns404() throws Exception {
        when(findReservedBudgetByIdBoundary.execute("missing", "legacy"))
                .thenThrow(new ReservedBudgetNotFoundException("missing"));

        mockMvc.perform(get(PATH + "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void findAll_withoutActiveAt_returnsPaged() throws Exception {
        PageResult<ReservedBudgetOutput> page = new PageResult<>(List.of(output("rb-1", "Aluguel")), 0, 20, 1, 1);
        PagedReservedBudgetResponseDto response = new PagedReservedBudgetResponseDto(List.of(response("rb-1", "Aluguel")), 0, 20, 1, 1);

        when(findAllReservedBudgetsBoundary.execute(0, 20, "legacy")).thenReturn(page);
        when(mapper.toPagedResponse(page)).thenReturn(response);

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void findAll_withActiveAt_returnsActive() throws Exception {
        List<ReservedBudgetOutput> active = List.of(output("rb-1", "Aluguel"));
        PagedReservedBudgetResponseDto response = new PagedReservedBudgetResponseDto(List.of(response("rb-1", "Aluguel")), 0, 1, 1, 1);

        when(findActiveReservedBudgetsByMonthBoundary.execute(YearMonth.of(2025, 3), "legacy")).thenReturn(active);
        when(mapper.toPagedResponse(active)).thenReturn(response);

        mockMvc.perform(get(PATH).param("activeAt", "2025-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("rb-1"));
    }

    @Test
    void delete_end_returns200WithBody() throws Exception {
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.END, "legacy");

        when(deleteReservedBudgetBoundary.execute(expectedInput)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "END").param("walletId", "wallet-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("rb-1"));

        verify(deleteReservedBudgetBoundary).execute(expectedInput);
    }

    @Test
    void delete_skipMonth_returns200WithBody() throws Exception {
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.SKIP_MONTH, "legacy");

        when(deleteReservedBudgetBoundary.execute(expectedInput)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "SKIP_MONTH").param("walletId", "wallet-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("rb-1"));

        verify(deleteReservedBudgetBoundary).execute(expectedInput);
    }

    @Test
    void delete_modeMissing_returns400() throws Exception {
        mockMvc.perform(delete(PATH + "/rb-1").param("walletId", "wallet-1"))
                .andExpect(status().isBadRequest());

        verify(deleteReservedBudgetBoundary, never()).execute(any());
    }

    @Test
    void delete_modeInvalid_returns400() throws Exception {
        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "FOO").param("walletId", "wallet-1"))
                .andExpect(status().isBadRequest());

        verify(deleteReservedBudgetBoundary, never()).execute(any());
    }

    @Test
    void delete_walletIdMissing_returns400() throws Exception {
        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "END"))
                .andExpect(status().isBadRequest());

        verify(deleteReservedBudgetBoundary, never()).execute(any());
    }

    @Test
    void delete_end_activeMigrations_returns409WithFullProblemDetail() throws Exception {
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.END, "legacy");
        ReservedBudgetHasActiveMigrationsException.BlockingMigration blocking =
                new ReservedBudgetHasActiveMigrationsException.BlockingMigration("eb-777", "bullet-42", "Lazer", Money.of("500.00", java.util.Currency.getInstance("BRL")));
        ReservedBudgetHasActiveMigrationsException exception = new ReservedBudgetHasActiveMigrationsException(
                "rb-1", YearMonth.of(2026, 8), ReservedBudgetDeleteMode.END, List.of(blocking));

        when(deleteReservedBudgetBoundary.execute(expectedInput)).thenThrow(exception);

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "END").param("walletId", "wallet-1"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Reserved budget has active migrations"))
                .andExpect(jsonPath("$.reservedBudgetId").value("rb-1"))
                .andExpect(jsonPath("$.mode").value("END"))
                .andExpect(jsonPath("$.month").value("2026-08"))
                .andExpect(jsonPath("$.migrationCount").value(1))
                .andExpect(jsonPath("$.migrations[0].extraBudgetId").value("eb-777"))
                .andExpect(jsonPath("$.migrations[0].bulletId").value("bullet-42"))
                .andExpect(jsonPath("$.migrations[0].bulletDescription").value("Lazer"))
                .andExpect(jsonPath("$.migrations[0].amount").value(500.00))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void delete_skipMonth_activeMigrations_returns409WithFullProblemDetail() throws Exception {
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.SKIP_MONTH, "legacy");
        ReservedBudgetHasActiveMigrationsException.BlockingMigration blocking =
                new ReservedBudgetHasActiveMigrationsException.BlockingMigration("eb-777", "bullet-42", "Lazer", Money.of("500.00", java.util.Currency.getInstance("BRL")));
        ReservedBudgetHasActiveMigrationsException exception = new ReservedBudgetHasActiveMigrationsException(
                "rb-1", YearMonth.of(2026, 8), ReservedBudgetDeleteMode.SKIP_MONTH, List.of(blocking));

        when(deleteReservedBudgetBoundary.execute(expectedInput)).thenThrow(exception);

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "SKIP_MONTH").param("walletId", "wallet-1"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.mode").value("SKIP_MONTH"))
                .andExpect(jsonPath("$.migrationCount").value(1))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void delete_notActiveInMonth_returns422() throws Exception {
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.END, "legacy");
        when(deleteReservedBudgetBoundary.execute(expectedInput))
                .thenThrow(new ReservedBudgetNotActiveInMonthException("rb-1", YearMonth.of(2025, 1)));

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "END").param("walletId", "wallet-1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Reserved budget not active in month"))
                .andExpect(jsonPath("$.correlationId").exists());
    }

    @Test
    void delete_notFound_returns404() throws Exception {
        DeleteReservedBudgetInput expectedInput = new DeleteReservedBudgetInput("rb-1", "wallet-1", ReservedBudgetDeleteMode.END, "legacy");
        when(deleteReservedBudgetBoundary.execute(expectedInput))
                .thenThrow(new ReservedBudgetNotFoundException("rb-1"));

        mockMvc.perform(delete(PATH + "/rb-1").param("mode", "END").param("walletId", "wallet-1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createMigration_validPayload_returns201WithLocationAndBody() throws Exception {
        ReservedBudgetMigrationRequestDto request = new ReservedBudgetMigrationRequestDto(
                "wallet-1", "bullet-1", new BigDecimal("500.00"), "Migração para Lazer");
        CreateReservedBudgetMigrationInput input = new CreateReservedBudgetMigrationInput(
                "rb-1", "wallet-1", "bullet-1", new BigDecimal("500.00"), "Migração para Lazer", "legacy");
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(mapper.toMigrationInput(eq("rb-1"), any(ReservedBudgetMigrationRequestDto.class))).thenReturn(input);
        when(createReservedBudgetMigrationBoundary.execute(input)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/reserved-budgets/rb-1"))
                .andExpect(jsonPath("$.id").value("rb-1"));

        verify(createReservedBudgetMigrationBoundary).execute(input);
    }

    @Test
    void createMigration_amountMissing_returns400() throws Exception {
        String body = """
                {
                    "walletId": "wallet-1",
                    "bulletId": "bullet-1"
                }
                """;

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        verify(createReservedBudgetMigrationBoundary, never()).execute(any());
    }

    @Test
    void createMigration_amountZero_returns400() throws Exception {
        String body = """
                {
                    "walletId": "wallet-1",
                    "bulletId": "bullet-1",
                    "amount": 0
                }
                """;

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(createReservedBudgetMigrationBoundary, never()).execute(any());
    }

    @Test
    void createMigration_amountNegative_returns400() throws Exception {
        String body = """
                {
                    "walletId": "wallet-1",
                    "bulletId": "bullet-1",
                    "amount": -1
                }
                """;

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(createReservedBudgetMigrationBoundary, never()).execute(any());
    }

    @Test
    void createMigration_walletIdBlank_returns400() throws Exception {
        String body = """
                {
                    "walletId": "",
                    "bulletId": "bullet-1",
                    "amount": 500.00
                }
                """;

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verify(createReservedBudgetMigrationBoundary, never()).execute(any());
    }

    @Test
    void createMigration_ownerIdInBodyIsIgnored_usesAuthenticatedUser() throws Exception {
        // The DTO has no ownerId field at all, so it cannot be smuggled in the body — the mapper
        // always sources it from AuthenticatedUser via withOwnerId(...). This test proves the
        // wiring end to end: whatever the mapper returns pre-ownerId gets the authenticated
        // owner regardless of body content.
        ReservedBudgetMigrationRequestDto request = new ReservedBudgetMigrationRequestDto(
                "wallet-1", "bullet-1", new BigDecimal("500.00"), null);
        CreateReservedBudgetMigrationInput mapped = new CreateReservedBudgetMigrationInput(
                "rb-1", "wallet-1", "bullet-1", new BigDecimal("500.00"), null, "someone-else");
        CreateReservedBudgetMigrationInput expected = new CreateReservedBudgetMigrationInput(
                "rb-1", "wallet-1", "bullet-1", new BigDecimal("500.00"), null, "legacy");
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(mapper.toMigrationInput(eq("rb-1"), any(ReservedBudgetMigrationRequestDto.class))).thenReturn(mapped);
        when(createReservedBudgetMigrationBoundary.execute(expected)).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(post(PATH + "/rb-1/migrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        verify(createReservedBudgetMigrationBoundary).execute(expected);
    }

    @Test
    void deleteMigration_valid_returns200WithBody() throws Exception {
        ReservedBudgetOutput output = output("rb-1", "Aluguel");
        ReservedBudgetResponseDto response = response("rb-1", "Aluguel");

        when(deleteReservedBudgetMigrationBoundary.execute("rb-1", "eb-777", "legacy")).thenReturn(output);
        when(mapper.toResponse(output)).thenReturn(response);

        mockMvc.perform(delete(PATH + "/rb-1/migrations/eb-777"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("rb-1"));

        verify(deleteReservedBudgetMigrationBoundary).execute("rb-1", "eb-777", "legacy");
    }

    private static ReservedBudgetOutput output(String id, String description) {
        return new ReservedBudgetOutput(
                id,
                description,
                "rent",
                "BRL",
                YearMonth.of(2025, 3),
                List.of(new ReservedBudgetVersionOutput(YearMonth.of(2025, 3), new BigDecimal("2000.00"))),
                List.of(),
                false,
                FlagEnum.NONE,
                new BigDecimal("0.00"),
                new BigDecimal("2000.00"),
                BigDecimal.ZERO,
                List.of(),
                null,
                List.of()
        );
    }

    private static ReservedBudgetResponseDto response(String id, String description) {
        return new ReservedBudgetResponseDto(
                id,
                description,
                "rent",
                "BRL",
                YearMonth.of(2025, 3),
                List.of(new ReservedBudgetVersionResponseDto(YearMonth.of(2025, 3), new BigDecimal("2000.00"))),
                List.of(),
                false,
                FlagEnum.NONE,
                new BigDecimal("0.00"),
                new BigDecimal("2000.00"),
                BigDecimal.ZERO,
                List.of(),
                null,
                List.of()
        );
    }
}
