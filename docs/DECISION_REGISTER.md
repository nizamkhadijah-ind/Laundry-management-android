# DOC-013 — Decision Register

**Status:** RECOVERED / INITIAL REGISTER. APPROVED-USER dibedakan dari baseline konsolidasi dan rekomendasi.

## Status
APPROVED-USER = persetujuan eksplisit pengguna; APPROVED-BASELINE = termuat sebagai baseline dokumen, tetapi bukti persetujuan eksplisit perlu dirujuk; PROPOSED = rekomendasi; OPEN = belum diputuskan; DEFERRED = sengaja ditunda; SUPERSEDED = diganti dan histori dipertahankan.

## Produk
| ID | Keputusan | Status |
|---|---|---|
| DEC-001 | Produk utama aplikasi manajemen laundry Android | APPROVED-BASELINE |
| DEC-002 | Operasional utama offline-first | APPROVED-BASELINE |
| DEC-003 | Pengembangan bertahap dan uji perangkat fisik | APPROVED-USER |
| DEC-004 | Ekspansi kafe/restoran hanya visi jangka panjang; arsitektur boleh extensible, tidak dibangun sekarang | APPROVED-USER |
| DEC-005 | Brand Zamira Wash terpisah dari identitas usaha pengguna | APPROVED-BASELINE |
| DEC-006 | Dashboard hanya data nyata atau empty state | APPROVED-BASELINE |
| DEC-007 | Navigasi: Beranda, Pesanan, Pelanggan, Keuangan, Lainnya | APPROVED-BASELINE |

## Pelanggan dan layanan
| ID | Keputusan | Status |
|---|---|---|
| DEC-010 | Nomor member otomatis menjadi identitas pelanggan MVP | SUPERSEDED by DEC-139 (12 Desember 2026) |
| DEC-011 | QR/member digital ditunda | APPROVED-USER |
| DEC-012 | CRM sederhana terintegrasi: preferensi, catatan khusus, follow-up | APPROVED-USER |
| DEC-013 | Preferensi tidak diterapkan otomatis tanpa konfirmasi staf | APPROVED-BASELINE |
| DEC-014 | Nama/telepon bukan unique; telepon nullable; no auto-merge | APPROVED-BASELINE |
| DEC-015 | Customer bertransaksi diarsipkan, bukan dihapus | APPROVED-BASELINE |
| DEC-016 | Layanan awal kiloan/satuan; satu order multi-item | APPROVED-BASELINE |
| DEC-017 | Berat aktual dipisah dari berat tagihan | APPROVED-BASELINE |
| DEC-018 | Snapshot harga/layanan untuk histori | APPROVED-BASELINE |

## Order, production, finance
| ID | Keputusan | Status |
|---|---|---|
| DEC-020 | Nomor order tampilan terpisah dari UUID; unik dan tidak reuse | APPROVED-BASELINE |
| DEC-021 | Revisi order setelah tersimpan menyimpan alasan dan histori | APPROVED-BASELINE |
| DEC-022 | Retry/double tap tidak membuat order/kredit ganda | APPROVED-BASELINE |
| DEC-023 | Workflow order lama memakai snapshot | APPROVED-BASELINE |
| DEC-024 | QC fail memiliki temuan/rework tercatat | APPROVED-BASELINE |
| DEC-025 | Partial handover dapat dikonfigurasi | APPROVED-BASELINE |
| DEC-026 | Poin setelah full handover, satu kali per order | APPROVED-BASELINE |
| DEC-027 | Order status dan payment status terpisah | APPROVED-BASELINE |
| DEC-028 | Beberapa pembayaran/metode untuk satu order | APPROVED-BASELINE |
| DEC-029 | Deposit/credit usage bukan cash receipt baru | APPROVED-BASELINE |
| DEC-030 | Refund/reversal tidak menghapus transaksi asal | APPROVED-BASELINE |

## Receipt dan komunikasi
| ID | Keputusan | Status |
|---|---|---|
| DEC-040 | Nota digital, WhatsApp, PDF dan printer Bluetooth kompatibel | APPROVED-USER |
| DEC-041 | Owner mengatur identitas/logo/susunan/catatan/elemen nota | APPROVED-BASELINE |
| DEC-042 | Nota historis mempertahankan template snapshot | APPROVED-BASELINE |
| DEC-043 | WhatsApp MVP manual; pesan ditinjau staf; opened bukan sent | APPROVED-BASELINE |

## Arsitektur dan database
| ID | Keputusan | Status |
|---|---|---|
| DEC-050 | Android Room/SQLite terpisah dari database pusat; tidak ada FK lintas DB | APPROVED-BASELINE |
| DEC-051 | UUID v4 PK teknis | APPROVED-BASELINE |
| DEC-052 | Tenant/business isolation wajib | APPROVED-BASELINE |
| DEC-053 | Uang INTEGER rupiah, berat gram, volume ml, persentase basis points | APPROVED-BASELINE |
| DEC-054 | Waktu lokal UTC Unix milliseconds; jangan campur ISO TEXT tanpa keputusan/migration | APPROVED-BASELINE |
| DEC-055 | Ledger append-only; saldo adalah proyeksi | APPROVED-BASELINE |
| DEC-056 | Snapshot untuk master yang dapat berubah | APPROVED-BASELINE |
| DEC-057 | Migration eksplisit non-destruktif | APPROVED-BASELINE |
| DEC-058 | PostgreSQL pusat masih kandidat | OPEN |
| DEC-059 | Baseline inventaris database aktif: 178 identitas fisik (146 LOCAL+32 SERVER), 177 nama berbeda; `app_update_records` tetap kandidat dan tidak dihitung. Identitas, ownership, serta klasifikasi telah direkonsiliasi; definisi kolom, tipe, nullability, PK/FK, composite FK, UNIQUE/CHECK, index, referential action, dan migration tetap memerlukan verifikasi teknis per domain. | APPROVED-BASELINE — baseline diperbarui melalui DEC-085 |

## Security dan program mitra
| ID | Keputusan | Status |
|---|---|---|
| DEC-060 | PIN pribadi enam digit; PIN mentah tidak disimpan | APPROVED-BASELINE |
| DEC-061 | PBKDF2 digunakan implementasi baseline; parameter perlu audit | APPROVED-BASELINE |
| DEC-062 | Backoff, auto/manual lock, switch user, approval aksi sensitif, audit | APPROVED-BASELINE |
| DEC-063 | Subscriber umum terpisah dari mitra parfum | APPROVED-BASELINE |
| DEC-064 | Kredit mitra per lot 12 bulan dan FEFO | APPROVED-BASELINE |
| DEC-065 | Satu kredit per order baru yang berhasil disimpan; idempotent | APPROVED-BASELINE |
| DEC-066 | Kredit habis mengunci pembuatan order baru saja; data tidak dihapus | APPROVED-BASELINE |
| DEC-067 | Refund kredit melalui alasan, approval pusat, ledger reversal | APPROVED-BASELINE |

