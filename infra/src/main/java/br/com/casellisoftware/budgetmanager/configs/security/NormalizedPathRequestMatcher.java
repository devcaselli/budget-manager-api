package br.com.casellisoftware.budgetmanager.configs.security;

import br.com.casellisoftware.budgetmanager.configs.RequestPathNormalizer;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;

/**
 * {@link RequestMatcher} that normalizes the request's path (collapsing repeated
 * slashes, stripping a trailing slash — see {@link RequestPathNormalizer}) before
 * comparing it against one of a fixed set of exact public paths.
 *
 * <p>Exists to close Sword &amp; Shield Tema B review finding C1: {@link
 * org.springframework.security.config.annotation.web.builders.HttpSecurity#securityMatcher(String...)}
 * — via {@code PathPatternRequestMatcher} — matches on the request's parsed {@code
 * RequestPath}, which Spring's own router ALSO uses to route {@code
 * /auth//resend-verification} (doubled inner slash) to the real controller, but the
 * varargs {@code String...} overload used before this fix built exact {@code
 * PathPattern}s that don't treat a doubled slash as equivalent to the canonical form.
 * That let the doubled-slash variant reach {@code AuthController} on the public chain
 * but fail to match this bean's own boundary, in effect falling through to the
 * fully-authenticated {@code filterChain} — the ONLY other chain in this app — which
 * requires a valid JWT... except {@code AuthRateLimitFilter} exhibited the identical
 * exact-string flaw independently, so the two bugs compounded: unauthenticated AND
 * unthrottled. Both are now fixed by routing through the same {@link
 * RequestPathNormalizer}.</p>
 *
 * <p>Resolves the path via {@link RequestPathNormalizer#resolveNormalizedPath} — same
 * helper {@code AuthRateLimitFilter} uses — rather than trusting {@code
 * request.getServletPath()} alone. See that method's javadoc: this app's default
 * {@code /} dispatcher-servlet mapping means {@code getServletPath()} can legitimately
 * be empty, with the real path only in {@code getPathInfo()}; this was caught
 * empirically by this class's own regression tests, not assumed. An earlier draft of
 * this fix instead tried sourcing the path from {@code PathPatternRequestMatcher}'s own
 * {@code ServletRequestPathUtils}/{@code RequestPath} machinery to structurally
 * guarantee agreement with Spring's router — that backfired (pre-parsing a {@code
 * RequestPath} this early in the filter chain, ahead of {@code DispatcherServlet},
 * corrupted this project's test harness's downstream handler mapping) and {@code
 * PathPatternRequestMatcher}'s own javadoc warns it must share the exact {@code
 * PathPatternParser} instance used by the app's {@code HandlerMapping} to be safe — a
 * constraint this class can't cheaply guarantee from outside Spring MVC's own wiring.
 * The manual, well-tested normalization in {@link RequestPathNormalizer} is the
 * simpler, safer fix explicitly sanctioned for this task's scope over a full
 * pattern-matcher-based rewrite.</p>
 */
final class NormalizedPathRequestMatcher implements RequestMatcher {

    private final java.util.Set<String> normalizedPublicPaths;

    NormalizedPathRequestMatcher(String... publicPaths) {
        this.normalizedPublicPaths = java.util.Arrays.stream(publicPaths)
                .map(RequestPathNormalizer::normalize)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean matches(HttpServletRequest request) {
        String normalized = RequestPathNormalizer.resolveNormalizedPath(request);
        return normalized != null && normalizedPublicPaths.contains(normalized);
    }
}
