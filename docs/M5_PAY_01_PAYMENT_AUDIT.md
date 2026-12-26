# M5-PAY-01 — Audit Payment, Settlement, Allocation, dan Financial Posting

**Tanggal audit:** 17 Desember 2026  
**Branch:** `main`  
**Commit acuan:** `cd569c5f0aa2c4940570c78a1988c3ca493f9a50`  
**Metode:** pemeriksaan statis source tree dan test source; tidak menjalankan CI atau mengubah source code.  
**Batas otorisasi:** dokumen saja yang boleh diedit.

## 1. Putusan ringkas

**Status M5-PAY-01: AUDIT SELESAI — IMPLEMENTASI OPERASIONAL BELUM SIAP.**

Fondasi schema Domain D sudah tersedia pada Room v12 dan tetap menjadi bagian Room v14. Entity, composite foreign key tenant-scoped, unique index, partial index, trigger validasi/lifecycle, serta test migrasi/constraint tersedia. Dengan bukti ini, **tidak ada dasar untuk membuat schema pembayaran baru sebelum DAO/repository dan kontrak operasional diaudit lebih lanjut**.

Namun jalur pembayaran belum terhubung ke aplikasi: tidak ditemukan Payment/Finance DAO maupun repository/use case. `AppDatabase` tidak mengekspos DAO keuangan. `FinanceScreen` masih menampilkan placeholder tanpa data DB. Jadi keberadaan tabel dan trigger tidak sama dengan fitur pembayaran yang dapat dipakai pengguna.

## 2. Inventaris source yang diverifikasi

### Entity Domain D yang relevan

- `FinancialAccountEntity` — `financial_accounts`
- `PaymentMethodEntity` — `payment_methods`
- `PaymentSettlementEntity` — `payment_settlements`
- `PaymentEntity` — `payments`
- `PaymentOrderAllocationEntity` — `payment_order_allocations`
- `PaymentDepositAllocationEntity` — `payment_deposit_allocations`
- `PaymentCreditAllocationEntity` — `payment_credit_allocations`
- `FinancialTransactionEntity` — `financial_transactions`
- `AccountTransactionEntity` — `account_transactions`
- `ExpensePaymentAllocationEntity` — `expense_payment_allocations`

Domain D juga menyediakan entity untuk expense, refund, receivable, deposit, customer credit, transfer, owner funding, adjustment, dan cash count.

### Schema dan migration

- `AppDatabase` memakai Room schema version **14**.
- Domain D dibuat pada migration **v11→v12** melalui `DomainDDatabaseContract` dan `DomainDTableDdl`.
- Migration berikutnya v12→v13 dan v13→v14 tetap menginstal canonical partial indexes dan constraint triggers.
- `AppDatabase` mendaftarkan entity Domain D pada `@Database`, tetapi tidak menyediakan DAO keuangan.
- Pengguna telah mengonfirmasi APK/schema v14 terpasang dan aman pada perangkat. Konfirmasi pemasangan bukan bukti bahwa alur pembayaran runtime telah berfungsi.

## 3. Temuan positif — lapisan database

| Area | Temuan | Status |
|---|---|---|
| Settlement header | `payment_settlements` tersedia; unique settlement number dan idempotency key per business; FK tenant-scoped untuk business dan aktor | PASS — struktur |
| Payment component | `payments` wajib memiliki settlement, payment method, financial account, received actor; payer customer opsional dan snapshot payer disediakan | PASS — struktur |
| Nilai uang | nominal menggunakan INTEGER/Long; trigger insert memeriksa nilai positif, kembalian non-negatif, dan `net_received_amount = received_amount - change_amount` | PASS — constraint insert |
| Idempotency database | unique index untuk `(business_id, idempotency_key)` pada payment dan settlement | PASS — uniqueness; replay semantics belum ada |
| Tenant isolation | composite FK menggunakan `business_id` bersama ID pada relasi utama | PASS — struktur yang diperiksa |
| Payment status | trigger mencegah insert langsung sebagai terminal/confirmed; transisi status dikontrol | PASS — trigger |
| Posting | payment CONFIRMED mensyaratkan satu financial transaction D7 dan satu account transaction D8 yang cocok | PASS — trigger |
| Allocation order | D4 memeriksa batas alokasi terhadap nilai bersih payment dan collectible order; approval lintas payer/debtor diperiksa | PASS — trigger |
| Deposit/credit allocation | D5/D6 mengikat allocation pada transaksi TOP_UP yang tepat; update/delete provenance ditolak | PASS — trigger |
| Ledger | D7 financial transaction dan D8 account transaction memiliki perlindungan append-only/immutability | PASS — trigger |
| Settlement completion | D3A tidak dapat selesai jika komponen masih PENDING, pembayaran terkonfirmasi belum teralokasi/approved, atau tidak ada penerimaan/posting yang valid | PASS — trigger |

