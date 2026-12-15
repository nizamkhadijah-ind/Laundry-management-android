# Implementasi Database Lokal Domain A, B, C, D, dan G

**Status:** TARGET SCHEMA SPECIFIED — STRUCTURAL VALIDATION PASS — ROOM/MIGRATION NOT VERIFIED  
**Tanggal:** 11 Desember 2026  
**Baseline:** Room v5 pada branch main  
**Target:** Room v6–v10  
**Ruang lingkup:** SQLite lokal Android; tidak mencakup server, backend, API, atau kode aplikasi.

## 1. Kontrak arsitektur fisik

1. SQLite lokal menjadi sumber kebenaran operasional offline.
2. Semua tabel operasional memakai business_id. Relasi lintas tabel menggunakan composite FK tenant-aware.
3. Semua nominal Rupiah memakai INTEGER; tidak ada REAL/FLOAT/DOUBLE untuk uang.
4. PK memakai UUID TEXT; timestamp memakai epoch milliseconds INTEGER.
5. Foreign key default RESTRICT. Histori ekonomi, audit, consent, ledger, revision, snapshot nota, dan manifest backup tidak dihapus cascade.
6. PRAGMA foreign_keys=ON wajib pada setiap koneksi SQLite dan harus dibuktikan lewat instrumentation test Room.
7. Saldo kas, deposit, dan kredit dihitung dari ledger. Cache bukan sumber kebenaran.
8. Ledger, audit, consent, event, revision, dan snapshot historis append-only/immutable. Koreksi menggunakan transaksi baru.
9. Snapshot harga, fee, workflow, nota, dan pesan tidak berubah ketika master diedit.
10. File foto/PDF tidak disimpan sebagai BLOB. Database hanya menyimpan metadata dan path relatif pada app-private storage.
11. Semua operasi multi-tabel yang memengaruhi saldo, alokasi, status order, nomor dokumen, atau snapshot wajib atomik. Gunakan transaksi write-locked untuk serialisasi operasi kritis.

## 2. Cakupan tabel target

Target membuat 86 tabel lokal pada lima domain yang diminta.

| Domain | Jumlah | Cakupan |
|---|---:|---|
| A | 8 | A1–A7 dan A11; A8–A10 adalah legacy reference milik G |
| B | 15 | B1–B15; B14/B15 tetap MVP Lanjutan |
| C | 15 | C1–C15 |
| D | 25 | D1–D19A dan D21–D23; D20 menunggu F6 |
| G | 23 | G1–G17 dan G20–G25; G18/G19 menunggu Domain F |
| **Total** | **86** | Semua LOCAL; tidak ada tabel SERVER |

### Domain A — 8 tabel

businesses, users, user_permissions, registered_devices, user_sessions, audit_logs, onboarding_progress, business_security_settings.

A1–A5 dan A11 sudah ada pada Room v5. A6 dan A7 belum ada. A8–A10 tidak dibuat sebagai tabel A karena ownership fisiknya berada di G1–G3.

Keputusan teknis:
- Setiap usaha harus mempertahankan minimal satu OWNER aktif. Menonaktifkan/mengubah role/menghapus OWNER terakhir ditolak.
- Satu perangkat maksimal mempunyai satu sesi ACTIVE.
- Maksimal satu perangkat utama ACTIVE per usaha.
- Audit actor USER wajib menunjuk user aktif pada business yang sama; SYSTEM/ADMIN tidak memakai FK user lokal.
- audit_logs append-only.
- onboarding_progress: COMPLETED dan SKIPPED wajib memiliki completed_at; NOT_STARTED dan IN_PROGRESS tidak boleh memilikinya.

### Domain B — 15 tabel

customers, customer_notes, customer_preferences, customer_follow_ups, customer_consents, service_categories, services, service_variants, service_additional_fees, orders, order_items, order_adjustments, order_revisions, order_work_groups, order_work_group_items.

