package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * Requests a password-reset email (Sword &amp; Shield C1).
 *
 * <p>Always succeeds from the caller's point of view — see {@code ForgotPasswordUseCase}
 * for the full anti-enumeration reasoning. This method never throws for a "not found" or
 * "not yet verified" email; it silently no-ops.</p>
 */
public interface ForgotPasswordBoundary {

    void execute(ForgotPasswordInput input);
}
