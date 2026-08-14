package br.com.casellisoftware.budgetmanager.application.auth.boundary;

/**
 * Consumes a plaintext {@code PASSWORD_RESET} token to set a new password (Sword &amp;
 * Shield C3/C4).
 */
public interface ResetPasswordBoundary {

    /**
     * Validates and atomically consumes the token, then re-hashes {@code newPassword}
     * and revokes every refresh token belonging to the token's owner, in the same
     * operation — see {@code ResetPasswordUseCase} for the full ordering rationale.
     *
     * @throws br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException
     *         if the token does not exist, has expired, was already consumed, or was
     *         issued for a purpose other than {@code PASSWORD_RESET}
     */
    void execute(ResetPasswordInput input);
}
