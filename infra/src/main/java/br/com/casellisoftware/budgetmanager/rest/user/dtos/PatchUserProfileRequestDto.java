package br.com.casellisoftware.budgetmanager.rest.user.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code PATCH /users/me} (Sword &amp; Shield — support for frontend
 * F-B3). {@code displayName} reuses the EXACT same bounds as {@code
 * RegisterRequestDto.displayName} — deliberately kept symmetric with registration so
 * a name that was accepted at signup can never become unchangeable later, and vice
 * versa (same discipline as Tema C's password-policy-symmetry fix, C7).
 */
public record PatchUserProfileRequestDto(
        @NotBlank
        @Size(min = 2, max = 50, message = "must be between 2 and 50 characters")
        @Pattern(regexp = "^[^\\p{Cntrl}]+$", message = "must not contain control characters")
        String displayName
) {
}