## Keuangan MVP — keputusan eksplisit pengguna

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-068 | Metode pembayaran dapat dikonfigurasi; pembayaran satu/gabungan metode, bertahap/sekaligus, satu/banyak pesanan, satu/banyak pelanggan, dan pihak ketiga masuk MVP. Payer harus dibedakan dari pemilik tagihan. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-069 | Kelebihan pembayaran dapat dikembalikan atau disimpan sebagai saldo titipan; deposit sukarela dan saldo titipan berbeda, tidak kedaluwarsa otomatis, dapat dipakai untuk pesanan berikutnya; transfer antar pelanggan memerlukan persetujuan owner dan proses atomik. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-070 | Pengelolaan piutang masuk MVP: pembayaran sebagian/lunas, batas kredit per pelanggan, jatuh tempo, pengingat, write-off oleh owner dengan alasan, dan pencatatan pembayaran kembali. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-071 | Manajemen beberapa akun kas/rekening, metode pembayaran, pengeluaran, transfer antar-akun, setoran/penarikan, refund, dan koreksi keuangan dengan alasan serta audit masuk MVP. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-077 | Kas kecil masuk MVP: memiliki saldo dan riwayat sendiri; dana ditambahkan dari kas utama/rekening; setiap pengeluaran dicatat; saldo dihitung dari ledger; pemeriksaan fisik dan selisih wajib disertai alasan serta audit; pengisian ulang adalah transfer internal. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-078 | Transaksi modal/pemilik masuk MVP: setoran modal awal/tambahan, penarikan pribadi (prive), pengembalian modal, pinjaman pemilik kepada usaha, dan pembayaran kembali pinjaman. Modal bukan pendapatan, prive bukan biaya operasional, pinjaman adalah kewajiban, dan pembayaran kembali mengurangi kewajiban; semua dicatat dengan bukti dan audit. | APPROVED-USER | Rancang Aplikasi Laundry (7), 7 Des 2026 |
| DEC-079 | Struktur settlement: `payment_settlements` menjadi header satu proses; `payments` adalah komponen penerimaan uang nyata dan wajib memiliki `settlement_id`. Payer terdaftar direferensikan opsional melalui `payer_customer_id`, sementara `payer_name`/`payer_type` dipertahankan sebagai snapshot. Pemilik order/debitur tetap dibedakan dari payer. Alokasi pembayaran order, deposit, dan kredit tetap memakai tabel terpisah D4–D6; satu settlement dapat mengelompokkan beberapa metode, order, dan pihak pelanggan sesuai validasi serta approval cross-customer. | APPROVED-USER | Keputusan desain Domain D, 10 Des 2026; ERD/DD/Business Rules |
| DEC-080 | Transfer deposit dan customer credit menggunakan header transfer masing-masing; pasangan ledger OUT/IN ditautkan melalui `deposit_transfer_id` dan `credit_transfer_id`. Transfer harus satu usaha, disetujui sesuai kewenangan, atomik/idempotent, tidak membuat saldo negatif, dan koreksi dilakukan dengan reversal, bukan menghapus histori. | APPROVED-USER | Keputusan desain Domain D, 10 Des 2026; ERD/DD/Business Rules |
| DEC-081 | Koreksi saldo rekening menggunakan sumber eksplisit `account_adjustments` dengan alasan, pemohon, persetujuan owner sebelum POSTED, dan audit. Satu adjustment POSTED menghasilkan tepat satu `financial_transactions` melalui `account_adjustment_id` serta satu posting rekening terkait. `financial_transactions` wajib memiliki tepat satu dari tujuh FK sumber eksplisit: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`. | APPROVED-USER | Keputusan desain Domain D, 10 Des 2026; ERD/DD/Physical Specification/Business Rules |
| DEC-082 | `customers.credit_limit_amount` menggunakan INTEGER Rupiah: `0` = tanpa fasilitas kredit, nilai positif = batas kredit, `NULL` = tanpa batas; default `0`. Perubahan limit wajib diaudit dengan nilai sebelum/sesudah, aktor, waktu, dan alasan. Pelampauan ditolak secara default; pengecualian memerlukan persetujuan owner yang tercatat dan validasi atomik. | APPROVED-USER | Keputusan desain Domain D, 10 Des 2026; ERD/DD/Physical Specification/Business Rules |
| DEC-083 | Kas kecil memakai akun `financial_accounts` bertipe `PETTY_CASH`; top-up menggunakan `account_transfers`; pengeluaran memakai `expenses`/`expense_payment_allocations`; setiap pemeriksaan fisik disimpan pada D23 `cash_counts`; selisih yang disetujui owner memakai `account_adjustments` dengan klasifikasi sebab, audit, serta reversal. | APPROVED-USER / SPECIFICATION-RESOLVED | R-FIN-07, 10 Des 2026 |
| DEC-084 | Lima transaksi modal/pemilik dicatat melalui D22 `owner_funding_transactions`: CAPITAL_CONTRIBUTION, CAPITAL_RETURN, OWNER_DRAWING, OWNER_LOAN_RECEIVED, OWNER_LOAN_REPAYMENT. Hanya POSTED menghasilkan satu `financial_transactions` melalui FK ketujuh `owner_funding_transaction_id` dan satu posting `account_transactions`; ekuitas/kewajiban dipisahkan dari pendapatan/biaya. | APPROVED-USER / SPECIFICATION-RESOLVED | R-FIN-07, 10 Des 2026 |


| DEC-085 | `business_security_settings` disahkan sebagai identitas fisik A11 Domain A, database LOCAL, klasifikasi MVP Inti. Nama tabel dan implementasi Room v4 dipertahankan; A8–A10 tetap legacy pointer untuk G1–G3 dan tidak boleh dipakai ulang. Baseline berubah menjadi 178 identitas fisik (146 LOCAL + 32 SERVER), 177 nama berbeda. Keputusan ini hanya menetapkan identitas/ownership dan tidak menyatakan kolom, constraint, relasi, atau migration telah TECH-VERIFIED. | APPROVED-USER | Persetujuan pengguna 10 Des 2026; audit Data Dictionary dan Room v4 |

## Open/deferred decisions

Catatan DEC-059/DEC-085: baseline aktif 178 identitas fisik (146 LOCAL + 32 SERVER), 177 nama berbeda, setelah lima entitas tambahan Domain D disetujui (D3A, D8A, D19A, D22, dan D23). Riwayat konflik 171/172 tetap tersedia pada [Audit Konflik Inventaris 171/172](arsip-chat-lama/AUDIT_KONFLIK_INVENTARIS_171_172.md), tetapi angka historis tidak boleh dipakai sebagai baseline aktif. Ownership DEC-OPEN-13–15 sudah disahkan. Keputusan konseptual Domain D DEC-079–084 sudah ditetapkan; verifikasi teknis kolom, relasi, constraints, DDL, migration, dan perilaku transaksi tetap terbuka.
| ID | Topik | Status |
|---|---|---|
| DEC-OPEN-01 | Default preset workflow produksi | RESOLVED — DEC-092 APPROVED-USER, 2026-12-10 |
| DEC-OPEN-02 | Paket, harga langganan, fitur dan batas | OPEN |
| DEC-OPEN-03 | Rasio pembelian parfum/kredit/poin dan batas ekonomi | OPEN |
| DEC-OPEN-04 | FIFO vs weighted average | OPEN |
| DEC-OPEN-05 | Konversi satuan inventory | OPEN |
| DEC-OPEN-06 | Backend, hosting, database pusat final | DEFERRED |
| DEC-OPEN-07 | Endpoint/payload/version API final | DEFERRED |
| DEC-OPEN-08 | Enkripsi DB lokal dan backup | RESOLVED — DEC-164; database aktif tetap memakai proteksi penyimpanan privat Android, sedangkan arsip backup dienkripsi dengan password pengguna. |
| DEC-OPEN-09 | Retensi backup otomatis | RESOLVED — DEC-165; retensi PII/data operasional di luar backup tetap OPEN dan tidak boleh dianggap selesai. |
| DEC-OPEN-10 | Biaya penyimpanan barang terbengkalai | OPEN |
| DEC-OPEN-11 | Default partial handover | RESOLVED — DEC-093 APPROVED-USER, 2026-12-10 |
| DEC-OPEN-12 | Pemisahan tabel alokasi pembayaran order, deposit, dan customer credit | RESOLVED — gunakan `payment_order_allocations`, `payment_deposit_allocations`, dan `payment_credit_allocations` secara terpisah; tidak memakai tabel generik polimorfik. Verifikasi constraint/DDL tetap OPEN. |
| DEC-OPEN-13 | Tiga tabel pengaturan ditetapkan Domain G (LOCAL), satu tabel fisik per nama | APPROVED-USER — 2026-12-10 |
| DEC-OPEN-14 | `central_approval_request_queue`→H LOCAL; `supplier_payments` hanya D LOCAL; `inventory_batch_allocations`→F LOCAL | APPROVED-USER — 2026-12-10 |
| DEC-OPEN-15 | H=8 LOCAL+30 SERVER; cache/queue pengumuman→H; `partner_program_rules` cache+source dan `central_partner_rewards` server→E; server acknowledgement=`announcement_acknowledgements` | APPROVED-USER — 2026-12-10 |
| DEC-OPEN-16 | Scope MVP loyalty pelanggan dan mitra: promosi tabel/rule, formula earning, eligibility, expiry, redemption, offline behavior, dan urutan milestone. | DEFERRED — lihat DEC-147; poin tetap merupakan kapabilitas produk yang direncanakan, tetapi bukan janji pada rilis MVP awal. Domain C hanya menyimpan fakta full handover untuk rekonsiliasi Domain E berikutnya. |
| DEC-OPEN-17 | Pemberian poin atas penukaran kredit mitra menjadi parfum: batas ekonomi, basis poin, eligibility, anti-double-counting, pembatalan/reversal, dan approval pusat. | DEFERRED — ditutup untuk rilis MVP awal oleh DEC-148; detail wajib diputuskan sebelum milestone loyalty Domain E. |
| DEC-OPEN-18 | Semantik B10.payment_status setelah refund/reversal Domain D. | CLOSED — ditetapkan oleh DEC-149; status mencerminkan pembayaran efektif bersih dan dihitung ulang atomik oleh Domain D. |
| DEC-OPEN-19 | Komposisi dan urutan preset workflow Simple dan Detailed, termasuk stage required/optional. | DEFERRED — DEC-153 menetapkan M4/initial MVP hanya menyediakan Medium; Simple/Detailed bukan blocker M4 dan tidak boleh ditampilkan/seed sampai milestone workflow lanjutan. |
| DEC-OPEN-20 | Kebijakan snapshot workflow untuk order yang sudah ada sebelum upgrade M4 v9→v10. | CLOSED — DEC-154: v9→v10 ditolak atomik bila masih ada B10 order selain HANDED_OVER/CANCELLED. Tidak ada snapshot historis yang direkayasa; selesaikan order aktif pada versi lama sebelum upgrade.

Keputusan baru wajib memiliki ID, tanggal, sumber percakapan/commit, opsi, alasan, dampak dokumen/schema/kode. Keputusan yang diganti tidak dihapus; tandai SUPERSEDED.

## Keputusan ownership database — 2026-12-10

Pengguna menginstruksikan agar rekonsiliasi dilanjutkan mengikuti rekomendasi teknis. Instruksi ini menjadi persetujuan atas tiga keputusan berikut:

- **DEC-OPEN-13 (disahkan):** Domain G menjadi pemilik tunggal `business_settings`, `business_setting_versions`, dan `document_number_sequences` di LOCAL. Definisi A8–A10 adalah duplikasi historis; bandingkan kolomnya lalu pensiunkan sebagai definisi kanonis.
- **DEC-OPEN-14 (disahkan):** `central_approval_request_queue` dimiliki H LOCAL; `supplier_payments` hanya D LOCAL; `inventory_batch_allocations` dimiliki F LOCAL.
- **DEC-OPEN-15 (disahkan):** H memakai 8 LOCAL+30 SERVER. Cache pengumuman dan antrean acknowledgement berada di H LOCAL. E memuat `partner_program_rules` LOCAL cache, `partner_program_rules` SERVER authoritative, dan `central_partner_rewards` SERVER; total E=26 LOCAL+2 SERVER. Nama server acknowledgement kanonis `announcement_acknowledgements`.

Keputusan menetapkan domain owner/lokasi database, bukan mengesahkan definisi fisik. ID lama H34/H38 perlu direlokasi menjadi E27/E28; H-L07/H-L08 perlu dipulihkan. **Snapshot historis saat keputusan ini dicatat:** 177 identitas fisik (145 LOCAL+32 SERVER), 176 nama berbeda. Baseline aktif diperbarui melalui DEC-085 menjadi 178 identitas (146 LOCAL+32 SERVER), 177 nama berbeda. Domain D berjumlah 26 LOCAL (25 MVP Inti + 1 MVP Lanjutan). `app_update_records` tidak dihitung karena belum disetujui sebagai tabel fisik. Tidak ada FK lintas database.

## DEC-075 — Field kanonis tabel pengaturan Domain G

| ID | Keputusan | Status |
|---|---|---|
| DEC-075 | Untuk satu tabel fisik per nama di Domain G, gunakan definisi G1–G3: G1 `value_type=STRING/NUMBER/BOOLEAN/JSON`; G2 `setting_value_snapshot`, `changed_by_user_id`, `change_reason`; G3 `next_number`, `padding_length`, `reset_policy` dan document_type ORDER/RECEIPT/PAYMENT/EXPENSE/OTHER. A8–A10 menjadi legacy alias, bukan tabel fisik. | APPROVED-USER — 2026-12-10, pengguna mendelegasikan pilihan teknis sesuai rekomendasi |


## Konfigurasi aplikasi — 2026-12-10

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-076 | Application ID saat ini pada konfigurasi Android diterima pengguna sebagai nilai yang benar; perubahan dari nilai sebelumnya telah disetujui dan tidak boleh dianggap sebagai konflik baseline. Nilai repository saat pencatatan: com.sumberbarokah.zamira. | APPROVED-USER | Konfirmasi pengguna, 10 Des 2026; app/build.gradle.kts |


## DEC-086 — Relasi target tugas operasional

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-086 | Tabel `tasks` tidak menggunakan referensi polimorfik `target_type` + `target_id`. Gunakan `task_scope` (GENERAL, ORDER, ORDER_ITEM, PRODUCTION_STAGE, INCIDENT) dan FK nullable eksplisit `order_id`, `order_item_id`, `order_item_production_stage_id`, atau `incident_id`. CHECK memastikan tepat satu target sesuai scope; GENERAL tidak memiliki target. Setiap target memakai composite FK tenant-aware `(business_id, kolom_FK_target_yang_terisi)` sesuai tabel referensinya. Tabel target `orders`, `order_items`, `order_item_production_stages`, dan `incidents` harus menyediakan UNIQUE `(business_id, id)` sebagai candidate key untuk FK tersebut; key yang belum tercantum pada `order_items` dan `incidents` ditambahkan pada Data Dictionary. Target PRODUCTION_STAGE menunjuk snapshot `order_item_production_stages`, sedangkan target INCIDENT dapat ditelusuri ke order/item melalui `incidents`. `task_type` tetap kategori pekerjaan dan berbeda dari `task_scope`. | APPROVED-BASELINE — keputusan teknis untuk menutup CG-05-01, 10 Des 2026 | Rekonsiliasi ERD Bagian 6.3 ↔ Data Dictionary C5; persetujuan pengguna untuk menyelesaikan CG-05-01 |

## DEC-087 — Relasi snapshot tahap produksi dan histori event

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-087 | `order_item_production_stages` menyimpan `workflow_id` dan `production_stage_id` sebagai composite FK tenant-aware `(business_id, workflow_id, production_stage_id)` ke master `production_stages`; C2 menyediakan candidate key `UNIQUE (business_id, workflow_id, id)` agar tahap harus berasal dari workflow yang sama, serta `UNIQUE (business_id, id)` untuk relasi tenant-aware lain. Snapshot tetap menyimpan kode/nama/urutan/aturan yang berlaku saat order dibuat sehingga tidak bergantung pada perubahan master berikutnya. `production_stage_events` wajib menyimpan `order_item_production_stage_id` sebagai composite FK tenant-aware ke `order_item_production_stages(business_id, id)`; event tidak memiliki FK langsung ke master `production_stages`. Kardinalitas: satu snapshot tahap memiliki nol atau banyak event; setiap event wajib berasal dari tepat satu snapshot. `order_id` dan `order_item_id` pada C4 dipertahankan untuk saat ini; konsistensi pasangan keduanya tetap menjadi ruang lingkup CG-05-03. Referensi histori/snapshot tidak dihapus secara cascading. | APPROVED-USER — disetujui untuk penyelesaian CG-05-02, 10 Des 2026 | Persetujuan pengguna setelah rekomendasi desain CG-05-02; rekonsiliasi ERD 5.3 ↔ Data Dictionary C2–C4 |

| DEC-088 | `order_items` menyediakan candidate key `UNIQUE (business_id, order_id, id)`. Setiap tabel anak yang menyimpan `order_id` dan `order_item_id` — C3 `order_item_production_stages`, C4 `production_stage_events`, C7 `quality_checks`, C10 `order_item_storage`, C12 `order_handover_items`, C13 `incidents`, dan C15 `rework_jobs` — wajib memakai composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`. Kedua kolom dipertahankan; constraint ini mengikat tenant, order, dan item sekaligus. Pada C13 `order_item_id` tetap nullable: jika terisi, pasangan wajib cocok; jika NULL, insiden berlaku pada seluruh order. Composite FK menjadi enforcement pasangan; FK terpisah yang redundan tidak boleh dianggap pengganti. | APPROVED-USER — disetujui pengguna, 10 Des 2026 | Persetujuan pengguna untuk menyelesaikan CG-05-03; rekonsiliasi ERD 5.3 ↔ Data Dictionary B11/C3/C4/C7/C10/C12/C13/C15 |

