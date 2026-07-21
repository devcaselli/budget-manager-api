package br.com.casellisoftware.budgetmanager.rest.tag.mappers;

import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagInput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagResponseDto;
import org.mapstruct.Mapper;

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
}
