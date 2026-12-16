# DOC-033 — Spesifikasi Fisik Database Domain G

**Tanggal:** 10 Desember 2026  
**Status:** G3 PHYSICAL SPECIFICATION LOCKED (DEC-137); implementation and automated verification PASS on current `main`; physical-device acceptance OPEN. G1/G2 and remaining Domain G tables retain their own specification/TECH-VERIFY status.  
**Cakupan:** 25 tabel LOCAL G1–G25. G1–G3 adalah pemilik kanonis pengaturan dan nomor dokumen; A8–A10 hanya legacy pointer dan bukan tabel fisik.

## 1. Prinsip dan keputusan yang mengikat

- G1 business_settings, G2 business_setting_versions, dan G3 document_number_sequences dimiliki Domain G/LOCAL (DEC-OPEN-13 dan DEC-075). Jangan membuat duplikat A8–A10.
- G2 version immutable; perubahan pengaturan tidak mengubah transaksi historis.
- G3 nomor dokumen dialokasikan atomik; nomor yang telah diterbitkan tidak digunakan ulang, termasuk order dibatalkan.
- G4/G5 template nota terpisah dari G6 receipt_documents snapshot. Nota lama tidak dirender ulang dari template terbaru.
- G14 attachments menyimpan metadata; file berada di storage, bukan BLOB SQLite. Android SAF URI/path dapat kehilangan izin atau file berpindah; pemeriksaan keberadaan file wajib.
- Backup yang lengkap mencakup database, lampiran yang tersedia, manifest, checksum, format version, dan antrean sync yang perlu dipertahankan. Backup/restore terenkripsi dan retensi masih terikat DEC-OPEN-08/09.
- Restore harus preflight, checksum validation, identitas usaha, compatibility, key recovery, explicit confirmation, staging, integrity check, dan safe switch; backup rusak tidak boleh menimpa database aktif.
- Ekspor data tetap tersedia meski langganan berakhir.
- WhatsApp intent opened bukan pesan terkirim; hanya CONFIRMED_SENT manual yang dihitung sebagai sent.
- G13 promotion_communication_id adalah satu-satunya FK G13→E26; E26 tidak menyimpan FK balik ke G13 (DEC-089).

## 2. Inventaris 25 tabel

| ID | Tabel | DB | Klasifikasi |
|---|---|---|---|
| G1 | business_settings | LOCAL | MVP Inti |
| G2 | business_setting_versions | LOCAL | MVP Inti |
| G3 | document_number_sequences | LOCAL | MVP Inti |
| G4 | receipt_templates | LOCAL | MVP Inti |
| G5 | receipt_template_versions | LOCAL | MVP Inti |
| G6 | receipt_documents | LOCAL | MVP Inti |
| G7 | reminder_rules | LOCAL | MVP Inti |
| G8 | reminder_instances | LOCAL | MVP Inti |
| G9 | reminder_delivery_attempts | LOCAL | MVP Inti |
| G10 | notifications | LOCAL | MVP Inti |
| G11 | notification_delivery_logs | LOCAL | MVP Inti |
| G12 | message_templates | LOCAL | MVP Inti |
| G13 | communication_logs | LOCAL | MVP Inti |
| G14 | attachments | LOCAL | MVP Inti |
| G15 | order_attachments | LOCAL | MVP Inti |
| G16 | incident_attachments | LOCAL | MVP Inti |
| G17 | payment_attachments | LOCAL | MVP Inti |
| G18 | asset_attachments | LOCAL | MVP Lanjutan |
| G19 | maintenance_attachments | LOCAL | MVP Lanjutan |
| G20 | attachment_revisions | LOCAL | MVP Inti |
| G21 | backup_jobs | LOCAL | MVP Inti |
| G22 | backup_files | LOCAL | MVP Inti |
| G23 | restore_jobs | LOCAL | MVP Inti |
| G24 | export_jobs | LOCAL | MVP Inti |
| G25 | data_export_files | LOCAL | MVP Inti |

## 3. Konvensi fisik umum

