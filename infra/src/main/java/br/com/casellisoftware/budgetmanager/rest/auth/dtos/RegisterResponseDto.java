package br.com.casellisoftware.budgetmanager.rest.auth.dtos;

/**
 * Generic registration response returned for both new and duplicate registrations.
 *
 * <p>The message is intentionally vague — it does not confirm whether the account
 * was created or already existed, preventing account enumeration (OWASP ASVS V3.2.2).</p>
 *
 * <p>Deliberately does <strong>not</strong> carry {@code displayName} (or any other
 * user field, Sword &amp; Shield A5): this DTO is shared verbatim by the success and
 * duplicate-email branches ({@link br.com.casellisoftware.budgetmanager.rest.auth.AuthController#register}
 * swallows {@link br.com.casellisoftware.budgetmanager.domain.user.exception.UserAlreadyExistsException}
 * precisely so both return the same body). Echoing the display name back would either
 * leak account existence (populated on success, absent on duplicate) or require
 * fabricating a value — both violate the enumeration-safety contract this DTO exists
 * to enforce. Registration also does not log the caller in, so there is no token to
 * carry the {@code name} claim either. The frontend gets the display name from the
 * subsequent {@code /auth/token} call, which returns {@link TokenResponseDto#displayName()}.</p>
 */
public record RegisterResponseDto(String message) {
}