## DEC-089 — Relasi kanonis komunikasi promosi dan communication log

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-089 | G13 `communication_logs.promotion_communication_id` dipertahankan sebagai satu-satunya FK kanonis nullable menuju E26 `promotion_communications`. Kolom E26 `communication_log_id` dihapus dari kontrak Data Dictionary agar tidak ada dua FK nullable yang saling menunjuk dan membentuk sumber relasi ganda/siklus. Kardinalitas: satu E26 dapat memiliki nol atau banyak G13; setiap G13 dapat tidak terkait promosi atau menunjuk tepat satu E26. Log operasional tetap sah tanpa komunikasi promosi. | APPROVED-USER — disetujui pengguna, 10 Des 2026 | Persetujuan pengguna untuk rekomendasi penyelesaian CG-05-04; rekonsiliasi ERD 5.5/5.8 ↔ Data Dictionary E26/G13 | |


## DEC-090 — Cakupan M1-02: pengelolaan pegawai dan forced PIN change

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-090 | M1-02 mencakup akun OWNER/EMPLOYEE, UI pengelolaan pegawai dasar, dan alur forced PIN change. Akun pegawai bersifat opsional dan tidak wajib dibuat saat onboarding usaha. Forced PIN change wajib menjadi gerbang sebelum akun yang ditandai harus mengganti PIN dapat mengakses alur aplikasi yang dilindungi. UI login umum tidak otomatis termasuk M1-02; permission granular tetap berada pada M1-03; autentikasi server dan multi-perangkat tetap di luar cakupan lokal M1. | APPROVED-USER — 10 Desember 2026 | Persetujuan pengguna atas rekomendasi penyelarasan scope; temuan audit Langkah 5 / R-ROADMAP-01 |


## DEC-091 — Penutupan temuan dan dependency M1-02 (Tahap 4)

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-091 | (1) OWNER hanya dapat mengedit `display_name` dan `phone` pegawai; field tenant/ID/role/PIN/status/timestamp tidak dapat diubah melalui edit. (2) Reset PIN OWNER menghasilkan PIN sementara acak kriptografis; database hanya menyimpan hash+salt; `must_change_pin=1`; PIN ditampilkan sekali kepada OWNER; sesi aktif pegawai dicabut atomik bersama reset. (3) `user_sessions` dan `registered_devices` adalah dependency teknis minimum M1-02, tetapi UI login umum tetap M1-04. (4) `audit_logs` menjadi dependency minimum M1-02 untuk event create/edit/deactivate/reset PIN; pencatatan wajib atomik dengan mutasi dan tidak boleh memuat PIN/hash/salt/token; seluruh sistem audit M1-05 tidak dipindahkan. (5) Database wajib membatasi `users.role` ke OWNER/EMPLOYEE, `users.status` ke ACTIVE/INACTIVE, dan `users.must_change_pin` ke 0/1; mekanisme Room/SQLite/migration dipilih setelah TECH-VERIFY. (6) Schema export Room v5 harus direkonsiliasi terhadap artifact CI dan snapshot Git; tidak boleh membuat snapshot asumsi atau mengubah versi/migration tanpa bukti. | APPROVED-USER — disetujui pengguna, 10 Desember 2026; rincian batas dan tindak lanjut DOC-022 | Persetujuan pengguna atas rekomendasi Tahap 4 setelah audit DOC-021 |

## DEC-092 — Default workflow produksi MVP

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-092 | Preset default produksi adalah **Medium** dengan urutan awal Diterima → Penyortiran → Pencucian → Pengeringan → Finishing → QC → Siap diambil → Diserahkan. Owner dapat mengaktifkan/menonaktifkan tahap yang tersedia sesuai kebutuhan usaha. MVP tidak menyediakan editor bebas untuk membuat/mengurutkan workflow dari nol. Order yang sudah dibuat tetap memakai snapshot workflow/stage yang berlaku saat order dibuat; perubahan preset hanya memengaruhi order baru. | APPROVED-USER — 2026-12-10 | Persetujuan eksplisit pengguna atas rekomendasi Tahap 3 |

## DEC-093 — Default partial handover MVP

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-093 | Partial handover **nonaktif secara default**. Owner dapat mengaktifkannya melalui pengaturan usaha. Jika nonaktif, penyerahan hanya dapat diselesaikan ketika seluruh item/kuantitas order siap diserahkan sesuai aturan. Jika aktif, penyerahan sebagian diperbolehkan dengan alokasi item/kuantitas yang eksplisit; jumlah kumulatif yang diserahkan tidak boleh melebihi jumlah order dan status order/penyerahan harus tetap konsisten. | APPROVED-USER — 2026-12-10 | Persetujuan eksplisit pengguna atas rekomendasi Tahap 3 |


## DEC-094–096 — Keputusan fisik Domain B (10 Desember 2026)

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-094 | B1 customers menyimpan `normalized_name` dan `normalized_phone` sebagai kolom persist. Nilai wajib dipelihara secara konsisten setiap name/phone berubah; algoritma normalisasi rinci harus ditetapkan sebelum implementasi. Kolom normalisasi bukan unique key dan tidak mengizinkan auto-merge. | APPROVED-USER | Persetujuan eksplisit pengguna, 10 Des 2026 |
| DEC-095 | B8 service_variants menerapkan UNIQUE `(business_id, service_id, variant_code)`; variant_code unik per layanan dalam satu usaha. | APPROVED-USER | Persetujuan eksplisit pengguna, 10 Des 2026 |
| DEC-096 | B9 service_additional_fees memisahkan `amount` (INTEGER Rupiah untuk FIXED/PER_UNIT) dan `percentage_basis_points` (INTEGER basis points untuk PERCENTAGE); constraint wajib memastikan pasangan kolom sesuai calculation_type. Basis kalkulasi, rounding, dan batas persentase tetap perlu dirinci. | APPROVED-USER | Persetujuan eksplisit pengguna, 10 Des 2026 |


## DEC-097–106 — Penyelesaian audit teknis Domain B (10 Desember 2026)

Status seluruh keputusan: **APPROVED-USER (delegated technical recommendation)** — pengguna meminta audit diselesaikan mengikuti rekomendasi teknis. Keputusan mengikat spesifikasi, tetapi tidak membuktikan implementasi.

| ID | Keputusan ringkas | Status |
|---|---|---|
| DEC-097 | Normalisasi pelanggan: NFKC, trim/whitespace collapse, locale-independent lowercase/case-fold; tanda baca/diakritik dipertahankan. Phone: digit Unicode→ASCII, hapus pemisah, pertahankan +; tidak menebak kode negara. Simpan atomik dengan source field. | APPROVED-USER — delegated |
| DEC-098 | B10 lifecycle RECEIVED/IN_PROGRESS/READY_FOR_HANDOVER/PARTIALLY_HANDED_OVER/HANDED_OVER/CANCELLED; partial status hanya jika DEC-093 aktif; payment status terpisah dan derived. Unit MVP KG/PCS/PAIR/ITEM; KG gram, unit lain hitungan; service_id wajib, variant_id nullable. | APPROVED-USER — delegated |
| DEC-099 | Formula B8/B9 memakai integer/basis points; basis fee SERVICE_ITEM dan ORDER ditetapkan; fee tidak compounding; rounding half-up per baris. Persentase non-negatif tanpa cap global 100%. | APPROVED-USER — delegated |
| DEC-100 | B12 menyimpan fee template reference nullable dan snapshot kode/nama/jenis/nilai/basis; order_item nullable dengan composite FK; PRICE_CORRECTION memakai ADD/DEDUCT eksplisit. | APPROVED-USER — delegated |
| DEC-101 | B10 wajib payload_hash SHA-256 canonical payload; key sama+hash sama dedupe, key sama+hash berbeda conflict. Create order/header/item/nomor G3 atomik; minimal satu item. | APPROVED-USER — delegated |
| DEC-102 | Follow-up PENDING→COMPLETED/CANCELLED; completed/cancel timestamps konsisten; consent append-only, current state berdasarkan (created_at,id), marketing consent terpisah. | APPROVED-USER — delegated |
| DEC-103 | B15 membawa order_id dan allocation_unit_code_snapshot; composite FK mengikat work group dan order item ke order yang sama; alokasi KG memakai actual_weight_grams; alokasi kumulatif atomik. | APPROVED-USER — delegated |
| DEC-104 | Semua FK tenant-aware; RESTRICT untuk histori/transaksi; arsip/nonaktif untuk master; FK SQLite wajib aktif setiap koneksi. | APPROVED-USER — delegated |
| DEC-105 | Index awal untuk pencarian pelanggan, daftar/pelanggan order, dan FK nyata; prefix search MVP; tanpa FTS5 spekulatif. | APPROVED-USER — delegated |
| DEC-106 | Revision append-only dan atomik dengan perubahan order; pembayaran/ledger tidak ditimpa; pembatalan/refund melalui transaksi koreksi domain terkait. | APPROVED-USER — delegated |


## DEC-107–115 — Finalisasi teknis fisik Domain A–H (11 Desember 2026)

Status: **APPROVED-USER (delegated technical recommendation)** untuk keputusan yang merupakan penyelesaian constraint/kontrak teknis; keputusan ini tidak mengubah scope bisnis dan tidak membuktikan implementasi.

| ID | Keputusan | Status |
|---|---|---|
| DEC-107 | Domain C: candidate key C3 UNIQUE(business_id,order_id,order_item_id,id), C7 UNIQUE(business_id,order_id,order_item_id,id), C11 UNIQUE(business_id,order_id,id). C15 wajib tepat satu sumber pemicu (incident atau quality_check) dengan composite FK yang membuktikan business/order/item yang sama. C4 event menunjuk C3 snapshot; C12 menunjuk C11 handover dalam order yang sama. | APPROVED-USER — delegated technical |
| DEC-108 | Domain D: source mapping D16/D19 ditetapkan per transaction_type; TOP_UP memakai source_payment_id IN, PAYMENT memakai source_order_id OUT, TRANSFER memakai deposit_transfer_id/credit_transfer_id dan membuat pasangan OUT/IN, REVERSAL memakai reference_transaction_id dengan amount sama dan direction kebalikan, ADJUSTMENT tanpa source FK dengan reason+owner approval. Partial UNIQUE reference_transaction_id membatasi satu full reversal per sumber; deposit/credit dan tenant harus sama. D17/D19A header + tepat dua ledger entry TRANSFER atomik. D5.deposit_transaction_id/D6.credit_transaction_id masing-masing menunjuk D16/D19 TOP_UP secara unik; payment_id/source_payment_id dan allocated_amount/amount harus sama; top-up dapat dibagi ke akun berbeda, tetapi tidak diulang pada akun sama; seluruh alokasi dibuat atomik; D16/D19 tidak membuat D7/D8; TOP_UP hanya mereferensikan D3 yang sudah diposting; PAYMENT mengurangi saldo; refund kas nyata tetap melalui D12. | APPROVED-USER — delegated technical |
| DEC-109 | Domain E: reward redemption hanya mendebit poin saat FULFILLED, bukan APPROVED; debit dan lot allocation atomik. Pending/rejected/cancelled sebelum fulfillment tidak debit; pembatalan setelah debit wajib reversal. Earning hanya setelah full handover. | APPROVED-USER — delegated technical |
| DEC-110 | Domain F: F3 movement ledger memiliki per-item monotonic movement_sequence; F13 menyimpan snapshot_movement_sequence sebagai cutoff stok opname. Sampai DEC-OPEN-04/05 ditutup, tidak ada costing method FIFO/weighted-average dan tidak ada unit conversion implisit; hanya base unit yang boleh digunakan. | APPROVED-USER — delegated technical |
| DEC-111 | Domain G: G3 sequence monotonic; nomor committed tidak pernah dipakai ulang, gap diperbolehkan, alokasi nomor dan dokumen satu transaksi, dan nomor tidak ditampilkan sebelum commit. G6 melarang document_type OTHER sampai sumber FK/whitelist eksplisit tersedia. | APPROVED-USER — delegated technical |
| DEC-112 | Domain G: G14 storage_path adalah relative path app-private. File import disalin dan checksum diverifikasi sebelum metadata aktif; SAF URI hanya sumber import, bukan jaminan file permanen. Kegagalan copy/checksum membatalkan metadata; orphan dibersihkan melalui reconciliation. | APPROVED-USER — delegated technical |
| DEC-113 | Domain H LOCAL: H-L04 outbox+payload_hash idempotent; H-L05 cursor maju atomik setelah page commit; H-L06 konflik immutable dan bukan LWW; H-L07 cache announcement versioned+signed; H-L08 ACK unik per announcement/version/user dan ACK resmi hanya setelah server confirm. | APPROVED-USER — delegated technical |
| DEC-114 | Domain H SERVER: H34 announcement wajib version/hash/signature/key metadata dan immutable version; H35 target menggunakan typed FK bukan polymorphic reference; H36 menggunakan partial unique untuk ACK user-specific dan business-level. H22 invoice item snapshot/quantity/tax/discount fields masih OPEN. Engine, RLS/service authorization, API, auth, key lifecycle tetap menunggu DEC-058/OPEN-06/07; server DDL deferred. | APPROVED-USER — delegated technical, server DDL deferred |
| DEC-115 | Global schema freeze hanya boleh diberikan setelah TECH-VERIFY pada slice implementasi: DDL/Room schema, migration, FK/UNIQUE/CHECK/index, tenant-negative, atomicity/idempotency/concurrency, append-only/snapshot, CI, dan uji perangkat. APK build success tidak memenuhi gate database. | APPROVED-USER — delegated technical |