Referensi source utama:
- `PaymentEntity.kt`
- `PaymentSettlementEntity.kt`
- `PaymentOrderAllocationEntity.kt`
- `PaymentDepositAllocationEntity.kt`
- `PaymentCreditAllocationEntity.kt`
- `DomainDDatabaseContract.kt`
- `DomainDTableDdl.kt`
- `DomainDCanonicalTriggersPart1.kt`
- `DomainDCanonicalTriggersPart2.kt`
- `DomainDValidationTriggers.kt`
- `AppDatabase.kt`

## 4. Temuan test source

File `DomainDMigration11To12Test.kt` mencakup:
- validasi keberadaan 25 tabel Domain D setelah migrasi;
- migrasi gagal dengan bersih jika migration hilang, preflight foreign-key gagal, terjadi table collision, atau injected failure;
- rollback migrasi mempertahankan database pada v11;
- penolakan nilai uang/atribut invalid;
- payment PENDING yang valid;
- konfirmasi payment tanpa D7+D8 ditolak;
- supplier payment source D20 ditolak selama dependency F6 belum tersedia;
- ketidakcocokan nominal D7 terhadap net received payment ditolak;
- urutan SQL valid D7 + D8 + D4 → payment CONFIRMED → settlement COMPLETED;
- UPDATE/DELETE pada account ledger dan financial transaction ditolak;
- penghapusan payment method yang sedang direferensikan ditolak oleh FK RESTRICT.

**Batas bukti:** test tersebut menguji migration dan database contract melalui SQL langsung. Test ini tidak membuktikan DAO/repository transaction API, retry replay semantics, UI, atau workflow pengguna. Tidak ditemukan test source Payment DAO/repository/use case karena layer tersebut belum ditemukan.

## 5. GAP / blocker implementasi

| ID | Severity | Temuan | Dampak |
|---|---|---|---|
| PAY-GAP-01 | BLOCKER | Tidak ditemukan file Payment/Finance DAO. | Aplikasi belum memiliki akses terstruktur untuk membaca/menulis pembayaran melalui Room DAO. |
| PAY-GAP-02 | BLOCKER | Tidak ditemukan Payment/Finance repository atau use case. | Tidak ada orchestration transaksi aplikasi untuk membuat settlement, payment, posting D7/D8, alokasi D4–D6, dan completion secara atomik. |
| PAY-GAP-03 | BLOCKER | `AppDatabase` tidak mengekspos getter DAO untuk Entity Domain D. | Entity terdaftar, tetapi tidak tersedia API DAO yang dapat dipakai ViewModel/repository. |
| PAY-GAP-04 | BLOCKER | `FinanceScreen` masih memakai nilai placeholder dan EmptyState; tidak terhubung ke ViewModel/repository keuangan. | Pengguna belum dapat mencatat pembayaran, melihat status tagihan, riwayat, atau ringkasan kas nyata. |
| PAY-GAP-05 | HIGH | Tidak ditemukan test DAO/repository/use case untuk pembayaran. | Atomicity, rollback lintas posting/alokasi, concurrency, dan idempotent retry belum terbukti pada application layer. |
| PAY-GAP-06 | HIGH | Unique idempotency key hanya menjamin penolakan duplikat di database; belum ada implementasi replay result untuk key+payload sama dan conflict untuk key+payload berbeda. | Retry jaringan/UI berisiko menghasilkan error yang tidak dipulihkan secara ramah atau alur yang tidak deterministik. |
| PAY-GAP-07 | HIGH | Belum ada bukti integrasi UI nota/payment receipt dengan settlement/payment record. | Payment receipt dan histori pembayaran belum dapat dinyatakan selesai hanya dari keberadaan entity receipt/template terpisah. |

