package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code POST /auth/reset-password} (Sword &amp; Shield C3).
 *
 * <p>{@code newPassword}'s constraints are copied verbatim from
 * {@link RegisterRequestDto#password()} — same min/max length and same letter+digit
 * {@code @Pattern} — deliberately, not reinvented, per the epic plan's "reaproveitar,
 * não reinventar" instruction. Bean Validation annotations cannot be shared via
 * inheritance across two unrelated record types, so exact duplication (kept in sync by
 * inspection, same as the project has no shared custom constraint annotation for this
 * policy today) is the mechanism available; if a third caller ever needs this policy, a
 * dedicated {@code @ValidPassword} composed constraint would be the point at which
 * duplicating stops being reasonable — same threshold {@link
 * br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenHasher}'s
 * javadoc applies to hashing logic.</p>
 */
public record ResetPasswordRequestDto(
        @NotBlank String token,
        @NotBlank
        @Size(min = 12, max = 128, message = "must be between 12 and 128 characters")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                 message = "must contain at least one letter and one digit")
        String newPassword
) {
}
