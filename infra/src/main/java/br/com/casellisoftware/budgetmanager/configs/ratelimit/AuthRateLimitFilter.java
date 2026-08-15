package br.com.casellisoftware.budgetmanager.configs.ratelimit;

import tools.jackson.databind.ObjectMapper;
import br.com.casellisoftware.budgetmanager.configs.RequestPathNormalizer;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Servlet filter that applies per-IP (and, for some endpoints, per-email) rate limiting
 * using Bucket4j token-bucket algorithm with Caffeine-backed cache.
 *
 * <p>Each public auth endpoint has an associated {@link RateLimitPolicy} in {@link #POLICIES},
 * keyed by servlet path. Adding a new rate-limited endpoint means adding one entry to that
 * map — there is no separate allowlist to remember to update, and no per-endpoint {@code if}
 * branch to forget. {@link #shouldNotFilter(HttpServletRequest)} and {@link #doFilterInternal}
 * both derive their behavior from the same map, so a path either has a policy (and is
 * filtered) or it doesn't (and is skipped) — single source of truth.</p>
 *
 * <p>Every policy enforces an IP bucket. A policy may additionally enforce an independent
 * email bucket (the request's {@code email} JSON field, best-effort parsed via
 * {@link CachedBodyHttpServletRequest} without consuming the stream) — see
 * {@link RateLimitPolicy#hasEmailLimit()}. Both dimensions are checked when present; either
 * one tripping is sufficient to reject the request.</p>
 *
 * <p>On limit exceeded: {@code 429 Too Many Requests} + {@code Retry-After} header
 * + RFC 7807 {@code ProblemDetail} JSON body.</p>
 *
 * <p>Cache is bounded by {@code cacheMaxSize} and evicts entries after
 * {@code cacheExpirySeconds} of inactivity — prevents OOM on IP-rotating attackers.</p>
 *
 * @implNote Time complexity: O(1) per request. Space: O(min(activeKeys, cacheMaxSize)).
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AuthRateLimitFilter.class);

    /**
     * {@code code} property value for the 429 {@code ProblemDetail} body, matching
     * {@link br.com.casellisoftware.budgetmanager.rest.advice.GlobalExceptionHandler}'s
     * {@code code} convention (Sword &amp; Shield frontend-contract support, F-A1) so the
     * frontend's {@code AuthErrorCode} union can pattern-match this response the same
     * way it does the handlers in that class, even though this filter runs before
     * {@code DispatcherServlet} and never actually reaches it.
     */
    private static final String CODE = "code";
    private static final String CODE_RATE_LIMITED = "RATE_LIMITED";

    /**
     * A single endpoint's rate-limit policy.
     *
     * @param ipCapacity        tokens per IP window (always enforced)
     * @param ipWindow          IP bucket refill window
     * @param emailCapacity     tokens per email window, or {@code null} if this endpoint
     *                          has no email dimension (e.g. no email field in the body,
     *                          or the abuse profile doesn't warrant one)
     * @param emailWindow       email bucket refill window, or {@code null} to match emailCapacity
     * @param cacheKeyNamespace short, unique prefix so buckets from different endpoints
     *                          never collide in the shared cache
     */
    record RateLimitPolicy(long ipCapacity, Duration ipWindow,
                            Long emailCapacity, Duration emailWindow,
                            String cacheKeyNamespace) {

        static RateLimitPolicy ipOnly(long ipCapacity, Duration ipWindow, String namespace) {
            return new RateLimitPolicy(ipCapacity, ipWindow, null, null, namespace);
        }

        static RateLimitPolicy ipAndEmail(long ipCapacity, Duration ipWindow,
                                           long emailCapacity, Duration emailWindow,
                                           String namespace) {
            return new RateLimitPolicy(ipCapacity, ipWindow, emailCapacity, emailWindow, namespace);
        }

        boolean hasEmailLimit() {
            return emailCapacity != null;
        }
    }

    private final RateLimitProperties props;
    private final ObjectMapper objectMapper;

    /** Path -> policy. Single source of truth for both filtering and enforcement. */
    private final Map<String, RateLimitPolicy> policies;

    private final Cache<String, Bucket> bucketCache;

    public AuthRateLimitFilter(RateLimitProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        this.bucketCache = Caffeine.newBuilder()
                .maximumSize(props.cacheMaxSize())
                .expireAfterAccess(props.cacheExpirySeconds(), TimeUnit.SECONDS)
                .build();
        this.policies = buildPolicies(props);
    }

    /**
     * Builds the path-&gt;policy map from bound properties.
     *
     * <p>Returns an empty map when the filter is disabled ({@code app.rate-limit.enabled=false}),
     * without touching the nested property groups (token/register/verifyEmail/resendVerification).
     * This matters because environments that only ever set {@code enabled=false} (e.g. this
     * project's test {@code application.yaml}, and {@code application-dev.yaml}) legitimately
     * leave those nested groups unbound — {@code null} — since nothing was expected to read them.
     * {@link #shouldNotFilter} already short-circuits on {@code !enabled} before any policy
     * lookup, so an empty map here is behaviorally equivalent and avoids a constructor-time NPE.</p>
     */
    private static Map<String, RateLimitPolicy> buildPolicies(RateLimitProperties props) {
        if (!props.enabled()) {
            return Map.of();
        }
        return Map.of(
                "/auth/token", RateLimitPolicy.ipAndEmail(
                        props.token().ipRequestsPerMinute(), Duration.ofMinutes(1),
                        props.token().emailRequestsPerHour(), Duration.ofHours(1),
                        "token"),
                "/auth/register", RateLimitPolicy.ipOnly(
                        props.register().ipRequestsPerHour(), Duration.ofHours(1),
                        "register"),
                "/auth/verify-email", RateLimitPolicy.ipOnly(
                        props.verifyEmail().ipRequestsPerMinute(), Duration.ofMinutes(1),
                        "verify-email"),
                "/auth/resend-verification", RateLimitPolicy.ipAndEmail(
                        props.resendVerification().ipRequestsPerHour(), Duration.ofHours(1),
                        props.resendVerification().emailRequestsPerHour(), Duration.ofHours(1),
                        "resend-verification"),
                "/auth/forgot-password", RateLimitPolicy.ipAndEmail(
                        props.forgotPassword().ipRequestsPerHour(), Duration.ofHours(1),
                        props.forgotPassword().emailRequestsPerHour(), Duration.ofHours(1),
                        "forgot-password"),
                "/auth/reset-password", RateLimitPolicy.ipOnly(
                        props.resetPassword().ipRequestsPerMinute(), Duration.ofMinutes(1),
                        "reset-password")
        );
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!props.enabled()) return true;
        return !policies.containsKey(RequestPathNormalizer.resolveNormalizedPath(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        String path = RequestPathNormalizer.resolveNormalizedPath(request);
        RateLimitPolicy policy = policies.get(path);
        if (policy == null) {
            // Defensive — shouldNotFilter already guarantees this branch is unreachable
            // for paths without a policy, but never silently skip enforcement here.
            chain.doFilter(request, response);
            return;
        }

        String ip = resolveIp(request);

        // 1. IP bucket — always enforced.
        Bucket ipBucket = bucketCache.get("ip:" + policy.cacheKeyNamespace() + ":" + ip,
                k -> newBucket(policy.ipCapacity(), policy.ipWindow()));
        if (!ipBucket.tryConsume(1)) {
            long waitSeconds = estimateWaitSeconds(ipBucket);
            log.warn("rate-limit: IP {} throttled on {}", ip, path);
            rejectWithTooManyRequests(response, waitSeconds);
            return;
        }

        if (!policy.hasEmailLimit()) {
            chain.doFilter(request, response);
            return;
        }

        // 2. Email bucket (best-effort — if email cannot be parsed, skip email check).
        CachedBodyHttpServletRequest cached = new CachedBodyHttpServletRequest(request);
        String email = extractEmail(cached);
        if (email != null && !email.isBlank()) {
            // m1 (Tema B review, minor): .trim() before .toLowerCase() — " victim@test.com"
            // and "victim@test.com " used to bucket independently from the canonical form,
            // giving up to 3x the intended quota per victim email (proven: 9 requests passed
            // a nominal 3/hr limit across 3 whitespace variants). @Email validation on the
            // DTO already rejects the padded variants with 400 before any mail sends, so the
            // impact was quota-burn on a victim's legitimate resend budget, not actual inbox
            // flooding — but the bucket key should still be canonical.
            Bucket emailBucket = bucketCache.get(
                    "email:" + policy.cacheKeyNamespace() + ":" + email.trim().toLowerCase(),
                    k -> newBucket(policy.emailCapacity(), policy.emailWindow()));
            if (!emailBucket.tryConsume(1)) {
                long waitSeconds = estimateWaitSeconds(emailBucket);
                log.warn("rate-limit: email throttled on {} (ip={})", path, ip);
                rejectWithTooManyRequests(response, waitSeconds);
                return;
            }
        }

        chain.doFilter(cached, response);
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static Bucket newBucket(long tokens, Duration period) {
        return Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(tokens)
                        .refillGreedy(tokens, period)
                        .build())
                .build();
    }

    private static long estimateWaitSeconds(Bucket bucket) {
        return bucket.getAvailableTokens() == 0
                ? bucket.estimateAbilityToConsume(1).getNanosToWaitForRefill() / 1_000_000_000L
                : 0L;
    }

    private String resolveIp(HttpServletRequest request) {
        if (props.trustForwardedFor()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                // Take the first (leftmost) IP — the original client
                return forwarded.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private String extractEmail(CachedBodyHttpServletRequest request) {
        try {
            var node = objectMapper.readTree(request.getCachedBody());
            var emailNode = node.get("email");
            return emailNode != null ? emailNode.asText(null) : null;
        } catch (Exception e) {
            log.debug("rate-limit: could not parse email from request body — skipping email bucket");
            return null;
        }
    }

    private void rejectWithTooManyRequests(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        problem.setTitle("Too Many Requests");
        problem.setDetail("Rate limit exceeded. Please slow down and try again later.");
        problem.setType(URI.create("about:blank"));
        problem.setProperty(CODE, CODE_RATE_LIMITED);

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(Math.max(1L, retryAfterSeconds)));
        response.getWriter().write(objectMapper.writeValueAsString(problem));
    }
}