- Semua tabel tenant-scoped memiliki PK id TEXT UUID dan business_id TEXT NOT NULL; candidate key UNIQUE(business_id,id).
- FK tenant-aware menggunakan business_id; transaksi/dokumen/histori RESTRICT. Jangan cascade-delete bukti, lampiran, atau dokumen.
- JSON TEXT harus memiliki schema/version yang tervalidasi; jangan menyimpan seluruh konfigurasi usaha dalam satu JSON besar.
- Enum/status dan flag dibatasi CHECK; timestamp Unix milliseconds; file_size_bytes>=0; checksum SHA-256 memiliki format dan panjang yang tervalidasi.
- Index semua FK child wajib. Index tambahan mengikuti query aktual dan EXPLAIN QUERY PLAN.

## 4. Kontrak fisik per tabel

### G1 business_settings
Kolom: id, business_id, setting_key, setting_value, value_type, updated_by_user_id?, updated_at. UNIQUE(business_id,id), UNIQUE(business_id,setting_key). FK business A1 dan nullable actor A2. CHECK value_type STRING/NUMBER/BOOLEAN/JSON; setting_key nonempty. Value divalidasi terhadap allowlist dan schema key aktif; validasi UI saja tidak cukup. Credential/token/secret/PIN dilarang. Untuk M1-07 allowlist hanya `business.operating_hours` dengan `value_type=JSON`, default `{"schema_version":1,"configured":false,"days":{}}`, dan kontrak lengkap pada DOC-044. Timezone tidak disimpan di G1 karena sudah menjadi `businesses.business_timezone` pada A1.

### G2 business_setting_versions
Kolom fisik: id, business_id, setting_key, version_number, setting_value_snapshot, effective_from, changed_by_user_id?, change_reason?, created_at. UNIQUE(business_id,id), UNIQUE(business_id,setting_key,version_number). FK business A1 dan actor A2 nullable. Tidak wajib FK ke G1: snapshot historis harus tetap bertahan walau current setting berubah atau tidak lagi aktif. CHECK version_number>0. G2 benar-benar append-only: UPDATE dan DELETE ditolak trigger. `effective_until` bukan kolom fisik; rentang akhir versi diturunkan dari `effective_from` versi berikutnya pada business/key yang sama. Perubahan G1 dan insert G2 wajib satu transaksi pada satu repository/DAO transaction. Trigger `trg_g1_current_matches_latest_version` hanya memvalidasi kecocokan ketika G1 di-update; trigger saat ini belum mencegah insert G2 yang berdiri sendiri sehingga belum membuktikan atomic pairing pada level database. Karena itu seluruh write G1/G2 harus melalui satu API repository transaksional, direct SQL write dilarang, dan integration test wajib membuktikan rollback serta tidak adanya current/history mismatch. Status DB-level pairing guard: TECH-VERIFY OPEN.

### G3 document_number_sequences — physical contract resolved (DEC-075/111/122/127/128/135/136)

Kolom fisik: `id TEXT PK UUIDv4`, `business_id TEXT NOT NULL`, `document_type TEXT NOT NULL`, `period_key TEXT NOT NULL`, `prefix TEXT NULL`, `next_number INTEGER NOT NULL`, `padding_length INTEGER NOT NULL`, `reset_policy TEXT NOT NULL`, `updated_at INTEGER NOT NULL`. Candidate keys: UNIQUE(business_id,id) dan UNIQUE(business_id,document_type,period_key). FK business A1 dengan ON DELETE RESTRICT.

ORDER semantic default: prefix NULL (secara semantik ORD), padding 6, reset MONTHLY. Ini BUKAN SQL DEFAULT untuk semua document_type. Secara fisik hanya `next_number` yang memiliki SQL DEFAULT 1; `padding_length` dan `reset_policy` wajib diberikan eksplisit saat INSERT. Allocator ORDER selalu mengirim nilai konfigurasi efektif. Prefix non-NULL wajib 1–10 karakter ASCII uppercase A–Z/0–9 tanpa whitespace. Padding 1–12. Period key wajib konsisten: NEVER='', YEARLY=YYYY, MONTHLY=YYYY-MM (bulan 01–12). Periode ditentukan dari instant transaksi dengan `businesses.business_timezone`, bukan timezone perangkat.

`next_number` adalah kandidat berikutnya, mulai 1. Nilai tersimpan boleh sampai Long.MAX_VALUE sebagai sentinel exhausted; allocator hanya meng-update ketika `next_number < Long.MAX_VALUE`, lalu mengalokasikan `next_number - 1`. Nomor terbesar yang dapat diterbitkan adalah Long.MAX_VALUE-1. Alokasi increment + insert source document harus satu transaksi; nomor committed tidak pernah dipakai ulang, gap diperbolehkan, dan nomor tidak ditampilkan sebelum commit. Tidak menggunakan SQLite RETURNING.

