package br.com.casellisoftware.budgetmanager.configs.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Rate-limit configuration bound from {@code app.rate-limit.*}.
 *
 * <p>All duration fields are in seconds. Limits are per-IP (and optionally per-email
 * for endpoints that carry an email in the request body). Set {@code enabled=false}
 * to disable entirely (dev/test).</p>
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(

        /**
         * Master switch. When false the filter is a no-op.
         * Default: true (production-safe).
         */
        boolean enabled,

        /**
         * Whether to trust the {@code X-Forwarded-For} header for IP extraction.
         * Enable only when the app sits behind a trusted reverse proxy.
         * Default: false.
         */
        boolean trustForwardedFor,

        /**
         * Maximum number of distinct IP keys kept in the Caffeine cache.
         * Entries expire after {@code cacheExpirySeconds} of inactivity.
         * Default: 10_000.
         */
        long cacheMaxSize,

        /**
         * Inactivity TTL (seconds) after which a cache entry is evicted.
         * Should be >= max window across all limits.
         * Default: 3600 (1 hour).
         */
        long cacheExpirySeconds,

        Token token,
        Register register,
        VerifyEmail verifyEmail,
        ResendVerification resendVerification,
        ForgotPassword forgotPassword,
        ResetPassword resetPassword

) {

    public record Token(
            /** Requests per minute per IP on POST /auth/token. Default: 20. */
            long ipRequestsPerMinute,
            /** Requests per hour per email on POST /auth/token. Default: 10. */
            long emailRequestsPerHour
    ) {}

    public record Register(
            /** Requests per hour per IP on POST /auth/register. Default: 5. */
            long ipRequestsPerHour
    ) {}

    public record VerifyEmail(
            /**
             * Requests per minute per IP on POST /auth/verify-email. Default: 30.
             * No email dimension — the request body carries only an unguessable
             * 256-bit token, not an email address. This limit is defense-in-depth
             * against automated hammering, not a realistic brute-force defense.
             */
            long ipRequestsPerMinute
    ) {}

    public record ResendVerification(
            /**
             * Requests per hour per IP on POST /auth/resend-verification. Default: 5.
             * Mirrors register's IP limit — stops one attacker from spraying many
             * distinct victim emails.
             */
            long ipRequestsPerHour,
            /**
             * Requests per hour per email on POST /auth/resend-verification. Default: 3.
             * Stricter than /auth/token's per-email limit (10/hour) — this endpoint's
             * abuse cost is external (spamming a victim's real inbox, burning Resend
             * sending reputation/quota), not just internal DB cycles. Stops an attacker
             * from hammering ONE victim's email even while rotating IPs.
             */
            long emailRequestsPerHour
    ) {}

    public record ForgotPassword(
            /**
             * Requests per hour per IP on POST /auth/forgot-password. Default: 5.
             * Same starting policy as resend-verification's IP limit — identical abuse
             * profile (stops one attacker from spraying many distinct victim emails).
             * Sword &amp; Shield C6 reviews/tunes this; C1 ships a reasonable starting
             * point rather than no protection at all (the B5/B6-then-B8 gap this project
             * already paid for once).
             */
            long ipRequestsPerHour,
            /**
             * Requests per hour per email on POST /auth/forgot-password. Default: 3.
             * Same starting policy as resend-verification's email limit — stops an
             * attacker from hammering ONE victim's inbox with reset emails even while
             * rotating IPs.
             */
            long emailRequestsPerHour
    ) {}

    public record ResetPassword(
            /**
             * Requests per minute per IP on POST /auth/reset-password. Default: 30.
             * No email dimension — same reasoning as {@link VerifyEmail}: the request
             * body carries a token, not an email address. Mirrors verify-email's IP
             * limit rather than forgot-password's, since the abuse profile is identical
             * (defense-in-depth against automated hammering of an unguessable 256-bit
             * token, not a realistic brute-force defense — the token space, not this
             * limit, is what actually prevents guessing). Sword &amp; Shield C6 reviews/
             * tunes this; C3/C4 ship a reasonable starting point rather than none, same
             * discipline C1 established for forgot-password.
             */
            long ipRequestsPerMinute
    ) {}

    /** Defaults applied when properties are absent. */
    public static RateLimitProperties defaults() {
        return new RateLimitProperties(
                true,
                false,
                10_000L,
                3600L,
                new Token(20L, 10L),
                new Register(5L),
                new VerifyEmail(30L),
                new ResendVerification(5L, 3L),
                new ForgotPassword(5L, 3L),
                new ResetPassword(30L)
        );
    }
}
