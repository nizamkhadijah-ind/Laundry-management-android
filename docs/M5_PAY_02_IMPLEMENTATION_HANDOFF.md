# M5-PAY-02 — Implementation Handoff Payment Data Layer

**Status:** Ready for Google AI Studio implementation after the user authorizes code work  
**Prepared:** 17 December 2026  
**Branch target:** `main`  
**Source baseline:** current `main` after commit `1cc0f3cf38d031a722d3340db7112d58724d32cc`  
**Room schema:** v14  
**Application ID:** `com.sumberbarokah.zamira`  
**Namespace:** `com.nizamkhadijah.laundrymanagement`

## 1. Scope

This handoff defines the next implementation slice: add the missing Room DAO and payment repository/use case layer, then prove it with application-level tests.

This is **not** permission to change code by the document author. It is a technical implementation specification and ready-to-copy prompt for the designated code-writing tool.

### In scope

- Read active financial accounts and payment methods needed by payment entry.
- Create payment settlement and payment components.
- Support cash payment confirmation and non-cash payment recording as `PENDING`.
- Owner-only confirmation of non-cash payments.
- Allocate confirmed payment value to supported sources already represented by Domain D: order, customer deposit, and customer credit.
- Create the matching D7 financial transaction and D8 account transaction when the payment is confirmed.
- Complete a settlement only when the existing database contract allows it.
- Query payment/settlement detail and history for authorized callers.
- Application-level idempotency replay/conflict behavior.
- Session, tenant, user status, permission, transaction atomicity, concurrency, and failure tests.

### Explicitly out of scope

- FinanceScreen/ViewModel/navigation/UI work.
- Receipt UI, PDF, WhatsApp, Bluetooth output.
- Refund workflow and refund execution.
- Expense, supplier payment, transfer, account adjustment, owner funding, cash count workflows.
- New role or permission codes.
- New Entity, table, column, index, trigger, migration, or schema version.
- Server sync or multi-device conflict resolution.
- Any unrelated cleanup/refactor.

D20 supplier payment remains blocked until F6 exists. Do not implement it.

## 2. Mandatory source reconnaissance before editing

Before writing code, inspect the current `main` files and use their exact package, naming, conventions, constructors, session pattern, and error result style. Do not assume this handoff is a substitute for source.

Relevant existing source:

- `data/local/database/AppDatabase.kt`
- `data/local/database/DomainDDatabaseContract.kt`
- `data/local/database/DomainDTableDdl.kt`
- `data/local/database/DomainDCanonicalTriggersPart1.kt`
- `data/local/database/DomainDCanonicalTriggersPart2.kt`
- `data/local/database/DomainDValidationTriggers.kt`
- `data/local/entity/FinancialAccountEntity.kt`
- `data/local/entity/PaymentMethodEntity.kt`
- `data/local/entity/PaymentSettlementEntity.kt`
- `data/local/entity/PaymentEntity.kt`
- `data/local/entity/PaymentOrderAllocationEntity.kt`
- `data/local/entity/PaymentDepositAllocationEntity.kt`
- `data/local/entity/PaymentCreditAllocationEntity.kt`
- `data/local/entity/FinancialTransactionEntity.kt`
- `data/local/entity/AccountTransactionEntity.kt`
- `data/local/entity/OrderEntity.kt`
- `data/local/entity/CustomerDepositEntity.kt`
- `data/local/entity/CustomerCreditEntity.kt`
- `domain/model/UserPermissionModels.kt`
- `domain/model/UserModels.kt`
- `domain/security/ProcessAuthSessionStore.kt` and existing authenticated-session lease implementations
- `data/repository/UserPermissionRepository.kt` and `UserPermissionRepositoryImpl.kt`
- `app/src/test/.../DomainDMigration11To12Test.kt`
- `docs/M5_PAY_01_PAYMENT_AUDIT.md`
- `docs/M5_FINANCE_PERMISSION_CONTRACT.md`
- `docs/DECISION_REGISTER.md` and applicable Domain D business rules/decisions DEC-068–081.