Trigger installer bersama (fresh DB dan migration) wajib menegakkan allowlist, validasi prefix/padding/period/time/type, identity immutable, next_number strictly increasing, larangan DELETE, dan config freeze lintas seluruh periode setelah satu nomor committed. Konfigurasi `(prefix,padding_length,reset_policy)` tidak boleh berubah; untuk ORDER NULL dan ORD ekuivalen. Saat alokasi pertama menaikkan counter, trigger juga wajib membandingkan konfigurasi dengan seluruh row periode lain untuk business/document_type yang sama, termasuk row yang belum digunakan; jika ada konfigurasi tidak konsisten, alokasi ditolak sampai row-row unused direkonsiliasi. OTHER dinonaktifkan sampai whitelist sumber dan FK disetujui.

Migration v7→v8 membuat G3 saja; tidak bergantung pada H2/E11–E15. M1-08 Component A adalah G3 database/allocator; integrasi idempotency-entitlement-credit-order adalah Component B di M3. Kontrak rinci, trigger semantics, overflow, migration, dan acceptance ada di [M1-08 Document Number Sequence Contract](./M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md).

### G4 receipt_templates
Kolom: id, business_id, template_name, document_type, is_default, status, created_at, updated_at. UNIQUE business/id. CHECK document_type ORDER_RECEIPT/PAYMENT_RECEIPT only; is_default 0/1; status ACTIVE/INACTIVE. Partial UNIQUE (business_id,document_type) WHERE is_default=1 AND status='ACTIVE'. Template lama dinonaktifkan, tidak dihapus bila G5/G6 merujuk.

### G5 receipt_template_versions
Kolom: id, business_id, template_id, version_number, template_config JSON, effective_from, effective_until?, created_by_user_id?, created_at. UNIQUE business/id, UNIQUE(business_id,template_id,version_number). FK G4/A2 tenant-aware. CHECK version_number>0; JSON schema version required; effective_until>effective_from. Immutable setelah dipakai G6.

### G6 receipt_documents
Kolom: id, business_id, document_number, document_type, template_version_id, order_id?, payment_id?, document_snapshot, file_attachment_id?, issued_at, created_by_user_id?. UNIQUE business/id, UNIQUE(business_id,document_number). FK G5, B10 nullable, D3 nullable, G14 nullable, A2 nullable; tenant-aware. CHECK document_type ORDER_RECEIPT/PAYMENT_RECEIPT only dan tepat satu sumber transaksi sesuai jenis: ORDER_RECEIPT → order_id saja; PAYMENT_RECEIPT → payment_id saja. OTHER tidak diizinkan pada MVP; perlu keputusan whitelist dan perubahan skema eksplisit sebelum dapat diaktifkan. Snapshot harus memuat isi final, harga, pembayaran, identitas usaha/pelanggan, template version, dan metadata render. Dokumen terbit immutable; regenerasi memakai snapshot yang sama.

### G7 reminder_rules
Kolom: id, business_id, rule_code, rule_name, target_type, trigger_type, delay_minutes, repeat_interval_minutes?, maximum_repeats?, is_enabled, created_at, updated_at. UNIQUE business/id, business/rule_code. CHECK target_type ORDER/PAYMENT/PICKUP/DELIVERY/OTHER; trigger BEFORE_DUE/AFTER_DUE/STATUS_BASED/SCHEDULED; delay>=0; repeat interval/max repeats positif bila ada; is_enabled 0/1. Jangan membuat aturan yang mengirim komunikasi tanpa consent/policy.

### G8 reminder_instances
Kolom: id, business_id, reminder_rule_id, target_order_id?, target_payment_id?, target_entity_type?, target_entity_id?, scheduled_at, status, repeat_number, created_at. UNIQUE business/id. FK G7, nullable B10 order, nullable D3 payment tenant-aware. CHECK status PENDING/SHOWN/DISMISSED/COMPLETED/CANCELLED; repeat_number>=0. Target order/payment explicit FK; generic target_entity_type/id hanya navigasi dan tidak menggantikan FK untuk objek yang memerlukan integritas. Target shape wajib konsisten dengan G7 target_type. Pengingat untuk order handed over/cancelled atau payment settled/reversed dihentikan.

