package br.com.casellisoftware.budgetmanager.rest.advice;

import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardInUseException;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.expense.ExpenseNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentAlreadyDeletedException;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payment.AmountExceedsRemainingException;
import br.com.casellisoftware.budgetmanager.domain.payment.CurrencyMismatchException;
import br.com.casellisoftware.budgetmanager.domain.payment.PaymentNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.payment.WalletMismatchException;
import br.com.casellisoftware.budgetmanager.domain.shared.CrossOwnerAccessException;
import br.com.casellisoftware.budgetmanager.domain.user.exception.InvalidCredentialsException;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.verification.InvalidOrExpiredTokenException;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration-style tests for {@link GlobalExceptionHandler}, booted via
 * {@code @WebMvcTest} against a dummy controller. This isolates the handler's
 * contract from the real {@code SaveExpenseEntrypoint} (covered by Task 09).
 *
 * <p>What each test locks in:
 * <ul>
 *   <li>HTTP status code (the contract).</li>
 *   <li>{@code Content-Type: application/problem+json} (RFC 7807).</li>
 *   <li>Presence of {@code correlationId} in the body.</li>
 *   <li>Per-exception body shape (errors list, detail text, absence of
 *       stacktrace leakage).</li>
 * </ul>
 */
@WebMvcTest(controllers = GlobalExceptionHandlerTest.DummyController.class)
@Import({GlobalExceptionHandler.class, GlobalExceptionHandlerTest.DummyController.class})
class GlobalExceptionHandlerTest {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void methodArgumentNotValid_returns400_withAllFieldErrors() throws Exception {
        // Both fields blank → two distinct field errors in the same response.
        String body = objectMapper.writeValueAsString(Map.of("name", "", "tag", ""));