First verify the actual current schema version and current file contents. If the current source differs materially from the baseline described here, stop and report the exact discrepancy; do not guess or overwrite.

## 3. Existing database contract — preserve exactly

Domain D tables and entities already exist in Room v14. No schema extension is justified by this task.

Preserve the existing:
- Tenant-scoped composite foreign keys.
- Unique business-scoped payment number and idempotency indexes.
- Unique business-scoped settlement idempotency index.
- D3 payment initial state and legal state transitions.
- D3A settlement initial state, completion/cancellation guards, and terminal immutability.
- D4 order allocation limit and approval rules.
- D5 deposit allocation and D6 credit allocation provenance/limits.
- D7 source/type/direction/amount matching and posting constraints.
- D8 account posting and append-only ledger constraints.
- D20 supplier source guard (must remain blocked).

Database triggers are authoritative safety rails. Do not bypass, disable, recreate, weaken, rename, or replace them. Do not add raw SQL workarounds that evade the Entity/trigger contract.

The valid lifecycle and write order must be derived by reading the canonical triggers and the existing migration test. The known constraints include:
- Settlement must begin as `OPEN`.
- Payment must begin as `PENDING`.
- A confirmed payment requires the matching D7 and D8 posting.
- D7 amount/type/direction must exactly match its payment source.
- Settlement cannot complete while any component remains PENDING.
- Settlement completion requires a valid confirmed payment or valid posted deposit/credit usage, and all confirmed payment value must be fully allocated and approved.
- Completed/cancelled settlement is terminal/immutable.
- Ledger rows are append-only, except only those narrowly allowed status transitions already encoded in source.

Do not infer missing lifecycle behavior. If the existing triggers and approved decisions leave a necessary operational case ambiguous, stop and report the ambiguity instead of inventing a rule.

## 4. Required DAO layer

Create only the minimum DAO interfaces needed for the in-scope workflow. Suggested separation (adjust only if current source architecture provides a clearly better established pattern):

- `PaymentSettlementDao`
- `PaymentDao`
- `PaymentOrderAllocationDao`
- `PaymentDepositAllocationDao`
- `PaymentCreditAllocationDao`
- `FinancialTransactionDao`
- `AccountTransactionDao`
- Read access for `FinancialAccountEntity` and `PaymentMethodEntity` (separate small DAOs or a justified existing pattern).

Expose these through `AppDatabase` without changing the Room schema version or exported schema. Do not expose DAO objects directly to UI/ViewModel.

DAO methods should be narrowly scoped and tenant-aware:
- Find settlement/payment by `business_id + id`.
- Find existing idempotency records by `business_id + idempotency_key`.
- Read active payment methods and active financial accounts for the authenticated business.
- Insert required rows and perform only trigger-permitted state transitions.
- Query payment and settlement detail/history using explicit business scope and stable ordering.
- Query the allocation/posting rows needed to assemble a consistent domain result.

Do not add broad `SELECT *` accessors or generic unrestricted update/delete methods. No delete method for append-only ledgers.

## 5. Required repository/use case boundary

Create a domain-facing payment repository contract and implementation using existing project conventions. Keep Room entities out of UI/domain-facing result contracts where the existing architecture avoids them.

Minimum operations:
1. Observe/list active payment methods and financial accounts for the current business.
2. Create a settlement with one or more payment components and allocations.
3. Confirm an eligible pending non-cash payment as OWNER.
4. Read a settlement with its payment components, allocations, and confirmation/posting state.
5. Read paginated or bounded payment history for an authorized OWNER caller.

Do not create a second independent payment-balance calculator. Billing/paid status must be derived from the authoritative existing payment allocation/ledger/order model and must not conflict with the existing order status logic.

### Transaction boundary

