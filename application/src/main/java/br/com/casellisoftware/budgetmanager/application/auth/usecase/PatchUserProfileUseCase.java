package br.com.casellisoftware.budgetmanager.application.auth.usecase;

import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileBoundary;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileInput;
import br.com.casellisoftware.budgetmanager.application.auth.boundary.PatchUserProfileOutput;
import br.com.casellisoftware.budgetmanager.domain.user.User;
import br.com.casellisoftware.budgetmanager.domain.user.UserRepository;
import br.com.casellisoftware.budgetmanager.domain.user.exception.UserAccountNotFoundException;

import java.util.Objects;

/**
 * Sword &amp; Shield — support for frontend F-B3: lets an already-logged-in user change
 * their own display name via {@code PATCH /users/me}.
 *
 * <p>{@code userId} is sourced exclusively from the caller's own JWT subject claim by
 * the REST layer ({@code AuthenticatedUser.ownerId()}) — this use case has no notion of
 * "target user" distinct from "caller", by design (see {@link PatchUserProfileInput}'s
 * javadoc). There is deliberately no separate update method on {@link UserRepository}:
 * {@code findById} then {@code save} is the same full-upsert write path every other
 * user mutation in this epic uses (see {@code UserRepository#save}'s own javadoc).</p>
 *
 * <p>A JWT that references a user id no longer in storage (e.g. the account was deleted
 * after the token was issued but before it expired) surfaces as {@link
 * UserAccountNotFoundException} — a genuine 404, not the login path's anti-enumeration
 * 401 (see that exception's javadoc for why the two must not be conflated).</p>
 *
 * <p>{@code displayName} is NOT trimmed here. It arrives already trimmed, by {@code
 * PatchUserProfileRequestDto}'s compact constructor, which runs BEFORE Bean Validation —
 * so the {@code @Size(min=2, max=50)} bound is checked against the exact string that
 * lands in storage. Trimming a second time here, after validation already ran on the
 * (now identical) value, would be redundant; trimming here INSTEAD of at the DTO
 * (the original shape of this code) is what let sub-minimum-length names slip past
 * validation, since the raw untrimmed string was what got validated. See {@code
 * PatchUserProfileRequestDto}'s javadoc for the full incident.</p>
 */
public class PatchUserProfileUseCase implements PatchUserProfileBoundary {

    private final UserRepository userRepository;

    public PatchUserProfileUseCase(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
    }

    @Override
    public PatchUserProfileOutput execute(PatchUserProfileInput input) {
        Objects.requireNonNull(input, "input must not be null");

        User existing = userRepository.findById(input.userId())
                .orElseThrow(() -> new UserAccountNotFoundException(input.userId()));

        User saved = userRepository.save(existing.withDisplayName(input.displayName()));

        return new PatchUserProfileOutput(saved.getId(), saved.getDisplayName());
    }
}
