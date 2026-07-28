package br.com.casellisoftware.budgetmanager.rest.pendingexpensereview;

import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ConfirmPendingReviewsOutput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.DiscardPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.EditPendingReviewBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.ListPendingReviewsBoundary;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PatchPendingReviewInput;
import br.com.casellisoftware.budgetmanager.application.pendingexpensereview.boundary.PendingExpenseReviewOutput;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotEditableException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.pendingexpensereview.PendingExpenseReviewStatus;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.ConfirmPendingReviewsResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.dtos.PendingExpenseReviewResponseDto;
import br.com.casellisoftware.budgetmanager.rest.pendingexpensereview.mappers.PendingExpenseReviewRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code @WebMvcTest} for {@link PendingExpenseReviewController}. Validates HTTP contract:
 * status codes, JSON body shape, and error mapping via {@link GlobalExceptionHandler}.
 */
@WebMvcTest(controllers = PendingExpenseReviewController.class)
@Import(GlobalExceptionHandler.class)
class PendingExpenseReviewControllerTest {

    private static final String BASE_PATH = "/pending-reviews";
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ListPendingReviewsBoundary listPendingReviewsBoundary;

    @MockitoBean
    private EditPendingReviewBoundary editPendingReviewBoundary;

    @MockitoBean
    private DiscardPendingReviewBoundary discardPendingReviewBoundary;

    @MockitoBean
    private ConfirmPendingReviewsBoundary confirmPendingReviewsBoundary;

    @MockitoBean
    private PendingExpenseReviewRestMapper mapper;

    private PendingExpenseReviewOutput output(String id) {
        return new PendingExpenseReviewOutput(id, "pending-1", "Nubank", "1234", "Nubank",
                new BigDecimal("100.00"), "BRL", "Merchant", Instant.parse("2026-07-20T12:00:00Z"),
                null, "Merchant", null, PendingExpenseReviewStatus.PENDING_REVIEW);
    }

    private PendingExpenseReviewResponseDto responseDto(String id) {
        return new PendingExpenseReviewResponseDto(id, "pending-1", "Nubank", "1234", "Nubank",
                new BigDecimal("100.00"), "BRL", "Merchant", Instant.parse("2026-07-20T12:00:00Z"),
                null, "Merchant", null, PendingExpenseReviewStatus.PENDING_REVIEW);
    }

    // ---------- GET /pending-reviews ----------