Keputusan teknis:
- normalized_name memakai Unicode NFKC, trim, collapse whitespace, lowercase/case-fold locale-independent; tanda baca/diakritik dipertahankan.
- normalized_phone mengubah digit Unicode ke ASCII, menghapus pemisah, mempertahankan satu + di awal. Jangan menebak kode negara atau mengubah 08 menjadi +62.
- Normalisasi wajib dipelihara oleh satu domain function pada create/update/import/migration/restore; SQLite CHECK tidak dapat menggantikan Unicode normalization.
- B10 payload_hash adalah SHA-256 lowercase hex dari canonical payload tanpa idempotency_key. Key sama + hash sama mengembalikan order lama; key sama + hash berbeda adalah konflik.
- Nomor G3, B10, minimal satu B11, snapshot, B12 dan total dibuat atomik.
- payment_status order adalah hasil kewajiban dan alokasi sah, bukan input bebas.
- unit_code MVP: KG, PCS, PAIR, ITEM. Berat fisik KG disimpan dalam gram di actual_weight_grams; billable_weight_grams terpisah.
- B12 menyimpan snapshot fee. B13 append-only.
- B14/B15 alokasi KG memakai gram dan hanya setelah actual_weight_grams tersedia. Total alokasi tidak boleh melebihi berat aktual/kuantitas dasar.

### Domain C — 15 tabel

production_workflows, production_stages, order_item_production_stages, production_stage_events, tasks, task_assignees, quality_checks, quality_check_findings, storage_locations, order_item_storage, order_handovers, order_handover_items, incidents, incident_events, rework_jobs.

Keputusan teknis:
- C3 menyimpan snapshot tahapan, versi workflow, nama/kode/urutan, dan required flag.
- Candidate key C3: (business_id, order_id, order_item_id, id).
- Candidate key C7: (business_id, order_id, order_item_id, id).
- Candidate key C11: (business_id, order_id, id).
- C15/rework wajib tepat satu sumber: incident atau quality_check. Incident boleh order-level atau harus menunjuk order_item yang sama; QC harus menunjuk order/item yang sama.
- C12 kuantitas penyerahan kumulatif tidak boleh melampaui kuantitas order item. Untuk KG pembandingnya actual_weight_grams.
- Penyerahan sebagian diperbolehkan. Override pembayaran hanya oleh OWNER aktif dan wajib beralasan.
- Event tahap dan incident append-only. Perubahan status dan event terkait harus satu transaksi.

### Domain D — 25 tabel

financial_accounts, payment_methods, payment_settlements, payments, payment_order_allocations, payment_deposit_allocations, payment_credit_allocations, financial_transactions, account_transactions, account_adjustments, expense_categories, expenses, expense_payment_allocations, refunds, receivables, receivable_write_offs, customer_deposits, customer_deposit_transactions, customer_deposit_transfers, customer_credits, customer_credit_transactions, customer_credit_transfers, account_transfers, owner_funding_transactions, cash_counts.

Keputusan teknis:
- D7 financial_transactions wajib mengisi tepat satu dari enam FK sumber aktif. supplier_payment_id tetap nullable reserved dan wajib NULL sampai F6/D20 tersedia. Partial UNIQUE index membatasi satu D7 per sumber aktif.
- D8 account_transactions adalah posting rekening. Transfer rekening mempunyai satu D7 dan tepat dua D8 (OUT sumber, IN tujuan) dengan nominal identik.
- D4/D5/D6 adalah alokasi penggunaan uang yang sudah diterima; tidak membuat posting D7/D8 baru.
- D5/D6 menunjuk tepat satu D16/D19 TOP_UP. FK dari D5/D6 ke ledger wajib DEFERRABLE INITIALLY DEFERRED agar keduanya dibuat dalam satu transaksi.
- D16 dan D19 adalah ledger terpisah. TOP_UP merujuk payment yang sudah diposting; PAYMENT mengurangi saldo untuk order; D16 REFUND adalah pengembalian ke saldo deposit, bukan refund kas.
- D16 transaction_type: TOP_UP, PAYMENT, REFUND, REVERSAL, ADJUSTMENT, TRANSFER. D19: TOP_UP, PAYMENT, REVERSAL, ADJUSTMENT, TRANSFER.
- Reversal deposit/kredit pada MVP adalah full reversal: amount sama, direction kebalikan, akun/tenant sama, satu reversal maksimum per sumber. Transfer tidak boleh dibalik dengan membalik satu sisi; gunakan transfer koreksi berpasangan.
- D17/D19A selesai hanya dengan tepat dua ledger rows OUT/IN, amount identik, dibuat atomik dan disetujui OWNER aktif.
- D21 account_transfers ditambah idempotency_key agar retry tidak menggandakan posting. transfer_fee dicatat sebagai expense terpisah.
- D22 owner_funding_transactions mengagregasikan modal bersih dan pinjaman bersih per owner/business. CAPITAL_RETURN tidak boleh melampaui kontribusi modal bersih; OWNER_LOAN_REPAYMENT tidak boleh melampaui pinjaman bersih. Approval OWNER dan posting wajib atomik.
- D23 cash_counts hanya untuk PETTY_CASH. Variance dihitung sistem; variance nonzero wajib reason dan approval. Adjustment hanya melalui D8A serta D7/D8 yang terkait.

