package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * Success response for {@code POST /auth/reset-password} (Sword &amp; Shield C3/C4).
 * Deliberately minimal — no account details, matching this project's convention for
 * terminal auth actions (see {@link VerifyEmailResponseDto}).
 */
public record ResetPasswordResponseDto(String message) {
}
