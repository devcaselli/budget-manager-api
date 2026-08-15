package br.com.casellisoftware.budgetmanager.domain.user.exception;

/**
 * Raised when an authenticated request references a user id that no longer exists in
 * storage — e.g. a still-valid JWT issued to an account that was deleted before the
 * token's natural expiry.
 *
 * <p>Deliberately distinct from {@link UserNotFoundException}: that exception is
 * scoped to the unauthenticated login path and is mapped by {@code
 * GlobalExceptionHandler} to a generic 401 "Invalid credentials" body for
 * anti-enumeration reasons (an email lookup miss must look identical to a wrong
 * password to an anonymous caller). Reusing it here would mislead an already-JWT-
 * authenticated caller with a "bad credentials" message for what is actually a
 * stale-token/deleted-account edge case — a genuine 404, not a login failure.</p>
 */
public class UserAccountNotFoundException extends RuntimeException {

    public UserAccountNotFoundException(String userId) {
        super("User account not found: " + userId);
    }
}
