package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * Generic forgot-password response — intentionally identical whether the email doesn't
 * exist, belongs to an account that hasn't confirmed its email yet, or genuinely got a
 * password-reset email sent. Callers cannot distinguish the three outcomes, which
 * prevents account enumeration (same discipline as {@link ResendVerificationResponseDto},
 * OWASP ASVS V3.2.2).
 */
public record ForgotPasswordResponseDto(String message) {
}
