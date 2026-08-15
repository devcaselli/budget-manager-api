package br.com.casellisoftware.budgetmanager.email.template;

/**
 * Shared {@code displayName} fallback used by every per-email-type template (Sword &amp;
 * Shield C5 split — see {@link VerificationEmailTemplate}'s javadoc). Extracted so the
 * three template classes stay free of a duplicated constant/ternary; the actual
 * HTML-escaping of the resolved name still happens once, inside
 * {@link EmailTemplateRenderer}, not here.
 */
final class TemplateGreeting {

    /**
     * Fallback used when {@code displayName} is {@code null} or blank, mirroring how
     * {@code AuthRestMapper}/{@code User} already treat {@code displayName} as optional
     * (Sword &amp; Shield A4).
     */
    private static final String DEFAULT_GREETING_NAME = "there";

    private TemplateGreeting() {
    }

    static String resolve(String displayName) {
        return (displayName == null || displayName.isBlank()) ? DEFAULT_GREETING_NAME : displayName;
    }
}
