package br.com.casellisoftware.budgetmanager.application.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * SHA-256 hex digest for opaque verification tokens (Sword &amp; Shield Tema B/C/E).
 *
 * <p>Only the hash of a token is ever persisted or looked up by — never the plaintext
 * (see {@link br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenData}).
 * Extracted here so every issuer/consumer of these tokens (registration's email-verification
 * token issuance, B5's {@code VerifyEmailUseCase}, and future password-reset/account-deletion
 * flows in Tema C/E) hashes identically instead of each re-implementing the digest — a single
 * caller doing this ad-hoc was acceptable through B4, but a second caller (B5) is the point
 * at which duplicating it stops being reasonable.</p>
 */
public final class VerificationTokenHasher {

    private VerificationTokenHasher() {
    }

    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is a mandatory JDK algorithm (JLS/JCA baseline) — cannot happen at runtime.
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
