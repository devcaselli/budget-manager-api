package br.com.casellisoftware.budgetmanager.rest.tag.mappers;

import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationEntry;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagAccumulationEntryResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagAccumulationResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagResponseDto;
import org.mapstruct.Mapper;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@Mapper(config = ProjectMapper.class)
public interface TagRestMapper {

    default TagInput tagRequestDtoToTagInput(TagRequestDto dto) {
        return new TagInput(dto.name(), dto.parentId(), null);
    }

    default PatchTagInput tagPatchRequestDtoToPatchTagInput(TagPatchRequestDto dto) {
        return new PatchTagInput(dto.name(), dto.parentId());
    }

    default TagResponseDto tagOutputToTagResponseDto(TagOutput output) {
        return new TagResponseDto(output.id(), output.name(), output.parentId());
    }

    default TagAccumulationResponseDto tagAccumulationOutputToResponseDto(TagAccumulationOutput output) {
        return new TagAccumulationResponseDto(
                output.walletId(),
                output.entries().stream().map(this::toEntryResponseDto).toList());
    }

    private TagAccumulationEntryResponseDto toEntryResponseDto(TagAccumulationEntry entry) {
        Map<String, BigDecimal> breakdown = entry.breakdown().entrySet().stream()
                .collect(Collectors.toMap(
                        e -> e.getKey().name(),
                        e -> e.getValue().amount(),
                        (a, b) -> a,
                        LinkedHashMap::new));
        return new TagAccumulationEntryResponseDto(
                entry.tagId(), entry.tagName(), entry.parentId(), entry.total().amount(),
                entry.directTotal().amount(), entry.inheritedTotal().amount(), breakdown);
    }
}