### G9 reminder_delivery_attempts
Kolom: id, business_id, reminder_instance_id, delivery_channel, attempt_status, attempted_at, error_code?, error_message?. UNIQUE business/id. FK G8. CHECK channel IN_APP/WHATSAPP_INTENT/OTHER; status SUCCESS/FAILED/OPENED/UNKNOWN. OPENED tidak sama dengan CONFIRMED_SENT.

### G10 notifications
Kolom: id, business_id, user_id?, notification_type, title, message, reference_type?, reference_id?, priority, is_read, created_at, read_at?. UNIQUE business/id. FK nullable A2 user. CHECK type ORDER/PAYMENT/REMINDER/SYSTEM/OTHER; priority LOW/NORMAL/HIGH/CRITICAL; is_read 0/1; read_at wajib bila is_read=1. User NULL berarti broadcast ke tenant, bukan global.

### G11 notification_delivery_logs
Kolom: id, business_id, notification_id, channel, delivery_status, attempted_at?, delivered_at?, error_code?. UNIQUE business/id. FK G10. CHECK channel IN_APP/ANDROID_LOCAL/OTHER; status PENDING/DELIVERED/FAILED/UNKNOWN; delivered_at wajib saat DELIVERED. Satu notification dapat memiliki beberapa channel attempt; idempotency perlu pada pasangan notification/channel/attempt identifier jika retry dapat membuat row ganda.

### G12 message_templates
Kolom: id, business_id, template_code, template_name, message_category, message_content, status, created_at, updated_at. UNIQUE business/id, business/template_code. CHECK category OPERATIONAL/PROMOTIONAL; status ACTIVE/INACTIVE. PROMOTIONAL wajib consent B5 saat target dibuat dan sebelum kirim.

### G13 communication_logs
Kolom: id, business_id, customer_id?, message_template_id?, promotion_communication_id?, channel, message_category, message_snapshot, status, prepared_by_user_id?, prepared_at, opened_at?, confirmed_sent_at?. UNIQUE business/id. FK nullable B1 customer, G12 template, E26 promotion communication, A2 actor tenant-aware. CHECK channel WHATSAPP/SMS/OTHER; category OPERATIONAL/PROMOTIONAL; status PREPARED/OPENED/CONFIRMED_SENT/CANCELLED. OPENED requires opened_at; CONFIRMED_SENT requires confirmed_sent_at. Message snapshot immutable. E26 tidak memiliki FK balik ke G13 (DEC-089).

### G14 attachments
Kolom: id, business_id, file_name, mime_type, file_size_bytes, storage_path, checksum_sha256, attachment_type, status, created_by_user_id?, created_at. UNIQUE business/id. FK nullable actor A2. CHECK file_size_bytes>=0; type PHOTO/PAYMENT_PROOF/DOCUMENT/OTHER; status ACTIVE/MISSING/DELETED. `storage_path` adalah path relatif ternormalisasi di app-private managed storage; SAF URI tidak disimpan sebagai path permanen. File yang dipilih melalui SAF harus disalin ke app-private storage sebelum metadata ACTIVE dibuat. Tolak path absolut, URI/scheme, separator Windows, dot-segment, traversal, whitespace tepi, dan separator ganda. File existence/checksum diverifikasi sebelum view/export/backup; jika hilang set MISSING, jangan buat placeholder seolah file valid. Jangan simpan binary besar sebagai BLOB.

### G15 order_attachments
Kolom: id, business_id, order_id, attachment_id, attachment_purpose, created_at. UNIQUE business/id; FK B10/G14 tenant-aware. CHECK purpose CONDITION/OTHER. UNIQUE(business_id,order_id,attachment_id) mencegah link duplikat.

### G16 incident_attachments
Kolom: id, business_id, incident_id, attachment_id, created_at. UNIQUE business/id; FK C13/G14; UNIQUE(business_id,incident_id,attachment_id).

### G17 payment_attachments
Kolom: id, business_id, payment_id, attachment_id, attachment_purpose, created_at. UNIQUE business/id; FK D3/G14; CHECK purpose PROOF/OTHER; UNIQUE business/payment/attachment.

### G18 asset_attachments (MVP Lanjutan)
Kolom: id, business_id, asset_id, attachment_id, created_at. UNIQUE business/id; FK F19/G14; UNIQUE business/asset/attachment.