### Domain G — 23 tabel

business_settings, business_setting_versions, document_number_sequences, receipt_templates, receipt_template_versions, receipt_documents, reminder_rules, reminder_instances, reminder_delivery_attempts, notifications, notification_delivery_logs, message_templates, communication_logs, attachments, order_attachments, incident_attachments, payment_attachments, attachment_revisions, backup_jobs, backup_files, restore_jobs, export_jobs, data_export_files.

Keputusan teknis:
- G1–G3 adalah tabel kanonis; legacy A8–A10 tidak dibuat.
- G3 next_number monotonik. Increment dan insert dokumen satu transaksi. Nomor committed tidak dipakai ulang; gap boleh terjadi.
- G6 hanya ORDER_RECEIPT dan PAYMENT_RECEIPT pada MVP. OTHER dilarang sampai source FK eksplisit ada.
- G6 menyimpan immutable document_snapshot dan template_version_id.
- G13 memeriksa consent MARKETING terakhir. promotion_communication_id tetap NULL sampai E26 dimigrasikan.
- G14 storage_path adalah relative path di app-private storage. SAF URI bukan lokasi permanen. Import: copy file → checksum → simpan metadata ACTIVE; jika metadata gagal, bersihkan file hasil copy.
- G22 ditambah attachment_id nullable dan composite FK ke G14 agar backup dapat membuktikan file lampiran mana yang disertakan.
- Backup FULL wajib berisi database, manifest, dan seluruh attachment ACTIVE; tidak boleh COMPLETE jika ada attachment MISSING.
- G18/G19 ditunda sampai parent Domain F tersedia.

## 3. Dependensi tertunda

| Identitas | Parent belum tersedia | Perlakuan |
|---|---|---|
| D20 supplier_payments | F6 suppliers | Belum dibuat. D7 supplier_payment_id dicadangkan tetapi insert source ditolak sampai F6 ada dan FK D7 ditambahkan lewat rebuild. |
| G18 asset_attachments | F19 business_assets | Migration setelah Domain F. |
| G19 maintenance_attachments | F22 maintenance_records | Migration setelah Domain F. |
| G13 promotion_communication_id | E26 promotion_communications | Tetap NULL sampai E26 tersedia; migration berikutnya menambah FK. |

Tidak ada FK lokal ke tabel SERVER. Tidak ada tabel SERVER dibuat di Android.

## 4. Urutan migration Room

| Versi | Perubahan |
|---|---|
| v5 → v6 | Rebuild/harden A1–A5 dan A11 tanpa kehilangan data; buat A6/A7 |
| v6 → v7 | Buat B1–B15 |
| v7 → v8 | Buat C1–C15 |
| v8 → v9 | Buat D1–D19A dan D21–D23; D20 ditunda |
| v9 → v10 | Buat G1–G17 dan G20–G25; G18/G19 ditunda |

**Prasyarat kritis:** Room v5 adalah baseline kode yang ditemukan, tetapi schema export 5.json tidak ditemukan di repository. Sebelum menulis Migration v5→v6, pulihkan/generate schema v5 dari source/build Room yang benar. Jangan mengarang schema v5 dan jangan memakai fallbackToDestructiveMigration.

Rebuild v5→v6 harus: ambil schema v5 otoritatif; buat tabel _new; copy dengan mapping eksplisit; validasi row count/PK/UNIQUE/enum/orphan; drop tabel lama child-first; rename tabel; pasang index/trigger; buat A6/A7; jalankan foreign_key_check dan Room schema validation sebelum commit.

Schema export v6–v10 harus dihasilkan oleh Room compiler dari Entity aktual, bukan ditulis manual. Migration belum boleh dinyatakan PASS sebelum fresh install dan upgrade fixture v5 diuji.

## 5. Kontrak transaksi wajib

