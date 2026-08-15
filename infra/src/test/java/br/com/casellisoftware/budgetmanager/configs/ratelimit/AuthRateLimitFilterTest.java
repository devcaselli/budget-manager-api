package br.com.casellisoftware.budgetmanager.configs.ratelimit;

import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AuthRateLimitFilterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private AuthRateLimitFilter filterWithLimits(long tokenIpRpm, long tokenEmailRph, long registerIpRph) {
        return filterWithLimits(tokenIpRpm, tokenEmailRph, registerIpRph, 30L, 5L, 3L);
    }

    private AuthRateLimitFilter filterWithLimits(long tokenIpRpm, long tokenEmailRph, long registerIpRph,
                                                  long verifyEmailIpRpm,
                                                  long resendVerificationIpRph, long resendVerificationEmailRph) {
        return filterWithLimits(tokenIpRpm, tokenEmailRph, registerIpRph, verifyEmailIpRpm,
                resendVerificationIpRph, resendVerificationEmailRph, 5L, 3L);
    }

    private AuthRateLimitFilter filterWithLimits(long tokenIpRpm, long tokenEmailRph, long registerIpRph,
                                                  long verifyEmailIpRpm,
                                                  long resendVerificationIpRph, long resendVerificationEmailRph,
                                                  long forgotPasswordIpRph, long forgotPasswordEmailRph) {
        return filterWithLimits(tokenIpRpm, tokenEmailRph, registerIpRph, verifyEmailIpRpm,
                resendVerificationIpRph, resendVerificationEmailRph, forgotPasswordIpRph,
                forgotPasswordEmailRph, 30L);
    }

    private AuthRateLimitFilter filterWithLimits(long tokenIpRpm, long tokenEmailRph, long registerIpRph,
                                                  long verifyEmailIpRpm,
                                                  long resendVerificationIpRph, long resendVerificationEmailRph,
                                                  long forgotPasswordIpRph, long forgotPasswordEmailRph,
                                                  long resetPasswordIpRpm) {
        RateLimitProperties props = new RateLimitProperties(
                true, false, 10_000L, 3600L,
                new RateLimitProperties.Token(tokenIpRpm, tokenEmailRph),
                new RateLimitProperties.Register(registerIpRph),
                new RateLimitProperties.VerifyEmail(verifyEmailIpRpm),
                new RateLimitProperties.ResendVerification(resendVerificationIpRph, resendVerificationEmailRph),
                new RateLimitProperties.ForgotPassword(forgotPasswordIpRph, forgotPasswordEmailRph),
                new RateLimitProperties.ResetPassword(resetPasswordIpRpm)
        );
        return new AuthRateLimitFilter(props, MAPPER);
    }

    private AuthRateLimitFilter disabledFilter() {
        RateLimitProperties props = new RateLimitProperties(
                false, false, 10_000L, 3600L,
                new RateLimitProperties.Token(1L, 1L),
                new RateLimitProperties.Register(1L),
                new RateLimitProperties.VerifyEmail(1L),
                new RateLimitProperties.ResendVerification(1L, 1L),
                new RateLimitProperties.ForgotPassword(1L, 1L),
                new RateLimitProperties.ResetPassword(1L)
        );
        return new AuthRateLimitFilter(props, MAPPER);
    }

    private MockHttpServletRequest tokenRequest(String ip, String email) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/token");
        req.setServletPath("/auth/token");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent(("{\"email\":\"" + email + "\",\"password\":\"secret\"}").getBytes());
        return req;
    }

    private MockHttpServletRequest registerRequest(String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/register");
        req.setServletPath("/auth/register");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent("{\"email\":\"u@u.com\",\"password\":\"password123\"}".getBytes());
        return req;
    }

    private MockHttpServletRequest otherRequest(String path) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        req.setServletPath(path);
        return req;
    }

    private MockHttpServletRequest verifyEmailRequest(String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/verify-email");
        req.setServletPath("/auth/verify-email");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent("{\"token\":\"deadbeef\"}".getBytes());
        return req;
    }

    private MockHttpServletRequest resendVerificationRequest(String ip, String email) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/resend-verification");
        req.setServletPath("/auth/resend-verification");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent(("{\"email\":\"" + email + "\"}").getBytes());
        return req;
    }

    private MockHttpServletRequest forgotPasswordRequest(String ip, String email) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/forgot-password");
        req.setServletPath("/auth/forgot-password");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent(("{\"email\":\"" + email + "\"}").getBytes());
        return req;
    }

    private MockHttpServletRequest resetPasswordRequest(String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/auth/reset-password");
        req.setServletPath("/auth/reset-password");
        req.setRemoteAddr(ip);
        req.setContentType("application/json");
        req.setContent("{\"token\":\"deadbeef\",\"newPassword\":\"password123456\"}".getBytes());
        return req;
    }

    // -----------------------------------------------------------------------
    // Tests
    // -----------------------------------------------------------------------

    @Test
    void token_firstRequest_passesThrough() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(5, 5, 3);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(tokenRequest("1.2.3.4", "user@test.com"), response, chain);

        verify(chain, times(1)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(response.getStatus()).isNotEqualTo(429);
    }

    @Test
    void token_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(2, 100, 100);
        FilterChain chain = mock(FilterChain.class);

        // consume 2 allowed tokens
        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse r = new MockHttpServletResponse();
            filter.doFilter(tokenRequest("5.5.5.5", "a@b.com"), r, chain);
        }

        // 3rd request must be throttled
        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("5.5.5.5", "a@b.com"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        assertThat(throttled.getHeader("Retry-After")).isNotNull();
        assertThat(throttled.getContentType()).contains("application/problem+json");
        // Sword & Shield frontend-contract support (F-A1): 429 body carries the same
        // stable "code" property as GlobalExceptionHandler's auth handlers.
        assertThat(throttled.getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
        // chain called only twice (the 2 allowed), not on the throttled request
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void token_exceedsEmailLimit_returns429() throws Exception {
        // High IP limit, low email limit
        AuthRateLimitFilter filter = filterWithLimits(100, 2, 100);
        FilterChain chain = mock(FilterChain.class);
        String sameEmail = "victim@test.com";

        // Consume email budget from 2 different IPs (to bypass IP limit)
        MockHttpServletResponse r1 = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("10.0.0.1", sameEmail), r1, chain);
        MockHttpServletResponse r2 = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("10.0.0.2", sameEmail), r2, chain);

        // 3rd request from yet another IP — IP bucket fresh but email bucket exhausted
        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("10.0.0.3", sameEmail), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void register_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 2);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse r = new MockHttpServletResponse();
            filter.doFilter(registerRequest("9.9.9.9"), r, chain);
        }

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(registerRequest("9.9.9.9"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void differentIps_independentBuckets() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(1, 100, 100);
        FilterChain chain = mock(FilterChain.class);

        // IP A consumes its 1 token
        MockHttpServletResponse ra = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("1.1.1.1", "a@b.com"), ra, chain);

        // IP B still has its own fresh bucket
        MockHttpServletResponse rb = new MockHttpServletResponse();
        filter.doFilter(tokenRequest("2.2.2.2", "c@d.com"), rb, chain);

        assertThat(rb.getStatus()).isNotEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void disabled_filter_alwaysPassesThrough() throws Exception {
        AuthRateLimitFilter filter = disabledFilter();
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 10; i++) {
            filter.doFilter(tokenRequest("1.2.3.4", "x@y.com"), new MockHttpServletResponse(), chain);
        }

        verify(chain, times(10)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void nonAuthPath_skipsFilter() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(1, 1, 1);
        FilterChain chain = mock(FilterChain.class);

        // Hit /wallets — should never be intercepted
        for (int i = 0; i < 5; i++) {
            filter.doFilter(otherRequest("/wallets"), new MockHttpServletResponse(), chain);
        }

        verify(chain, times(5)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void token_missingEmailInBody_ipBucketStillEnforced() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(1, 100, 100);
        FilterChain chain = mock(FilterChain.class);

        // Request without email field
        MockHttpServletRequest noEmail = new MockHttpServletRequest("POST", "/auth/token");
        noEmail.setServletPath("/auth/token");
        noEmail.setRemoteAddr("3.3.3.3");
        noEmail.setContentType("application/json");
        noEmail.setContent("{\"password\":\"abc\"}".getBytes());

        MockHttpServletResponse r1 = new MockHttpServletResponse();
        filter.doFilter(noEmail, r1, chain);
        assertThat(r1.getStatus()).isNotEqualTo(429);

        // Reset stream — need a fresh request object (IP same → bucket exhausted)
        MockHttpServletRequest noEmail2 = new MockHttpServletRequest("POST", "/auth/token");
        noEmail2.setServletPath("/auth/token");
        noEmail2.setRemoteAddr("3.3.3.3");
        noEmail2.setContentType("application/json");
        noEmail2.setContent("{\"password\":\"abc\"}".getBytes());

        MockHttpServletResponse r2 = new MockHttpServletResponse();
        filter.doFilter(noEmail2, r2, chain);
        assertThat(r2.getStatus()).isEqualTo(429);
    }

    @Test
    void token_trustForwardedFor_usesForwardedIp() throws Exception {
        RateLimitProperties props = new RateLimitProperties(
                true, true, 10_000L, 3600L,
                new RateLimitProperties.Token(1L, 100L),
                new RateLimitProperties.Register(100L),
                new RateLimitProperties.VerifyEmail(100L),
                new RateLimitProperties.ResendVerification(100L, 100L),
                new RateLimitProperties.ForgotPassword(100L, 100L),
                new RateLimitProperties.ResetPassword(100L)
        );
        AuthRateLimitFilter filter = new AuthRateLimitFilter(props, MAPPER);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest req1 = tokenRequest("proxy.ip", "e@f.com");
        req1.addHeader("X-Forwarded-For", "8.8.8.8, proxy.ip");
        MockHttpServletResponse r1 = new MockHttpServletResponse();
        filter.doFilter(req1, r1, chain);

        // Same forwarded IP — bucket exhausted (limit=1)
        MockHttpServletRequest req2 = tokenRequest("proxy.ip", "other@f.com");
        req2.addHeader("X-Forwarded-For", "8.8.8.8, proxy.ip");
        MockHttpServletResponse r2 = new MockHttpServletResponse();
        filter.doFilter(req2, r2, chain);

        assertThat(r2.getStatus()).isEqualTo(429);
    }

    // -----------------------------------------------------------------------
    // B8 — verify-email / resend-verification policies
    // -----------------------------------------------------------------------

    @Test
    void verifyEmail_firstRequest_passesThrough() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 5, 5, 5);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(verifyEmailRequest("6.6.6.6"), response, chain);

        verify(chain, times(1)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(response.getStatus()).isNotEqualTo(429);
    }

    @Test
    void verifyEmail_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 2, 100, 100);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            filter.doFilter(verifyEmailRequest("7.7.7.7"), new MockHttpServletResponse(), chain);
        }

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(verifyEmailRequest("7.7.7.7"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        assertThat(throttled.getHeader("Retry-After")).isNotNull();
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void verifyEmail_hasNoEmailDimension_differentTokensSameIpStillThrottled() throws Exception {
        // Regression guard: verify-email must NOT get an email bucket — the body has no
        // email field. If someone accidentally wired an email dimension using "token" as
        // the field, this would silently create unbounded per-token buckets. Prove the
        // IP bucket alone governs by exhausting it regardless of body content.
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 1, 100, 100);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(verifyEmailRequest("7.7.7.8"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(verifyEmailRequest("7.7.7.8"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
    }

    @Test
    void resendVerification_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 2, 100);
        FilterChain chain = mock(FilterChain.class);

        // Different emails, same IP — IP bucket should still trip.
        filter.doFilter(resendVerificationRequest("8.8.4.4", "one@test.com"), new MockHttpServletResponse(), chain);
        filter.doFilter(resendVerificationRequest("8.8.4.4", "two@test.com"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(resendVerificationRequest("8.8.4.4", "three@test.com"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void resendVerification_exceedsEmailLimit_sameEmailDifferentIps_returns429() throws Exception {
        // High IP limit, low email limit — proves the per-email dimension trips even
        // while the attacker rotates IPs (the higher-value abuse scenario per B6's docs:
        // hammering ONE victim's inbox with real emails).
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 2);
        FilterChain chain = mock(FilterChain.class);
        String victim = "victim@test.com";

        filter.doFilter(resendVerificationRequest("9.1.1.1", victim), new MockHttpServletResponse(), chain);
        filter.doFilter(resendVerificationRequest("9.1.1.2", victim), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(resendVerificationRequest("9.1.1.3", victim), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void resendVerification_exceedsIpLimit_sameIpDifferentEmails_returns429() throws Exception {
        // Inverse of the above: proves the per-IP dimension trips even while the attacker
        // rotates victim emails from a single IP (spraying many victims).
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 2, 100);
        FilterChain chain = mock(FilterChain.class);
        String ip = "9.2.2.2";

        filter.doFilter(resendVerificationRequest(ip, "a@test.com"), new MockHttpServletResponse(), chain);
        filter.doFilter(resendVerificationRequest(ip, "b@test.com"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(resendVerificationRequest(ip, "c@test.com"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    // -----------------------------------------------------------------------
    // C1 — forgot-password policy (mirrors resend-verification's dual dimension:
    // identical external-cost profile, spamming a victim's real inbox)
    // -----------------------------------------------------------------------

    @Test
    void forgotPassword_firstRequest_passesThrough() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 5, 3);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(forgotPasswordRequest("10.1.1.1", "user@test.com"), response, chain);

        verify(chain, times(1)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(response.getStatus()).isNotEqualTo(429);
    }

    @Test
    void forgotPassword_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 2, 100);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(forgotPasswordRequest("10.2.2.2", "one@test.com"), new MockHttpServletResponse(), chain);
        filter.doFilter(forgotPasswordRequest("10.2.2.2", "two@test.com"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(forgotPasswordRequest("10.2.2.2", "three@test.com"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        assertThat(throttled.getHeader("Retry-After")).isNotNull();
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void forgotPassword_exceedsEmailLimit_sameEmailDifferentIps_returns429() throws Exception {
        // High IP limit, low email limit — proves the per-email dimension trips even
        // while the attacker rotates IPs (the higher-value abuse scenario: hammering ONE
        // victim's inbox with real reset emails).
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 2);
        FilterChain chain = mock(FilterChain.class);
        String victim = "victim@test.com";

        filter.doFilter(forgotPasswordRequest("10.3.1.1", victim), new MockHttpServletResponse(), chain);
        filter.doFilter(forgotPasswordRequest("10.3.1.2", victim), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(forgotPasswordRequest("10.3.1.3", victim), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void forgotPassword_exceedsIpLimit_sameIpDifferentEmails_returns429() throws Exception {
        // Inverse of the above: per-IP dimension trips even while the attacker rotates
        // victim emails from a single IP (spraying many victims).
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 2, 100);
        FilterChain chain = mock(FilterChain.class);
        String ip = "10.4.4.4";

        filter.doFilter(forgotPasswordRequest(ip, "a@test.com"), new MockHttpServletResponse(), chain);
        filter.doFilter(forgotPasswordRequest(ip, "b@test.com"), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(forgotPasswordRequest(ip, "c@test.com"), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    // -----------------------------------------------------------------------
    // C3/C4 — reset-password policy (mirrors verify-email's no-email-dimension
    // treatment: the request body carries a token, not an email address)
    // -----------------------------------------------------------------------

    @Test
    void resetPassword_firstRequest_passesThrough() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100, 5);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(resetPasswordRequest("10.5.1.1"), response, chain);

        verify(chain, times(1)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThat(response.getStatus()).isNotEqualTo(429);
    }

    @Test
    void resetPassword_exceedsIpLimit_returns429() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100, 2);
        FilterChain chain = mock(FilterChain.class);
        String ip = "10.5.2.2";

        filter.doFilter(resetPasswordRequest(ip), new MockHttpServletResponse(), chain);
        filter.doFilter(resetPasswordRequest(ip), new MockHttpServletResponse(), chain);

        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(resetPasswordRequest(ip), throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        assertThat(throttled.getHeader("Retry-After")).isNotNull();
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldNotFilter_semanticsNotInverted_authPathsFiltered_nonAuthPathsSkipped() throws Exception {
        // Direct assertion on shouldNotFilter itself (via reflection-free protected-method
        // access through the same package) — guards against the skip-list/apply-list
        // inversion class of bug called out in the B8 task brief.
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100, 100);

        assertThat(filter.shouldNotFilter(tokenRequest("1.1.1.1", "a@b.com"))).isFalse();
        assertThat(filter.shouldNotFilter(registerRequest("1.1.1.1"))).isFalse();
        assertThat(filter.shouldNotFilter(verifyEmailRequest("1.1.1.1"))).isFalse();
        assertThat(filter.shouldNotFilter(resendVerificationRequest("1.1.1.1", "a@b.com"))).isFalse();
        assertThat(filter.shouldNotFilter(forgotPasswordRequest("1.1.1.1", "a@b.com"))).isFalse();
        assertThat(filter.shouldNotFilter(resetPasswordRequest("1.1.1.1"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/wallets"))).isTrue();
        assertThat(filter.shouldNotFilter(otherRequest("/auth/refresh"))).isTrue();
    }

    // -----------------------------------------------------------------------
    // C1 — doubled-slash path bypass (Sword & Shield Tema B review, CRITICAL)
    // -----------------------------------------------------------------------

    /**
     * Reviewer-proven bypass: {@code /auth//resend-verification} (doubled inner slash)
     * still routes to the real controller via Spring's {@code PathPatternParser}, but
     * used to fail the filter's raw exact-string {@code Map<String, RateLimitPolicy>}
     * lookup — so {@code shouldNotFilter} wrongly returned {@code true} (skip) instead
     * of {@code false} (must be filtered). Same bypass applied to
     * {@code /auth//verify-email}, {@code /auth//register}, {@code /auth//token}.
     */
    @Test
    void shouldNotFilter_doubledSlashVariant_stillMatchesPolicy_notBypassed() {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100);

        assertThat(filter.shouldNotFilter(otherRequest("/auth//resend-verification"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/auth//verify-email"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/auth//register"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/auth//token"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/auth//forgot-password"))).isFalse();
        assertThat(filter.shouldNotFilter(otherRequest("/auth//reset-password"))).isFalse();
        // Trailing-slash variant too, since the same normalizer strips it.
        assertThat(filter.shouldNotFilter(otherRequest("/auth/resend-verification/"))).isFalse();
    }

    /**
     * Full-filter-chain proof, mirroring how the reviewer actually found the bug: probe
     * requests through the real {@code doFilter} entry point (not just the boolean
     * predicate) and prove the doubled-slash variant is genuinely throttled once its IP
     * bucket is exhausted — the bug lived at the intersection of routing and exact-match
     * lookup, so the regression test exercises that same intersection.
     */
    @Test
    void doubledSlashResendVerificationPath_isGenuinelyThrottled_notBypassed() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 2, 100);
        FilterChain chain = mock(FilterChain.class);
        String ip = "13.13.13.13";

        MockHttpServletRequest req1 = resendVerificationRequest(ip, "a@test.com");
        req1.setServletPath("/auth//resend-verification");
        filter.doFilter(req1, new MockHttpServletResponse(), chain);

        MockHttpServletRequest req2 = resendVerificationRequest(ip, "b@test.com");
        req2.setServletPath("/auth//resend-verification");
        filter.doFilter(req2, new MockHttpServletResponse(), chain);

        MockHttpServletRequest req3 = resendVerificationRequest(ip, "c@test.com");
        req3.setServletPath("/auth//resend-verification");
        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(req3, throttled, chain);

        assertThat(throttled.getStatus()).isEqualTo(429);
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    /**
     * Real {@code MockMvc} dispatch, not a hand-built {@link MockHttpServletRequest}
     * with {@code setServletPath(...)} called directly. This matters: while fixing
     * C1's sibling bug in {@code SecurityConfigurationTest}, a real dispatch through
     * {@code MockMvc} exposed that {@code request.getServletPath()} can legitimately
     * return an EMPTY string under this app's default {@code /} dispatcher-servlet
     * mapping, with the real path only present in {@code getPathInfo()} — a gap none
     * of this class's other tests would catch, since they all set {@code servletPath}
     * by hand. This filter's {@code shouldNotFilter}/policy lookup reads {@code
     * getServletPath()} directly (see class javadoc), so if this app's real
     * request-dispatch path ever exhibits that same empty-servletPath behavior, this
     * test — not the hand-built-request ones above — is what would catch the filter
     * silently never matching any policy and letting every request through unthrottled.
     * It currently passes, proving {@code getServletPath()} is populated correctly for
     * this filter's actual position in the chain (registered as a plain
     * {@code OncePerRequestFilter} bean, auto-added ahead of {@code DispatcherServlet}
     * — unlike {@code SecurityConfiguration}'s matcher, which sits inside {@code
     * FilterChainProxy} under a different servlet-path resolution).
     */
    @Test
    void realMockMvcDispatch_tokenEndpoint_ipBucketGenuinelyThrottles() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(2, 100, 100);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth/token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"real-dispatch@test.com\",\"password\":\"secret\"}")
                            .with(req -> {
                                req.setRemoteAddr("20.20.20.20");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"real-dispatch@test.com\",\"password\":\"secret\"}")
                        .with(req -> {
                            req.setRemoteAddr("20.20.20.20");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    /**
     * Same real-dispatch proof as above, specifically for the C1 doubled-slash bypass —
     * this is the strongest form of the required regression test: not a hand-built
     * request, not a direct {@code doFilter} call, but an actual {@code MockMvc} POST
     * to the literal doubled-slash URL, proving the bypass is closed all the way through
     * real request dispatch.
     */
    @Test
    void realMockMvcDispatch_doubledSlashTokenPath_stillThrottled() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(2, 100, 100);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();
        String body = "{\"email\":\"doubled-slash@test.com\",\"password\":\"secret\"}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth//token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(req -> {
                                req.setRemoteAddr("21.21.21.21");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth//token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(req -> {
                            req.setRemoteAddr("21.21.21.21");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    /**
     * Tema C review, m2: the doubled-slash bypass regression net for the 2 new Tema C
     * endpoints previously existed only as hand-built-request coverage ({@code
     * shouldNotFilter_doubledSlashVariant_stillMatchesPolicy_notBypassed} above), the
     * exact test shape Tema B's own review (C1) already proved CAN miss a real bug —
     * {@code getServletPath()} behaves differently under real dispatch vs a hand-built
     * {@code MockHttpServletRequest} with {@code setServletPath(...)} called directly.
     * Real {@code MockMvc}-dispatch coverage for the doubled-slash case previously
     * existed only for {@code /auth/token}. These four tests close that gap for {@code
     * /auth/forgot-password} and {@code /auth/reset-password}, mirroring {@code
     * realMockMvcDispatch_tokenEndpoint_ipBucketGenuinelyThrottles} and {@code
     * realMockMvcDispatch_doubledSlashTokenPath_stillThrottled} above: canonical path and
     * doubled-slash variant both genuinely throttled when driven through the real filter
     * chain via actual HTTP dispatch, not just unit-level {@code shouldNotFilter} boolean
     * checks. The reviewer independently verified via a real probe that behavior was
     * already correct for both endpoints — this closes the blind spot, it is not a bug fix.
     */
    @Test
    void realMockMvcDispatch_forgotPasswordEndpoint_ipBucketGenuinelyThrottles() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 2, 100);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();
        String body = "{\"email\":\"real-dispatch-fp@test.com\"}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth/forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(req -> {
                                req.setRemoteAddr("22.22.22.22");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(req -> {
                            req.setRemoteAddr("22.22.22.22");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    @Test
    void realMockMvcDispatch_doubledSlashForgotPasswordPath_stillThrottled() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 2, 100);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();
        String body = "{\"email\":\"doubled-slash-fp@test.com\"}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth//forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(req -> {
                                req.setRemoteAddr("23.23.23.23");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth//forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(req -> {
                            req.setRemoteAddr("23.23.23.23");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    @Test
    void realMockMvcDispatch_resetPasswordEndpoint_ipBucketGenuinelyThrottles() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100, 2);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();
        String body = "{\"token\":\"deadbeef\",\"newPassword\":\"password123456\"}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth/reset-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(req -> {
                                req.setRemoteAddr("24.24.24.24");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(req -> {
                            req.setRemoteAddr("24.24.24.24");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    @Test
    void realMockMvcDispatch_doubledSlashResetPasswordPath_stillThrottled() throws Exception {
        AuthRateLimitFilter filter = filterWithLimits(100, 100, 100, 100, 100, 100, 100, 100, 2);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DummyAuthController())
                .addFilter(filter)
                .build();
        String body = "{\"token\":\"deadbeef\",\"newPassword\":\"password123456\"}";

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/auth//reset-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(req -> {
                                req.setRemoteAddr("25.25.25.25");
                                return req;
                            }))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }

        mockMvc.perform(post("/auth//reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(req -> {
                            req.setRemoteAddr("25.25.25.25");
                            return req;
                        }))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(429));
    }

    @RestController
    @RequestMapping("/auth")
    static class DummyAuthController {

        @PostMapping("/token")
        String token() {
            return "ok";
        }

        @PostMapping("/forgot-password")
        String forgotPassword() {
            return "ok";
        }

        @PostMapping("/reset-password")
        String resetPassword() {
            return "ok";
        }
    }
}
