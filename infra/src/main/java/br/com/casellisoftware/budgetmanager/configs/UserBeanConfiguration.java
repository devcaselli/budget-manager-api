package br.com.casellisoftware.budgetmanager.configs;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.AuthenticateUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PasswordEncoderPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RefreshTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.RegisterUserBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.TokenGeneratorPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerificationTokenPort;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.VerifyEmailBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.AuthenticateUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.RegisterUserUseCase;
import br.com.casellisoftware.budgetmanager.application.auth.usecase.VerifyEmailUseCase;
import br.com.casellisoftware.budgetmanager.application.email.BestEffortEmailSender;
import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailContentRendererPort;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.persistence.user.UserMongoRepository;
import br.com.casellisoftware.budgetmanager.persistence.user.UserRepositoryImpl;
import br.com.casellisoftware.budgetmanager.persistence.user.mappers.UserPersistenceMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class UserBeanConfiguration {

    @Bean
    public UserRepository userRepository(UserMongoRepository userMongoRepository,
                                         UserPersistenceMapper userPersistenceMapper) {
        return new UserRepositoryImpl(userMongoRepository, userPersistenceMapper);
    }

    @Bean
    public RegisterUserBoundary registerUserBoundary(UserRepository userRepository,
                                                     PasswordEncoderPort passwordEncoder,
                                                     Clock clock,
                                                     VerificationTokenPort verificationTokenPort,
                                                     BestEffortEmailSender bestEffortEmailSender,
                                                     EmailContentRendererPort emailContentRendererPort,
                                                     @Value("${app.resend.app-base-url}") String appBaseUrl) {
        return new RegisterUserUseCase(userRepository, passwordEncoder, clock,
                verificationTokenPort, bestEffortEmailSender, emailContentRendererPort, appBaseUrl);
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
}
