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
 *
 * <p>{@code displayName} is trimmed in the compact constructor, BEFORE Bean Validation
 * runs against it — not after, by whichever use case happens to consume this DTO. This
 * closes a gap a review found: trimming only in the use case let {@code "  A  "} (length
 * 3, passes {@code @Size(min=2)}) persist as {@code "A"} (1 char, under the minimum),
 * because the validated string and the stored string were not the same string. Now they
 * always are — the value {@code @Size}/{@code @Pattern} check IS the value that ends up
 * in {@code User.displayName}. See {@code RegisterRequestDto}'s matching compact
 * constructor for the symmetric fix on the registration path.</p>
 */
public record PatchUserProfileRequestDto(
        @NotBlank
        @Size(min = 2, max = 50, message = "must be between 2 and 50 characters")
        @Pattern(regexp = "^[^\\p{Cntrl}]+$", message = "must not contain control characters")
        String displayName
) {
    public PatchUserProfileRequestDto {
        displayName = displayName == null ? null : displayName.trim();
    }
}