## DEC-116–122 — Implementasi database lokal A/B/C/D/G (11 Desember 2026)

Status: **APPROVED-USER — delegated technical recommendation**. Keputusan ini menetapkan bentuk schema/migration lokal, bukan menyatakan implementasi Room telah lulus.

| ID | Keputusan | Status |
|---|---|---|
| DEC-116 | Keputusan awal menetapkan Room schema bertahap v5→v6 A, v6→v7 B, v7→v8 C, v8→v9 D, v9→v10 G; A6/A7 dibuat baru dan schema export 5.json harus otoritatif. Klausul rebuild A1–A5/A11 digantikan DEC-124; pemisahan G1/G2 dan G3 menjadi migration 9→10 serta 10→11 ditetapkan DEC-125. | APPROVED-USER — delegated; physical rebuild clause SUPERSEDED by DEC-124; G migration scope initially refined by DEC-125; version order superseded by DEC-127 |
| DEC-117 | D20 menunggu F6; G18 menunggu F19; G19 menunggu F22; G13 promotion_communication_id tetap NULL sampai E26. D7 supplier_payment_id reserved dan source posting diblokir sampai D20/F6 tersedia. Tidak boleh membuat placeholder parent. | APPROVED-USER — delegated |
| DEC-118 | D21 account_transfers wajib memiliki idempotency_key NOT NULL + UNIQUE(business_id,idempotency_key) agar retry tidak membuat dua transfer. | APPROVED-USER — delegated |
| DEC-119 | G22 backup_files ditambah attachment_id nullable + composite FK ke G14. Baris ATTACHMENT wajib mengisi attachment_id; kategori lain NULL. Backup FULL wajib mencakup semua attachment ACTIVE dan gagal bila ada attachment MISSING. | APPROVED-USER — delegated |
| DEC-120 | D22 owner funding membatasi CAPITAL_RETURN terhadap net CAPITAL_CONTRIBUTION dan OWNER_LOAN_REPAYMENT terhadap net OWNER_LOAN_RECEIVED per owner/business. Hanya transaksi POSTED yang dihitung; posting dan validasi satu transaksi atomik. | APPROVED-USER — delegated |
| DEC-121 | A7 SKIPPED wajib completed_at sebagai waktu skip; NOT_STARTED/IN_PROGRESS tidak boleh memiliki completed_at. | APPROVED-USER — delegated |
| DEC-122 | G3 sequence tidak bergantung pada SQLite RETURNING sebelum minimum SQLite Android dibuktikan. Gunakan write-locked transaction, increment next_number, baca nomor yang dialokasikan, dan insert dokumen dalam transaksi yang sama. | APPROVED-USER — delegated |


## DEC-124 — Strategi enforcement CHECK pada Room v6

| ID | Keputusan | Status |
|---|---|---|
| DEC-124 | Room Entity/schema export adalah otoritas struktur tabel. Karena Entity A1–A5/A11 tidak mendeklarasikan table-level CHECK, jangan rebuild tabel hanya untuk menambahkan CHECK. Terapkan enum/boolean/status-timestamp invariant menggunakan trigger SQLite BEFORE INSERT dan BEFORE UPDATE dengan RAISE(ABORT), melalui installer SQL kanonis yang sama pada fresh install dan migration. PK/FK/NOT NULL/DEFAULT/UNIQUE tetap native Room. Fresh-v6 dan migrated-v6 wajib parity pada Room structure, index, FK, trigger SQL, identity hash, dan perilaku positif/negatif. Installer tidak boleh menganggap CREATE TRIGGER IF NOT EXISTS sebagai verifikasi definisi trigger. | APPROVED-USER — delegated technical recommendation, 2026-12-11 |


## DEC-125 — Kontrak setting M1-07 dan pemisahan migration M1-08

| ID | Keputusan | Status |
|---|---|---|
| DEC-125 | M1-07 hanya membuat G1 `business_settings` dan G2 `business_setting_versions` pada Room migration 9→10. M1-08 membuat G3 `document_number_sequences` terpisah pada migration 10→11. G4/G5 dan G6–G25 mengikuti milestone pemiliknya, bukan migration M1-07. Setting key aktif M1-07 hanya `business.operating_hours` (JSON, default unconfigured). Hanya OWNER aktif tenant dapat mengubah. Nilai canonical yang sama adalah no-op. Perubahan efektif mengubah G1 + append G2 + A6 audit atomik. G2 tidak dapat di-update/delete; akhir masa versi dihitung dari effective_from versi berikutnya, bukan menyimpan effective_until. Jam operasional hanya informasi pada M1-07, tidak memblokir order atau mengirim reminder. | APPROVED-USER — delegated technical recommendation, 2026-12-11; detail DOC-044 | 

DEC-125 tetap mengunci scope bisnis M1-07 (G1/G2) dan M1-08 (G3), tetapi nomor migration 9→10/10→11 yang tertulis pada keputusan ini telah SUPERSEDED oleh DEC-127. Scope G1/G2 dan G3 tidak berubah; urutan baru v7→v8 G3 dan v11→v12 G1/G2. DEC-125 tidak mengotorisasi implementasi sebelum prerequisite acceptance lulus.


## DEC-126 — Scope dan kontrak fisik migration Domain B

| ID | Keputusan | Status |
|---|---|---|
| DEC-126 | Room migration v6→v7 membuat B1–B4 dan B6–B13 saja. B5 customer_consents, B14 order_work_groups, dan B15 order_work_group_items adalah MVP Lanjutan, tetap tercatat pada inventaris tetapi tidak dibuat sebagai placeholder dan belum diberi nomor migration. B10–B13 disertakan pada schema release v7 bersama tabel M2 secara sengaja agar tidak menggeser urutan migration C/D/G yang telah dikontrak; fitur M3 tetap staged dan order creation menunggu M1-08/G3 PASS. Kontrak fisik normatif ada di DOC-045 DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md. B2 created_by_user_id wajib untuk catatan baru. Seluruh relasi lintas tenant memakai composite FK; child order_item_id mengikat business_id+order_id+item; invariants, indeks, append-only, idempotency, dan acceptance mengikuti DOC-045. | APPROVED-USER — delegated technical recommendation, 2026-12-11; scope resolution and physical contract |


## DEC-127 — Re-sequencing Room migrations to unblock M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-127 | Karena repository saat ini berada pada Room v7 dan belum memiliki migration v7→v8 atau setelahnya, urutan migration diubah sebelum implementasi: v7→v8 hanya G3 (M1-08); v8→v9 hanya E11–E15 (slice kredit mitra minimum yang diwajibkan aturan satu order satu kredit); v9→v10 Domain C (M4); v10→v11 Domain D (M5); v11→v12 G1/G2 (M1-07). Ini menggantikan hanya nomor/urutan migration pada DEC-116/DEC-125 dan DOC-038; ownership, definisi tabel, dan business scope tidak berubah. C/D/G1/G2 tidak lagi menjadi prasyarat M3. Riwayat v1–v7 tidak boleh diubah. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |

## DEC-128 — Semantik counter dan format nomor G3

| ID | Keputusan | Status |
|---|---|---|
| DEC-128 | G3.next_number berarti kandidat nomor berikutnya yang belum dialokasikan dan dimulai dari 1. Dalam transaksi yang sama, insert-or-ignore sequence row, lakukan UPDATE increment sebagai write pertama, lalu baca next_number−1 sebagai nomor yang dialokasikan. Sumber dokumen harus diinsert dalam transaksi yang sama; tidak menggunakan SQLite RETURNING. ORDER default: prefix ORD, padding_length 6, reset_policy MONTHLY. period_key: NEVER="", YEARLY=YYYY, MONTHLY=YYYY-MM; format tampil ORDER: ORD-YYYYMM-000001, ORD-YYYY-000001, atau ORD-000001. Period dihitung menggunakan businesses.business_timezone. Konfigurasi format dibekukan setelah nomor pertama committed. G3 OTHER tetap disabled sampai source whitelist disetujui. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |

## DEC-129 — Semantik kuantitas dan berat item M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-129 | Pada M3, satu B11 KG mewakili satu batch timbang: quantity=1, actual_weight_grams wajib positif saat order disimpan, billable_weight_grams wajib positif hasil kalkulasi snapshot. Beberapa batch terpisah dibuat sebagai baris item terpisah. PCS/PAIR/ITEM memakai quantity bilangan bulat positif dan kedua kolom berat NULL. Input KG menerima maksimal tiga digit desimal (presisi 1 gram), dikonversi exact tanpa Float/Double; input lebih presisi ditolak, bukan dibulatkan diam-diam. Billable weight menerapkan minimum weight lalu rounding mode B8; NEAREST tie dibulatkan ke atas. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |

## DEC-130 — Kredit mitra sebagai bagian atomik pembuatan order M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-130 | Aturan BUSINESS_RULES §9 wajib ditegakkan saat M3 create: mode mitra parfum aktif mengonsumsi tepat satu kredit dari E13 secara FEFO dan mencatat E14 USE + E15 allocation; lot, ledger, allocation, G3, B10–B12 dan A6 audit satu transaksi Room atomik. Mode langganan unlimited tidak mengonsumsi kredit. Mode entitlement yang tidak dapat diverifikasi harus fail-closed. Untuk menghindari menunggu seluruh Domain E, hanya E11–E15 dibuat pada migration v8→v9; E1–E10/E16–E28 tetap di luar scope. Retry idempotent tidak boleh mengonsumsi kredit kedua kali. Offline boleh memakai rule cache E12 terakhir yang tersinkron dan masih berada dalam effective interval; lot lokal harus belum kedaluwarsa. Tidak ditetapkan TTL cache arbitrer: revokasi pusat yang belum tersinkron tidak dapat diketahui saat offline dan harus diterapkan setelah sinkronisasi. Tidak ada network call di dalam transaksi. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |


## DEC-131 — Idempotensi revisi pesanan menggunakan UUID B13

