package br.com.casellisoftware.budgetmanager.domain.verification;

/**
 * Discriminator for the single {@code verification_tokens} collection (Sword & Shield,
 * Tema B/C/E). All three purposes share an identical lifecycle — opaque, single-use,
 * TTL-bound, user-scoped — so one collection with a discriminator was chosen over three
 * near-identical collections.
 */
public enum TokenPurpose {
    EMAIL_VERIFICATION,
    PASSWORD_RESET,
    ACCOUNT_DELETION
}
