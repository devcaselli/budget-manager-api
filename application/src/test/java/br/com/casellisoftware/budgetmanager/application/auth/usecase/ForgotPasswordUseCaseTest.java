package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.verification.TokenPurpose;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sword &amp; Shield C1 — {@link ForgotPasswordUseCase}.
 *
 * <p>Covers the three server-side branches described in the class javadoc. All three are
 * exercised through {@code useCase.execute(...)} completing without throwing — the
 * anti-enumeration contract means there is no exception or return value to distinguish
 * them; the REST layer ({@code AuthController.forgotPassword}) always returns the same
 * generic 200 body regardless. What these tests assert instead is the collaborator
 * interaction pattern per branch: zero side effects for branches 1/2 (unknown email,
 * unverified email), and the correct ordering for branch 3 — issue-before-delete-others,
 * applying the Tema B review finding M2 lesson from the start rather than repeating the
 * mistake (delete-then-issue left a zero-valid-token window if the process died between
 * the two steps).</p>
 *
 * <p>Structurally mirrors {@code ResendVerificationUseCaseTest}, but branch 2's meaning is
 * different: for resend-verification, "already verified" is a no-op because there's
 * nothing left to verify. Here, "not yet verified" is a no-op because password reset is a
 * confirmed-email-gated flow (README.md "Decisões confirmadas" — only reset and account
 * deletion require a confirmed email) — sending a reset link to an unconfirmed address
 * would be handing account-takeover capability to whoever controls that inbox, not
 * necessarily the account owner.</p>
 */
@ExtendWith(MockitoExtension.class)
class ForgotPasswordUseCaseTest {

    private static final String EMAIL   = "user@example.com";
    private static final String USER_ID = "user-1";

    @Mock private UserRepository userRepository;
    @Mock private VerificationTokenPort verificationTokenPort;
    @Mock private VerificationTokenIssuer verificationTokenIssuer;
    @Mock private AsyncTaskRunnerPort asyncTaskRunner;

    private ForgotPasswordUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new ForgotPasswordUseCase(
                userRepository, verificationTokenPort, verificationTokenIssuer, asyncTaskRunner);
        // Default: run the submitted task synchronously, on the calling thread, so every
        // pre-existing branch-3 test below (which asserts on issuer/port interactions
        // immediately after execute() returns) keeps working unmodified. The dedicated
        // tests further down override this default to prove the submission itself is
        // genuinely asynchronous (task captured, not run inline) — see
        // execute_verifiedEmail_submitsWorkAsynchronously_doesNotRunInline. lenient()
        // because branches 1/2 (unknown/unverified email) never reach asyncTaskRunner at
        // all — this stub is legitimately unused on those paths, not a test smell.
        lenient().doAnswer(invocation -> {
            Runnable task = invocation.getArgument(0);
            task.run();
            return null;
        }).when(asyncTaskRunner).execute(any(Runnable.class));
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