| ID | Keputusan | Status |
|---|---|---|
| DEC-131 | B13 tidak menambah kolom idempotency_key. Setiap operasi revisi membuat UUIDv4 revision_id sekali sebelum transaksi dan mempertahankan ID yang sama untuk seluruh retry. Jika B13.id sudah ada dan snapshot before/after, revision_type, reason, actor dan approval sama, kembalikan revision yang sudah ada tanpa mengubah order lagi. Jika ID sama dengan payload berbeda, konflik. Pemeriksaan ID dilakukan sebelum mengalokasikan revision_number. Current order mutation, B13 append-only row dan A6 audit tetap satu transaksi. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |


## DEC-132 — H2 license cache sebagai prerequisite entitlement M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-132 | H2 `license_cache` LOCAL dipromosikan dari MVP Lanjutan menjadi MVP Inti terbatas sebagai prerequisite M3, karena M3 wajib membedakan entitlement order unlimited dan partner-credit serta tetap aman saat offline. H2 dibuat bersama E11–E15 pada migration v8→v9. `feature_entitlements_snapshot` schema v1 wajib memuat `order_create.enabled` dan `order_create.mode` = UNLIMITED/PARTNER_CREDIT; nilai hilang/unknown/disabled menolak order. License cache harus ACTIVE, signature valid, business/version cocok, dan last_validated_at tersedia. Offline validity = minimum dari valid_until (bila ada) dan last_validated_at + 30 hari; tanpa validasi sukses atau melewati window, order baru diblokir tetapi data/backup/export tetap dapat diakses. Signature MVP memakai ECDSA P-256/SHA-256; `signature_payload` menyimpan Base64 DER signature atas canonical versioned claims, `signing_key_id` mengidentifikasi public key pinned yang disediakan aplikasi. Key rotation memerlukan app release dengan overlap key; dynamic keyset/server deployment tetap di luar scope M3. H2 server authority tetap pada H24/H17; tidak ada FK lintas database. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |


## DEC-133 — Satu lot FEFO untuk satu kredit pesanan

| ID | Keputusan | Status |
|---|---|---|
| DEC-133 | E13 menyimpan `credits_granted` dan `credits_remaining` sebagai INTEGER unit kredit utuh. Karena satu order M3 mengonsumsi tepat satu kredit utuh, alokasi M3 memilih tepat satu lot eligible pertama menurut FEFO (expires_at ASC, granted_at ASC, id ASC), mengurangi lot itu satu unit, mencatat tepat satu E14 USE dan satu E15 allocation. Tidak membagi satu kredit ke beberapa lot. Jika tidak ada satu lot eligible dengan credits_remaining >= 1, order ditolak tanpa mengonsumsi nomor G3. Multi-lot allocation hanya boleh diperkenalkan melalui keputusan versi baru jika unit kredit pecahan kelak disetujui. Approval queue offline pada BUSINESS_RULES §9.8 berlaku untuk permintaan reversal/adjustment atau operasi yang memang memerlukan persetujuan pusat; bukan untuk order create offline yang memenuhi DEC-130/132. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |


## DEC-134 — Klasifikasi terbatas E11–E15 sebagai fondasi order M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-134 | Lima tabel LOCAL E11–E15 (perfume_partner_profiles, partner_program_rules cache, partner_credit_lots, partner_credit_transactions, partner_credit_usage_allocations) dipromosikan dari MVP Lanjutan menjadi MVP Inti terbatas khusus mode PARTNER_CREDIT pada M3. Alasannya: DEC-130 mewajibkan tepat satu kredit dikonsumsi pada setiap order partner yang berhasil disimpan; tanpa slice ini M3 tidak memenuhi aturan bisnis untuk mitra. Scope hanya entitlement/profile minimal, cache aturan CREDIT, lot kredit, ledger USE, dan alokasi satu kredit/order. E1–E10, E16–E26 LOCAL, E27/E28 SERVER, loyalty pelanggan, poin/reward, penukaran kredit, promosi, dan program mitra penuh tetap MVP Lanjutan. Tidak ada perubahan ownership/database boundary atau FK lintas database. | APPROVED-USER — delegated technical recommendation, 2026-12-12 |


## DEC-135 — G3 overflow sentinel and database-enforced lifecycle/configuration invariants

| ID | Keputusan | Status |
|---|---|---|
| DEC-135 | G3 `next_number` menggunakan signed 64-bit INTEGER. `Long.MAX_VALUE` boleh tersimpan sebagai sentinel exhausted tetapi tidak pernah dialokasikan; allocator hanya UPDATE ketika nilai lama lebih kecil dari sentinel dan mengalokasikan nilai setelah increment dikurangi satu. Nomor maksimum yang dapat diterbitkan adalah `Long.MAX_VALUE-1`. Validasi database wajib menegakkan allowlist, prefix ASCII uppercase alphanumeric 1–10, padding 1–12, period_key sesuai reset_policy (termasuk bulan 01–12), timestamp INTEGER non-negatif, identity immutable, next_number strictly monotonic, larangan DELETE/reset, serta freeze konfigurasi prefix/padding/reset lintas seluruh periode setelah satu alokasi committed. Untuk ORDER, NULL dan ORD ekuivalen. Trigger installer yang sama digunakan pada fresh DB dan migration v7→v8; Room schema tetap otoritas struktur tabel/native keys. | APPROVED-USER — persetujuan eksplisit pengguna, 2026-12-12 |

## DEC-137 — Penguncian spesifikasi fisik G3 M1-08 untuk implementasi

| ID | Keputusan | Status |
|---|---|---|
| DEC-137 | Spesifikasi fisik G3 `document_number_sequences` pada M1-08 Component A dikunci sebagai baseline implementasi berdasarkan DEC-075/101/111/122/127/128/135/136 dan sinkronisasi dokumen 12 Desember 2026. Kontrak terkunci mencakup sembilan kolom kanonis; PK/FK/index; hanya `next_number DEFAULT 1` sebagai SQL default; ORDER semantic defaults yang dikirim eksplisit allocator; allowlist dan OTHER disabled; validasi prefix/padding/reset/period/time; timezone bisnis fail-closed di allocator; Long.MAX_VALUE exhausted sentinel; konfigurasi freeze lintas periode termasuk konsistensi seluruh row unused pada alokasi pertama; immutable identity/no-delete; allocator dalam caller-owned transaction; trigger parity fresh/migration; migration v7→v8 G3-only; dan batas Component A terpisah dari M3 Component B. Perubahan kontrak, kolom, key, default, trigger invariant, allocator semantics, atau migration scope setelah penguncian hanya boleh dilakukan melalui keputusan baru yang secara eksplisit menyatakan bagian DEC-137 yang diganti; konflik implementasi wajib menghentikan pekerjaan pada bagian terkait dan dikembalikan untuk keputusan, bukan diselesaikan dengan perubahan diam-diam. Penguncian ini hanya berlaku untuk spesifikasi G3/M1-08 Component A; tidak mengunci seluruh schema aplikasi dan tidak menyatakan implementasi/acceptance telah lulus. | APPROVED-USER — penguncian eksplisit pengguna, 2026-12-12 |

## DEC-136 — Pemisahan komponen M1-08 dan urutan retry M3

| ID | Keputusan | Status |
|---|---|---|
| DEC-136 | M1-08 Component A hanya mencakup G3 Entity/DAO, shared trigger installer, allocator primitive dalam caller-owned transaction, migration v7→v8 G3-only, schema export v8, dan automated G3 tests. Component B adalah integrasi transaksi order M3 dan tetap terpisah: validasi actor/session/tenant/permission, idempotency key+canonical hash, H2 entitlement, conditional E11–E15, G3 allocation, B10–B12, dan A6 audit. Untuk request order, setelah actor/session/tenant/permission valid, lookup idempotency dilakukan sebelum entitlement expiry dan credit availability. Key sama+hash sama mengembalikan order lama hanya jika actor masih berhak mengaksesnya; key sama+hash berbeda konflik; hanya request baru menjalankan entitlement/credit check. | APPROVED-USER — persetujuan eksplisit pengguna, 2026-12-12 |

## DEC-138 — Penundaan CUS-001: perubahan aturan nomor member pelanggan

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-138 | Usulan penundaan CUS-001 yang menyatakan nomor member otomatis tetap berlaku | SUPERSEDED by DEC-139; tidak lagi menjadi keputusan aktif. | Percakapan proyek Zamira Wash, 12 Desember 2026 |

## DEC-139 — Nomor member ditetapkan manual oleh Owner

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-139 | Seluruh alokasi/pembuatan nomor member pelanggan secara otomatis dibatalkan dan dilarang. Pelanggan boleh dibuat oleh staf tanpa nomor member; `customer_number` bersifat nullable dan NULL berarti pelanggan belum diberi nomor. Hanya OWNER aktif pada business/tenant yang berwenang menetapkan nomor member dan mengubah/mengganti nomor yang telah ada; staf/employee hanya dapat melihat nomor dan tidak boleh menetapkan atau mengubahnya. Nomor yang ditetapkan Owner harus unik dalam business scope; validasi duplikasi dan penyimpanan harus atomik serta tenant-scoped. Penetapan/perubahan wajib mencatat actor, waktu, nilai lama/nilai baru, dan alasan melalui mekanisme audit yang tersedia; perubahan tidak boleh mengubah identitas customer atau histori order. Tidak boleh ada allocator, prefix, counter, generator, fallback, atau auto-fill nomor member. DEC-139 menggantikan DEC-010 dan membatalkan ketentuan nomor otomatis di dokumen produk/fungsional/fisik. Implementasi schema dan data memerlukan audit dampak serta migration Room khusus yang direncanakan secara terpisah; DEC-139 tidak memasukkan perubahan customer ke migration G3 v7→v8 dan tidak menetapkan nomor migration baru. Urutan G3 v7→v8, H2+E11–E15 v8→v9, C v9→v10, D v10→v11, dan G1/G2 v11→v12 tetap tidak berubah. | APPROVED-USER — persetujuan eksplisit pengguna, 2026-12-12 | Percakapan proyek Zamira Wash, 12 Desember 2026 |

## DEC-140–145 — Finalisasi kontrak H2 dan E11–E15 untuk prasyarat M3 (13 Desember 2026)

