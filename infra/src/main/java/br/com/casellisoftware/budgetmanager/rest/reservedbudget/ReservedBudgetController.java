package br.com.casellisoftware.budgetmanager.rest.reservedbudget;

import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.CreateReservedBudgetMigrationInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.DeleteReservedBudgetMigrationBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindActiveReservedBudgetsByMonthBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindAllReservedBudgetsBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.FindReservedBudgetByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.LinkReservedBudgetSourceInput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.PatchReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.ReservedBudgetOutput;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.SaveReservedBudgetBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceBoundary;
import br.com.casellisoftware.budgetmanager.application.reservedbudget.boundary.UnlinkReservedBudgetSourceInput;
import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetDeleteMode;
import br.com.casellisoftware.budgetmanager.domain.shared.PageResult;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.PagedReservedBudgetResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetLinkRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetMigrationRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetRequestDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.dtos.ReservedBudgetResponseDto;
import br.com.casellisoftware.budgetmanager.rest.reservedbudget.mappers.ReservedBudgetRestMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.YearMonth;
import java.util.List;

@Validated
@RestController
@RequestMapping("/reserved-budgets")
@RequiredArgsConstructor
public class ReservedBudgetController {

    private final SaveReservedBudgetBoundary saveReservedBudgetBoundary;
    private final PatchReservedBudgetBoundary patchReservedBudgetBoundary;
    private final DeleteReservedBudgetBoundary deleteReservedBudgetBoundary;
    private final FindReservedBudgetByIdBoundary findReservedBudgetByIdBoundary;
    private final FindAllReservedBudgetsBoundary findAllReservedBudgetsBoundary;
    private final FindActiveReservedBudgetsByMonthBoundary findActiveReservedBudgetsByMonthBoundary;
    private final LinkReservedBudgetSourceBoundary linkReservedBudgetSourceBoundary;
    private final UnlinkReservedBudgetSourceBoundary unlinkReservedBudgetSourceBoundary;
    private final CreateReservedBudgetMigrationBoundary createReservedBudgetMigrationBoundary;
    private final DeleteReservedBudgetMigrationBoundary deleteReservedBudgetMigrationBoundary;
    private final ReservedBudgetRestMapper mapper;

    @PostMapping
    public ResponseEntity<ReservedBudgetResponseDto> save(@Valid @RequestBody ReservedBudgetRequestDto request,
                                                          AuthenticatedUser authenticatedUser) {
        ReservedBudgetOutput output = saveReservedBudgetBoundary
                .execute(mapper.toInput(request).withOwnerId(authenticatedUser.ownerId()));
        ReservedBudgetResponseDto response = mapper.toResponse(output);

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location).body(response);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ReservedBudgetResponseDto> patch(@PathVariable String id,
                                                           @Valid @RequestBody ReservedBudgetPatchRequestDto request,
                                                           AuthenticatedUser authenticatedUser) {
        ReservedBudgetOutput output = patchReservedBudgetBoundary
                .execute(mapper.toPatchInput(id, request).withOwnerId(authenticatedUser.ownerId()));
        return ResponseEntity.ok(mapper.toResponse(output));
    }

