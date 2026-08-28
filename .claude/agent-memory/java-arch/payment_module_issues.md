---
name: architectural-findings
description: Review history — 2026-04-14 findings all resolved; 2026-07-06 full review lists current standing issues (N+1 enricher, handler OCP, refresh-token expiry/plaintext, DIP leftovers)
metadata:
  type: project
---

# Review history

## 2026-04-14 findings — ALL RESOLVED (verified 2026-07-06)
- `Bullet.paymentId`: gone (field removed).
- Mongo URI: was false positive; dev yaml now uses `?replicaSet=rs0` + fail-fast `mongoTransactionsReplicaSetGuard`.
- Payment currency: fixed — `Payment` uses `Money` VO (HALF_EVEN, scale 2) everywhere.
- PayExpense atomicity: `TransactionalPayExpenseBoundary` + `PaymentPolicy.validate` (wallet/currency cross-checks).
- DIP cascade in wallet: fixed via `WalletDeductionsQuery` port + `RepositoryBackedWalletDeductionsQuery` batch caches.
- SaaS gaps: ownerId multi-tenancy, `@Version` optimistic locking, `@Indexed`/`@CompoundIndex`, Spring Security (dual filter chains, JWT RSA + jti revocation + audience validator), CORS restrito, rate-limit filter — all present now.

## 2026-07-06 full review — statuses re-verified in 2026-08-11 full audit
1. **N+1** `ExpenseOutputEnricher.installmentNumbers` — **STILL OPEN** (per-id `findById` loop at line 37; `findAllByIds` exists unused).
2. **OCP** `GlobalExceptionHandler` — **STILL OPEN, grew**: now 724 lines / 49 `@ExceptionHandler`s. Needs base `DomainNotFoundException`/`DomainConflictException` + single handler each.
3. **Refresh token** — **STILL OPEN**: `RefreshUseCase.execute` never checks `expiresAt` at read (Mongo TTL lag ≥60s) + token stored plaintext as `_id` (should be SHA-256 hash). Top security item of 2026-08-11 audit.
4. **DIP leftovers** — **STILL OPEN**, now 3 sites: `FindPluggyTransactionsUseCase:40` and `MaterializePluggyTransactionsUseCase:61` (`new FetchPluggyTransactionsForItemUseCase`), `SaveExpenseUseCase:49` (`new InstallmentExpenseSaver`).
5. Nullable `shareRepository` overloads — **RESOLVED** (grep finds no null-checked shareRepository in domain calculators).

## 2026-08-11 full audit — additional standing items
- `FindWalletPayersUseCase` O(P): `PayerAmountDueCalculator.calculate` per payer, now 4 repos (~4 queries/payer). Known tech debt, pre-existing.
- No OpenAPI/springdoc, no actuator/micrometer in any pom — observability limited to logs + `MdcAuthenticationFilter`.
- No API versioning (`/expenses`, not `/v1/...`).
- CSV export (`GET /expenses/mine/export`) buffers all expenses into one String — fine solo, streaming needed at scale.
- Rate limiting (Bucket4j+Caffeine, bounded) is per-instance — needs distributed store if scaled horizontally.
- Maturity assessed: senior→architect level; blockers to "architect": refresh-token storage, handler OCP, observability.

**How to apply:** verify each before re-flagging; wallet deduction batching O(distinct owner-month keys) and FindWalletSharesUseCase batched queries are verified-good — don't flag.
