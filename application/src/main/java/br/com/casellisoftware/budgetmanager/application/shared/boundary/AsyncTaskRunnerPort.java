package br.com.casellisoftware.budgetmanager.application.shared.boundary;

/**
 * Port for fire-and-forget task submission — lets a use case hand off a slow, non-critical
 * side effect (typically an outbound network call) without making its own caller wait on
 * it, while keeping {@code application} free of a direct dependency on Spring's
 * {@code TaskExecutor}/{@code @Async} machinery (this module depends on {@code domain}
 * only, same rule as every other port in this codebase).
 *
 * <p>Added for Sword &amp; Shield Tema C post-review (MAJOR 2): {@code
 * ForgotPasswordUseCase} previously called {@link
 * br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer#issueAndSendPasswordReset}
 * synchronously on its one real branch (verified user), while its other two branches
 * (unknown email, unverified email) returned immediately after a single indexed lookup.
 * That created a measurable timing oracle — the real branch always paid for a live HTTP
 * call to Resend (tens to hundreds of milliseconds) that the other two branches never
 * paid, something the class's own javadoc incorrectly dismissed as "not practically
 * exploitable" by wrongly analogizing to {@code RegisterUserUseCase}'s BCrypt cost (which
 * runs on every branch there, flattening the timing profile — not the case here, where
 * only 1 of 3 branches carries the expensive step). Submitting the token-issuance work to
 * this port collapses the dominant timing term: {@code execute} returns as soon as the
 * task is handed off, before the network call completes, so the 200 response time no
 * longer depends on Resend's latency (or its own instability) on any branch.</p>
 *
 * <p>Deliberately the simplest possible shape — {@code void execute(Runnable)}, no
 * {@code Future}/result channel — because every current and anticipated caller (email
 * issuance side effects) is genuinely fire-and-forget: the caller has already returned its
 * response to the HTTP client by the time the task might fail, and any failure inside the
 * submitted task must be handled/logged by the task itself (see {@link
 * br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender} and {@code
 * VerificationTokenIssuer#issueAndSend}'s own {@code catch (RuntimeException)}), not
 * surfaced back through this port.</p>
 */
public interface AsyncTaskRunnerPort {

    /**
     * Submits {@code task} for asynchronous execution and returns immediately — does not
     * block the caller waiting for {@code task} to complete or for any of its side
     * effects.
     *
     * @param task the work to run off the calling thread. Must handle its own failures;
     *             an exception thrown here is implementation-defined (typically logged),
     *             never propagated back to the caller of {@code execute}.
     */
    void execute(Runnable task);
}