Status: **APPROVED-USER — delegated technical recommendation**. Keputusan ini mencatat pilihan teknis yang telah dikunci dalam audit dokumen. Keputusan menetapkan kontrak normatif untuk rekonsiliasi dokumen dan implementasi berikutnya; keputusan ini **tidak** menyatakan DDL, migration, API pusat, kode Room, atau acceptance test telah selesai/lulus.

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-140 | H2 license_cache melengkapi DEC-132 dengan canonicalization **RFC 8785 JSON Canonicalization Scheme (JCS)**. Server dan Android wajib memverifikasi byte canonical yang identik dari claims versioned; parsing JSON harus strict dan menolak malformed/ambiguous input. signature_payload adalah Base64 DER ECDSA P-256/SHA-256 atas canonical claims dan signature tidak menjadi bagian dari claims yang ditandatangani. Claims harus mengikat sekurang-kurangnya schema/version, business identity, central license identity, license status, package, issue/validity timestamps, last_validated_at, serta entitlement snapshot. Nilai last_validated_at pada row lokal harus sama persis dengan claim bertanda tangan. signing_key_id harus menunjuk pinned public key yang dikenal; unknown key, signature/payload invalid, identity mismatch, version rollback, missing/unknown/disabled order_create.enabled/mode, atau mismatch timestamp menolak entitlement (fail-closed). Versi lebih rendah ditolak. Versi sama hanya boleh memperbarui waktu validasi bila identity dan isi entitlement tidak berubah; perubahan entitlement memerlukan versi baru. Offline window tetap minimum valid_until (bila ada) dan last_validated_at + 30 hari. Batas validasi waktu lokal/clock rollback merupakan residual risk perangkat dan harus didokumentasikan; jangan mengklaim jam perangkat sebagai trusted time atau menambahkan mekanisme anti-tamper semu. Key rotation M3 tetap melalui app release dengan overlap key; dynamic keyset di luar scope. Dampak: Domain H, Data Dictionary, M3 physical/migration/business/test docs. | APPROVED-USER — delegated technical recommendation | Audit H2, 13 Desember 2026; melengkapi DEC-132 |
| DEC-141 | E11 perfume_partner_profiles mempertahankan field kanonis yang ada: id, business_id, partner_code, partner_status, joined_at, activated_at, terminated_at, created_at, updated_at. id UUIDv4 TEXT; candidate/unique keys (business_id,id) dan (business_id,partner_code); maksimal satu profil ACTIVE per business melalui partial UNIQUE (business_id) WHERE partner_status='ACTIVE'. Business FK memakai RESTRICT; tidak ada FK lintas database. business_id dan partner_code immutable. Transisi status yang diizinkan: PENDING→ACTIVE/TERMINATED; ACTIVE→SUSPENDED/TERMINATED; SUSPENDED→ACTIVE/TERMINATED; TERMINATED terminal. Rejoin membuat profil baru, bukan menghidupkan profil TERMINATED. Aktivasi ACTIVE hanya berasal dari server sync yang terautentikasi/tervalidasi; UI lokal tidak boleh mengaktifkan profil. Dampak: Domain E, Data Dictionary, ERD, trigger/constraint, dan test status transition/tenant isolation. | APPROVED-USER — delegated technical recommendation | Audit E11, 13 Desember 2026 |
| DEC-142 | E12 partner_program_rules mempertahankan field kanonis yang ada. rule_version harus positif; effective_until, bila terisi, harus lebih besar dari effective_from; rule_config wajib JSON valid dan divalidasi menurut schema rule_type. M3 hanya memakai rule_type=CREDIT; POINT/EXCHANGE/REWARD tidak aktif pada M3. Untuk central_rule_id yang sama, versi tidak boleh memiliki effective interval yang overlap. Versi lebih rendah tidak boleh menimpa versi lebih tinggi. Pada waktu order harus ada tepat satu aturan CREDIT yang tersinkron/tervalidasi dan efektif; nol atau lebih dari satu kandidat yang berlaku menyebabkan order ditolak. Tidak ada TTL cache arbitrer; offline memakai aturan terakhir yang tervalidasi selama interval efektifnya. Konflik sinkronisasi harus ditolak/diisolasi, bukan diselesaikan dengan last-write-wins. Index pencarian efektif mencakup (business_id,rule_type,effective_from,effective_until). Dampak: Domain E, Data Dictionary, M3 business/transaction/migration/test docs. | APPROVED-USER — delegated technical recommendation | Audit E12, 13 Desember 2026 |
| DEC-143 | E13 partner_credit_lots mempertahankan struktur lot yang ada dan menambahkan bukti grant server-only: grant_payload_json, grant_signature, grant_signing_key_id. Grant tidak boleh dibuat/manual diedit dari UI lokal. Payload ditandatangani dengan ECDSA P-256/SHA-256 dan JCS, menggunakan purpose/context berbeda dari signature H2. Claims minimum: schema_version, grant_reference_id, business_id, partner_profile_id, credits_granted, granted_at, expires_at. grant_reference_id unik dalam business scope; grant identik yang tersinkron ulang adalah idempotent no-op. Identitas dan nilai grant immutable; koreksi memakai reversal yang disetujui, bukan edit lot. credits_granted dan credits_remaining INTEGER unit kredit utuh; granted > 0 dan remaining berada pada rentang 0..granted. Satu order M3 menggunakan tepat satu kredit dari satu lot eligible dengan urutan FEFO expires_at ASC, granted_at ASC, id ASC; lot eligible harus memiliki remaining ≥1 dan expires_at lebih besar dari waktu order. Masa berlaku adalah 12 bulan kalender dari granted_at dalam UTC, dengan clamp ke hari terakhir bulan target bila tanggal yang sama tidak tersedia (misalnya 29 Februari pada tahun non-kabisat). Index FEFO (business_id,partner_profile_id,expires_at,granted_at,id). Update remaining harus atomik bersama E14/E15/order. Kontrak API/server grant, restore, revocation, key lifecycle, dan payload produksi belum tersedia; hal itu tetap blocker integrasi pusat dan tidak boleh direkayasa atau dianggap selesai hanya dari keputusan lokal ini. Dampak: Domain E, Data Dictionary, ERD, M3 physical/migration/test docs; fixture bertanda tangan boleh dipakai untuk pengujian lokal. | APPROVED-USER — delegated technical recommendation | Audit E13, 13 Desember 2026 |
| DEC-144 | E14 partner_credit_transactions untuk slice M3 hanya mengimplementasikan transaction_type=USE: direction=OUT, credits=1, credit_lot_id dan source_order_id wajib terisi; relasi ke E13 dan B10 harus tenant-aware serta membuktikan business/partner yang sama. Maksimal satu USE per order melalui partial UNIQUE (business_id,source_order_id) WHERE transaction_type='USE'. USE normal tidak memerlukan central approval. Ledger append-only; UPDATE/DELETE ditolak oleh enforcement database. Koreksi/restore/reversal hanya melalui baris transaksi kompensasi baru dengan referensi sumber dan central approval; saat offline, permintaan koreksi hanya masuk approval queue dan tidak mengubah saldo. Jenis transaksi lain boleh tercantum dalam domain penuh tetapi bukan bagian implementasi M3 kecuali keputusan baru. E13 grant dicatat melalui signed lot grant, bukan mengharuskan E14 GRANT row pada slice M3. Dampak: Domain E, Data Dictionary, M3 physical/migration/test docs. | APPROVED-USER — delegated technical recommendation | Audit E14, 13 Desember 2026 |
| DEC-145 | E15 partner_credit_usage_allocations mencatat tepat satu alokasi untuk setiap E14 USE M3: credits_used=1; UNIQUE (business_id,order_id) dan (business_id,credit_transaction_id) mencegah duplikasi per order/transaksi. Relasi tenant-aware ke E14, E13, dan B10 harus membuktikan bahwa transaction, lot, order, business, dan partner saling cocok; FK biasa yang hanya membuktikan keberadaan row tidak cukup. Gunakan composite FK dan/atau trigger validasi relasi lintas tabel. E15 append-only; UPDATE/DELETE ditolak. Sebelum commit, setiap E14 USE harus memiliki tepat satu E15 yang cocok dan tidak boleh ada allocation orphan. Satu transaksi Room atomik mencakup G3 allocation, B10–B12, debit E13, insert E14 USE, insert E15, dan A6 audit; kegagalan pada tahap mana pun me-rollback seluruhnya. Wajib diuji dengan failure injection setelah debit E13, insert E14, insert E15, dan saat A6 gagal; juga tenant-negative, concurrent order berebut kredit lot terakhir, retry idempotent, serta rekonsiliasi saldo E13 terhadap grant/ledger/allocation. Trigger/constraint harus parity pada fresh schema dan migration v8→v9. Dampak: Domain E, ERD, Data Dictionary, M3 physical/migration/test docs. | APPROVED-USER — delegated technical recommendation | Audit E15, 13 Desember 2026 |

**Batas keputusan:** DEC-140–145 mengunci kontrak teknis lokal yang diperlukan untuk rekonsiliasi prasyarat M3. Keputusan ini tidak menutup kontrak API pusat untuk grant/reversal/revocation, tidak mengesahkan server DDL/RLS, tidak mengubah urutan migration DEC-127, dan tidak menyatakan migration atau implementasi telah lulus. Urutan tetap v7→v8 G3 saja; v8→v9 H2+E11–E15 saja; v9→v10 C; v10→v11 D; v11→v12 G1/G2.



## DEC-146 — Idempotensi command Domain C

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-146 | Operasi create yang dapat di-retry setelah process death/offline—C5 tasks, C7 quality_checks, C11 order_handovers, C13 incidents, dan C15 rework_jobs—wajib menyimpan idempotency_key TEXT NOT NULL dan payload_hash TEXT NOT NULL (SHA-256 lowercase hex atas canonical command payload tanpa idempotency_key), dengan UNIQUE(business_id,idempotency_key) per tabel. Key sama + hash sama mengembalikan record/hasil lama tanpa membuat side effect ulang; key sama + hash berbeda ditolak sebagai conflict. C8 findings dan C12 handover details ikut dalam transaksi payload parent. C4/C14 lifecycle events tidak memerlukan key terpisah karena conditional state transition + event insert atomik membuat retry setelah transisi menjadi no-op; C6 memakai unique active task/user assignment. Key dibuat sekali sebelum command pertama dan dipakai ulang pada seluruh retry. | APPROVED-BASELINE — keputusan teknis untuk mencegah duplikasi command offline/retry; tidak mengubah perilaku bisnis | Audit idempotency M4, 14 Desember 2026 |

## DEC-147 — Fase implementasi loyalty

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-147 | Implementasi earning poin pelanggan dan mitra setelah full handover ditunda dari rilis MVP awal ke milestone Domain E khusus. Keinginan produk pada DEC-026 tetap dipertahankan sebagai kapabilitas fase lanjutan, bukan dibatalkan. M4/Domain C wajib menyimpan fakta full handover yang durable dan idempotent; Domain E kelak melakukan rekonsiliasi historis serta grant maksimal satu kali per business/order. Formula, minimum transaksi, eligibility, expiry, redemption, offline behavior, reversal, dan aktivasi program tetap harus ditetapkan sebelum milestone loyalty dimulai. Tidak ada promosi tabel E5–E10/E16–E22 ke MVP Core pada keputusan ini. | APPROVED-BASELINE — rekomendasi teknis diterima pengguna, 14 Des 2026 |


## DEC-148 — Penundaan poin penukaran kredit parfum

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-148 | Poin yang terkait penukaran kredit mitra menjadi parfum tidak diberikan pada rilis MVP awal. Kapabilitas ini ditunda bersama loyalty pelanggan/mitra ke milestone Domain E setelah MVP sesuai DEC-147. DEC-026 dan rencana bisnis poin penukaran parfum tetap dipertahankan sebagai arah fase lanjutan, bukan janji implementasi MVP. Sebelum milestone loyalty dimulai, tetapkan sumber nilai ekonomi (kredit yang ditukar atau nilai parfum), batas/rasio, eligibility, pencegahan double-counting dengan pembelian parfum biasa, status fulfillment, pembatalan/reversal, approval pusat, dan idempotency. Tidak ada grant poin dari transaksi EXCHANGE pada MVP awal. | APPROVED-BASELINE — rekomendasi diterima pengguna, 14 Des 2026 | Penyelesaian DEC-OPEN-17; konsisten DEC-147 |


## DEC-149 — Perhitungan B10.payment_status pasca-refund/reversal

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-149 | B10.payment_status merepresentasikan nilai pembayaran order yang masih efektif/net, bukan total alokasi historis. Domain D adalah satu-satunya pemilik kalkulasi dan update. Nilai efektif per order = jumlah D4 alokasi dari D3 berstatus CONFIRMED dikurangi D12 refund berstatus PAID yang secara eksplisit diatribusikan ke order dan payment asal tersebut; alokasi dari D3 REVERSED tidak dihitung. D12 APPROVED/REQUESTED tidak mengurangi status sampai refund benar-benar PAID. Refund terhadap payment yang memiliki D4 wajib mengisi D12.order_id; jika satu payment dialokasikan ke beberapa order, refund harus dipecah per order dan tidak boleh melebihi alokasi bersih payment tersebut ke order itu. Refund yang tidak terkait D4 boleh memakai order_id NULL. D3 reversal mengecualikan seluruh alokasi payment itu dan wajib merekalkulasi semua order terdampak. Status ditetapkan: UNPAID bila net=0, PARTIAL bila 0<net<grand_total, PAID bila net>=grand_total; D4 over-allocation tetap dilarang. Setiap perubahan D3 CONFIRMED/REVERSED, D4 allocation, D12 PAID, atau grand_total order yang memengaruhi hasil harus memicu rekalkulasi B10.payment_status secara atomik dalam transaksi yang sama. B10.order_status adalah lifecycle operasional terpisah: refund/reversal setelah HANDED_OVER boleh mengubah payment_status tetapi tidak boleh mengembalikan order ke produksi atau menghapus fakta serah terima. Perubahan payment_status setelah serah terima tidak otomatis membuat piutang baru atau tagihan tambahan; recovery/kompensasi lanjutan memerlukan keputusan/transaksi Domain D tersendiri. Domain C hanya membaca status terkini sebagai payment gate sebelum handover dan tidak menghitung/mengubahnya. | APPROVED-BASELINE — rekomendasi teknis diterima pengguna, 14 Des 2026 | Penyelesaian DEC-OPEN-18; kontrak Domain D §11 |

