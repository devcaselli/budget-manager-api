package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * Generic resend-verification response — intentionally identical whether the email
 * doesn't exist, already belongs to a verified account, or genuinely got a new
 * verification email sent. Callers cannot distinguish the three outcomes, which
 * prevents account enumeration (same discipline as {@link RegisterResponseDto},
 * OWASP ASVS V3.2.2).
 */
public record ResendVerificationResponseDto(String message) {
}