### G19 maintenance_attachments (MVP Lanjutan)
Kolom: id, business_id, maintenance_record_id, attachment_id, created_at. UNIQUE business/id; FK F22/G14; UNIQUE business/maintenance/attachment.

### G20 attachment_revisions
Kolom: id, business_id, attachment_id, previous_checksum?, new_checksum?, revision_action, reason, changed_by_user_id, created_at. UNIQUE business/id. FK G14/A2. CHECK action REPLACE/DELETE/RESTORE; reason nonempty. Append-only; delete/replace file tidak menghapus histori metadata/revision.

### G21 backup_jobs
Kolom: id, business_id, backup_type, backup_scope, status, started_at?, completed_at?, total_size_bytes?, manifest_checksum?, error_code?, created_by_user_id?, created_at. UNIQUE business/id. CHECK type MANUAL/AUTOMATIC; scope FULL/SELECTIVE; status QUEUED/RUNNING/COMPLETED/FAILED; size>=0. COMPLETED mensyaratkan checksum dan completed_at; backup hanya sukses setelah seluruh scope file terverifikasi.

### G22 backup_files
Kolom: id, business_id, backup_job_id, file_category, file_path, file_size_bytes, checksum_sha256, encryption_version, created_at. UNIQUE business/id; FK G21. CHECK category DATABASE/ATTACHMENT/MANIFEST/SYNC_QUEUE; size>=0; checksum dan encryption_version wajib. File harus benar-benar tersedia dan checksum cocok sebelum job COMPLETED. Manifest memuat identitas usaha, versi format, database/schema version, daftar file, checksum, encryption metadata dan compatibility.

### G23 restore_jobs
Kolom: id, business_id, backup_job_id?, source_manifest_checksum, status, validation_result?, started_at?, completed_at?, initiated_by_user_id, created_at. UNIQUE business/id. FK G21 nullable dan A2 actor. CHECK status PREFLIGHT/VALIDATED/CONFIRMED/RUNNING/COMPLETED/FAILED/ROLLED_BACK. Urutan state monotonic dan terminal; hanya CONFIRMED dapat RUNNING. Restore harus ke staging, integrity check, lalu safe switch; gagal tidak menimpa database aktif. Pemulihan harus mempertimbangkan sync outbox/cursor agar operasi lama tidak diputar ulang sebagai transaksi baru.

### G24 export_jobs
Kolom: id, business_id, export_type, file_format, filter_snapshot, status, requested_by_user_id, started_at?, completed_at?, created_at. UNIQUE business/id. CHECK export_type CUSTOMERS/ORDERS/PAYMENTS/INVENTORY/REPORT/FULL_DATA; file_format CSV/XLSX/PDF; status QUEUED/RUNNING/COMPLETED/FAILED. filter_snapshot JSON versioned; hak ekspor tidak bergantung subscription aktif.

### G25 data_export_files
Kolom: id, business_id, export_job_id, file_name, file_path, file_size_bytes, checksum_sha256, created_at, expires_at?. UNIQUE business/id; FK G24. CHECK size>=0; expires_at>created_at jika ada. File export memiliki retention dan integrity metadata; file tidak menjadi satu-satunya salinan data.

## 5. Transaksi dan relasi lintas-domain

1. Setting update: G1 current value + G2 version insert atomik; G2 append-only.
2. Number allocation: G3 increment + source insert (B10/D3/D10/D12/D21 etc.) atomik. DEC-111 menetapkan nomor committed tidak pernah dipakai ulang dan gap diperbolehkan. Rollback sebelum commit membatalkan increment dan insert sumber dalam transaksi yang sama; nomor committed yang kemudian dibatalkan tetap menjadi gap dan tidak boleh dialokasikan ulang.
3. Receipt: G6 snapshot + G5 version + source B10/D3 FK; document snapshot immutable.
4. Reminder: G8 creation idempotent per rule/target/repeat cycle; stop when target terminal. G9 attempt tidak membuktikan WhatsApp sent.
5. Communication: G13 promotional requires B5 marketing consent; E26→G13 link satu arah sesuai DEC-089.
6. Attachments: G15/G16/G17/G18/G19 links and G14 metadata must be atomically consistent; file write failure must not leave ACTIVE metadata pointing to missing file.
7. Backup: G21/G22 record only after file copied and checksum verified; backup scope includes required DB and attachments, plus sync queue metadata when applicable.
8. Restore: G23 preflight and staging; validate tenant identity, schema compatibility, checksum, encryption key; never replace live DB until integrity and confirmation pass.
9. Export: G24/G25 async/background; paginated queries and file checksums; export right independent of subscription.