## DEC-150 — Tahap workflow HANDED_OVER dikelola oleh transaksi handover

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-150 | Pada workflow Medium DEC-092, urutan dan stage_code kanonis adalah: RECEIVED (Diterima), SORTING (Penyortiran), WASHING (Pencucian), DRYING (Pengeringan), FINISHING (Finishing), QC (QC), READY_FOR_PICKUP (Siap diambil), HANDED_OVER (Diserahkan). HANDED_OVER adalah tahap terminal system-managed: wajib ada pada snapshot dan tidak dapat dinonaktifkan, di-skip, atau diselesaikan manual. Tahap ini dikecualikan dari gate kesiapan sebelum handover untuk mencegah deadlock. Handover pertama memindahkan stage PENDING→IN_PROGRESS dengan C4 STARTED; ketika agregat handover aktif item mencapai seluruh kuantitas/berat order, stage menjadi COMPLETED dengan C4 COMPLETED. Jika full handover dibatalkan dan agregat aktif turun di bawah kuantitas penuh, stage dibuka kembali COMPLETED→IN_PROGRESS dengan C4 REOPENED dan alasan; C11/C12, C3/C4, dan B10 diperbarui atomik. B10 menjadi HANDED_OVER jika semua item tetap penuh; PARTIALLY_HANDED_OVER jika masih ada kuantitas aktif tetapi belum penuh; atau READY_FOR_HANDOVER jika tidak ada kuantitas handover aktif. C11/C12 tetap sumber kebenaran kuantitas handover; C3 HANDED_OVER adalah status/proyeksi workflow yang dapat diaudit. Jika partial handover dibatalkan sebelum full, stage tetap IN_PROGRESS sebagai histori proses yang telah dimulai dan tidak direset diam-diam ke PENDING. DEC-093 hanya mengatur izin membuat partial handover baru; mematikan pengaturan setelah partial handover committed tidak menghapus histori dan B10 tetap merefleksikan kuantitas aktif. Semua stage Medium yang disertakan pada snapshot bersifat required; konfigurasi Owner dilakukan dengan enable/disable stage sebelum order dibuat, bukan skip per order. CUSTOM berarti konfigurasi stage turunan dari preset, bukan editor bebas atau perubahan urutan. Definisi komposisi preset Simple dan Detailed belum ditetapkan; jangan seed/tawarkan preset tersebut sebelum DEC-OPEN-19 ditutup. | APPROVED-BASELINE — technical resolution untuk menjaga urutan DEC-092 dan mencegah deadlock; tidak mengubah ownership Domain B/C | Audit konsistensi workflow/handover M4, 14 Desember 2026 |


## DEC-151 — Audit dan idempotensi pembatalan handover

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-151 | Pembatalan handover adalah aksi korektif yang default hanya boleh dilakukan OWNER aktif; employee hanya bila permission A3 spesifik diberikan. Wajib ada alasan non-empty. Perubahan C11 menjadi CANCELLED, pengecualian C12 dari agregat aktif, rekalkulasi C3 HANDED_OVER/C4 dan B10, serta A6 audit event harus satu transaksi Room atomik. A6 menyimpan actor_type=USER, actor_user_id non-NULL untuk user aktif, waktu, entity_type/entity_id C11, aksi pembatalan, dan alasan; bila stage item harus dibuka kembali, C4 REOPENED juga menyimpan actor dan alasan. C11/C12 asli tidak dihapus atau ditimpa; tidak menambah kolom pembatalan karena audit actor/time/reason berada di A6. Retry setelah status CANCELLED adalah no-op yang mengembalikan hasil sebelumnya dan tidak membuat audit/event duplikat; state transition bersyarat memastikan hanya satu pembatalan berhasil. | APPROVED-BASELINE — technical resolution untuk audit/atomicity; tidak mengubah scope izin yang telah ditetapkan | Audit cancellation handover M4, 14 Desember 2026 |


## DEC-152 — Satu baris detail per item dalam satu handover

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-152 | C12 `order_handover_items` wajib memiliki UNIQUE `(business_id,order_id,handover_id,order_item_id)` agar satu header handover hanya memiliki satu baris agregat untuk setiap order item. Nilai KG disimpan sebagai total gram item pada handover tersebut; non-KG sebagai total integer unit. Jika pengguna mengubah kuantitas sebelum commit, update harus tetap berada dalam transaksi parent sebelum C11 dianggap selesai; setelah commit, detail tidak diedit/hapus terpisah. Retry C11 identik mengembalikan hasil parent dan detail lama; key berbeda untuk handover baru tetap tunduk pada sisa agregat. Constraint ini mencegah detail duplikat tanpa menambah kolom atau tabel. | APPROVED-BASELINE — technical integrity decision; tidak mengubah aturan partial/full handover | Audit uniqueness C12, 14 Desember 2026 |


## DEC-153 — Scope preset workflow M4 dibatasi ke Medium

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-153 | Rilis M4/initial MVP hanya menyediakan preset Medium sesuai DEC-092/150. Preset Simple dan Detailed ditunda ke milestone workflow lanjutan dan tidak boleh di-seed, dipilih, atau ditampilkan pada UI M4. Owner tetap dapat mengaktifkan/menonaktifkan stage pre-handover yang tersedia pada Medium untuk order baru; tidak ada stage bebas, reorder, atau preset parsial yang belum didefinisikan. DEC-OPEN-19 berstatus DEFERRED, bukan blocker M4. | APPROVED-BASELINE — rekomendasi teknis didelegasikan untuk menjaga MVP tetap teruji; tidak mengubah default Medium yang telah disetujui | Penyelesaian scope M4, 14 Desember 2026 |

## DEC-154 — Gate kompatibilitas order aktif sebelum upgrade M4

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-154 | Migration Room v9→v10 hanya boleh dilanjutkan bila tidak ada order B10 dengan order_status selain HANDED_OVER atau CANCELLED. Jika masih ada order aktif (termasuk RECEIVED, IN_PROGRESS, READY_FOR_HANDOVER, atau PARTIALLY_HANDED_OVER), migration wajib gagal sebelum membuat/mengubah objek v10 dan seluruh transaksi migration rollback sehingga database tetap v9 yang dapat dibuka oleh versi aplikasi sebelumnya. Pemilik harus menyelesaikan atau membatalkan seluruh order aktif pada versi lama, membuat backup terverifikasi, lalu mengulang upgrade. Migration tidak membuat C3 snapshot untuk order historis, tidak mengubah B10 status, dan tidak mengarang status produksi. Order terminal tetap tersimpan dan dapat dibaca sebagai histori. Gate ini harus diuji pada upgrade v9 dengan nol order aktif, satu order aktif per status, serta campuran terminal+aktif; tidak boleh ada partial schema/seed setelah penolakan. | APPROVED-BASELINE — rekomendasi teknis didelegasikan; memilih fail-safe daripada merekayasa histori produksi | Penyelesaian DEC-OPEN-20, 14 Desember 2026 |

## DEC-155 — Urutan migration setelah penambahan C16

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-155 | Tambahkan C16 secara terisolasi melalui migration v10→v11 setelah schema v10 M4 (C1–C8 dan C11–C15). Domain D bergeser menjadi v11→v12 dan Domain G1/G2 menjadi v12→v13. Migration v1→v10 tidak diubah atau dinomori ulang. DEC-155 menggantikan hanya alokasi nomor/urutan Domain D/G pada jadwal lama DEC-127; kontrak bisnis, ownership, dan schema Domain D/G tetap. Jangan gabungkan C16 dan Domain D dalam satu migration. | APPROVED-BASELINE — rekomendasi teknis didelegasikan pengguna, 15 Desember 2026 | Audit idempotensi C11 dan penyelarasan schema v10 |

## DEC-156 — Persistensi idempotensi pembatalan handover melalui C16

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-156 | Tambahkan tabel Domain C/LOCAL C16 order_handover_cancellations melalui migration v10→v11 sebagai catatan permanen setiap pembatalan handover yang berhasil. Kolom minimum: id, business_id, handover_id, idempotency_key, payload_hash, reason, cancelled_by_user_id, created_at. Terapkan UNIQUE (business_id,id), UNIQUE (business_id,idempotency_key), UNIQUE (business_id,handover_id), composite FK tenant-aware ke C11 (business_id,id) dan A2 (business_id,id), CHECK hash SHA-256 lowercase 64 hex serta reason/key nonblank, dan append-only. Key/hash sama = replay; key sama/hash berbeda = idempotency conflict; key berbeda untuk handover CANCELLED = state conflict. Insert C16, transisi C11, recalculation C12, lifecycle C3/C4, update B10, dan audit A6 satu transaksi atomik. A6 tetap audit trail, bukan idempotency store. Canonical hashing mengikuti DEC-146. | APPROVED-BASELINE — rekomendasi teknis didelegasikan pengguna, 15 Desember 2026; IMPLEMENTED IN ROOM v11, CI #710 PASS; physical acceptance pending | Audit skema C11/A6 dan kontrak DEC-151 |

Batas DEC-155/156: implementasi C16 pada Room v11 tersedia pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 (`49423890813`) SUCCESS. Bukti tersebut mencakup automated CI, bukan uji upgrade database v10 nyata atau uji fisik tablet. Migration v1→v10 tetap immutable.


## DEC-157 — Perluasan allowlist sequence G3 untuk referensi keuangan

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-157 | Memperluas allowlist document_type G3 secara terbatas untuk kebutuhan nomor Domain D tanpa mengubah invariant DEC-137 lainnya. Nilai tambahan: SETTLEMENT, REFUND, RECEIVABLE, DEPOSIT_TRANSFER, CREDIT_TRANSFER, ACCOUNT_TRANSFER, ACCOUNT_ADJUSTMENT, OWNER_FUNDING, CASH_COUNT, dan SUPPLIER_PAYMENT. Nilai lama ORDER, RECEIPT, PAYMENT, dan EXPENSE tetap. OTHER tetap disabled. Setiap jenis hanya dipakai oleh source table yang sesuai; alokasi nomor dan insert source tetap satu transaksi. Migration v7→v8 tidak diubah; installer trigger kanonis diperbarui pada migration setelah v13 dan wajib mempunyai fresh/upgraded parity serta negative tests. DEC-157 hanya mengganti allowlist G3 yang secara eksplisit dikunci DEC-137; seluruh aturan sequence, overflow, immutability, timezone, monotonicity, dan atomicity DEC-137 tetap berlaku. | APPROVED-BASELINE — rekomendasi teknis terdelegasi; tidak mengubah scope bisnis | Audit dependency G3 ↔ Domain D, 15 Desember 2026 |

## DEC-158 — Kontrak transaksi dan nota M5-A

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-158 | M5-A menggunakan D1/D2/D3A/D3/D4/D7/D8 dan G4/G5/G6. D1 wajib menyediakan satu akun CASH aktif default saat setup/migration; D1.opening_balance adalah basis saldo awal immutable dan tidak boleh diposting ulang melalui D8A. D3A settlement_number memakai G3 SETTLEMENT; D3 payment_number memakai G3 PAYMENT; G6 document_number memakai G3 RECEIPT. Settlement OPEN selama ada komponen PENDING atau alokasi belum selesai; COMPLETED bila seluruh komponen terminal, minimal satu CONFIRMED, dan seluruh penerimaan CONFIRMED telah dialokasikan sah; CANCELLED hanya bila tidak ada komponen CONFIRMED/posting/alokasi. Pembayaran CASH menjadi CONFIRMED saat disimpan secara eksplisit; non-tunai tetap PENDING sampai dikonfirmasi manual. PENDING/REJECTED tidak menghasilkan D7/D8/D4 atau payment receipt. D3 CONFIRMED menghasilkan tepat satu D7 PAYMENT IN dan satu D8 IN; D4 tidak membuat posting kas. M5-A membatasi satu settlement pada satu order/debitur dan tidak mengaktifkan deposit/credit usage atau cross-customer allocation; fitur lintas order/customer dan payer pihak ketiga penuh diaktifkan pada M5-B. D5/D6 tersedia pada schema Domain D tetapi runtime usage menunggu M5-C. D3 reversal administratif hanya untuk pembatalan transaksi yang tidak merepresentasikan uang yang benar-benar dikembalikan; D7 beralih POSTED→REVERSED, D8 asli tetap tersimpan tetapi dikecualikan dari saldo efektif melalui status parent D7, dan A6 wajib merekam aktor/waktu/alasan. Pengembalian uang nyata hanya melalui D12 REFUND dan posting OUT; D3 tidak boleh direverse penuh jika sudah ada D12 PAID. Saldo rekening = D1.opening_balance + D8 yang parent D7 berstatus POSTED; D8.balance_after hanya snapshot/cache. G6 hanya mengizinkan ORDER_RECEIPT→B10 atau PAYMENT_RECEIPT→D3, tepat satu source; OTHER disabled. PAYMENT_RECEIPT hanya untuk D3 CONFIRMED. G6 snapshot immutable dan seluruh kanal render/print/share menggunakan snapshot yang sama. | APPROVED-BASELINE — rekomendasi teknis terdelegasi; tidak mengubah scope bisnis DEC-068–084 | Audit M5-A dependency dan kontrak DOC-030/DOC-033, 15 Desember 2026 |


