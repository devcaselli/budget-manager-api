package br.com.casellisoftware.budgetmanager.configs;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Collapses a servlet path into the canonical form used for exact-match path lookups
 * (rate-limit policy keys, security matcher lists).
 *
 * <p>Root cause this exists for (Sword &amp; Shield Tema B review, finding C1): Spring's
 * {@code PathPatternParser}-based routing treats {@code /auth//resend-verification}
 * (a doubled inner slash) as equivalent to {@code /auth/resend-verification} and routes
 * it to the real controller. But any component that does a raw exact-string comparison
 * against {@code request.getServletPath()} — {@link
 * br.com.casellisoftware.budgetmanager.configs.ratelimit.AuthRateLimitFilter}'s policy
 * map lookup, and {@link
 * br.com.casellisoftware.budgetmanager.configs.security.SecurityConfiguration}'s
 * {@code securityMatcher} exact-string list — does NOT treat them as equivalent, so both
 * the rate limiter and (far worse) the public/authenticated security chain split
 * disagreed with the router. The doubled-slash variant slipped through both defenses at
 * once: unthrottled AND unauthenticated.
 *
 * <p>Both call sites now normalize through this class before doing any exact-match
 * lookup, so they structurally can't disagree with each other again — even though
 * neither can structurally disagree with Spring's router itself (a full {@code
 * PathPattern}/{@code UrlPathHelper}-based rewrite was judged too invasive for this
 * fix's scope; see the Tema B review notes). If a future bypass class is found here,
 * prefer strengthening this shared normalizer over patching either call site alone.
 */
public final class RequestPathNormalizer {

    private RequestPathNormalizer() {
    }

    /**
     * Collapses any run of repeated {@code /} into a single {@code /} and strips a
     * trailing slash (except for the root path {@code "/"} itself, which is left as-is).
     *
     * <p>Examples: {@code "/auth//resend-verification"} -&gt; {@code
     * "/auth/resend-verification"}; {@code "/auth/token/"} -&gt; {@code "/auth/token"};
     * {@code "///"} -&gt; {@code "/"}.
     *
     * @param path raw servlet path, e.g. from {@code request.getServletPath()}. {@code
     *             null} is returned as-is (callers already handle a null/blank path as
     *             "no match" downstream).
     */
    public static String normalize(String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        String collapsed = path.replaceAll("/+", "/");
        if (collapsed.length() > 1 && collapsed.endsWith("/")) {
            collapsed = collapsed.substring(0, collapsed.length() - 1);
        }
        return collapsed;
    }

    /**
     * Resolves the path a request was actually dispatched for, then normalizes it (see
     * {@link #normalize(String)}).
     *
     * <p>{@code request.getServletPath()} alone is only reliable when the dispatcher
     * servlet is mapped to a path prefix. This app (like most Spring Boot apps) uses the
     * default {@code /} mapping, under which the servlet container/test dispatcher can
     * legitimately return an EMPTY string from {@code getServletPath()} and put the real
     * path in {@code getPathInfo()} instead — confirmed empirically via a real {@code
     * MockMvc} dispatch (both {@code AuthRateLimitFilterTest}'s and
     * {@code SecurityConfigurationTest}'s standalone/{@code @WebMvcTest} setups) during
     * Sword &amp; Shield Tema B review finding C1's fix: {@code getServletPath()}
     * returned {@code ""} for {@code POST /auth/token}, with {@code /auth/token} only
     * present in {@code getPathInfo()}. Trusting {@code getServletPath()} alone would
     * have matched nothing for every path in this app — a worse variant of exactly the
     * bug this class exists to fix, not just missing the doubled-slash bypass but
     * misrouting the canonical paths too.
     */
    public static String resolveNormalizedPath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String effectivePath = (servletPath != null && !servletPath.isEmpty())
                ? servletPath
                : request.getPathInfo();
        return normalize(effectivePath != null ? effectivePath : servletPath);
    }
}