## 6. Hal yang tidak boleh disimpulkan

1. Jangan menyatakan M5-A atau M5 secara operasional selesai hanya karena Entity, schema, dan trigger tersedia.
2. Jangan membuat tabel/kolom/migration pembayaran baru sekarang; schema Domain D yang dibutuhkan sudah ada pada baseline yang diperiksa.
3. Jangan menganggap test migrasi SQL sebagai bukti repository transaction atomicity atau end-to-end.
4. Jangan mengubah aturan bisnis DEC-068–081 atau keputusan Domain D melalui implementasi diam-diam.
5. D20 supplier payment tetap reserved/blocked sampai dependency F6 tersedia, sesuai roadmap dan guard D7.

## 7. Rekomendasi urutan tindak lanjut

1. Pertahankan schema Domain D v12–v14; jangan menambah schema sebelum gap yang konkret dibuktikan.
2. Pada tahap implementasi yang mendapat otorisasi kode, lengkapi DAO dan repository/use case pembayaran dengan satu boundary transaksi Room yang mencakup posting D7/D8, allocation, status payment, dan settlement.
3. Tetapkan perilaku idempotency: key sama + payload hash sama mengembalikan hasil transaksi awal; key sama + payload hash berbeda harus ditolak sebagai conflict.
4. Tambahkan automated tests untuk rollback parsial, duplicate submit/concurrency, multi-order allocation, third-party payer approval, non-cash manual confirmation, refund/reversal, dan tenant isolation melalui repository.
5. Baru setelah API data/use case stabil, lakukan M5-UI-03 untuk payment, billing status, receipt, history, dan Finance access.
6. M5-UI-04 wajib diuji pada perangkat fisik: cash/change, transfer/QRIS manual confirmation, partial/full payment, double tap/retry, force close, offline, dan nota.

## 8. Batas audit

Audit ini bersifat source inspection pada commit acuan. Tidak ada file aplikasi yang diubah, tidak ada schema/migration/test yang diubah, tidak ada CI yang dijalankan, dan tidak ada klaim uji fisik baru.

## 9. Pembaruan Implementasi M5 (26 Desember 2026)

Seluruh gap kode Domain D telah diimplementasikan tanpa mengubah schema Room v17, `applicationId`, `namespace`, atau menambah `PermissionCode` di luar `M5_FINANCE_PERMISSION_CONTRACT.md`:

- **Non-tunai PENDING, konfirmasi/penolakan OWNER, dan reversal:** Diimplementasikan melalui `PaymentRepositoryImpl` dan `PaymentReversalCoordinator` dengan transaksi atomik Room. Pembuatan pembayaran non-tunai PENDING wajib memakai alokasi kosong (`PaymentAllocationsInput()`); alokasi ditetapkan saat konfirmasi OWNER.
- **Perbaikan konsistensi yang ditemukan oleh Robolectric tests:**
  1. `PaymentRepositoryImpl.openSettlementForBalancePaymentSync()` menormalisasi `payload_hash` ke SHA-256 hex 64 karakter huruf kecil agar lolos trigger D3A saat pembayaran order via deposit/kredit.
  2. `PaymentRepositoryImpl.getOrderPaymentSummary()` kini menyertakan jumlah pembayaran deposit/kredit pada `netPaidAmount` dan `activeReservedAmount` sehingga konsisten dengan `PaymentPostingCoordinator`.
  3. `OrderExtendedPaymentViewModel.submitNonCashPending()` mengirim alokasi kosong sesuai kontrak PENDING.
- **D20 `supplier_payments`:** Tetap ditunda sampai domain F6 tersedia.
