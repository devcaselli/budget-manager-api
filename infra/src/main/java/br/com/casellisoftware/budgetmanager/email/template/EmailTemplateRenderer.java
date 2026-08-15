package br.com.casellisoftware.budgetmanager.email.template;

import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minimal, dependency-free HTML email template mechanism (Sword & Shield task A8).
 *
 * <p>Deliberately does <b>not</b> bring in a templating engine (Thymeleaf, Freemarker, ...)
 * for what is, in this epic, three emails (verification, password reset, account-deletion
 * warning — tasks B4/C2/E1, not implemented here). Templates are plain Java text blocks with
 * {@code ${placeholder}} tokens; rendering is string substitution.</p>
 *
 * <p><b>Security — HTML escaping is mandatory and automatic.</b> Every placeholder value
 * passed to {@link #render(String, Map)} is escaped via {@link HtmlUtils#htmlEscape(String)}
 * before substitution. This matters concretely: {@code displayName} (Sword & Shield A1/A4) is
 * user-supplied at registration and flows into email bodies — an attacker can register with a
 * display name like {@code <script>alert(1)</script>} or {@code <img src=x onerror=alert(1)>}.
 * Without escaping, that markup would render as live HTML/JS in the recipient's mail client.
 * There is no opt-out: callers cannot inject raw HTML through {@code values}. Any template that
 * genuinely needs to emit raw HTML (e.g. a link built by the caller) must build that fragment
 * itself and pass it as a value — knowing it will also be escaped — or the template must
 * construct the anchor tag itself around an escaped, already-validated value (see
 * {@link #renderShell}, which builds the CTA button markup internally rather than accepting a
 * pre-built {@code <a>} tag from a caller).</p>
 *
 * <p>Provides one reusable piece of infrastructure: {@link #renderShell} wraps arbitrary inner
 * HTML in a common header/footer/inline-CSS shell (CSS must be inline — most email clients
 * strip {@code <style>} blocks or ignore external stylesheets). The three real emails of this
 * epic (B4 verification, C2 password reset, E1 account-deletion warning) are expected to
 * compose their own inner-content template with this shell. None of those three are
 * implemented here — out of scope for A8.</p>
 */
public final class EmailTemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([a-zA-Z0-9_]+)}");

    // Allowlisted URL schemes for renderCtaButton. "http" is kept alongside "https" (not just
    // for completeness) because app.resend.app-base-url is configured as plain http://localhost:3000
    // for local dev/test (see infra/src/test/resources/application.yaml and
    // application-dev.yaml's APP_RESEND_APP_BASE_URL) — rejecting http would break every CTA
    // link rendered outside prod. Anything else — most notably "javascript:" and "data:", which
    // execute in the recipient's mail client when clicked/rendered — is rejected.
    private static final Set<String> ALLOWED_CTA_URL_SCHEMES = Set.of("https", "http");

    private static final String SHELL_TEMPLATE = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>${title}</title>
            </head>
            <body style="margin:0;padding:0;background-color:#f4f5f7;font-family:Arial,Helvetica,sans-serif;">
            <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background-color:#f4f5f7;padding:24px 0;">
            <tr>
            <td align="center">
            <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:480px;background-color:#ffffff;border-radius:8px;overflow:hidden;">
            <tr>
            <td style="background-color:#1a1a2e;padding:20px 24px;">
            <span style="color:#ffffff;font-size:18px;font-weight:bold;">Budget Manager</span>
            </td>
            </tr>
            <tr>
            <td style="padding:32px 24px;color:#222222;font-size:15px;line-height:1.5;">
            ${bodyContent}
            </td>
            </tr>
            <tr>
            <td style="padding:16px 24px;background-color:#f4f5f7;color:#777777;font-size:12px;line-height:1.4;">
            This is an automated message from Budget Manager. If you did not expect this email, you can safely ignore it.
            </td>
            </tr>
            </table>
            </td>
            </tr>
            </table>
            </body>
            </html>
            """;

    private static final String CTA_BUTTON_TEMPLATE = """
            <p style="text-align:center;margin:24px 0;">
            <a href="${url}" style="background-color:#1a1a2e;color:#ffffff;text-decoration:none;padding:12px 24px;border-radius:6px;font-size:14px;display:inline-block;">${label}</a>
            </p>
            """;

    private EmailTemplateRenderer() {
    }

    /**
     * Renders {@code template} by substituting every {@code ${key}} token with the
     * corresponding entry from {@code values}, HTML-escaping each value first.
     *
     * @param template text-block template containing {@code ${key}} placeholders
     * @param values   placeholder name to raw (unescaped) value; every value is escaped
     *                 before substitution
     * @return the rendered HTML with all placeholders substituted and escaped
     * @throws IllegalArgumentException if the template references a placeholder not present
     *                                  in {@code values}
     */
    public static String render(String template, Map<String, String> values) {
        Objects.requireNonNull(template, "template must not be null");
        Objects.requireNonNull(values, "values must not be null");

        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            if (!values.containsKey(key)) {
                throw new IllegalArgumentException("Missing value for placeholder: " + key);
            }
            String rawValue = values.get(key);
            String escaped = rawValue == null ? "" : HtmlUtils.htmlEscape(rawValue);
            matcher.appendReplacement(result, Matcher.quoteReplacement(escaped));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * Wraps {@code bodyContent} in the common email shell (header, footer, inline CSS).
     *
     * <p>Unlike {@link #render}, {@code bodyContent} is inserted <b>as-is</b>, not escaped —
     * callers are expected to have already built it (typically via {@link #render} against
     * their own inner template, which performs the escaping). Escaping an already-rendered
     * HTML fragment a second time would double-escape it and break the markup.</p>
     *
     * <p>Substitution is single-pass (each {@code ${...}} token in {@link #SHELL_TEMPLATE} is
     * replaced exactly once, positionally) rather than two sequential {@link String#replace}
     * calls. Two sequential calls would be unsafe here: {@code title} is HTML-escaped, but
     * {@code htmlEscape} does not touch {@code $}, {@code {}, or {@code }} — they are not part
     * of the HTML 4.01 entity set — so a {@code title} value that happens to literally contain
     * the substring {@code ${bodyContent}} would survive escaping intact and then get matched
     * (and re-substituted) by a second, separate {@code .replace("${bodyContent}", ...)} call,
     * splicing body content into the title's position. Doing both substitutions in one
     * left-to-right pass over the original template — the same technique {@link #render}
     * already uses — makes that impossible: each token is consumed from the template text,
     * never from already-substituted output.</p>
     *
     * @param title       document {@code <title>}; HTML-escaped internally
     * @param bodyContent already-rendered, already-escaped-where-needed inner HTML
     * @return the full HTML document
     */
    public static String renderShell(String title, String bodyContent) {
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(bodyContent, "bodyContent must not be null");

        String escapedTitle = HtmlUtils.htmlEscape(title);
        Matcher matcher = PLACEHOLDER.matcher(SHELL_TEMPLATE);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = switch (key) {
                case "title" -> escapedTitle;
                case "bodyContent" -> bodyContent;
                default -> throw new IllegalStateException("Unknown shell placeholder: " + key);
            };
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * Renders {@code template} like {@link #render}, but supports two disjoint kinds of
     * placeholder in the same single pass: entries in {@code escapedValues} are HTML-escaped
     * (for raw, potentially-hostile user content, e.g. {@code displayName}), while entries in
     * {@code rawFragments} are inserted verbatim (for already-rendered, already-safe HTML
     * built by the caller, e.g. a {@link #renderCtaButton} result).
     *
     * <p>This exists specifically so composing an escaped value and a pre-rendered fragment
     * into the same template never requires two sequential {@link String#replace} calls — the
     * same double-substitution hazard documented on {@link #renderShell} applies to any such
     * two-step composition (an escaped value can contain a literal marker string that a later,
     * separate {@code replace} call then matches). Doing it in one left-to-right pass over the
     * original template makes that structurally impossible, the same way {@link #renderShell}
     * does it internally.</p>
     *
     * @param template       text-block template containing {@code ${key}} placeholders
     * @param escapedValues  placeholder name to raw value; HTML-escaped before substitution
     * @param rawFragments   placeholder name to already-rendered HTML; inserted as-is
     * @return the rendered HTML
     * @throws IllegalArgumentException if a placeholder in the template is present in neither
     *                                   map, or present in both
     */
    public static String renderWithFragments(String template, Map<String, String> escapedValues,
                                              Map<String, String> rawFragments) {
        Objects.requireNonNull(template, "template must not be null");
        Objects.requireNonNull(escapedValues, "escapedValues must not be null");
        Objects.requireNonNull(rawFragments, "rawFragments must not be null");

        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            boolean inEscaped = escapedValues.containsKey(key);
            boolean inRaw = rawFragments.containsKey(key);
            if (inEscaped == inRaw) {
                throw new IllegalArgumentException(
                        "Placeholder '" + key + "' must be present in exactly one of "
                                + "escapedValues/rawFragments (found in "
                                + (inEscaped ? "both" : "neither") + ")");
            }
            String replacement = inEscaped
                    ? (escapedValues.get(key) == null ? "" : HtmlUtils.htmlEscape(escapedValues.get(key)))
                    : rawFragments.get(key);
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * Renders a call-to-action button/link, HTML-escaping both the label and the URL.
     *
     * <p>Kept as a small internal building block (rather than letting callers hand-build an
     * {@code <a>} tag) so every email that needs a CTA link — verification, password reset,
     * deletion confirmation — gets consistent styling and guaranteed escaping of both the
     * visible label and the {@code href} value.</p>
     *
     * <p><b>Security — URL scheme is validated, not just escaped.</b> {@link HtmlUtils#htmlEscape}
     * (applied by {@link #render}) prevents quote-breakout of the {@code href} attribute, but it
     * does nothing to stop a syntactically valid-looking {@code javascript:} or {@code data:} URI
     * from being rendered intact into {@code href} — those execute in the recipient's mail client
     * when the button is clicked (or, for some {@code data:} payloads, on render). {@code ctaUrl}
     * is internal-only today, but callers are expected to eventually build it from
     * {@code app.resend.app-base-url} config (Sword & Shield C2 password reset); this validation
     * fails loudly now rather than depending on every future caller getting that right. Only
     * {@code https://} and {@code http://} are allowlisted — see {@link #ALLOWED_CTA_URL_SCHEMES}
     * for why {@code http} is kept.</p>
     *
     * @param label visible button text
     * @param url   link target; must be an absolute {@code http(s)} URL
     * @return an HTML fragment containing the styled button
     * @throws IllegalArgumentException if {@code url} is not a valid URI, or its scheme is not
     *                                   in {@link #ALLOWED_CTA_URL_SCHEMES}
     */
    public static String renderCtaButton(String label, String url) {
        Objects.requireNonNull(label, "label must not be null");
        Objects.requireNonNull(url, "url must not be null");
        String scheme;
        try {
            scheme = URI.create(url).getScheme();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("CTA url is not a valid URI: " + url, e);
        }
        if (scheme == null || !ALLOWED_CTA_URL_SCHEMES.contains(scheme.toLowerCase(java.util.Locale.ROOT))) {
            throw new IllegalArgumentException(
                    "CTA url scheme is not allowed (expected one of " + ALLOWED_CTA_URL_SCHEMES
                            + "): " + url);
        }
        return render(CTA_BUTTON_TEMPLATE, Map.of("label", label, "url", url));
    }
}
