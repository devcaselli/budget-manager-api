package br.com.casellisoftware.budgetmanager.domain.verification;

/**
 * Thrown when a verification token cannot be honored — because it does not exist,
 * has expired, has already been consumed, or was issued for a different
 * {@link TokenPurpose} than the endpoint expects.
 *
 * <p>A single exception type for all four cases (rather than one per cause) is
 * intentional, mirroring {@code InvalidCredentialsException}'s anti-enumeration
 * discipline: it prevents a caller from distinguishing "token never existed" from
 * "token expired" from "token already used" from "wrong purpose" via the exception/
 * response alone (Sword &amp; Shield B5).</p>
 */
public class InvalidOrExpiredTokenException extends RuntimeException {

    public InvalidOrExpiredTokenException() {
        super("Invalid or expired token");
    }
}
