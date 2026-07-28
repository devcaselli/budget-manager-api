package br.com.casellisoftware.budgetmanager.application.subscription.usecase;

import br.com.casellisoftware.budgetmanager.application.creditcard.boundary.FindCreditCardByIdBoundary;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.PatchSubscriptionInput;
import br.com.casellisoftware.budgetmanager.application.subscription.boundary.SubscriptionOutput;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.flag.FlagEnum;
import br.com.casellisoftware.budgetmanager.domain.shared.Money;
import br.com.casellisoftware.budgetmanager.domain.subscription.Subscription;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionRepository;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionState;
import br.com.casellisoftware.budgetmanager.domain.subscription.SubscriptionVersion;
import br.com.casellisoftware.budgetmanager.domain.subscription.exception.SubscriptionNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagNotFoundException;
import br.com.casellisoftware.budgetmanager.domain.tag.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PatchSubscriptionUseCaseTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-07-15T10:00:00Z"),
            ZoneOffset.UTC
    );

    @Mock
    private SubscriptionRepository subscriptionRepository;

    @Mock
    private TagRepository tagRepository;

    @Mock
    private FindCreditCardByIdBoundary findCreditCardByIdBoundary;

    private PatchSubscriptionUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new PatchSubscriptionUseCase(subscriptionRepository, FIXED_CLOCK, tagRepository, findCreditCardByIdBoundary);
    }

    @Test
    void execute_patchTagIds_validatesOwnershipAndAssigns() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, null, FlagEnum.NONE, "legacy", null, Set.of("tag-1"));
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tagRepository.findExistingIds(Set.of("tag-1"), "legacy")).thenReturn(Set.of("tag-1"));

        SubscriptionOutput output = useCase.execute(input);

        assertThat(output.tagIds()).containsExactly("tag-1");
    }

    @Test
    void execute_patchTagIds_emptySetClearsWithoutValidation() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, null, FlagEnum.NONE, "legacy", null, Set.of());
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionOutput output = useCase.execute(input);

        assertThat(output.tagIds()).isEmpty();
        verify(tagRepository, never()).findExistingIds(any(), any());
    }

    @Test
    void execute_patchTagIds_unknownTag_throwsTagNotFoundException() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, null, FlagEnum.NONE, "legacy", null, Set.of("missing-tag"));
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(tagRepository.findExistingIds(Set.of("missing-tag"), "legacy")).thenReturn(Set.of());

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(TagNotFoundException.class);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void execute_noTagIdsProvided_doesNotTouchTagsOrValidate() {
        Subscription existing = subscription().withTagIds(Set.of("tag-existing"));
        PatchSubscriptionInput input = new PatchSubscriptionInput("subscription-1", "music", null);
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionOutput output = useCase.execute(input);

        assertThat(output.tagIds()).containsExactly("tag-existing");
        verify(tagRepository, never()).findExistingIds(any(), any());
    }

    @Test
    void execute_whenNoEffectiveMonth_addsVersionAtCurrentClockMonth() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1",
                "music",
                new BigDecimal("65.00")
        );
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionOutput output = useCase.execute(input);

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        Subscription saved = captor.getValue();

        assertThat(saved.getDescription()).isEqualTo("music");
        // No effectiveMonth in input → falls back to FIXED_CLOCK month (2026-07).
        assertThat(saved.resolveAmount(YearMonth.of(2026, 6))).isEqualTo(Money.of("50.00"));
        assertThat(saved.resolveAmount(YearMonth.of(2026, 7))).isEqualTo(Money.of("65.00"));
        assertThat(saved.getVersions()).hasSize(2);
        assertThat(output.description()).isEqualTo("music");
        assertThat(output.versions()).hasSize(2);
    }

    @Test
    void execute_whenEffectiveMonthProvided_anchorsVersionToThatMonthNotClock() {
        // Subscription starts 2026-05 @ 50.00. Clock is fixed at 2026-07.
        // Editing anchored to 2026-08 must land the new version in August,
        // leaving May/June/July at 50.00 — proving the clock is NOT used.
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1",
                null,
                new BigDecimal("80.00"),
                null,
                FlagEnum.NONE,
                "legacy",
                YearMonth.of(2026, 8)
        );
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        Subscription saved = captor.getValue();

        assertThat(saved.resolveAmount(YearMonth.of(2026, 7))).isEqualTo(Money.of("50.00"));
        assertThat(saved.resolveAmount(YearMonth.of(2026, 8))).isEqualTo(Money.of("80.00"));
        assertThat(saved.getVersions()).hasSize(2);
    }

    @Test
    void execute_whenPatchDoesNotChangeState_savesExistingInstance() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1",
                "streaming",
                new BigDecimal("50.00")
        );
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        assertThat(captor.getValue()).isSameAs(existing);
    }

    @Test
    void execute_whenOnlyDescriptionProvided_preservesVersions() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput("subscription-1", "music", null);
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).save(captor.capture());
        assertThat(captor.getValue().getDescription()).isEqualTo("music");
        assertThat(captor.getValue().getVersions()).hasSize(1);
    }

    @Test
    void execute_patchCreditCardId_validatesOwnership() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, "cc-new");
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        verify(findCreditCardByIdBoundary).findById("cc-new", "legacy");
    }

    @Test
    void execute_patchCreditCardId_whenCardNotFound_throwsAndDoesNotSave() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, "cc-bad");
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        doThrow(new CreditCardNotFoundException("cc-bad"))
                .when(findCreditCardByIdBoundary).findById("cc-bad", "legacy");

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(CreditCardNotFoundException.class);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void execute_patchCreditCardId_blankString_isTreatedAsUnresolvableAndThrows() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput(
                "subscription-1", null, null, "");
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        doThrow(new CreditCardNotFoundException(""))
                .when(findCreditCardByIdBoundary).findById("", "legacy");

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(CreditCardNotFoundException.class);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void execute_noCreditCardIdProvided_doesNotValidateOwnership() {
        Subscription existing = subscription();
        PatchSubscriptionInput input = new PatchSubscriptionInput("subscription-1", "music", null);
        when(subscriptionRepository.findById("subscription-1", "legacy")).thenReturn(Optional.of(existing));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute(input);

        verify(findCreditCardByIdBoundary, never()).findById(any(), any());
    }

    @Test
    void execute_whenSubscriptionDoesNotExist_throwsAndDoesNotSave() {
        PatchSubscriptionInput input = new PatchSubscriptionInput("missing", "music", null);
        when(subscriptionRepository.findById("missing", "legacy")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(SubscriptionNotFoundException.class)
                .hasMessageContaining("missing");

        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void execute_whenInputIsNull_throwsAndDoesNotTouchRepository() {
        assertThatThrownBy(() -> useCase.execute(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("input");

        verify(subscriptionRepository, never()).findById(any());
        verify(subscriptionRepository, never()).save(any());
    }

    private static Subscription subscription() {
        return Subscription.rebuild(
                "subscription-1",
                "streaming",
                Money.DEFAULT_CURRENCY,
                YearMonth.of(2026, 5),
                null,
                SubscriptionState.PRODUCTION,
                List.of(new SubscriptionVersion(
                        YearMonth.of(2026, 5),
                        Money.of("50.00")
                )),
                FlagEnum.NONE
        );
    }
}