## 6. Index minimum kandidat

G1 unique business/setting_key; G2 unique business/setting_key/version; G3 unique business/document_type/period_key; G4 partial default active by document_type; G5 unique template/version; G6 unique document_number and order/payment issued_at; G7 rule_code/status; G8 rule/status/scheduled_at and target FK; G9 reminder_instance/attempted_at; G10 user/read/created_at; G11 notification/status/attempted_at; G12 template_code/category; G13 customer/prepared_at, promotion_communication_id, status; G14 checksum/status/created_at; G15–G19 unique parent/attachment links; G20 attachment/created_at; G21 business/status/created_at; G22 backup_job/category; G23 business/status/created_at; G24 business/status/created_at; G25 export_job/created_at. Verify DAO/query and EXPLAIN QUERY PLAN.

## 7. Open items dan sisa acceptance Domain G

| ID | Temuan | Status |
|---|---|---|
| G-SEQ-01 | No-reuse, gap, dan atomic allocation policy | IMPLEMENTED; automated allocator/migration/trigger test source included in successful current-main CI; physical-device acceptance OPEN |
| G-SEQ-02 | Exact period_key encoding and rendered format | IMPLEMENTED in G3 allocator/contract; automated verification PASS on current-main CI; physical-device acceptance OPEN |
| G-DOC-02 | MVP receipt source whitelist dibatasi ORDER_RECEIPT→B10 dan PAYMENT_RECEIPT→D3 CONFIRMED; OTHER ditolak | SPECIFICATION-RESOLVED — DEC-157/158; runtime/migration TECH-VERIFY OPEN |
| G-REM-03 | G8 generic target_entity_type/id must not replace FK for important targets | REQUIREMENT |
| G-FILE-04 | G14 memakai normalized relative app-private path; SAF import harus copy ke app-private sebelum ACTIVE | SPECIFICATION-RESOLVED — DEC-111/112; filesystem, migration, recovery TECH-VERIFY OPEN |
| G-BACKUP-05 | DEC-OPEN-08 encryption/key recovery and DEC-OPEN-09 retention/deletion remain OPEN | OPEN |
| G-RESTORE-06 | Restore handling of H-L04 outbox, H-L05 cursor, idempotency, and server state reconciliation must be defined with H | CROSS-DOMAIN OPEN |
| G-ATTACH-07 | File writes and metadata rows need atomic compensation/orphan cleanup design | REQUIREMENT |
| G-INDEX-08 | Indexes require DAO query evidence and query plan | TECH-VERIFY OPEN |

Acceptance: settings/version atomicity, sequence concurrency/no duplicate/reuse, historical receipt snapshot, reminder idempotency/terminal stop, consent enforcement, communication semantics, attachment checksum/missing-file/path normalization, backup completeness/encryption, restore corruption/rollback, export integrity, migration preservation, and Android SAF import-copy/offline tests. DEC-OPEN-08/09, G21–G25 security/restore policy, dan Android filesystem behavior tetap gate terpisah.

**Putusan:** ownership G1–G3, G3 period/display format and counter semantics (DEC-128), and snapshot/backup/export principles telah direkonsiliasi. G3 DDL/Room Entity/DAO/allocator/triggers dan migration v7→v8 telah tersedia di repository; automated verification memiliki bukti CI sukses. Physical-device acceptance G3 masih OPEN. DEC-OPEN-08/09 dan beberapa physical contracts Domain G lainnya tetap OPEN. Pernyataan ini tidak mengklaim G1/G2 atau G4–G25 telah diimplementasikan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Sequence, document source whitelist, dan app-private attachment semantics disahkan; backup encryption/key recovery/retention tetap OPEN; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

## Addendum implementasi SQLite — DOC-037

