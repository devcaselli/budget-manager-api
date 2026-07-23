package br.com.casellisoftware.budgetmanager.rest.tag;

import br.com.casellisoftware.budgetmanager.application.tag.accumulation.AccumulationSourceType;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationEntry;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.FindAllTagsBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.tag.TagHierarchyViolationException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.wallet.exception.WalletNotFoundException;
import br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagAccumulationEntryResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagAccumulationResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.mappers.TagRestMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TagController.class)
@Import(GlobalExceptionHandler.class)
class TagControllerTest {

    private static final String TAGS_PATH = "/tags";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private SaveTagBoundary saveTagBoundary;

    @MockitoBean
    private PatchTagBoundary patchTagBoundary;

    @MockitoBean
    private FindAllTagsBoundary findAllTagsBoundary;

    @MockitoBean
    private DeleteTagBoundary deleteTagBoundary;

    @MockitoBean
    private TagAccumulationBoundary tagAccumulationBoundary;

    @MockitoBean
    private TagRestMapper mapper;

    @Test
    void save_validPayload_returns201WithLocationAndBody() throws Exception {
        TagRequestDto request = new TagRequestDto("Groceries", null);
        TagInput input = new TagInput("Groceries", null, null);
        TagOutput output = new TagOutput("tag-1", "Groceries", null);
        TagResponseDto response = new TagResponseDto("tag-1", "Groceries", null);
        when(mapper.tagRequestDtoToTagInput(any(TagRequestDto.class))).thenReturn(input);
        when(saveTagBoundary.execute(any(TagInput.class))).thenReturn(output);
        when(mapper.tagOutputToTagResponseDto(output)).thenReturn(response);

        mockMvc.perform(post(TAGS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/tags/tag-1"))
                .andExpect(jsonPath("$.id").value("tag-1"))
                .andExpect(jsonPath("$.name").value("Groceries"))
                .andExpect(jsonPath("$.parentId").doesNotExist());
    }

    @Test
    void save_blankName_returns400() throws Exception {
        String body = """
                {
                  "name": " ",
                  "parentId": null
                }
                """;

        mockMvc.perform(post(TAGS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));

        verify(saveTagBoundary, never()).execute(any());
    }

    @Test
    void save_parentNotFound_returns404() throws Exception {
        TagRequestDto request = new TagRequestDto("Supermarket", "missing-parent");
        TagInput input = new TagInput("Supermarket", "missing-parent", null);
        when(mapper.tagRequestDtoToTagInput(any(TagRequestDto.class))).thenReturn(input);
        when(saveTagBoundary.execute(any(TagInput.class))).thenThrow(new TagNotFoundException("missing-parent"));

        mockMvc.perform(post(TAGS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Tag not found"));
    }

    @Test
    void save_thirdHierarchyLevel_returns422() throws Exception {
        TagRequestDto request = new TagRequestDto("Deep", "subtag-1");
        TagInput input = new TagInput("Deep", "subtag-1", null);
        when(mapper.tagRequestDtoToTagInput(any(TagRequestDto.class))).thenReturn(input);
        when(saveTagBoundary.execute(any(TagInput.class)))
                .thenThrow(new TagHierarchyViolationException("parent tag must be a root tag"));

        mockMvc.perform(post(TAGS_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Tag hierarchy violation"));
    }

    @Test
    void findAll_returnsFlatList() throws Exception {
        TagOutput parent = new TagOutput("parent-1", "Food", null);
        TagOutput child = new TagOutput("child-1", "Supermarket", "parent-1");
        when(findAllTagsBoundary.execute(anyString())).thenReturn(List.of(parent, child));
        when(mapper.tagOutputToTagResponseDto(parent)).thenReturn(new TagResponseDto("parent-1", "Food", null));
        when(mapper.tagOutputToTagResponseDto(child)).thenReturn(new TagResponseDto("child-1", "Supermarket", "parent-1"));

        mockMvc.perform(get(TAGS_PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("parent-1"))
                .andExpect(jsonPath("$[1].parentId").value("parent-1"));
    }

    @Test
    void update_validPayload_returns200() throws Exception {
        TagPatchRequestDto request = new TagPatchRequestDto("Food", null);
        PatchTagInput input = new PatchTagInput("Food", null);
        TagOutput output = new TagOutput("tag-1", "Food", null);
        when(mapper.tagPatchRequestDtoToPatchTagInput(any(TagPatchRequestDto.class))).thenReturn(input);
        when(patchTagBoundary.execute(eq("tag-1"), eq(input), anyString())).thenReturn(output);
        when(mapper.tagOutputToTagResponseDto(output)).thenReturn(new TagResponseDto("tag-1", "Food", null));

        mockMvc.perform(put(TAGS_PATH + "/tag-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Food"));
    }

    @Test
    void update_missing_returns404() throws Exception {
        TagPatchRequestDto request = new TagPatchRequestDto("Food", null);
        PatchTagInput input = new PatchTagInput("Food", null);
        when(mapper.tagPatchRequestDtoToPatchTagInput(any(TagPatchRequestDto.class))).thenReturn(input);
        when(patchTagBoundary.execute(eq("missing"), eq(input), anyString()))
                .thenThrow(new TagNotFoundException("missing"));

        mockMvc.perform(put(TAGS_PATH + "/missing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Tag not found"));
    }

    @Test
    void deleteById_returns204() throws Exception {
        mockMvc.perform(delete(TAGS_PATH + "/tag-1"))
                .andExpect(status().isNoContent());

        verify(deleteTagBoundary).execute(eq("tag-1"), anyString());
    }

    @Test
    void deleteById_missing_returns404() throws Exception {
        doThrow(new TagNotFoundException("missing"))
                .when(deleteTagBoundary).execute(eq("missing"), anyString());

        mockMvc.perform(delete(TAGS_PATH + "/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Tag not found"));
    }

    @Test
    void accumulation_validWallet_returns200WithEntries() throws Exception {
        TagAccumulationEntry entry = new TagAccumulationEntry(
                "tag-1", "Food", null, Money.of("150.00"), Money.of("150.00"), Money.of("0.00"),
                Map.of(AccumulationSourceType.EXPENSE, Money.of("150.00")));
        TagAccumulationOutput output = new TagAccumulationOutput("wallet-1", List.of(entry));
        TagAccumulationEntryResponseDto entryDto = new TagAccumulationEntryResponseDto(
                "tag-1", "Food", null, new BigDecimal("150.00"), new BigDecimal("150.00"), new BigDecimal("0.00"),
                Map.of("EXPENSE", new BigDecimal("150.00")));
        TagAccumulationResponseDto responseDto = new TagAccumulationResponseDto("wallet-1", List.of(entryDto));

        when(tagAccumulationBoundary.execute(eq("wallet-1"), anyString())).thenReturn(output);
        when(mapper.tagAccumulationOutputToResponseDto(output)).thenReturn(responseDto);

        mockMvc.perform(get(TAGS_PATH + "/accumulation").param("walletId", "wallet-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.walletId").value("wallet-1"))
                .andExpect(jsonPath("$.entries[0].tagId").value("tag-1"))
                .andExpect(jsonPath("$.entries[0].total").value(150.00))
                .andExpect(jsonPath("$.entries[0].directTotal").value(150.00))
                .andExpect(jsonPath("$.entries[0].inheritedTotal").value(0.00))
                .andExpect(jsonPath("$.entries[0].breakdown.EXPENSE").value(150.00));
    }

    @Test
    void accumulation_parentWithInherited_returns200WithDirectAndInheritedTotals() throws Exception {
        TagAccumulationEntry parentEntry = new TagAccumulationEntry(
                "parent-1", "Casa", null, Money.of("200.00"), Money.of("80.00"), Money.of("120.00"),
                Map.of(AccumulationSourceType.EXPENSE, Money.of("80.00")));
        TagAccumulationOutput output = new TagAccumulationOutput("wallet-1", List.of(parentEntry));
        TagAccumulationEntryResponseDto parentDto = new TagAccumulationEntryResponseDto(
                "parent-1", "Casa", null, new BigDecimal("200.00"), new BigDecimal("80.00"), new BigDecimal("120.00"),
                Map.of("EXPENSE", new BigDecimal("80.00")));
        TagAccumulationResponseDto responseDto = new TagAccumulationResponseDto("wallet-1", List.of(parentDto));

        when(tagAccumulationBoundary.execute(eq("wallet-1"), anyString())).thenReturn(output);
        when(mapper.tagAccumulationOutputToResponseDto(output)).thenReturn(responseDto);

        mockMvc.perform(get(TAGS_PATH + "/accumulation").param("walletId", "wallet-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].total").value(200.00))
                .andExpect(jsonPath("$.entries[0].directTotal").value(80.00))
                .andExpect(jsonPath("$.entries[0].inheritedTotal").value(120.00));
    }

    @Test
    void accumulation_missingWalletIdParam_returns400() throws Exception {
        mockMvc.perform(get(TAGS_PATH + "/accumulation"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));

        verify(tagAccumulationBoundary, never()).execute(any(), anyString());
    }

    @Test
    void accumulation_walletNotFound_returns404() throws Exception {
        when(tagAccumulationBoundary.execute(eq("missing-wallet"), anyString()))
                .thenThrow(new WalletNotFoundException("missing-wallet"));

        mockMvc.perform(get(TAGS_PATH + "/accumulation").param("walletId", "missing-wallet"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Wallet not found"));
    }
}
