package br.com.casellisoftware.budgetmanager.rest.user.mappers;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.configs.mapstruct.ProjectMapper;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileRequestDto;
import br.com.casellisoftware.budgetmanager.rest.user.dtos.PatchUserProfileResponseDto;
import org.mapstruct.Mapper;

@Mapper(config = ProjectMapper.class)
public interface UserRestMapper {

    default PatchUserProfileInput toPatchUserProfileInput(PatchUserProfileRequestDto dto, String userId) {
        return new PatchUserProfileInput(userId, dto.displayName());
    }

    default PatchUserProfileResponseDto toPatchUserProfileResponseDto(PatchUserProfileOutput output) {
        return new PatchUserProfileResponseDto(output.id(), output.displayName());
    }
}