Every operation that changes settlement/payment/allocation/posting state must use one Room `withTransaction` boundary. A failed step must roll back the entire business operation. Do not commit payment header, allocation, D7, D8, status transition, or settlement completion in separate transactions.

Use the existing database trigger contract to determine the legal sequence. A cash payment may be confirmed in the same transaction only after its required posting and allocation prerequisites are satisfied. A non-cash payment entered by a cashier must remain PENDING and must not create confirmed-money posting or a PAYMENT_RECEIPT. Owner confirmation must atomically complete the valid posting/allocation/status sequence.

### Idempotency contract

For each client operation, require a stable caller-supplied idempotency key and calculate a deterministic payload hash from canonical business input.

- Same `business_id + idempotency_key` and same payload hash: return the previously committed result; do not insert any new settlement, payment, allocation, D7, or D8 row.
- Same `business_id + idempotency_key` and different payload hash: return a typed conflict; do not mutate any data.
- Concurrent requests with the same key must converge to one committed result.
- A database uniqueness violation is not by itself successful replay. Re-read the committed row and compare payload hash before returning replay.
- Hash input must be canonical, deterministic, versioned, and independent of generated UUIDs/timestamps. Do not include secrets or irrelevant UI-only fields.
- Do not silently reuse an idempotency key across different operation types unless the approved source contract explicitly requires a shared namespace.

### Authorization contract

Follow `docs/M5_FINANCE_PERMISSION_CONTRACT.md` exactly:

- Resolve business/user from the authenticated session; never trust a UI-provided business ID as authority.
- Verify session validity, active user, tenant match, and authorization before reading sensitive data or mutating.
- OWNER-only: Finance-wide history, non-cash confirmation, and any action not explicitly granted to employees by an existing permission.
- EMPLOYEE with `PAYMENT_RECEIVE`: may create a payment; non-cash component must remain PENDING.
- EMPLOYEE with `PAYMENT_REFUND_REQUEST` is not part of this implementation slice; do not implement refund here.
- `REPORT_VIEW` must not be treated as permission to read payment details, ledger, or settlement history.
- Re-check session/permission at the mutation commit boundary using the established lease/verified-session pattern. Permission revoked during an active session must deny the next mutation.
- Fail closed on unknown permission, inactive user, invalid/expired session, tenant mismatch, permission repository/database error, or unrecognized storage state.
- Do not add permission enum values or modify presets.

## 6. Typed result/error behavior

Use the existing sealed-result conventions. Do not return success-shaped empty lists for authorization/database failures.

At minimum distinguish:
- Success / replayed success.
- Validation error (invalid amount, unsupported method/account, invalid allocation total, malformed key/hash).
- Unauthenticated or invalid session.
- Inactive user / tenant mismatch.
- Permission denied / explicit permission revoked.
- Owner-only operation denied to employee.
- Pending payment not eligible for confirmation.
- Payment/settlement not found in authenticated business.
- Idempotency conflict (same key, different payload).
- Invalid lifecycle/trigger constraint rejection.
- Database error.
- Coroutine cancellation (rethrow cancellation; do not convert it into ordinary failure).

Do not leak PIN/hash, authentication material, raw SQL, or sensitive customer/payment data in error messages/logs. Keep actionable technical cause internally for tests/logging without exposing secrets to UI.

## 7. Application-level test requirements

Add focused tests in the existing test style (Room/Robolectric or instrumentation as appropriate). Reuse existing fixtures and database builders rather than building a second test architecture.

### DAO/database contract tests
- DAO insert/read is scoped by business.
- Cross-business references are rejected.
- Legal lifecycle operations pass; illegal lifecycle transitions are rejected by triggers.
- D7/D8 amount, source, direction, and uniqueness mismatches are rejected.
- No DAO method permits ledger update/delete.