- G22 backup_files ditambah attachment_id nullable + composite FK ke G14 attachments. ATTACHMENT wajib memiliki attachment_id; kategori lain wajib NULL.
- Backup FULL wajib mencakup database, manifest, dan semua attachment ACTIVE; status MISSING menggagalkan backup FULL.
- G14 storage_path relative path app-private. SAF URI tidak disimpan sebagai path permanen.
- G13 promotion_communication_id tetap NULL sampai E26 tersedia; G18/G19 ditunda sampai F19/F22.
- G6 hanya ORDER_RECEIPT dan PAYMENT_RECEIPT pada MVP; OTHER belum boleh dipakai sebelum source FK/whitelist eksplisit tersedia.
- G3 sequence monotonik; alokasi nomor dan insert dokumen satu transaksi; jangan mengandalkan SQLite RETURNING tanpa bukti versi minimum perangkat.


## Addendum M1-07 — kontrak setting dan histori (DOC-044 / DEC-125)

- M1-07 hanya mengaktifkan `business.operating_hours`; tidak ada generic arbitrary key write.
- Default berarti belum dikonfigurasi, bukan usaha tutup.
- Hanya OWNER aktif tenant dapat mengubah; employee ditolak.
- Nilai identik setelah canonicalization adalah no-op tanpa versi baru.
- Perubahan efektif mengubah G1 dan menambah G2 versi berikutnya atomik; A6 audit event berada pada transaksi yang sama sesuai dependency M1-05.
- G2 tidak pernah di-update untuk menutup versi lama. `effective_until` dihitung dari versi berikutnya; seluruh histori tetap immutable.
- Catatan histori 11 Desember 2026 (nomor migration superseded oleh DEC-127): M1-08/G3 menggunakan migration 7→8; M1-07/G1-G2 menggunakan migration 11→12.
- Acceptance M107-01–M107-20 didefinisikan di DOC-044; seluruhnya masih harus diuji. M1-07 belum TECH-VERIFIED.


## Addendum finalisasi nota M5-A — 15 Desember 2026 (DEC-157/158)

### G4 receipt_templates
- Untuk M5-A, document_type hanya ORDER_RECEIPT atau PAYMENT_RECEIPT. OTHER tetap dinonaktifkan sesuai DEC-111/DOC-036.
- Partial UNIQUE satu default ACTIVE per business dan document_type tetap berlaku.
- Template nonaktif tidak dipakai untuk dokumen baru; histori G5/G6 tetap dipertahankan.

### G5 receipt_template_versions
- Setiap versi mempunyai version_number unik per template, effective_from, template_config tervalidasi dengan schema_version, actor, dan timestamp.
- template_config dan identitas versi immutable setelah dibuat. effective_until adalah metadata penutupan versi: boleh diisi satu kali ketika versi baru menggantikan versi lama, tidak boleh diubah lagi. Pemilihan versi untuk dokumen memakai interval effective_from/effective_until dan harus menghasilkan tepat satu versi pada issued_at.
- G6 wajib mereferensikan versi G5 yang sesuai business dan document_type G4. Validasi type compatibility dilakukan melalui composite FK yang tersedia atau trigger DB-side; tidak boleh hanya validasi UI.

### G6 receipt_documents
- Enum M5-A hanya ORDER_RECEIPT dan PAYMENT_RECEIPT; OTHER tidak boleh disimpan.
- CHECK source: ORDER_RECEIPT mewajibkan order_id NOT NULL dan payment_id NULL; PAYMENT_RECEIPT mewajibkan payment_id NOT NULL dan order_id NULL. Tepat satu source wajib.
- ORDER_RECEIPT mengacu ke B10 dan merupakan snapshot informasi pesanan, bukan bukti uang diterima. PAYMENT_RECEIPT mengacu ke satu D3 CONFIRMED; PENDING/REJECTED tidak dapat diterbitkan sebagai nota pembayaran.
- document_number menggunakan G3 RECEIPT. Satu settlement multi-metode dapat menghasilkan beberapa PAYMENT_RECEIPT, masing-masing untuk satu D3.
- document_snapshot wajib menyimpan schema_version, document_type, source ID/nomor, template_id, template_version_id, identitas usaha/pelanggan, rincian harga/pembayaran yang relevan pada waktu terbit, waktu terbit, dan metadata render. Isi snapshot tidak boleh bergantung pada data/template mutable saat reprint.
- G6 INSERT final hanya sekali; UPDATE/DELETE ditolak trigger. Reprint/share/print/PDF menggunakan snapshot tersimpan, tidak membuat dokumen baru kecuali pengguna secara eksplisit menerbitkan dokumen baru.
- file_attachment_id nullable FK tenant-aware ke G14. Karena FK ini ada, G14 harus tersedia sebelum G6 dibuat pada migration M5-A.
- WhatsApp intent opened bukan bukti pesan terkirim. Kegagalan PDF/printer/WhatsApp tidak boleh mengubah snapshot atau mengulang transaksi pembayaran; retry output memakai G6 yang sama.

