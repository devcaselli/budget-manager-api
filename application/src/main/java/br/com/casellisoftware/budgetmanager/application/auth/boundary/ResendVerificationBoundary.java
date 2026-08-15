package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * Requests a fresh email-verification email (Sword &amp; Shield B6).
 *
 * <p>Always succeeds from the caller's point of view — see {@link
 * br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase}
 * for the anti-enumeration reasoning. This method never throws for a "not found" or
 * "already verified" email; it silently no-ops.</p>
 */
public interface ResendVerificationBoundary {

    void execute(ResendVerificationInput input);
}
