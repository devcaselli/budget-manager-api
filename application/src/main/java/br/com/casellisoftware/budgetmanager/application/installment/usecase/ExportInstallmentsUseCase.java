package br.com.casellisoftware.budgetmanager.application.installment.usecase;

import br.com.casellisoftware.budgetmanager.application.installment.boundary.ExportInstallmentsBoundary;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportRow;
import br.com.casellisoftware.budgetmanager.application.installment.boundary.InstallmentExportStatus;
import br.com.casellisoftware.budgetmanager.application.wallet.boundary.FindWalletDomainByIdBoundary;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCard;
import br.com.casellisoftware.budgetmanager.domain.creditcard.CreditCardRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.Installment;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentRepository;
import br.com.casellisoftware.budgetmanager.domain.installment.InstallmentSortOrder;
import br.com.casellisoftware.budgetmanager.domain.wallet.Wallet;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Orchestrates the installment CSV export: combines the wallet's active
 * ("pending") installments with the owner's finished ("done") installments
 * into a single, flat list of {@link InstallmentExportRow}, resolving credit
 * card names in a single batch call.
 *
 * <p><b>Deliberately does not delegate to
 * {@link FindInstallmentsByWalletIdUseCase#executeAll} /
 * {@code executeFinished}.</b> Those methods enrich every installment with an
 * active share via {@code ShareRepository.findActiveBySourceId} — one query per
 * installment. None of the export's 9 CSV columns are share-derived ({@code
 * shared}, {@code ownerRatio}, {@code effectiveOriginalValue}, {@code
 * effectiveInstallmentValue} are absent from the CSV), so paying for that N+1
 * here would buy nothing. If share columns are ever added to the export, use
 * {@code ShareRepository.findActiveBySourceIds} (batch, already exists) —
 * never the singular per-installment lookup.</p>
 *
 * <p><b>Owner-scoped "done" set:</b> the finished-installments source
 * ({@link InstallmentRepository#findFinishedByWalletContext(java.time.YearMonth, String, InstallmentSortOrder, String)})
 * is owner-scoped, not wallet-scoped — see its Javadoc. This means a finished
 * installment from a <em>different</em> wallet of the same owner appears in
 * this export. That mirrors the existing {@code /finished} endpoint exactly
 * and is intentional, not a bug to "fix" here.</p>
 *
 * <p><b>Row ordering:</b> pending rows first, then done rows, each block
 * already sorted by {@code sortOrder} via the Mongo index. Rows are not
 * re-sorted in memory after concatenation.</p>
 */
public class ExportInstallmentsUseCase implements ExportInstallmentsBoundary {

    private final InstallmentRepository installmentRepository;
    private final FindWalletDomainByIdBoundary findWalletDomainByIdBoundary;
    private final CreditCardRepository creditCardRepository;

    public ExportInstallmentsUseCase(InstallmentRepository installmentRepository,
                                     FindWalletDomainByIdBoundary findWalletDomainByIdBoundary,
                                     CreditCardRepository creditCardRepository) {
        this.installmentRepository = Objects.requireNonNull(installmentRepository, "installmentRepository must not be null");
        this.findWalletDomainByIdBoundary = Objects.requireNonNull(findWalletDomainByIdBoundary, "findWalletDomainByIdBoundary must not be null");
        this.creditCardRepository = Objects.requireNonNull(creditCardRepository, "creditCardRepository must not be null");
    }

    @Override
    public List<InstallmentExportRow> execute(String walletId, String creditCardId, InstallmentSortOrder sortOrder, String ownerId) {
        Objects.requireNonNull(walletId, "walletId must not be null");
        Objects.requireNonNull(ownerId, "ownerId must not be null");

        Wallet wallet = findWalletDomainByIdBoundary.findById(walletId, ownerId);
        InstallmentSortOrder effectiveSortOrder = sortOrder == null ? InstallmentSortOrder.ENDING_SOON : sortOrder;

        List<Installment> pending = installmentRepository.findByWalletContext(
                walletId, wallet.getEffectiveMonth(), creditCardId, effectiveSortOrder, ownerId);
        List<Installment> done = installmentRepository.findFinishedByWalletContext(
                wallet.getEffectiveMonth(), creditCardId, effectiveSortOrder, ownerId);

        Map<String, String> creditCardNameById = resolveCreditCardNames(pending, done, ownerId);

        List<InstallmentExportRow> rows = new ArrayList<>(pending.size() + done.size());
        pending.forEach(installment -> rows.add(toRow(installment, InstallmentExportStatus.PENDING, creditCardNameById)));
        done.forEach(installment -> rows.add(toRow(installment, InstallmentExportStatus.DONE, creditCardNameById)));
        return rows;
    }

    private Map<String, String> resolveCreditCardNames(List<Installment> pending, List<Installment> done, String ownerId) {
        Set<String> creditCardIds = new HashSet<>();
        Stream.concat(pending.stream(), done.stream())
                .map(Installment::getCreditCardId)
                .filter(Objects::nonNull)
                .forEach(creditCardIds::add);

        Map<String, CreditCard> creditCardsById = creditCardRepository.findAllByIds(creditCardIds, ownerId);
        return creditCardsById.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().getName()));
    }

    private InstallmentExportRow toRow(Installment installment, InstallmentExportStatus status, Map<String, String> creditCardNameById) {
        return new InstallmentExportRow(
                installment.getDescription(),
                installment.getOriginalValue().amount(),
                installment.getInstallmentNumber(),
                installment.getInstallmentValue().amount(),
                installment.getPurchaseDate(),
                installment.getLastInstallmentDate(),
                creditCardNameById.get(installment.getCreditCardId()),
                installment.getDetails(),
                status);
    }
}
