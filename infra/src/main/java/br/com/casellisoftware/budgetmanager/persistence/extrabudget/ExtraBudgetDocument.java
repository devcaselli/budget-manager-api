package br.com.casellisoftware.budgetmanager.persistence.extrabudget;

import br.com.casellisoftware.budgetmanager.domain.extrabudget.ExtraBudgetSourceType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * {@code @CompoundIndex} annotations below are documentation of intent only —
 * {@code spring.data.mongodb.auto-index-creation} is disabled by default and
 * enforced disabled in production ({@code BudgetManagerApplicationSecurityGuardTest}),
 * so these never materialize outside {@code AbstractMongoIntegrationTest}'s
 * opted-in {@code @DataMongoTest}. The RBM-B2 index that queries actually rely on
 * ({@code extra_owner_source_deleted_idx}) is created programmatically by
 * {@link ExtraBudgetIndexInitializer}, following the {@code AuthTokenIndexInitializer}
 * precedent, so it is live in production too.
 */
@Document
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@CompoundIndexes({
        @CompoundIndex(name = "extra_owner_wallet_deleted_idx",
                       def = "{'ownerId':1,'walletId':1,'deleted':1}"),
        @CompoundIndex(name = "extra_owner_bullet_deleted_idx",
                       def = "{'ownerId':1,'allocations.bulletId':1,'deleted':1}")
})
public class ExtraBudgetDocument {

    @Id
    private String id;

    private String ownerId;

    @Version
    private Long version;

    private String description;
    private String walletId;
    private BigDecimal amount;
    private String currency;
    private List<AllocationSubDocument> allocations;
    private boolean deleted;
    private LocalDateTime deletedAt;

    /** Legacy documents predating RBM-B1 have {@code null} here; the mapper normalizes to {@code MANUAL}. */
    private ExtraBudgetSourceType sourceType;

    /** Non-null only when {@code sourceType == RESERVED_BUDGET_MIGRATION} — the originating reserved budget's id. */
    private String sourceId;

    /** Non-null for migrations; nullable for legacy/manual documents that predate this field. */
    private YearMonth effectiveMonth;
}
