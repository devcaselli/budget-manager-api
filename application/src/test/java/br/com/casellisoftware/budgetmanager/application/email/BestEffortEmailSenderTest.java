package br.com.casellisoftware.budgetmanager.application.email;

import br.com.casellisoftware.budgetmanager.application.email.boundary.EmailPort;
import br.com.casellisoftware.budgetmanager.application.email.boundary.SendEmailCommand;
import br.com.casellisoftware.budgetmanager.domain.email.EmailSendException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BestEffortEmailSenderTest {

    @Mock
    private EmailPort emailPort;

    private BestEffortEmailSender sender;

    @BeforeEach
    void setUp() {
        sender = new BestEffortEmailSender(emailPort);
    }

    private SendEmailCommand aCommand() {
        return new SendEmailCommand("user@example.com", "Welcome", "<p>Hi</p>");
    }

    @Test
    void send_delegatesToEmailPortWithTheExactCommand() {
        SendEmailCommand command = aCommand();

        sender.send("EMAIL_VERIFICATION", command);

        verify(emailPort).send(command);
    }

    @Test
    void send_emailPortSucceeds_doesNotThrow() {
        SendEmailCommand command = aCommand();

        assertThatCode(() -> sender.send("EMAIL_VERIFICATION", command)).doesNotThrowAnyException();
    }

    @Test
    void send_emailPortThrowsEmailSendException_swallowsIt() {
        SendEmailCommand command = aCommand();
        doThrow(new EmailSendException("Resend returned 500")).when(emailPort).send(command);

        assertThatCode(() -> sender.send("PASSWORD_RESET", command)).doesNotThrowAnyException();

        verify(emailPort, times(1)).send(command);
    }

    @Test
    void send_emailPortThrowsSubclassOfEmailSendException_stillSwallowsIt() {
        SendEmailCommand command = aCommand();
        class ResendTimeoutException extends EmailSendException {
            ResendTimeoutException() {
                super("timed out", new java.net.SocketTimeoutException());
            }
        }
        doThrow(new ResendTimeoutException()).when(emailPort).send(command);

        assertThatCode(() -> sender.send("ACCOUNT_DELETION_WARNING", command)).doesNotThrowAnyException();
    }

    @Test
    void send_emailPortThrowsUnrelatedRuntimeException_propagatesIt() {
        SendEmailCommand command = aCommand();
        doThrow(new IllegalStateException("not an email failure"))
                .when(emailPort).send(command);

        assertThatCode(() -> sender.send("EMAIL_VERIFICATION", command))
                .isInstanceOf(IllegalStateException.class);
    }
}
