package br.com.casellisoftware.budgetmanager.rest.tag;

import br.com.casellisoftware.budgetmanager.application.shared.AuthenticatedUser;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.accumulation.TagAccumulationOutput;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.DeleteTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.FindAllTagsBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.PatchTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.SaveTagBoundary;
import br.com.casellisoftware.budgetmanager.application.tag.boundary.TagOutput;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagAccumulationResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagPatchRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagRequestDto;
import br.com.casellisoftware.budgetmanager.rest.tag.dtos.TagResponseDto;
import br.com.casellisoftware.budgetmanager.rest.tag.mappers.TagRestMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@Validated
@RestController
@RequestMapping("/tags")
@RequiredArgsConstructor
public class TagController {

    private final SaveTagBoundary saveTagBoundary;
    private final PatchTagBoundary patchTagBoundary;
    private final FindAllTagsBoundary findAllTagsBoundary;
    private final DeleteTagBoundary deleteTagBoundary;
    private final TagAccumulationBoundary tagAccumulationBoundary;
    private final TagRestMapper mapper;

    @PostMapping
    public ResponseEntity<TagResponseDto> save(@Valid @RequestBody TagRequestDto request,
                                               AuthenticatedUser authenticatedUser) {
        TagOutput output = saveTagBoundary.execute(
                mapper.tagRequestDtoToTagInput(request).withOwnerId(authenticatedUser.ownerId()));
        TagResponseDto response = mapper.tagOutputToTagResponseDto(output);

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(response.id())
                .toUri();
        return ResponseEntity.created(location).body(response);
    }

    /**
     * Flat list of non-deleted tags for the owner. Payload includes {@code parentId} so the
     * client can assemble the (at-most-1-level) tree itself.
     */
    @GetMapping
    public ResponseEntity<List<TagResponseDto>> findAll(AuthenticatedUser authenticatedUser) {
        List<TagResponseDto> response = findAllTagsBoundary.execute(authenticatedUser.ownerId())
                .stream()
                .map(mapper::tagOutputToTagResponseDto)
                .toList();
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<TagResponseDto> update(@PathVariable String id,
                                                 @Valid @RequestBody TagPatchRequestDto request,
                                                 AuthenticatedUser authenticatedUser) {
        TagOutput output = patchTagBoundary.execute(
                id,
                mapper.tagPatchRequestDtoToPatchTagInput(request),
                authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.tagOutputToTagResponseDto(output));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteById(@PathVariable String id,
                                           AuthenticatedUser authenticatedUser) {
        deleteTagBoundary.execute(id, authenticatedUser.ownerId());
        return ResponseEntity.noContent().build();
    }

    /**
     * Per-tag accumulated totals for a wallet, cross-cutting Expense+Installment+Subscription.
     * Scoped exactly like wallet deductions: Expense by its direct {@code walletId}, Installment
     * and Subscription by the wallet's {@code effectiveMonth} (neither has a direct walletId).
     * No period filter beyond the wallet's own month; no rollup (a parent tag's total excludes
     * its subtags').
     */
    @GetMapping("/accumulation")
    public ResponseEntity<TagAccumulationResponseDto> accumulation(
            @RequestParam @NotBlank String walletId,
            AuthenticatedUser authenticatedUser) {
        TagAccumulationOutput output = tagAccumulationBoundary.execute(walletId, authenticatedUser.ownerId());
        return ResponseEntity.ok(mapper.tagAccumulationOutputToResponseDto(output));
    }
}
