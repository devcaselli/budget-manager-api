package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield B6 — {@link ResendVerificationUseCase}.
 *
 * <p>Covers the three server-side branches described in the class javadoc. All three
 * are exercised through {@code useCase.execute(...)} completing without throwing — the
 * anti-enumeration contract means there is no exception or return value to distinguish
 * them; the REST layer ({@code AuthController.resendVerification}) always returns the
 * same generic 200 body regardless. What these tests assert instead is the collaborator
 * interaction pattern per branch: zero side effects for branches 1/2, and the correct
 * ordering for branch 3 — issue-before-delete-others, reordered from the original
 * delete-before-issue by Sword &amp; Shield Tema B review finding M2 (delete-then-issue
 * left a zero-valid-token window if the process died between the two steps).</p>
 */
@ExtendWith(MockitoExtension.class)
class ResendVerificationUseCaseTest {

    private static final String EMAIL   = "user@example.com";
    private static final String USER_ID = "user-1";

    @Mock private UserRepository userRepository;
    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private VerificationTokenIssuer verificationTokenIssuer;

    private ResendVerificationUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ResendVerificationUseCase(userRepository, verificationTokenPort, verificationTokenIssuer);
    }

    private User verifiedUser() {
        return new User(USER_ID, EMAIL, "hash", LocalDateTime.now(), "Jane Doe", true, null, null);
    }

    private User unverifiedUser() {
        return new User(USER_ID, EMAIL, "hash", LocalDateTime.now(), "Jane Doe", false, null, null);
    }

    // -----------------------------------------------------------------------
    // Branch 1 — email does not exist
    // -----------------------------------------------------------------------

    @Test
    void execute_unknownEmail_completesWithoutThrowing() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatCode(() -> useCase.execute(new ResendVerificationInput(EMAIL)))
                .doesNotThrowAnyException();
    }

    @Test
    void execute_unknownEmail_makesNoCallsToTokenPortOrIssuer() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        useCase.execute(new ResendVerificationInput(EMAIL));

        verifyNoInteractions(verificationTokenPort);
        verifyNoInteractions(verificationTokenIssuer);
    }

    // -----------------------------------------------------------------------
    // Branch 2 — email exists, already verified
    // -----------------------------------------------------------------------

    @Test
    void execute_alreadyVerifiedEmail_completesWithoutThrowing() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));

        assertThatCode(() -> useCase.execute(new ResendVerificationInput(EMAIL)))
                .doesNotThrowAnyException();
    }

    @Test
    void execute_alreadyVerifiedEmail_makesNoCallsToTokenPortOrIssuer() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));

        useCase.execute(new ResendVerificationInput(EMAIL));

        verifyNoInteractions(verificationTokenPort);
        verifyNoInteractions(verificationTokenIssuer);
    }

    // -----------------------------------------------------------------------
    // Branch 3 — email exists, unverified: real resend
    // -----------------------------------------------------------------------

    @Test
    void execute_unverifiedEmail_issuesNewTokenAndDeletesOthers() {
        String newTokenHash = "new-token-hash";
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenIssuer.issueAndSendEmailVerification(any(User.class))).thenReturn(newTokenHash);

        useCase.execute(new ResendVerificationInput(EMAIL));

        verify(verificationTokenIssuer, times(1)).issueAndSendEmailVerification(any(User.class));
        verify(verificationTokenPort, times(1))
                .deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.EMAIL_VERIFICATION, newTokenHash);
    }

    @Test
    void execute_unverifiedEmail_issuesNewTokenBeforeDeletingOthers() {
        // M2: issue-then-delete-others, not delete-then-issue — a crash between the two
        // calls must never leave the user with zero valid tokens.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverifiedUser()));
        when(verificationTokenIssuer.issueAndSendEmailVerification(any(User.class))).thenReturn("new-token-hash");

        useCase.execute(new ResendVerificationInput(EMAIL));

        InOrder order = inOrder(verificationTokenPort, verificationTokenIssuer);
        order.verify(verificationTokenIssuer).issueAndSendEmailVerification(any(User.class));
        order.verify(verificationTokenPort)
                .deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.EMAIL_VERIFICATION, "new-token-hash");
    }

    @Test
    void execute_unverifiedEmail_issuesTokenForTheLookedUpUser() {
        User user = unverifiedUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        useCase.execute(new ResendVerificationInput(EMAIL));

        verify(verificationTokenIssuer).issueAndSendEmailVerification(user);
    }

    @Test
    void execute_unverifiedEmail_neverSavesUser() {
        // Resend does not mutate the user itself (unlike VerifyEmailUseCase) — only
        // token/email side effects occur.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverifiedUser()));

        useCase.execute(new ResendVerificationInput(EMAIL));

        verify(userRepository, never()).save(any());
    }
}