### Repository/use case tests
1. Cash payment: complete a valid settlement with exact payment/allocation/posting rows and expected final states.
2. Non-cash intake: payment remains PENDING; no confirmed D7/D8 posting; settlement remains OPEN; no receipt issuance.
3. Owner confirmation: valid pending non-cash payment can be confirmed with required D7/D8/allocation and settlement transitions in one transaction.
4. Employee without `PAYMENT_RECEIVE`: rejected with no database side effect.
5. Employee with `PAYMENT_RECEIVE`: allowed for cash receipt and pending non-cash intake only.
6. Employee cannot confirm non-cash even when `PAYMENT_RECEIVE` is granted.
7. Invalidated session or revoked permission immediately before commit: operation rejected and transaction unchanged.
8. Inactive user, invalid session, unknown permission, tenant mismatch, and database failure: fail closed.
9. Same idempotency key + same payload: original result returned; row counts and ledger counts unchanged.
10. Same idempotency key + different payload: typed conflict; no side effect.
11. Two concurrent calls with same key/payload: exactly one logical transaction and same result for both callers.
12. Injected failure after each meaningful write stage: full rollback; no orphan settlement/payment/allocation/D7/D8 rows and no partial status transition.
13. Allocation boundary: under-allocation, over-allocation, duplicate order allocation, cross-payer approval requirement, deposit/credit provenance and limit violations rejected according to existing decisions/triggers.
14. Multi-component settlement: pending component blocks completion; all confirmed components and allocations must reconcile exactly.
15. Retry after simulated process interruption: committed result is replayed, uncommitted operation leaves no partial records.
16. Stable history query ordering and tenant isolation.

Tests must assert database state and side-effect counts, not merely return types. Include negative tests for every rejection. Do not weaken an existing test to make a new test pass.

## 8. Files and compatibility guardrails

Allowed code changes for this handoff are limited to:
- New payment-related DAO files.
- New payment repository interface/implementation and minimal domain result/input models.
- Minimal `AppDatabase` DAO accessors/imports only.
- Focused new payment DAO/repository tests and test fixtures.
- Necessary dependency injection/provider wiring only if the current project requires it for repository construction.

Do not edit:
- Any existing Entity or its annotations.
- `DomainDDatabaseContract.kt`, DDL files, trigger files, migration code, exported Room schema JSON, or Room schema version.
- Existing business/order/payment status logic unless the source audit proves a concrete integration requirement and the change is separately approved.
- Finance UI, navigation, receipt UI/output, permission enum/presets, Gradle dependencies, appId, namespace, or unrelated modules.

If a required behavior cannot be implemented without modifying one of the prohibited files or changing an approved business rule, stop and report the precise blocker and proposed minimal decision needed. Do not silently expand scope.

## 9. Definition of done

- [ ] All required DAO/repository operations are implemented and wired using existing architecture.
- [ ] No schema/migration/Entity/trigger changes.
- [ ] All application-level tests in section 7 pass.
- [ ] Existing test suite remains green; no regression tests removed or relaxed.
- [ ] Room schema v14 verification remains unchanged and passes.
- [ ] Idempotency replay/conflict and concurrent duplicate tests prove one logical transaction.
- [ ] Atomic rollback tests prove no partial financial records.
- [ ] Permission/session/tenant negative tests prove fail-closed behavior.
- [ ] A source diff confirms changes are limited to approved payment data-layer and test files.
- [ ] CI evidence is available for the exact commit; no claim of physical acceptance is made.

Physical-device acceptance is a separate later gate. This task does not close M5-UI-03 or M5-UI-04.

---

## 10. Prompt siap salin ke Google AI Studio