        assertThatCode(() -> useCase.execute(new ForgotPasswordInput(EMAIL)))
                .doesNotThrowAnyException();
    }

    @Test
    void execute_unknownEmail_makesNoCallsToTokenPortOrIssuer() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verifyNoInteractions(verificationTokenPort);
        verifyNoInteractions(verificationTokenIssuer);
        verifyNoInteractions(asyncTaskRunner);
    }

    // -----------------------------------------------------------------------
    // Branch 2 — email exists, not yet verified (gated — see class javadoc)
    // -----------------------------------------------------------------------

    @Test
    void execute_unverifiedEmail_completesWithoutThrowing() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverifiedUser()));

        assertThatCode(() -> useCase.execute(new ForgotPasswordInput(EMAIL)))
                .doesNotThrowAnyException();
    }

    @Test
    void execute_unverifiedEmail_makesNoCallsToTokenPortOrIssuer() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(unverifiedUser()));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verifyNoInteractions(verificationTokenPort);
        verifyNoInteractions(verificationTokenIssuer);
        verifyNoInteractions(asyncTaskRunner);
    }

    // -----------------------------------------------------------------------
    // Branch 3 — email exists and is verified: real path
    // -----------------------------------------------------------------------

    @Test
    void execute_verifiedEmail_issuesNewTokenAndDeletesOthers() {
        String newTokenHash = "new-reset-token-hash";
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));
        when(verificationTokenIssuer.issueAndSendPasswordReset(any(User.class))).thenReturn(newTokenHash);

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verify(verificationTokenIssuer, times(1)).issueAndSendPasswordReset(any(User.class));
        verify(verificationTokenPort, times(1))
                .deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.PASSWORD_RESET, newTokenHash);
    }

    @Test
    void execute_verifiedEmail_issuesNewTokenBeforeDeletingOthers() {
        // Same ordering lesson as Tema B review M2 (ResendVerificationUseCase),
        // applied here from the start: issue-then-delete-others, not delete-then-issue.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));
        when(verificationTokenIssuer.issueAndSendPasswordReset(any(User.class))).thenReturn("new-reset-token-hash");

        useCase.execute(new ForgotPasswordInput(EMAIL));

        InOrder order = inOrder(verificationTokenPort, verificationTokenIssuer);
        order.verify(verificationTokenIssuer).issueAndSendPasswordReset(any(User.class));
        order.verify(verificationTokenPort)
                .deleteByUserIdAndPurposeExcept(USER_ID, TokenPurpose.PASSWORD_RESET, "new-reset-token-hash");
    }

    @Test
    void execute_verifiedEmail_issuesTokenForTheLookedUpUser() {
        User user = verifiedUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verify(verificationTokenIssuer).issueAndSendPasswordReset(user);
    }

    @Test
    void execute_verifiedEmail_neverSavesUser() {
        // Forgot-password does not mutate the user itself — only token/email side effects.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verify(userRepository, never()).save(any());
    }

    @Test
    void execute_verifiedEmail_neverIssuesEmailVerificationToken() {
        // Regression guard: proves the use case calls the password-reset issuance method,
        // not the email-verification one, on the shared VerificationTokenIssuer.
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        verify(verificationTokenIssuer, never()).issueAndSendEmailVerification(any());
    }

    // -----------------------------------------------------------------------
    // Tema C post-review MAJOR 2 — async dispatch closes the timing oracle
    // -----------------------------------------------------------------------

    /**
     * Proves the submission is genuinely asynchronous — execute() hands a task to {@link
     * AsyncTaskRunnerPort#execute} and returns without the issuer/port ever having been
     * called, UNLESS whatever is on the other end of that port chooses to run the task
     * (which, in production, happens on a different thread, off the calling one). This
     * test overrides the class-level default stub (which runs tasks synchronously purely
     * for the convenience of every other branch-3 test) to prove the real contract: if
     * nothing runs the captured task, the issuer is never touched by {@code execute}
     * itself — the only call {@code execute} makes synchronously is the submission itself.
     */
    @Test
    void execute_verifiedEmail_submitsWorkAsynchronously_doesNotRunInline() {
        reset(asyncTaskRunner); // drop the class-level synchronous-by-default stub
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(asyncTaskRunner, times(1)).execute(taskCaptor.capture());
        verifyNoInteractions(verificationTokenIssuer);
        verifyNoInteractions(verificationTokenPort);

        // Running the captured task now (simulating the pool thread executing it later)
        // is what actually triggers the issuer/port work — proving the task itself still
        // does the right thing, just not on execute()'s own thread.
        taskCaptor.getValue().run();
        verify(verificationTokenIssuer, times(1)).issueAndSendPasswordReset(any(User.class));
    }

    /**
     * The submitted task wraps issuer/port work in its own try/catch (see {@link
     * ForgotPasswordUseCase#execute} javadoc) since nothing is listening for a thrown
     * exception by the time the task runs on a pool thread. Proves a failure inside the
     * task does not propagate out of {@code Runnable#run()} — it would otherwise be
     * swallowed silently by the default thread-pool uncaught-exception handling with no
     * application-level log line at all.
     */
    @Test
    void execute_verifiedEmail_issuerThrowsInsideAsyncTask_doesNotPropagate() {
        reset(asyncTaskRunner);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));
        when(verificationTokenIssuer.issueAndSendPasswordReset(any(User.class)))
                .thenThrow(new RuntimeException("Resend is down"));

        useCase.execute(new ForgotPasswordInput(EMAIL));

        ArgumentCaptor<Runnable> taskCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(asyncTaskRunner).execute(taskCaptor.capture());

        assertThatCode(() -> taskCaptor.getValue().run()).doesNotThrowAnyException();
    }
}