    @Test
    void list_returnsPendingItems() throws Exception {
        when(listPendingReviewsBoundary.execute(anyString())).thenReturn(List.of(output("prev-1")));
        when(mapper.outputToResponseDto(any())).thenReturn(responseDto("prev-1"));

        mockMvc.perform(get(BASE_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("prev-1"))
                .andExpect(jsonPath("$[0].resolvedName").value("Merchant"))
                .andExpect(jsonPath("$[0].status").value("PENDING_REVIEW"));
    }

    @Test
    void list_empty_returnsEmptyArray() throws Exception {
        when(listPendingReviewsBoundary.execute(anyString())).thenReturn(List.of());

        mockMvc.perform(get(BASE_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- PATCH /pending-reviews/{id} ----------

    @Test
    void patch_validPayload_returns200() throws Exception {
        when(mapper.toPatchInput(eq("prev-1"), anyString(), any()))
                .thenReturn(PatchPendingReviewInput.ofName("prev-1", "owner-1", "Custom Name"));
        when(editPendingReviewBoundary.execute(any())).thenReturn(output("prev-1"));
        when(mapper.outputToResponseDto(any())).thenReturn(responseDto("prev-1"));

        mockMvc.perform(patch(BASE_PATH + "/prev-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nameOverride\": \"Custom Name\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("prev-1"));
    }

    @Test
    void patch_installmentNumberBelowMin_returns400() throws Exception {
        mockMvc.perform(patch(BASE_PATH + "/prev-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"installmentNumber\": 1}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.correlationId", org.hamcrest.Matchers.matchesPattern(UUID_REGEX)));
    }

    @Test
    void patch_notFound_returns404() throws Exception {
        when(mapper.toPatchInput(eq("missing"), anyString(), any()))
                .thenReturn(PatchPendingReviewInput.ofName("missing", "owner-1", "X"));
        when(editPendingReviewBoundary.execute(any()))
                .thenThrow(new PendingExpenseReviewNotFoundException("missing"));

        mockMvc.perform(patch(BASE_PATH + "/missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nameOverride\": \"X\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Pending expense review not found"));
    }

    @Test
    void patch_alreadyConfirmed_returns409() throws Exception {
        when(mapper.toPatchInput(eq("prev-2"), anyString(), any()))
                .thenReturn(PatchPendingReviewInput.ofName("prev-2", "owner-1", "X"));
        when(editPendingReviewBoundary.execute(any()))
                .thenThrow(new PendingExpenseReviewNotEditableException("prev-2", PendingExpenseReviewStatus.CONFIRMED));

        mockMvc.perform(patch(BASE_PATH + "/prev-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nameOverride\": \"X\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Pending expense review not editable"));
    }

    // ---------- DELETE /pending-reviews/{id} ----------

    @Test
    void discard_happyPath_returns204() throws Exception {
        mockMvc.perform(delete(BASE_PATH + "/prev-1"))
                .andExpect(status().isNoContent());

        verify(discardPendingReviewBoundary).execute(eq("prev-1"), anyString());
    }

    @Test
    void discard_notFound_returns404() throws Exception {
        org.mockito.Mockito.doThrow(new PendingExpenseReviewNotFoundException("missing"))
                .when(discardPendingReviewBoundary).execute(eq("missing"), anyString());

        mockMvc.perform(delete(BASE_PATH + "/missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    void discard_confirmedItem_returns409() throws Exception {
        org.mockito.Mockito.doThrow(new PendingExpenseReviewNotEditableException("prev-3", PendingExpenseReviewStatus.CONFIRMED))
                .when(discardPendingReviewBoundary).execute(eq("prev-3"), anyString());

        mockMvc.perform(delete(BASE_PATH + "/prev-3"))
                .andExpect(status().isConflict());
    }

    // ---------- POST /pending-reviews/confirm ----------

    @Test
    void confirm_happyPath_returns200WithConfirmedAndFailed() throws Exception {
        ConfirmPendingReviewsOutput output = new ConfirmPendingReviewsOutput(
                List.of(new ConfirmPendingReviewsOutput.ConfirmedItem("prev-1", "exp-1")),
                List.of(new ConfirmPendingReviewsOutput.FailedItem("prev-2", "No PRODUCTION wallet"))
        );
        when(confirmPendingReviewsBoundary.execute(anyString(), any())).thenReturn(output);
        when(mapper.confirmOutputToResponseDto(output)).thenReturn(new ConfirmPendingReviewsResponseDto(
                List.of(new ConfirmPendingReviewsResponseDto.ConfirmedItemDto("prev-1", "exp-1")),
                List.of(new ConfirmPendingReviewsResponseDto.FailedItemDto("prev-2", "No PRODUCTION wallet"))
        ));

        mockMvc.perform(post(BASE_PATH + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"prev-1\", \"prev-2\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed[0].pendingExpenseReviewId").value("prev-1"))
                .andExpect(jsonPath("$.confirmed[0].expenseId").value("exp-1"))
                .andExpect(jsonPath("$.failed[0].pendingExpenseReviewId").value("prev-2"))
                .andExpect(jsonPath("$.failed[0].errorMessage").value("No PRODUCTION wallet"));
    }

    @Test
    void confirm_emptyIds_returns400() throws Exception {
        mockMvc.perform(post(BASE_PATH + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void confirm_missingIds_returns400() throws Exception {
        mockMvc.perform(post(BASE_PATH + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void confirm_moreThan100Ids_returns400() throws Exception {
        String tooManyIds = IntStream.range(0, 101)
                .mapToObj(i -> "\"id-" + i + "\"")
                .collect(Collectors.joining(",", "[", "]"));

        mockMvc.perform(post(BASE_PATH + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": " + tooManyIds + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void confirm_exactly100Ids_isAccepted() throws Exception {
        ConfirmPendingReviewsOutput output = new ConfirmPendingReviewsOutput(List.of(), List.of());
        when(confirmPendingReviewsBoundary.execute(anyString(), any())).thenReturn(output);
        when(mapper.confirmOutputToResponseDto(output))
                .thenReturn(new ConfirmPendingReviewsResponseDto(List.of(), List.of()));

        String exactly100Ids = IntStream.range(0, 100)
                .mapToObj(i -> "\"id-" + i + "\"")
                .collect(Collectors.joining(",", "[", "]"));

        mockMvc.perform(post(BASE_PATH + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": " + exactly100Ids + "}"))
                .andExpect(status().isOk());
    }
}