```text
Anda adalah Senior Android/Kotlin Engineer yang mengimplementasikan satu slice terbatas pada repository ZAMIRA WASH.

TUGAS:
Implementasikan M5-PAY-02: Payment DAO + Payment Repository/Use Case + application-level tests sesuai dokumen docs/M5_PAY_02_IMPLEMENTATION_HANDOFF.md.

KONTEKS PROYEK:
- applicationId: com.sumberbarokah.zamira
- namespace: com.nizamkhadijah.laundrymanagement
- Room schema aktif: v14
- Kerjakan pada branch main sesuai workflow repository.
- Domain D Entity, schema, composite FK, indexes, partial indexes, dan trigger sudah tersedia.
- Finance UI masih placeholder; jangan mengerjakan UI pada task ini.
- Permission contract normatif: docs/M5_FINANCE_PERMISSION_CONTRACT.md.
- Audit temuan: docs/M5_PAY_01_PAYMENT_AUDIT.md.

LANGKAH WAJIB:
1. Baca seluruh dokumen handoff ini, permission contract, audit payment, DECISION_REGISTER, keputusan/bisnis Domain D DEC-068–081, AppDatabase, seluruh Entity pembayaran terkait, seluruh canonical Domain D trigger, dan DomainDMigration11To12Test.
2. Periksa kondisi aktual main. Jangan mengasumsikan nama/struktur file tanpa membaca source.
3. Buat DAO minimal untuk settlement, payment, allocation D4/D5/D6, D7/D8, serta pembacaan payment method dan financial account. Tambahkan accessor minimum ke AppDatabase.
4. Implementasikan repository/use case dengan satu Room withTransaction boundary untuk setiap operasi mutasi. Ikuti urutan lifecycle yang benar-benar dituntut trigger.
5. Implementasikan idempotency replay: key+hash sama mengembalikan hasil awal; key sama+hash berbeda typed conflict; concurrent duplicate hanya menghasilkan satu transaksi logis.
6. Tegakkan session, active user, tenant, PAYMENT_RECEIVE, dan owner-only confirmation pada repository/use case. Gunakan verified session lease pattern yang sudah ada. Jangan percaya businessId dari UI.
7. Payment non-tunai yang dicatat pegawai harus tetap PENDING dan tidak membuat posting penerimaan final. Konfirmasi hanya oleh OWNER pada baseline ini.
8. Tambahkan seluruh test DAO/repository yang ditetapkan di section 7 dokumen ini, termasuk failure injection, rollback, concurrency, retry, tenant, permission, allocation, D7/D8, dan lifecycle.
9. Jalankan test/build yang relevan dan laporkan hasil aktual dengan commit/CI evidence. Jangan mengklaim test yang tidak dijalankan.

LARANGAN KERAS:
- Jangan ubah Entity, schema JSON, Room version, migration, DDL, trigger, index, atau DomainDDatabaseContract.
- Jangan menambah tabel/kolom/permission code/role baru.
- Jangan mengerjakan FinanceScreen, ViewModel UI, navigation, receipt UI/PDF/WhatsApp/Bluetooth, refund, expense, supplier payment D20, transfer, cash count, atau server sync.
- Jangan mengubah appId, namespace, business rules, keputusan DEC-068–081, atau test lama agar lebih longgar.
- Jangan melakukan refactor unrelated atau menghapus file.
- Jangan menonaktifkan trigger, mengganti constraint, atau menulis langsung ke ledger dengan cara yang melewati kontrak database.
- Jika aturan bisnis atau urutan trigger tidak cukup jelas, STOP dan jelaskan blocker; jangan mengarang.

BATAS FILE:
Ubah hanya file DAO payment baru, repository/use case payment baru, model input/result minimum, accessor AppDatabase yang diperlukan, wiring minimum yang memang wajib, dan test payment baru. Tidak boleh mengubah file di luar batas tersebut tanpa meminta persetujuan terlebih dahulu.

OUTPUT:
Implementasi yang dapat dikompilasi, test baru dan lama lulus, diff terbatas, Room schema tetap v14, serta ringkasan file berubah + bukti test/build/CI yang benar-benar terjadi. Jangan menyatakan M5 selesai atau uji fisik lulus.
```