- Create order: cek idempotency key/hash → ambil G3 sequence → insert B10 → insert minimal satu B11 → insert B12/snapshot → hitung total → commit.
- Confirm payment: D3 PENDING → insert D7 → insert D8 → alokasi D4/D5/D6 dan ledger terkait → validasi total alokasi → set D3 CONFIRMED → update status B10 → settlement COMPLETED → commit.
- Deposit/credit top-up: D5/D6 + D16/D19 TOP_UP dipasangkan dalam transaksi yang sama dengan deferred FK. Tidak ada D7/D8 kedua.
- Use deposit/credit: insert D16/D19 PAYMENT OUT, validasi saldo tidak negatif dan customer/order cocok, update piutang/order, settlement atomik.
- Account transfer: D21 PENDING → D7 ACCOUNT_TRANSFER → dua D8 OUT/IN → D21 COMPLETED → commit.
- Cash count: snapshot saldo ledger dan hasil hitung dalam satu transaksi → variance nonzero perlu approval OWNER → D8A → D7/D8 → D8A POSTED → D23 ADJUSTED.
- Backup FULL: copy DB dan semua file ACTIVE → checksum → manifest + mapping G22 → validasi → G21 COMPLETED.

## 6. Validasi DDL awal

Validasi lokal memakai Python sqlite3 pada SQLite 3.46.1, schema in-memory:

| Pemeriksaan | Hasil |
|---|---:|
| CREATE TABLE | 86 tabel berhasil |
| Index | 141 |
| Trigger | 181 |
| PRAGMA foreign_key_check | 0 pelanggaran |
| Behavioral smoke test terpilih | PASS |

Smoke test mencakup last active owner, sesi aktif per device, audit append-only, cross-tenant FK, source XOR rework, payment D7/D8, order allocation, deferred D5–D16 pairing, deposit transfer pair, account transfer pair, cash-count adjustment, SAF URI rejection, receipt immutability, consent promosi, backup FULL attachment mapping, dan export completion.

**Batas hasil:** ini validasi struktur dan smoke test pada SQLite desktop 3.46.1. Ini BUKAN bukti Room migration, Room schema validation, DAO, Android concurrency, atau build aplikasi lulus. TECH-VERIFY tetap OPEN.

## 7. Gate sebelum implementasi kode

Fresh install; upgrade fixture dari versi sebelumnya; foreign_keys aktif; foreign_key_check kosong; Room schema validation; tenant-negative tests; negative tests CHECK/UNIQUE; concurrency/retry tests G3/B10/D3-D8/D16-D19/D17/D19A/D21/B14-B15; crash/rollback test transaksi multi-tabel; backup/restore dengan file hilang/rusak; uji perangkat Android fisik untuk restart paksa, offline, storage penuh, dan upgrade database berisi data.

**Status akhir:** target fisik A/B/C/D/G ditetapkan dan lulus validasi struktur SQLite awal. Implementasi Room dan migration BELUM DILAKUKAN. Global schema freeze tetap menunggu dependensi lintas-domain dan TECH-VERIFY Android.

## Catatan artefak yang dibackup
PR ini membackup kontrak schema, kamus data, ERD, urutan migration, test matrix, dan laporan hasil validasi. Source SQL DDL lengkap yang dipakai untuk menghitung 86 tabel/141 index/181 trigger belum disimpan sebagai file .sql terpisah di repository. Karena itu hasil validasi bersifat bukti sesi kerja, belum reproducible dari checkout repository. Sebelum menyatakan paket DDL siap implementasi, source SQL harus dibentuk sebagai artefak versioned dan menjalani ulang seluruh validasi dari file repository. Tidak ada klaim bahwa Room migration sudah dibuat.


## Koreksi status source DDL dan versi migration — 15 Desember 2026

Source rekonstruksi D/G kini tersedia di `docs/sqlite/`; catatan lama pada dokumen ini yang menyatakan source SQL belum disimpan sudah superseded. File tersebut merupakan rekonstruksi audit, bukan source Room atau migration.

Tabel migration v8→v9 dan v9→v10 pada bagian historis dokumen ini adalah rencana lama dan tidak boleh dipakai. Baseline aktif yang mengikat:
- Room v11 aktif.
- v11→v12 Domain D.
- v12→v13 G1/G2.
- v13→v14 G4/G5/G6/G14 + G3 trigger allowlist update.
Ikuti `docs/DATABASE_PHYSICAL_SPECIFICATION.md` dan `docs/LOCAL_DATABASE_MIGRATION_PLAN_V5_V10.md` untuk urutan aktif. DEC-139 customer_number tetap tanpa slot migration; jangan sisipkan ke v11→v14.

DDL rekonstruksi dan validator diperbarui, tetapi belum dijalankan ulang setelah koreksi. Tidak ada klaim Room migration, schema export, CI, atau physical TECH-VERIFY PASS.
