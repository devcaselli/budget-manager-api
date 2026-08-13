package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ResendVerificationRequestDto(
        @NotBlank @Email String email
) {
}