**Whitelist source final M5-A:** ORDER_RECEIPT → B10 orders; PAYMENT_RECEIPT → D3 payments. Tidak ada polymorphic FK dan tidak ada OTHER.


## Addendum G3/receipt seed — DEC-157/162

- G3 document_type allowlist ditambah sesuai DEC-157: SETTLEMENT, REFUND, RECEIVABLE, DEPOSIT_TRANSFER, CREDIT_TRANSFER, ACCOUNT_TRANSFER, ACCOUNT_ADJUSTMENT, OWNER_FUNDING, CASH_COUNT, SUPPLIER_PAYMENT. ORDER, RECEIPT, PAYMENT, EXPENSE tetap; OTHER tetap disabled. Khusus `DEPOSIT_TRANSFER`, konfigurasi kanonis terkunci mengikuti DEC-163 (`prefix='DTR'`, `padding_length=6`, `reset_policy='NEVER'`, non-overridable, tanpa default `ORDER`).
- Trigger installer kanonis harus menegakkan allowlist baru pada fresh DB dan migration. Migration v7→v8 tetap immutable; pembaruan trigger dilakukan pada v13→v14.
- G6 ORDER_RECEIPT dan PAYMENT_RECEIPT sama-sama menggunakan sequence G3 RECEIPT; tipe dokumen G6 tetap membedakan source. D3A memakai SETTLEMENT; D3 memakai PAYMENT.
- v13→v14 membuat G4 dan G5 version 1 default untuk ORDER_RECEIPT dan PAYMENT_RECEIPT per business existing. Onboarding business baru membuat dua template awal tersebut atomik. Template default tidak boleh berupa placeholder kosong; template_config harus mempunyai schema_version dan layout valid minimum.


## Addendum audit fisik rekonstruksi — 15 Desember 2026

File `docs/sqlite/domain_g_schema_reconstruction.sql` telah dikoreksi terhadap DOC-044/DEC-125/127 dan DEC-157/158:

- G1/G2: key identity immutable, actor update wajib OWNER aktif, version_number consecutive, effective_from strictly increasing, append-only G2, serta G1 current value wajib cocok dengan G2 terbaru pada transaksi yang sama. Allowlist aktif M1-07 hanya business.operating_hours dengan value_type JSON; key lain menunggu milestone/keputusan dan migration yang mengubah allowlist. JSON schema/canonicalization tetap menggunakan managed Room validation; DDL tidak mengasumsikan JSON1 tersedia di seluruh Android SQLite.
- G3: reconstructed trigger allowlist telah diperluas sesuai DEC-157. Migration v7→v8 tetap immutable; installer dan allowlist baru diterapkan pada v13→v14.
- G4: tipe template MVP hanya ORDER_RECEIPT/PAYMENT_RECEIPT.
- G5: versi consecutive, effective_from strictly increasing, config immutable, effective_until hanya boleh diisi sekali tepat pada effective_from versi berikutnya.
- G6: source tepat satu sesuai document_type; template version harus cocok dengan G4/type dan issued_at; PAYMENT_RECEIPT mensyaratkan D3 CONFIRMED; snapshot immutable.
- G14: lowercase SHA-256 dan relative app-private path dipertegas; verifikasi file/checksum tetap filesystem responsibility.

**Batas tetap OPEN:** G21–G25 tidak boleh dianggap aman produksi sebelum DEC-OPEN-08/09 menutup enkripsi, key recovery, retensi/deletion, dan DOC-034/H sync reconciliation menetapkan restore/outbox/cursor semantics. G18/G19 dan G13→E26 tetap deferred sesuai parent.

Status setelah koreksi: **DDL RECONSTRUCTION UPDATED — DESKTOP VALIDATOR NOT YET RE-RUN — ROOM/MIGRATION/DEVICE TECH-VERIFY OPEN**. Ini bukan implementasi G1/G2/G4-G6/G14 pada Room.
