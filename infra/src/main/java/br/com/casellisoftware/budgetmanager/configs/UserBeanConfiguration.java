package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.auth.VerificationTokenIssuer;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ForgotPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResendVerificationBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.ResetPasswordBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenGeneratorPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.AuthenticateUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ForgotPasswordUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.PatchUserProfileUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.RegisterUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ResendVerificationUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.ResetPasswordUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.VerifyEmailUseCase;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.application.shared.boundary.AsyncTaskRunnerPort;
import br.com.casellisoftware.budgetmanager.concurrency.ThreadPoolAsyncTaskRunner;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.persistence.user.UserMongoRepository;
import br.com.casellisoftware.budgetmanager.persistence.user.UserRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Clock;

@Configuration
public class UserBeanConfiguration {

    @Bean
    public UserRepository userRepository(UserMongoRepository userMongoRepository,
                                         UserPersistenceMapper userPersistenceMapper) {
        return new UserRepositoryImpl(userMongoRepository, userPersistenceMapper);
    }

    @Bean
    public VerificationTokenIssuer verificationTokenIssuer(
            VerificationTokenPort verificationTokenPort,
            BestEffortEmailSender bestEffortEmailSender,
            EmailContentRendererPort emailContentRendererPort,
            Clock clock,
            @Value("${app.resend.app-base-url}") String appBaseUrl) {
        return new VerificationTokenIssuer(
                verificationTokenPort, bestEffortEmailSender, emailContentRendererPort, clock, appBaseUrl);
    }

    @Bean
    public RegisterUserBoundary registerUserBoundary(UserRepository userRepository,
                                                     PasswordEncoderPort passwordEncoder,
                                                     Clock clock,
                                                     VerificationTokenIssuer verificationTokenIssuer) {
        return new RegisterUserUseCase(userRepository, passwordEncoder, clock, verificationTokenIssuer);
    }

    @Bean
    public ResendVerificationBoundary resendVerificationBoundary(
            UserRepository userRepository,
            VerificationTokenPort verificationTokenPort,
            VerificationTokenIssuer verificationTokenIssuer) {
        return new ResendVerificationUseCase(userRepository, verificationTokenPort, verificationTokenIssuer);
    }

    /**
     * Sword &amp; Shield Tema C post-review, MAJOR 2 — backs {@link
     * #forgotPasswordBoundary}'s async dispatch of the Resend call so the response no
     * longer waits on it. A dedicated, small, named pool rather than the JVM
     * {@code ForkJoinPool.commonPool()} or an unbounded {@code Executors.newCachedThreadPool()}:
     * this task is a single outbound HTTP call with no CPU-bound work and no risk of
     * unbounded growth from this one caller, so a small fixed-ish pool is sufficient and
     * keeps this workload isolated from any other async work the app might add later.
     */
    @Bean
    public TaskExecutor forgotPasswordAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("forgot-password-async-");
        executor.initialize();
        return executor;
    }

    @Bean
    public AsyncTaskRunnerPort asyncTaskRunnerPort(TaskExecutor forgotPasswordAsyncExecutor) {
        return new ThreadPoolAsyncTaskRunner(forgotPasswordAsyncExecutor);
    }

    /**
     * Sword &amp; Shield C1 — reuses the same {@link VerificationTokenIssuer} bean as
     * email verification (Tema B4/B6); the class was generalized in C1 specifically so a
     * second use case could share it without a near-duplicate class or a second bean.
     *
     * <p>Tema C post-review MAJOR 2 — now also takes {@link AsyncTaskRunnerPort} so token
     * issuance/send runs off the calling thread; see {@link ForgotPasswordUseCase}'s class
     * javadoc for the timing-oracle rationale.</p>
     */
    @Bean
    public ForgotPasswordBoundary forgotPasswordBoundary(
            UserRepository userRepository,
            VerificationTokenPort verificationTokenPort,
            VerificationTokenIssuer verificationTokenIssuer,
            AsyncTaskRunnerPort asyncTaskRunnerPort) {
        return new ForgotPasswordUseCase(
                userRepository, verificationTokenPort, verificationTokenIssuer, asyncTaskRunnerPort);
    }

    @Bean
    public AuthenticateUserBoundary authenticateUserBoundary(
            UserRepository userRepository,
            PasswordEncoderPort passwordEncoder,
            TokenGeneratorPort tokenGenerator,
            RefreshTokenPort refreshTokenPort,
            @Value("${app.jwt.refresh-expiration-seconds:604800}") long refreshExpirationSeconds) {
        return new AuthenticateUserUseCase(
                userRepository, passwordEncoder, tokenGenerator,
                refreshTokenPort, refreshExpirationSeconds);
    }

    @Bean
    public VerifyEmailBoundary verifyEmailBoundary(VerificationTokenPort verificationTokenPort,
                                                    UserRepository userRepository,
                                                    Clock clock) {
        return new VerifyEmailUseCase(verificationTokenPort, userRepository, clock);
    }

    /**
     * Sword &amp; Shield C3/C4/C5 — mirrors {@link #verifyEmailBoundary}'s shape (same
     * validate/atomic-consume/act-on-success pattern) plus the collaborators C3/C4/C5
     * need: {@link PasswordEncoderPort} to re-hash the new password (same bean
     * {@link #registerUserBoundary} already uses), {@link RefreshTokenPort} to revoke
     * every session (C4) in the same call, and {@link BestEffortEmailSender}/{@link
     * EmailContentRendererPort} (same beans {@link #verificationTokenIssuer} uses) to send
     * the C5 password-changed confirmation email as a final, best-effort step.
     */
    @Bean
    public ResetPasswordBoundary resetPasswordBoundary(VerificationTokenPort verificationTokenPort,
                                                        UserRepository userRepository,
                                                        PasswordEncoderPort passwordEncoder,
                                                        RefreshTokenPort refreshTokenPort,
                                                        BestEffortEmailSender bestEffortEmailSender,
                                                        EmailContentRendererPort emailContentRendererPort,
                                                        Clock clock) {
        return new ResetPasswordUseCase(
                verificationTokenPort, userRepository, passwordEncoder, refreshTokenPort,
                bestEffortEmailSender, emailContentRendererPort, clock);
    }

    /**
     * Sword &amp; Shield — support for frontend F-B3 ({@code PATCH /users/me}).
     */
    @Bean
    public PatchUserProfileBoundary patchUserProfileBoundary(UserRepository userRepository) {
        return new PatchUserProfileUseCase(userRepository);
    }
}