    /**
     * Ends ({@code mode=END}, Modalidade A) or skips a single month ({@code mode=SKIP_MONTH},
     * Modalidade B) on this reserved budget. {@code walletId} defines the current month
     * (decision 5, never {@code YearMonth.now()}).
     *
     * <p>Contract change from the previous month-blind hard soft-delete: {@code mode} and
     * {@code walletId} are now required query params (400 if either is missing/invalid — there
     * is no default {@code mode}), and the response is {@code 200} + the updated reserved
     * budget rather than {@code 204}, since the frontend needs the new {@code endMonth}/
     * {@code skippedMonths} state to decide what to render.</p>
     *
     * @return 200 OK with the updated reserved budget
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<ReservedBudgetResponseDto> delete(@PathVariable String id,
                                                             @RequestParam ReservedBudgetDeleteMode mode,
                                                             @RequestParam @NotBlank String walletId,
                                                             AuthenticatedUser authenticatedUser) {
        DeleteReservedBudgetInput input = new DeleteReservedBudgetInput(id, walletId, mode, authenticatedUser.ownerId());
        ReservedBudgetOutput output = deleteReservedBudgetBoundary.execute(input);
        return ResponseEntity.ok(mapper.toResponse(output));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReservedBudgetResponseDto> findById(@PathVariable String id,
                                                              AuthenticatedUser authenticatedUser) {
        ReservedBudgetOutput output = findReservedBudgetByIdBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.toResponse(output));
    }

    @GetMapping
    public ResponseEntity<PagedReservedBudgetResponseDto> findAll(
            @RequestParam(required = false)
            @Pattern(regexp = "\\d{4}-\\d{2}", message = "activeAt must use YYYY-MM format")
            String activeAt,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            AuthenticatedUser authenticatedUser) {

        if (activeAt != null) {
            List<ReservedBudgetOutput> activeReservedBudgets = findActiveReservedBudgetsByMonthBoundary
                    .execute(YearMonth.parse(activeAt), authenticatedUser.ownerId());
            return ResponseEntity.ok(mapper.toPagedResponse(activeReservedBudgets));
        }

        PageResult<ReservedBudgetOutput> reservedBudgets = findAllReservedBudgetsBoundary
                .execute(page, size, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.toPagedResponse(reservedBudgets));
    }

    /**
     * Links a subscription or installment to this reserved budget.
     *
     * <p>Idempotent for the same (reservedBudgetId, sourceType, sourceId) triple — re-linking
     * to the same RB replaces the existing link (e.g. to change {@code fromMonth}).</p>
     *
     * @return 200 OK with the updated reserved budget
     */
    @PostMapping("/{id}/links")
    public ResponseEntity<ReservedBudgetResponseDto> link(@PathVariable String id,
                                                          @Valid @RequestBody ReservedBudgetLinkRequestDto request,
                                                          AuthenticatedUser authenticatedUser) {
        LinkReservedBudgetSourceInput input = new LinkReservedBudgetSourceInput(
                id,
                request.sourceType(),
                request.sourceId(),
                request.fromMonth(),
                authenticatedUser.ownerId()
        );
        ReservedBudgetOutput output = linkReservedBudgetSourceBoundary.execute(input);
        return ResponseEntity.ok(mapper.toResponse(output));
    }

    /**
     * Removes the link between a subscription/installment and this reserved budget.
     *
     * @return 200 OK with the updated reserved budget (link removed)
     */
    @DeleteMapping("/{id}/links/{sourceType}/{sourceId}")
    public ResponseEntity<ReservedBudgetResponseDto> unlink(@PathVariable String id,
                                                            @PathVariable String sourceType,
                                                            @PathVariable String sourceId,
                                                            AuthenticatedUser authenticatedUser) {
        UnlinkReservedBudgetSourceInput input = new UnlinkReservedBudgetSourceInput(
                id,
                br.com.casellisoftware.budgetmanager.domain.reservedbudget.ReservedBudgetLinkSourceType.valueOf(sourceType.toUpperCase()),
                sourceId,
                authenticatedUser.ownerId()
        );
        ReservedBudgetOutput output = unlinkReservedBudgetSourceBoundary.execute(input);
        return ResponseEntity.ok(mapper.toResponse(output));
    }

    /**
     * Creates a reserved-budget migration — a point-in-month credit from this reserved budget to
     * a bullet, materialized as an {@code ExtraBudget}. Wrapped in a transactional boundary: the
     * bullet credit and the extra budget write are atomic (decision 10).
     *
     * @return 201 Created with {@code Location} pointing at this reserved budget and the updated
     *     reserved budget in the body (balances recalculated for the wallet's effective month)
     */
    @PostMapping("/{id}/migrations")
    public ResponseEntity<ReservedBudgetResponseDto> createMigration(@PathVariable String id,
                                                                      @Valid @RequestBody ReservedBudgetMigrationRequestDto request,
                                                                      AuthenticatedUser authenticatedUser) {
        CreateReservedBudgetMigrationInput input = mapper.toMigrationInput(id, request)
                .withOwnerId(authenticatedUser.ownerId());
        ReservedBudgetOutput output = createReservedBudgetMigrationBoundary.execute(input);
        ReservedBudgetResponseDto response = mapper.toResponse(output);

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .replacePath("/reserved-budgets/{id}")
                .buildAndExpand(id)
                .toUri();

        return ResponseEntity.created(location).body(response);
    }

    /**
     * Reverts a reserved-budget migration created via {@link #createMigration}, undoing the
     * bullet credit. Blocked with {@code 409} ({@code MigrationNotReversibleException}) if the
     * bullet has since been spent below the migrated amount.
     *
     * @return 200 OK with the updated reserved budget (balances recalculated for the reverted
     *     migration's month)
     */
    @DeleteMapping("/{id}/migrations/{extraBudgetId}")
    public ResponseEntity<ReservedBudgetResponseDto> deleteMigration(@PathVariable String id,
                                                                      @PathVariable String extraBudgetId,
                                                                      AuthenticatedUser authenticatedUser) {
        ReservedBudgetOutput output = deleteReservedBudgetMigrationBoundary
                .execute(id, extraBudgetId, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.toResponse(output));
    }
}