        mockMvc.perform(post("/dummy/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.detail").value("Request payload failed validation"))
                .andExpect(jsonPath("$.errors", hasSize(2)))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "tag")))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void httpMessageNotReadable_returns400_withCorrelationId() throws Exception {
        mockMvc.perform(post("/dummy/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Malformed request"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void expenseNotFound_returns404_withMessageInDetail() throws Exception {
        mockMvc.perform(post("/dummy/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Expense not found"))
                .andExpect(jsonPath("$.detail", containsString("abc-123")))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void paymentNotFound_returns404_withMessageInDetail() throws Exception {
        mockMvc.perform(post("/dummy/payment-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Payment not found"))
                .andExpect(jsonPath("$.detail").value("Payment not found: payment-123"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void creditCardNotFound_returns404_withMessageInDetail() throws Exception {
        mockMvc.perform(post("/dummy/credit-card-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("CreditCard not found"))
                .andExpect(jsonPath("$.detail").value("CreditCard not found: cc-missing"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void installmentNotFound_returns404_withMessageInDetail() throws Exception {
        mockMvc.perform(post("/dummy/installment-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Installment not found"))
                .andExpect(jsonPath("$.detail").value("Installment not found: inst-missing"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void tagNameConflict_returns409_withStructuredNameAndParentId() throws Exception {
        mockMvc.perform(post("/dummy/tag-name-conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Tag name conflict"))
                .andExpect(jsonPath("$.detail",
                        containsString("a tag named 'Groceries' already exists under parent parent-1")))
                .andExpect(jsonPath("$.name").value("Groceries"))
                .andExpect(jsonPath("$.parentId").value("parent-1"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void creditCardInUse_returns409_withReferenceCounts() throws Exception {
        mockMvc.perform(post("/dummy/credit-card-in-use"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("CreditCard in use"))
                .andExpect(jsonPath("$.detail",
                        containsString("CreditCard cc-1 is referenced by 2 expense(s) and 1 installment(s)")))
                .andExpect(jsonPath("$.expenseCount").value(2))
                .andExpect(jsonPath("$.installmentCount").value(1))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void creditCardInUse_withEmptyReferenceLists_returns409WithZeroCounts() throws Exception {
        mockMvc.perform(post("/dummy/credit-card-in-use-empty"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("CreditCard in use"))
                .andExpect(jsonPath("$.expenseCount").value(0))
                .andExpect(jsonPath("$.installmentCount").value(0))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void installmentAlreadyDeleted_returns409_withCorrelationId() throws Exception {
        mockMvc.perform(post("/dummy/installment-already-deleted"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Installment already deleted"))
                .andExpect(jsonPath("$.detail").value("Installment already deleted: inst-1"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void migrationNotReversible_returns409_withBulletRemainingAndRequired() throws Exception {
        mockMvc.perform(post("/dummy/migration-not-reversible"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Migration not reversible"))
                .andExpect(jsonPath("$.detail",
                        containsString("bullet bullet-1 has insufficient remaining (50.00 < 200.00)")))
                .andExpect(jsonPath("$.bulletId").value("bullet-1"))
                .andExpect(jsonPath("$.remaining").value(50.00))
                .andExpect(jsonPath("$.required").value(200.00))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void reservedBudgetHasActiveMigrations_returns409_withFullPayload() throws Exception {
        mockMvc.perform(post("/dummy/reserved-budget-has-active-migrations"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Reserved budget has active migrations"))
                .andExpect(jsonPath("$.reservedBudgetId").value("rb-123"))
                .andExpect(jsonPath("$.mode").value("END"))
                .andExpect(jsonPath("$.month").value("2026-08"))
                .andExpect(jsonPath("$.migrationCount").value(1))
                .andExpect(jsonPath("$.migrations[0].extraBudgetId").value("eb-777"))
                .andExpect(jsonPath("$.migrations[0].bulletId").value("bullet-42"))
                .andExpect(jsonPath("$.migrations[0].bulletDescription").value("Lazer"))
                .andExpect(jsonPath("$.migrations[0].amount").value(500.00))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void reservedBudgetNotActiveInMonth_returns422() throws Exception {
        mockMvc.perform(post("/dummy/reserved-budget-not-active-in-month"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.title").value("Reserved budget not active in month"))
                .andExpect(jsonPath("$.reservedBudgetId").value("rb-123"))
                .andExpect(jsonPath("$.month").value("2025-01"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void dataAccess_returns503_withSanitizedBody() throws Exception {
        mockMvc.perform(post("/dummy/data-access"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.title").value("Service unavailable"))
                .andExpect(jsonPath("$.detail").value("Data store is temporarily unavailable"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                // stacktrace-ish content must never leak into the response
                .andExpect(content().string(not(containsString("BOOM internal"))))
                .andExpect(content().string(not(containsString("Exception"))));
    }

    @Test
    void unhandled_returns500_withoutStacktrace() throws Exception {
        mockMvc.perform(post("/dummy/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal server error"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(content().string(
                        allOf(
                                not(containsString("secret message do not leak")),
                                not(containsString("java.lang"))
                        )));
    }

    @Test
    void optimisticLock_returns409_withCorrelationId() throws Exception {
        mockMvc.perform(post("/dummy/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Concurrent modification"))
                .andExpect(jsonPath("$.detail").value("The resource was modified by another request. Please retry."))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void authenticationException_returns401ProblemDetail() throws Exception {
        mockMvc.perform(post("/dummy/authentication"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Authentication required"))
                .andExpect(jsonPath("$.detail").value("A valid bearer token is required"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void invalidCredentials_returns401_withInvalidCredentialsCode() throws Exception {
        mockMvc.perform(post("/dummy/invalid-credentials"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Authentication failed"))
                .andExpect(jsonPath("$.detail").value("Invalid credentials"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void userNotFound_returns401_withSameInvalidCredentialsCodeAsInvalidCredentials() throws Exception {
        // Anti-enumeration: UserNotFoundException must be indistinguishable from
        // InvalidCredentialsException — same status, same detail, same code, and the
        // email embedded in ex.getMessage() must never reach the response body.
        mockMvc.perform(post("/dummy/user-not-found"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Authentication failed"))
                .andExpect(jsonPath("$.detail").value("Invalid credentials"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(content().string(not(containsString("nonexistent@example.com"))));
    }

    @Test
    void invalidOrExpiredToken_returns400_withInvalidOrExpiredTokenCode() throws Exception {
        mockMvc.perform(post("/dummy/invalid-or-expired-token"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Invalid or expired token"))
                .andExpect(jsonPath("$.detail").value("Invalid or expired token"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_TOKEN"));
    }

    @Test
    void accessDeniedException_returns403ProblemDetail() throws Exception {
        mockMvc.perform(post("/dummy/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Access denied"))
                .andExpect(jsonPath("$.detail").value("The authenticated user is not allowed to access this resource"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void crossOwnerAccess_returns404WithoutLeakingOwnersOrTarget() throws Exception {
        mockMvc.perform(post("/dummy/cross-owner"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.detail").value("Resource not found"))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)))
                .andExpect(content().string(not(containsString("owner-a"))))
                .andExpect(content().string(not(containsString("owner-b"))))
                .andExpect(content().string(not(containsString("wallet-1"))));
    }

    @ParameterizedTest
    @CsvSource({
            "/dummy/domain-rule/wallet-mismatch, wallet mismatch",
            "/dummy/domain-rule/currency-mismatch, currency mismatch",
            "/dummy/domain-rule/amount-exceeds-remaining, amount exceeds remaining"
    })
    void domainRuleViolation_returns422_withCorrelationId(String path, String detail) throws Exception {
        mockMvc.perform(post(path))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.title").value("Domain rule violation"))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(jsonPath("$.correlationId", matchesPattern(UUID_REGEX)));
    }

    @Test
    void illegalArgument_isNotSpeciallyMappedTo400() throws Exception {
        // The old handler turned any IllegalArgumentException into 400. New rule:
        // IAE is a programmer error → falls through to the generic 500 path.
        mockMvc.perform(post("/dummy/illegal-argument"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal server error"));
    }

    // ---------- Dummy controller to exercise each handler path ----------

    @RestController
    @RequestMapping("/dummy")
    static class DummyController {

        @PostMapping("/validate")
        public String validate(@jakarta.validation.Valid @RequestBody Payload payload) {
            return "ok: " + payload.name();
        }

        @PostMapping("/not-found")
        public String notFound() {
            throw new ExpenseNotFoundException("abc-123");
        }

        @PostMapping("/payment-not-found")
        public String paymentNotFound() {
            throw new PaymentNotFoundException("payment-123");
        }

        @PostMapping("/credit-card-not-found")
        public String creditCardNotFound() {
            throw new CreditCardNotFoundException("cc-missing");
        }

        @PostMapping("/installment-not-found")
        public String installmentNotFound() {
            throw new InstallmentNotFoundException("inst-missing");
        }

        @PostMapping("/tag-name-conflict")
        public String tagNameConflict() {
            throw new br.com.casellisoftware.budgetmanager.domain.tag.TagNameConflictException("Groceries", "parent-1");
        }

        @PostMapping("/credit-card-in-use")
        public String creditCardInUse() {
            throw new CreditCardInUseException(
                    "cc-1",
                    java.util.List.of("exp-1", "exp-2"),
                    java.util.List.of("inst-1"));
        }

        @PostMapping("/credit-card-in-use-empty")
        public String creditCardInUseEmpty() {
            throw new CreditCardInUseException("cc-2", java.util.List.of(), java.util.List.of());
        }

        @PostMapping("/installment-already-deleted")
        public String installmentAlreadyDeleted() {
            throw new InstallmentAlreadyDeletedException("inst-1");
        }

        @PostMapping("/migration-not-reversible")
        public String migrationNotReversible() {
            throw new br.com.casellisoftware.budgetmanager.domain.extrabudget.MigrationNotReversibleException(
                    "bullet-1",
                    br.com.casellisoftware.budgetmanager.domain.shared.Money.of("50.00"),
                    br.com.casellisoftware.budgetmanager.domain.shared.Money.of("200.00"),
                    new IllegalArgumentException("insufficient remaining"));
        }

        @PostMapping("/reserved-budget-has-active-migrations")
        public String reservedBudgetHasActiveMigrations() {
            var blocking = new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException.BlockingMigration(
                    "eb-777", "bullet-42", "Lazer",
                    br.com.casellisoftware.budgetmanager.domain.shared.Money.of("500.00"));
            throw new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetHasActiveMigrationsException(
                    "rb-123", java.time.YearMonth.of(2026, 8),
                    br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode.END,
                    java.util.List.of(blocking));
        }

        @PostMapping("/reserved-budget-not-active-in-month")
        public String reservedBudgetNotActiveInMonth() {
            throw new br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetNotActiveInMonthException(
                    "rb-123", java.time.YearMonth.of(2025, 1));
        }

        @PostMapping("/data-access")
        public String dataAccess() {
            throw new DataAccessResourceFailureException("BOOM internal — connection refused");
        }

        @PostMapping("/boom")
        public String boom() {
            throw new RuntimeException("secret message do not leak");
        }

        @PostMapping("/illegal-argument")
        public String illegalArgument() {
            throw new IllegalArgumentException("should not become 400 anymore");
        }

        @PostMapping("/optimistic-lock")
        public String optimisticLock() {
            throw new OptimisticLockingFailureException("conflict");
        }

        @PostMapping("/authentication")
        public String authentication() {
            throw new BadCredentialsException("invalid token detail must not leak");
        }

        @PostMapping("/invalid-credentials")
        public String invalidCredentials() {
            throw new InvalidCredentialsException();
        }

        @PostMapping("/user-not-found")
        public String userNotFound() {
            throw new UserNotFoundException("nonexistent@example.com");
        }

        @PostMapping("/invalid-or-expired-token")
        public String invalidOrExpiredToken() {
            throw new InvalidOrExpiredTokenException();
        }

        @PostMapping("/access-denied")
        public String accessDenied() {
            throw new AccessDeniedException("forbidden detail must not leak");
        }

        @PostMapping("/cross-owner")
        public String crossOwner() {
            throw new CrossOwnerAccessException("owner-a", "owner-b", "wallet", "wallet-1");
        }

        @PostMapping("/domain-rule/wallet-mismatch")
        public String walletMismatch() {
            throw new WalletMismatchException("wallet mismatch");
        }

        @PostMapping("/domain-rule/currency-mismatch")
        public String currencyMismatch() {
            throw new CurrencyMismatchException("currency mismatch");
        }

        @PostMapping("/domain-rule/amount-exceeds-remaining")
        public String amountExceedsRemaining() {
            throw new AmountExceedsRemainingException("amount exceeds remaining");
        }
    }

    record Payload(
            @NotBlank String name,
            @NotBlank String tag
    ) {
    }
}