## DEC-159 — Approval persisten untuk alokasi pembayaran lintas pelanggan

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-159 | D4 payment_order_allocations menambahkan approval_required, allocation_status, requested_by_user_id, approved_by_user_id, approved_at, dan approval_reason. Alokasi lintas pelanggan/payer berbeda dibuat PENDING, menyimpan pemohon, dan belum dihitung pada B10.payment_status; nominal PENDING tetap direservasi agar tidak dapat dialokasikan ganda. Owner menyetujui/menolak dengan alasan; keputusan, perubahan D4, rekalkulasi B10, settlement, dan A6 audit atomik. Alokasi yang disetujui menjadi CONFIRMED dan masuk kalkulasi DEC-149; yang ditolak tidak dihitung dan reservasi dilepas. Jika usaha hanya memiliki satu Owner, pemohon dan penyetuju boleh orang yang sama, tetapi kedua identitas tetap dicatat. D4 satu pasangan payment/order hanya mempunyai satu record; pengajuan ulang setelah REJECTED memerlukan pembayaran/alokasi baru, bukan menimpa histori. M5-A menolak cross-customer; M5-B mengaktifkan alur ini. | APPROVED-BASELINE — rekomendasi teknis terdelegasi; konsisten dengan usaha yang dapat dijalankan Owner sendiri | Audit D-ALLOC-01, 15 Desember 2026 |


## DEC-160 — State constraint alokasi D4 setelah approval/reversal

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-160 | D4 approval constraint diperjelas: approval_required=0 mengizinkan allocation_status CONFIRMED atau REVERSED dan tidak menyimpan approver fields; approval_required=1 mengizinkan PENDING, CONFIRMED, REJECTED, REVERSED. PENDING wajib memiliki requester dan belum memiliki approver; CONFIRMED/REJECTED wajib memiliki approver, timestamp, dan reason; REVERSED wajib memiliki reason serta A6 audit, dan mempertahankan data approval sebelumnya bila ada. PENDING dan CONFIRMED mereservasi nominal terhadap batas alokasi; REJECTED/REVERSED melepaskan reservasi. Hanya CONFIRMED dihitung ke B10.payment_status. Ini mengklarifikasi constraint DEC-159 tanpa mengubah kewajiban Owner approval. | APPROVED-BASELINE — rekomendasi teknis terdelegasi | Audit CHECK/state D4, 15 Desember 2026 |

## DEC-161 — Penundaan FK D7 ke D20 sampai parent F6 tersedia

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-161 | D20 supplier_payments tetap tidak dibuat sampai F6 tersedia sesuai keputusan ownership/scope. Pada migration D v11→v12, D7 supplier_payment_id hanya kolom nullable reserved, tanpa FK ke D20 yang belum ada, dan DB guard wajib menolak nilai non-NULL sampai migration yang membuat D20/F6 tersedia. Constraint one-of-seven source tetap disiapkan; source SUPPLIER_PAYMENT belum dapat digunakan. Migration masa depan saat F6 tersedia melakukan rebuild D7 secara non-destructive untuk menambahkan composite FK tenant-aware dan mengaktifkan source, tanpa membuat placeholder D20. | APPROVED-BASELINE — rekomendasi teknis terdelegasi; tidak mengubah DEC-081/ownership D20 | Audit dependency D7 ↔ D20/F6, 15 Desember 2026 |

## DEC-162 — Seed konfigurasi keuangan dan template nota wajib

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-162 | Migration v11→v12 membuat satu akun CASH_MAIN (account_type=CASH, opening_balance=0, is_default=1, ACTIVE) dan satu payment method CASH yang default_account_id menunjuk akun tersebut untuk setiap business existing; onboarding business baru membuat pasangan yang sama secara atomik. Migration v13→v14 membuat template default G4 dan versi G5 version 1 untuk ORDER_RECEIPT dan PAYMENT_RECEIPT bagi setiap business existing; onboarding business baru menyiapkannya secara atomik. Ini adalah konfigurasi sistem minimum yang dibutuhkan agar pembayaran/nota dapat digunakan, bukan data transaksi dummy. Owner dapat mengubah konfigurasi sesuai permission, tetapi tidak boleh menghapus satu-satunya akun/metode/template aktif yang masih diperlukan. | APPROVED-BASELINE — rekomendasi teknis terdelegasi | Audit dependency M5-A, 15 Desember 2026 |

## DEC-163 — Konfigurasi kanonis nomor dokumen G3 DEPOSIT_TRANSFER

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-163 | Konfigurasi kanonis G3 untuk `DocumentType.DEPOSIT_TRANSFER` pada D17 `customer_deposit_transfers` ditetapkan secara terkunci sebagai: `prefix = "DTR"`, `padding_length = 6`, dan `reset_policy = NEVER` (`period_key = ''`). Mengikuti formatter G3 `DocumentNumberSequenceAllocator`, nomor pertama berformat `"DTR-000001"`. Konfigurasi ini bersifat khusus `DEPOSIT_TRANSFER`, tidak boleh menggunakan default `ORDER` (`ORD`/`MONTHLY`), tidak boleh di-override melalui parameter request ataupun UI, dan tidak membentuk mekanisme konfigurasi paralel. Sesuai trigger G3, konfigurasi dibekukan lintas periode setelah alokasi pertama berhasil committed. Catatan provenance: string contoh `'DTR-000001'` pada skrip validator lama (`docs/sqlite/validate_reconstructed_schema.py`) bukan sumber keputusan normatif; nilai kanonis bersumber eksklusif dari DEC-163 ini. | APPROVED-BASELINE — keputusan bisnis eksplisit pengguna, 16 Desember 2026 | Pengesahan konfigurasi kanonis X-20 (`DEPOSIT_TRANSFER`) |



## DEC-164 — Enkripsi dan pemulihan arsip backup M6 (20 Desember 2026)

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-164 | Database Room aktif tidak ditambahkan lapisan enkripsi SQLCipher pada M6; database tetap di direktori privat aplikasi dan mengandalkan enkripsi penyimpanan Android. Arsip backup wajib dienkripsi terpisah menggunakan password buatan pengguna agar dapat dipulihkan di perangkat Android lain tanpa bergantung pada Android Keystore perangkat asal. Rekomendasi primitif: AES-256-GCM dengan tag autentikasi 128-bit; derivasi kunci PBKDF2-HMAC-SHA256 dengan salt acak unik per arsip. Nonce GCM harus unik/acak per arsip; parameter KDF (jumlah iterasi) ditetapkan melalui benchmark pada perangkat Android minimum dan disimpan bersama metadata arsip. Password tidak disimpan oleh aplikasi dan tidak boleh masuk log/analytics. Kehilangan password berarti arsip tidak dapat dipulihkan. Format arsip wajib versioned dan memuat manifest, versi aplikasi/schema, parameter KDF, salt, nonce, serta integritas setiap entry. | APPROVED-USER — rekomendasi teknis disetujui; parameter KDF final menunggu benchmark implementasi | Persetujuan pengguna 20 Desember 2026 |
| DEC-165 | Backup otomatis lokal mempertahankan maksimal 7 backup harian di penyimpanan privat aplikasi. Backup manual yang diekspor melalui Storage Access Framework (SAF) tidak dihapus oleh retensi otomatis. Backup lama hanya boleh dihapus setelah backup pengganti berhasil dibuat dan diverifikasi. Jika ruang tidak cukup, proses gagal secara aman dan tidak boleh menghapus backup valid terakhir. Pengguna harus diberi tahu bahwa backup privat aplikasi dapat hilang ketika aplikasi dihapus; backup penting perlu diekspor secara manual. Keputusan ini hanya mengatur retensi arsip backup, bukan retensi/penghapusan seluruh PII atau data operasional. | APPROVED-USER | Persetujuan pengguna 20 Desember 2026 |
| DEC-166 | Restore menerima backup dengan schema yang sama atau lebih lama hanya jika seluruh migration yang diperlukan tersedia pada versi aplikasi terpasang. Backup dari versi/schema lebih baru, migration yang tidak tersedia, manifest/checksum tidak valid, atau password salah harus ditolak tanpa mengubah database aktif. Restore dilakukan ke staging, diverifikasi termasuk semua lampiran ACTIVE, lalu diaktifkan melalui swap aman/atomik sesuai kemampuan platform. Jika restore gagal, database aktif sebelumnya tetap dapat digunakan. Identitas UUID dan histori bisnis wajib dipertahankan. | APPROVED-USER — rekomendasi teknis disetujui | Persetujuan pengguna 20 Desember 2026 |


## DEC-167 — Pendaftaran tenant, aktivasi, dan model komersial Zamira Wash

| ID | Keputusan | Status | Sumber |
|---|---|---|---|
| DEC-167 | Pendaftaran tenant dilakukan mandiri oleh pemilik melalui Zamira Wash. Pemilik mengisi identitas pemilik/usaha; Zamira membuat UUID tenant_id lokal yang stabil dan menyimpannya sebagai businesses.id. Aplikasi membuat QR Request yang terikat pada product_id, tenant_id (nilai businesses.id yang sama), device_id, request_id unik, challenge acak, versi protokol, dan expiry. Admin App mempertahankan tenant_id dari QR Request dan membuat centralBusinessId internal terpisah (tenants.id); setelah QR Response sah diterima, Zamira menyimpan centralBusinessId ke businesses.central_business_id tanpa menimpa businesses.id. Platform Administrator App memindai dan memvalidasi produk, tenant, perangkat, expiry, serta replay; administrator menyetujui/mendaftarkan tenant, menetapkan jenis model komersial dan paket/ketentuan yang berlaku, lalu menerbitkan QR Response/lisensi bertanda tangan ECDSA P-256/SHA-256. Zamira Wash memindai respons dan memverifikasi tanda tangan, identitas tenant/perangkat, product_id, entitlement, serta masa berlaku sebelum mengaktifkan tenant. Private key hanya berada di Android Keystore Platform Administrator App; aplikasi Zamira Wash hanya menyimpan public key tepercaya. Alur QR dapat dijalankan offline tanpa menganggap validasi lokal sebagai persetujuan pusat; status tetap pending sampai QR Response sah diterima. Dua model komersial tetap terpisah: (a) laundry umum menggunakan langganan; (b) laundry parfum menggunakan kredit mitra per order sesuai lot/FEFO dan ledger yang sudah ditetapkan. Kedua jenis tenant memperoleh demo 14 hari dengan akses fitur Premium; setelah demo, laundry umum memerlukan langganan aktif sedangkan laundry parfum menggunakan model kredit. Grace period 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible; data, histori, backup/export tetap tersedia; data, histori, backup/export tetap terlindungi. Kredit per order bukan saldo uang, deposit pelanggan, atau kredit pelanggan pada Domain D. Harga paket, durasi langganan berbayar, rasio/top-up kredit, dan unit economics tetap OPEN dan tidak boleh direka oleh implementasi. | APPROVED-USER | Persetujuan pengguna 27 Desember 2026; model mengikuti Pos-Parfum-Refill |
