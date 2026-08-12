package br.com.casellisoftware.budgetmanager.application.auth.boundary;

public interface VerifyEmailBoundary {

    /**
     * Consumes a plaintext email-verification token: marks the corresponding user's
     * {@code emailVerified} true and the token consumed (single-use).
     *
     * @throws br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException
     *         if the token does not exist, has expired, was already consumed, or was
     *         issued for a purpose other than {@code EMAIL_VERIFICATION}
     */
    void execute(VerifyEmailInput input);
}
