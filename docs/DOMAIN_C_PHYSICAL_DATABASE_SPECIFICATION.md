# DOC-029 — Spesifikasi Fisik Database Domain C

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR M4 CORE setelah audit silang 14 Desember 2026; artefak SQL rekonstruksi TIDAK LULUS sebagai basis implementasi; Room DDL/DAO/migration/runtime TECH-VERIFY OPEN.  
**Sumber kanonis:** `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `BUSINESS_RULES.md`, `DECISION_REGISTER.md` (DEC-086–093, DEC-107, DEC-146–152), DOC-036, DOC-037, serta arsip `domain-c-produksi-ddl-dan-spesifikasi.md`.  
**Cakupan:** 15 tabel LOCAL C1–C15. Tidak membuat DDL, Room Entity/DAO, migration, atau perubahan kode.

## 1. Prinsip dan batas domain

Domain C mengelola proses produksi, tugas, QC, insiden, rework, penyimpanan opsional, dan serah-terima. Domain B tetap pemilik order dan item; Domain D pemilik pembayaran/kompensasi; Domain E pemilik ledger poin/loyalty. C tidak boleh mengubah saldo pembayaran, deposit, kredit, atau poin secara langsung.

Aturan yang mengikat:
- Workflow produksi preset Medium menjadi default (DEC-092). Pemilik hanya mengaktifkan/menonaktifkan tahap yang tersedia; editor bebas workflow bukan MVP.
- Setiap order item menyimpan snapshot workflow/stage saat order dibuat. Perubahan master hanya berlaku pada order baru.
- Tahap, QC, insiden, dan event adalah histori; koreksi ditambah sebagai event/revision baru, bukan menghapus histori.
- QC dilakukan per order item; QC gagal dapat memicu rework pada order asli.
- Partial handover nonaktif secara default; hanya dapat dipakai bila pengaturan usaha mengaktifkannya (DEC-093).
- Total kuantitas handover aktif tidak boleh melebihi kuantitas order item. Status order B10 diselaraskan dalam transaksi yang sama.
- Pada milestone loyalty Domain E di masa depan, poin dapat diberikan paling banyak satu kali setelah seluruh order diserahkan penuh; tidak diberikan per partial handover. DEC-147 menunda aktivasi earning tersebut di luar rilis MVP awal.
- Kompensasi/refund harus dibuat melalui transaksi Domain D; incident resolution saja bukan transaksi keuangan.

## 2. Identitas dan klasifikasi

| ID | Tabel | Database | Klasifikasi |
|---|---|---|---|
| C1 | production_workflows | LOCAL | MVP Inti |
| C2 | production_stages | LOCAL | MVP Inti |
| C3 | order_item_production_stages | LOCAL | MVP Inti |
| C4 | production_stage_events | LOCAL | MVP Inti |
| C5 | tasks | LOCAL | MVP Inti |
| C6 | task_assignees | LOCAL | MVP Inti |
| C7 | quality_checks | LOCAL | MVP Inti |
| C8 | quality_check_findings | LOCAL | MVP Inti |
| C9 | storage_locations | LOCAL | MVP Lanjutan |
| C10 | order_item_storage | LOCAL | MVP Lanjutan |
| C11 | order_handovers | LOCAL | MVP Inti |
| C12 | order_handover_items | LOCAL | MVP Inti |
| C13 | incidents | LOCAL | MVP Inti |
| C14 | incident_events | LOCAL | MVP Inti |
| C15 | rework_jobs | LOCAL | MVP Inti |

Jumlah 15 identitas LOCAL: 13 MVP Inti + 2 MVP Lanjutan. Jangan menaikkan C9/C10 ke MVP inti hanya karena tabelnya ada dalam rancangan.

## 3. Konvensi fisik

- PK semua tabel: `id TEXT` UUID; setiap tabel tenant-scoped memiliki `business_id TEXT NOT NULL`.
- Parent key tenant-aware harus tersedia sebagai UNIQUE sebelum dipakai composite FK. FK child menyertakan `business_id`; jangan mengandalkan FK satu kolom yang tidak membuktikan tenant.
- FK ke B10 `orders`, B11 `order_items`, A2 `users`, serta tabel C lain menggunakan RESTRICT untuk menjaga histori. Akun pegawai dinonaktifkan, bukan dihapus.
- Semua enum/status dan boolean harus dibatasi CHECK sesuai domain kamus data. Integer flag hanya 0/1. Kuantitas wajib positif; timestamp disimpan sebagai Unix milliseconds sesuai DEC-054.
- Tidak menggunakan polymorphic `target_type + target_id`; C5 menggunakan FK eksplisit dan CHECK `task_scope` sesuai DEC-086.
- Agregat lintas baris (kuantitas handover, kapasitas storage, alokasi) tidak dapat dijamin CHECK satu baris; wajib validasi transaksional atomik dan uji konkurensi.
- Histori append-only: event C4/C14, hasil QC dan temuan, handover yang sudah tercatat, serta incident/rework tidak dihapus melalui cascade.

## 4. Kontrak fisik per tabel

### C1 — production_workflows
- Kolom mengikuti Data Dictionary: `id`, `business_id`, `name`, `workflow_type`, `description`, `is_default`, `status`, `version_number`, `created_at`, `updated_at`.
- PK `id`; UNIQUE `(business_id,id)`.
- CHECK workflow_type IN (SIMPLE, MEDIUM, DETAILED, CUSTOM); is_default IN (0,1); status IN (ACTIVE, INACTIVE); version_number > 0.
- Maksimal satu workflow default aktif per business: partial UNIQUE INDEX `(business_id)` WHERE `is_default=1 AND status='ACTIVE'`.
- Workflow/version yang telah direferensikan C2/C3 tidak boleh diubah secara in-place sehingga mengubah histori. Buat versi baru; nonaktifkan versi lama.
- FK business ke A1 businesses, ON DELETE RESTRICT.

### C2 — production_stages
- Kolom: `id`, `business_id`, `workflow_id`, `stage_code`, `stage_name`, `sequence_number`, `is_required`, `is_active`, `created_at`.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,workflow_id,id)`, `(business_id,workflow_id,stage_code)`, `(business_id,workflow_id,sequence_number)`.
- FK `(business_id,workflow_id)` → C1 `(business_id,id)`, RESTRICT.
- CHECK sequence_number > 0; is_required/is_active IN (0,1); stage_code/name tidak kosong.
- Tahap yang sudah dipakai snapshot C3 tidak boleh dihapus; nonaktifkan untuk order baru.
- Indeks tambahan mengikuti FK/query; unique di atas sudah mencakup sebagian prefix.

### C3 — order_item_production_stages
- Kolom: `id`, `business_id`, `order_id`, `order_item_id`, `production_stage_id`, `workflow_id`, `workflow_version`, `stage_code_snapshot`, `stage_name_snapshot`, `sequence_number`, `is_required_snapshot`, `status`, `started_at`, `completed_at`, `updated_at`.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,order_item_id,sequence_number)`.
- Tambahkan candidate key UNIQUE `(business_id,order_id,order_item_id,id)` agar C4 dapat membuktikan snapshot berasal dari order/item yang sama.
- FK `(business_id,order_id,order_item_id)` → B11 `order_items(business_id,order_id,id)`, RESTRICT.
- FK `(business_id,workflow_id,production_stage_id)` → C2 `production_stages(business_id,workflow_id,id)`, RESTRICT.
- CHECK status IN (PENDING, IN_PROGRESS, COMPLETED, SKIPPED); is_required_snapshot IN (0,1); sequence_number/workflow_version > 0.
- Konsistensi waktu: COMPLETED mewajibkan completed_at; PENDING tidak memiliki started_at/completed_at; IN_PROGRESS mewajibkan started_at dan belum completed_at. Finalisasi CHECK harus mengizinkan transisi reopen yang sah.
- Kolom snapshot tidak diperbarui ketika master workflow/stage berubah. Status saat ini boleh berubah hanya bersama event C4 pada satu transaksi.

### C4 — production_stage_events
- Kolom: `id`, `business_id`, `order_id`, `order_item_id`, `order_item_production_stage_id`, `event_type`, `previous_status`, `new_status`, `performed_by_user_id`, `notes`, `created_at`.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,order_id,order_item_id,order_item_production_stage_id)` → C3 `(business_id,order_id,order_item_id,id)` (candidate key ditambahkan pada C3); ini mengikat event ke snapshot dan order/item yang tepat.
- FK actor nullable `(business_id,performed_by_user_id)` → A2 `(business_id,id)`, RESTRICT.
- CHECK event_type IN (STARTED, COMPLETED, SKIPPED, REOPENED); new_status mengikuti enum C3.
- Append-only. Update/delete ditolak pada operasi normal; koreksi adalah event baru. Mutasi status C3 dan insert event C4 wajib satu transaksi.

### C5 — tasks
- Kolom sesuai Data Dictionary, termasuk `task_type`, `task_scope`, empat target nullable eksplisit (`order_id`, `order_item_id`, `order_item_production_stage_id`, `incident_id`), priority/status, due/completion, actor, timestamps.
- PK `id`; UNIQUE `(business_id,id)`.
- Composite FK tenant-aware untuk setiap target: orders, order_items, C3 snapshot, dan C13 incidents. FK actor ke A2 nullable, RESTRICT.
- CHECK task_type IN (PRODUCTION, QC, HANDOVER, FOLLOW_UP, OTHER); task_scope IN (GENERAL, ORDER, ORDER_ITEM, PRODUCTION_STAGE, INCIDENT); priority IN (LOW, NORMAL, HIGH, URGENT); status IN (PENDING, IN_PROGRESS, COMPLETED, CANCELLED).
- CHECK eksklusivitas target: GENERAL = semua target NULL; ORDER = hanya order_id; ORDER_ITEM = hanya order_item_id; PRODUCTION_STAGE = hanya C3 id; INCIDENT = hanya incident_id.
- CHECK completed_at terisi jika COMPLETED; tidak mengubah task menjadi histori yang dapat dihapus.
- Indeks: `(business_id,status,due_at)`, `(business_id,task_scope,status)`, dan FK target yang dipakai query/DAO. Tambahkan hanya setelah EXPLAIN QUERY PLAN.

### C6 — task_assignees
- Kolom: `id`, `business_id`, `task_id`, `user_id`, `assigned_by_user_id`, `assigned_at`, `unassigned_at`, `status`.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,task_id)` → C5; FK `(business_id,user_id)` dan nullable assigned_by_user_id → A2 users; RESTRICT.
- CHECK status IN (ACTIVE, COMPLETED, REMOVED); assigned_at wajib; unassigned_at >= assigned_at jika terisi.
- Partial UNIQUE INDEX `(business_id,task_id,user_id)` WHERE status='ACTIVE' mencegah penugasan aktif ganda; histori penugasan lama tetap ada.
- Indeks `(business_id,user_id,status)` untuk daftar tugas pegawai.

### C7 — quality_checks
- Kolom: `id`, `business_id`, `order_id`, `order_item_id`, `attempt_number`, `check_status`, `checked_by_user_id`, `checked_at`, `notes`, `created_at`.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,order_item_id,attempt_number)`.
- Tambahkan candidate key UNIQUE `(business_id,order_id,order_item_id,id)` untuk C15 bila QC dijadikan sumber rework yang harus cocok pada order/item.
- Composite FK `(business_id,order_id,order_item_id)` → B11; FK checker `(business_id,checked_by_user_id)` → A2; RESTRICT.
- CHECK attempt_number > 0; check_status IN (PASS, FAIL).
- QC baru mendapat attempt_number berikutnya secara atomik; hasil lama tidak ditimpa. Indeks `(business_id,order_item_id,checked_at)`.

### C8 — quality_check_findings
- Kolom: `id`, `business_id`, `quality_check_id`, `finding_code`, `finding_type`, `description`, `severity`, `resolution_status`, `resolution_notes`, `resolved_by_user_id`, `resolved_at`, `created_at`.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,quality_check_id)` → C7 `(business_id,id)`; nullable resolved_by_user_id → A2.
- CHECK finding_type IN (STAIN, DAMAGE, COLOR, ODOR, OTHER); severity IN (LOW, MEDIUM, HIGH); resolution_status IN (OPEN, RESOLVED, ACCEPTED).
- CHECK resolved_at dan resolved_by_user_id wajib saat status RESOLVED/ACCEPTED; aturan harus mengizinkan ACCEPTED tanpa tindakan perbaikan jika keputusan bisnis mendukung.
- Temuan tidak dihapus saat QC baru dibuat; indeks `(business_id,quality_check_id)`.

### C9 — storage_locations (MVP Lanjutan)
- Kolom sesuai Data Dictionary: id, business_id, location_code, location_name, description, status, created_at, updated_at.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,location_code)`.
- FK business ke A1; CHECK status IN (ACTIVE, INACTIVE); code/name tidak kosong.
- Lokasi yang telah direferensikan C10 tidak dihapus; status INACTIVE untuk menutup pemakaian baru.

### C10 — order_item_storage (MVP Lanjutan)
- Kolom: id, business_id, order_id, order_item_id, storage_location_id, quantity, stored_at, removed_at, stored_by_user_id, removed_by_user_id, notes.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,order_id,order_item_id)` → B11; FK lokasi `(business_id,storage_location_id)` → C9; actor nullable ke A2.
- CHECK quantity > 0; removed_at >= stored_at bila terisi.
- Total kuantitas aktif yang ditempatkan tidak boleh melampaui kuantitas belum diserahkan. Validasi atomik pada insert/move/remove; bukan CHECK tunggal.
- Riwayat lokasi tidak dihapus. Indeks `(business_id,order_item_id,removed_at)` dan `(business_id,storage_location_id,removed_at)`.

### C11 — order_handovers
- Kolom sesuai Data Dictionary: id, business_id, order_id, handover_number, recipient_name, recipient_relation, handover_status, payment_override_used, override_reason, handed_over_by_user_id, handed_over_at, notes, created_at.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,order_id,handover_number)`.
- FK `(business_id,order_id)` → B10; FK actor `(business_id,handed_over_by_user_id)` → A2; RESTRICT.
- Tambahkan UNIQUE `(business_id,order_id,id)` sebagai candidate key agar C12 memastikan handover berada pada order yang sama.
- CHECK handover_status IN (COMPLETED, CANCELLED); payment_override_used IN (0,1); override_reason wajib bila override=1.
- Handover yang dibatalkan tetap disimpan dan tidak dihitung pada agregat aktif; pembatalan harus membuat jejak koreksi/audit.
- handover_number dialokasikan atomik per order; UNIQUE mencegah duplikasi.

### C12 — order_handover_items
- Kolom: id, business_id, handover_id, order_id, order_item_id, quantity_handed_over, notes, created_at.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,order_id,handover_id,order_item_id)` — one aggregate detail row per order item per handover.
- FK `(business_id,order_id,handover_id)` → C11 `(business_id,order_id,id)` (candidate key di C11); FK `(business_id,order_id,order_item_id)` → B11.
- CHECK quantity_handed_over > 0.
- Jumlah aktif per item = SUM kuantitas C12 pada handover COMPLETED; harus <= kuantitas pesanan. Gunakan satu transaksi untuk validasi, insert detail, ubah status B10 dan mencatat handover header.
- Partial hanya jika DEC-093 aktif. Jika tidak aktif, setiap handover harus menyelesaikan seluruh kuantitas tersisa.
- Indeks `(business_id,order_item_id)` dan `(business_id,order_id)`.

### C13 — incidents
- Kolom sesuai Data Dictionary: id, business_id, order_id, nullable order_item_id, incident_number, incident_type, severity, description, reported_by_user_id, assigned_to_user_id, status, resolution_summary, resolved_by_user_id, resolved_at, created_at, updated_at.
- PK `id`; UNIQUE `(business_id,id)`, `(business_id,order_id,id)`, `(business_id,incident_number)`.
- FK `(business_id,order_id)` → B10; jika order_item_id terisi, composite FK `(business_id,order_id,order_item_id)` → B11; nullable actors → A2.
- CHECK incident_type IN (DAMAGE, LOST, STAIN, COLOR_BLEED, MISMATCH, OTHER); severity IN (LOW, MEDIUM, HIGH); status IN (OPEN, INVESTIGATING, RESOLVED, CLOSED).
- CHECK resolved_at terisi untuk status RESOLVED/CLOSED sesuai lifecycle final; tidak mengubah payment/order secara otomatis.

### C14 — incident_events
- Kolom: id, business_id, incident_id, event_type, previous_status, new_status, description, decision_type, performed_by_user_id, created_at.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,incident_id)` → C13; nullable actor → A2; RESTRICT.
- CHECK event_type IN (REPORTED, ASSIGNED, INVESTIGATED, DECISION, RESOLVED, CLOSED, REOPENED).
- Append-only; setiap perubahan lifecycle menambah event. Keputusan yang memerlukan refund/kompensasi harus memanggil transaksi Domain D dalam alur terpisah tetapi terkoordinasi; jangan mengedit ledger dari C.

### C15 — rework_jobs
- Kolom: id, business_id, order_id, order_item_id, nullable incident_id, nullable source_quality_check_id, rework_type, description, status, assigned_to_user_id, created_by_user_id, completed_at, created_at.
- PK `id`; UNIQUE `(business_id,id)`.
- FK `(business_id,order_id,order_item_id)` → B11.
- Nullable incident FK harus mengikat order yang sama: `(business_id,order_id,incident_id)` → C13 `(business_id,order_id,id)`.
- Nullable QC FK harus mengikat item yang sama: `(business_id,order_id,order_item_id,source_quality_check_id)` → C7 `(business_id,order_id,order_item_id,id)` (candidate key ditambahkan di C7).
- Minimal salah satu source incident atau source_quality_check_id wajib terisi; CHECK satu baris. Jika kedua sumber diizinkan sekaligus, keduanya harus terkait order/item yang sama.
- Nullable assigned_to_user_id dan created_by_user_id → A2 users, RESTRICT.
- CHECK rework_type IN (REWASH, REPROCESS, REPAIR, OTHER); status IN (PENDING, IN_PROGRESS, COMPLETED, CANCELLED); completed_at wajib saat COMPLETED.
- Rework tetap pada order asli; tidak membuat order/kredit/poin baru. Indeks `(business_id,order_item_id,status)`.

## 5. Transaksi lintas-domain wajib

1. **Create order (B → C):** setelah B10/B11 berhasil disimpan, snapshot C3 untuk setiap order item dibuat dari workflow aktif dan versi stage yang sama. Order dan snapshot dibuat dalam transaksi lokal yang konsisten; gagal membuat snapshot berarti rollback order.
2. **Stage transition:** validasi transisi, update status C3 dan append C4 atomik. Tidak boleh event sukses tanpa perubahan status terkait atau sebaliknya.
3. **QC fail → rework:** insert C7/C8, C15, task/assignee jika dibutuhkan, serta event C4/C14 yang relevan dalam transaksi lokal yang sama; tidak ada order baru.
4. **Handover:** validasi status/izin pembayaran B-D, DEC-093, kuantitas sisa, insert C11/C12, hitung agregat aktif, update B10 order_status; seluruhnya atomik. Jika gagal satu langkah, rollback semuanya.
5. **Full handover source fact:** setelah kuantitas seluruh item terpenuhi dan status B10 menjadi HANDED_OVER, C menyimpan fakta durable melalui C11/C12 dan B10. Domain E dapat merekonsiliasinya pada milestone loyalty mendatang dan menerbitkan paling banyak satu grant per business/order setelah kebijakan disahkan. Berdasarkan DEC-147, tidak ada grant poin pada rilis MVP awal; C tidak menulis ledger E.
6. **Incident compensation:** C14 menyimpan keputusan; refund/credit/payment adjustment harus dicatat oleh Domain D dan tidak boleh dianggap selesai hanya karena incident ditutup.

## 6. Index minimum kandidat

- C1 partial unique default aktif (wajib).
- C2 unique keys di atas; FK workflow.
- C3 `(business_id,order_id,order_item_id)` dan `(business_id,order_item_id,sequence_number)`.
- C4 `(business_id,order_item_production_stage_id,created_at)` dan `(business_id,order_id,order_item_id,created_at)`.
- C5 `(business_id,status,due_at)`, `(business_id,task_scope,status)`; target-FK indexes sesuai query.
- C6 partial unique active assignment dan `(business_id,user_id,status)`.
- C7 `(business_id,order_item_id,checked_at)`; unique attempt sudah melayani lookup prefix.
- C8 `(business_id,quality_check_id)`.
- C9 unique business/location_code.
- C10 `(business_id,order_item_id,removed_at)`.
- C11 unique order/handover_number.
- C12 `(business_id,order_item_id)`.
- C13 unique business/incident_number dan `(business_id,order_id,status)`.
- C14 `(business_id,incident_id,created_at)`.
- C15 `(business_id,order_item_id,status)`.

Semua index di atas adalah kandidat spesifikasi. Finalisasi terhadap query DAO dan EXPLAIN QUERY PLAN sebelum DDL; hindari duplikasi index yang sudah tercakup UNIQUE.

## 7. Migration dan acceptance

- Domain C berada di LOCAL/Room; migration harus eksplisit, non-destruktif, menjaga order dan event lama. Jangan membuat migration sebelum target schema version dan baseline schema export aktual tersedia.
- Fresh install dan setiap jalur upgrade harus menghasilkan FK/unique/index/triggers identik.
- Aktifkan `PRAGMA foreign_keys=ON` pada setiap koneksi SQLite dan buktikan dengan instrumentation test.
- Uji tenant-negative untuk setiap FK; mismatch business/order/item/workflow/incident/user harus ditolak.
- Uji duplicate default workflow, stage_code/sequence, assignment aktif, handover_number, incident_number, QC attempt.
- Uji snapshot tidak berubah ketika workflow master diedit/nonaktif.
- Uji transisi stage, append-only event, QC berulang, rework, partial handover default-off/on, over-handover, cancellation handover, rollback, dan race dua perangkat/proses.
- Uji full handover menyimpan fakta durable C11/C12 + B10; M4 tidak menerbitkan poin. Uji rekonsiliasi grant satu kali menjadi acceptance milestone Domain E mendatang; partial handover tidak eligible dan rework tidak memicu order/kredit/poin baru.
- Uji incident refund/kompensasi hanya melalui Domain D.

## 8. Temuan audit dan item yang belum boleh dianggap tertutup

| ID | Temuan | Status |
|---|---|---|
| C-FK-01 | C3 perlu candidate key (business_id,order_id,order_item_id,id) agar C4 event mengikat snapshot ke pasangan order/item | RECOMMENDED — review |
| C-FK-02 | C11 perlu candidate key (business_id,order_id,id) dan C12 wajib FK ke handover pada order yang sama | RECOMMENDED — review |
| C-FK-03 | C7 perlu candidate key (business_id,order_id,order_item_id,id) untuk source QC C15 | RECOMMENDED — review |
| C-FK-04 | C15 incident/QC source harus terikat ke order/item yang sama; sumber pemicu minimal satu harus dipastikan | RECOMMENDED — review |
| C-AGG-01 | Over-handover, storage capacity, dan QC attempt sequence adalah validasi lintas-baris atomik | REQUIREMENT |
| C-STATUS-01 | B10 order_status, C11/C12 handover, dan DEC-093 harus diperbarui satu transaksi | REQUIREMENT |
| C-EVENT-01 | C4/C14 dan C3/C13 state mutation harus atomik dan event append-only | REQUIREMENT |

**Catatan status:** rekomendasi candidate key di tabel temuan belum dicatat sebagai keputusan pengguna. Jangan menganggap rekomendasi ini sudah disahkan sampai dicatat pada Decision Register. Dokumen ini bukan DDL final atau TECH-VERIFY PASS.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Candidate keys C3/C7/C11 dan source exclusivity C15 disahkan melalui DEC-107; C9/C10 tetap MVP Lanjutan; TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

## Addendum implementasi SQLite — DOC-037

- C3/C7 candidate key: UNIQUE(business_id,order_id,order_item_id,id); C11 candidate key: UNIQUE(business_id,order_id,id).
- C15/rework wajib tepat satu sumber: incident atau quality_check. Incident boleh order-level atau harus order_item sama; QC harus order/item sama.
- C12 kuantitas handover kumulatif dibandingkan dengan actual_weight_grams untuk KG dan quantity untuk unit lain.
- Handover saat order belum PAID hanya boleh dengan payment_override_used=1, reason tidak kosong, dan pelaksana OWNER aktif.
- C12 hanya menerima item dari handover header COMPLETED.
- Aggregate handover/storage checks harus dijalankan dalam transaksi write-locked.


## Addendum konsolidasi M4 — 14 Desember 2026

Addendum ini menghilangkan ambiguitas dari bagian lama dokumen; jika kalimat sebelumnya berbeda, aturan berikut yang berlaku:

1. C15 wajib memiliki tepat satu sumber: incident_id XOR source_quality_check_id. Kedua kolom NULL atau keduanya terisi adalah invalid. Incident order-level boleh menjadi sumber untuk item dalam order yang sama; incident item-level harus menunjuk item yang sama.
2. Candidate keys C3/C7/C11 dan source exclusivity C15 bukan lagi rekomendasi. DEC-107/DOC-036/DOC-037 menjadikannya persyaratan mengikat. Tabel temuan audit lama yang menyebut RECOMMENDED adalah snapshot historis, bukan status aktif.
3. C12 hanya menerima detail untuk header C11 dengan handover_status COMPLETED.
4. Kuantitas C12 untuk layanan KG adalah actual_weight_grams integer; untuk layanan non-KG adalah quantity integer. Tidak boleh mencampur satuan.
5. Order belum PAID hanya dapat diserahkan dengan payment_override_used=1, override_reason non-empty, dan aktor OWNER aktif. Cashier/Production tidak dapat melakukan override.
6. M4 Core hanya C1–C8 dan C11–C15. C9/C10 tetap MVP Lanjutan.
7. Baseline Room untuk M4 adalah v9 dan target v10, berdasarkan Verification Matrix 14 Desember 2026. Ini tidak mengesahkan migration sebelum source/schema v9 aktual diperiksa.

DOC-049 dan DOC-050 menjadi dokumen finalisasi field/relasi dan implementasi fisik M4 yang merinci kontrak ini. Status runtime/DDL tetap TECH-VERIFY OPEN.


## Addendum idempotensi command Domain C — DEC-146 (14 Desember 2026)

C5 tasks, C7 quality_checks, C11 order_handovers, C13 incidents, dan C15 rework_jobs menambahkan kolom wajib:
- idempotency_key TEXT NOT NULL.
- payload_hash TEXT NOT NULL, SHA-256 lowercase hex dari canonical command payload setelah normalisasi dan tanpa idempotency_key.
- UNIQUE (business_id,idempotency_key) pada masing-masing tabel.

Retry dengan key dan hash sama mengembalikan record/result yang sudah ada tanpa mengulang side effect. Key sama dengan hash berbeda ditolak sebagai conflict. Key dibuat satu kali sebelum command pertama dan dipertahankan lintas retry/process restart. Untuk C11, payload hash mencakup recipient, item/quantity, override/reason, dan semua input yang memengaruhi hasil handover; handover_number baru dialokasikan setelah lookup idempotency.

C8 findings dibuat bersama C7 dalam transaksi yang sama; C12 details dibuat bersama C11. C4/C14 event lifecycle memakai conditional transition terhadap state sebelumnya dan event insert atomik; retry setelah state berubah tidak boleh menambah event kedua. C6 assignment dilindungi unique active (business_id,task_id,user_id).

Kolom dan unique key ini adalah bagian dari kontrak fisik M4 dan harus tercermin pada Data Dictionary, ERD/DDL, Room Entity, migration, dan tests.


## Addendum scope loyalty — DEC-147/148 (14 Desember 2026)

Ketentuan historis pada bagian konseptual yang menyebut pemberian poin setelah full handover tetap menggambarkan kapabilitas produk jangka panjang, bukan aktivasi pada rilis MVP awal. DEC-147 menunda customer/partner point earning dan redemption ke milestone Domain E setelah MVP; DEC-148 juga menunda point earning dari credit-to-perfume exchange. Pada M4, Domain C hanya menyimpan fakta full handover yang durable. Tidak ada point grant, point ledger, atau redemption yang dibuat oleh M4. Domain E mendatang wajib menetapkan formula, eligibility, expiry, reversal, approval, dan idempotency serta merekonsiliasi full handover historis paling banyak satu kali per business/order.


## Addendum idempotency command — DEC-146 (14 Desember 2026)

C5 `tasks`, C7 `quality_checks`, C11 `order_handovers`, C13 `incidents`, dan C15 `rework_jobs` wajib memiliki `idempotency_key TEXT NOT NULL` dan `payload_hash TEXT NOT NULL`, dengan UNIQUE `(business_id,idempotency_key)` pada masing-masing tabel. `payload_hash` adalah SHA-256 lowercase hex atas canonical command payload tanpa key. Key sama + hash sama mengembalikan hasil lama tanpa side effect duplikat; key sama + hash berbeda ditolak sebagai conflict. C8/C12 child rows ikut transaksi parent. C4/C14 lifecycle retry menggunakan conditional state transition + event insert atomik; C6 menggunakan unique active task/user assignment. Key harus dibuat sebelum command pertama dan dipakai ulang setelah retry/process death. Aturan ini mengikat dan melengkapi daftar kolom fisik historis pada §4; DOC-049/DOC-050 menjadi detail finalisasi implementasinya.

## Addendum scope loyalty — DEC-147/148 (14 Desember 2026)

Full handover pada C11/C12 dan B10 adalah fakta durable untuk rekonsiliasi Domain E mendatang. Customer/partner earning dan redemption ditunda di luar rilis MVP awal oleh DEC-147; point earning dari credit-to-perfume exchange ditunda oleh DEC-148. Tidak ada grant/ledger poin pada M4. Kalimat lama di bagian konseptual yang menyebut pemberian poin setelah full handover hanya menggambarkan kapabilitas jangka panjang.


## Addendum workflow/handover stage — DEC-150 (14 Desember 2026)

Workflow Medium stage codes and order: RECEIVED, SORTING, WASHING, DRYING, FINISHING, QC, READY_FOR_PICKUP, HANDED_OVER. HANDED_OVER is mandatory, system-managed, cannot be disabled/skipped/manual-completed, and is excluded from pre-handover readiness. On first committed item handover, C3 transitions PENDING→IN_PROGRESS with C4 STARTED; when active C12 aggregate reaches the full ordered quantity, it transitions to COMPLETED with C4 COMPLETED. If cancellation lowers active quantity below full after completion, transition COMPLETED→IN_PROGRESS with C4 REOPENED and reason. C11/C12 remain source of truth; C3/C4 and B10 must be updated atomically. B10 becomes HANDED_OVER when all items remain full, PARTIALLY_HANDED_OVER when active quantity remains but is incomplete, or READY_FOR_HANDOVER when no active handover quantity remains. DEC-093 only gates new partial handover commands; disabling the setting later does not erase committed partial handover history or rewrite B10 status. Other enabled Medium stages are required and can only be enabled/disabled before order snapshot. SKIPPED is reserved but not an M4 MVP action. CUSTOM means a Medium-derived enabled-stage configuration, not free-form editing. Simple/Detailed composition remains DEC-OPEN-19; legacy order snapshot policy remains DEC-OPEN-20.


## Addendum pembatalan handover — DEC-151 (14 Desember 2026)

Pembatalan C11 wajib memiliki reason non-empty dan dilakukan oleh OWNER aktif atau employee dengan permission A3 eksplisit. Perubahan C11 status ke CANCELLED, pengecualian C12 dari agregat aktif, recalculation C3 HANDED_OVER/C4 dan B10, serta A6 audit actor_type=USER, non-NULL actor_user_id, time, C11 target, action, dan reason harus satu transaksi. Bila C3 dibuka kembali, C4 REOPENED menyimpan actor dan reason. C11/C12 historis tidak dihapus; actor/time pembatalan dicatat di A6 tanpa menambah kolom C11. Retry setelah status CANCELLED adalah no-op dan tidak menggandakan audit/event.


## Addendum C12 detail uniqueness — DEC-152 (14 Desember 2026)

Enforce UNIQUE `(business_id,order_id,handover_id,order_item_id)` on C12. One C11 header stores at most one aggregate detail row per order item; KG quantity is total integer grams for that item in that handover, non-KG quantity is integer units. Child detail is committed with its idempotent C11 parent transaction; no standalone duplicate insert/update/delete is permitted after commit.


## Addendum audit fisik final M4 — 14 Desember 2026

Addendum ini menjadi aturan operasional terbaru bila rincian lama §4 berbeda. DOC-049 dan DOC-050 adalah kontrak field/implementasi M4; DEC-086–088, DEC-107, dan DEC-146–154 tetap mengikat.

1. **Cakupan:** Room v10 hanya C1–C8 dan C11–C15 (13 tabel). C9/C10 tetap di luar M4. Hanya preset Medium yang boleh di-seed/dipilih pada M4; tidak boleh membuat row Simple/Detailed.
2. **C3 lifecycle CHECK:** PENDING mewajibkan started_at dan completed_at NULL; IN_PROGRESS mewajibkan started_at NOT NULL dan completed_at NULL; COMPLETED mewajibkan started_at dan completed_at NOT NULL; SKIPPED (reserved, tidak tersedia sebagai aksi M4) tidak memiliki started_at/completed_at. Reopen COMPLETED→IN_PROGRESS mengosongkan completed_at saat ini, sedangkan event C4 mempertahankan histori completion. Mutasi C3 dan insert C4 wajib atomik.
3. **Idempotensi DEC-146:** C5, C7, C11, C13, C15 wajib memiliki idempotency_key TEXT NOT NULL, payload_hash TEXT NOT NULL, dan UNIQUE(business_id,idempotency_key) masing-masing. Hash adalah SHA-256 lowercase hex atas canonical payload tanpa key. Key+hash sama mengembalikan hasil lama; key sama dengan hash berbeda menghasilkan conflict. C8/C12 child rows ikut transaksi parent.
4. **C8:** RESOLVED dan ACCEPTED wajib memiliki resolved_by_user_id serta resolved_at; resolution_notes merekam keputusan. ACCEPTED bukan PASS dan tidak menghapus temuan.
5. **C11:** payment_override_used=1 hanya untuk OWNER aktif dengan override_reason non-empty dan A6 audit atomik; override tidak mengubah B10.payment_status atau ledger D. Pembatalan memerlukan alasan non-empty, OWNER aktif atau permission A3 eksplisit, serta atomik terhadap C11/C12, C3/C4, B10, dan A6 sesuai DEC-151.
6. **C12:** wajib UNIQUE(business_id,order_id,handover_id,order_item_id). Satu header hanya mempunyai satu baris agregat per order item. Detail hanya boleh dibuat bersama command C11 ketika parent COMPLETED; setelah commit detail tidak boleh diubah/dihapus. Pembatalan header tidak menghapus detail historis; agregat aktif mengecualikan header CANCELLED. Insert/update/cancel/complete harus menjalankan validasi agregat dalam write-locked transaction.
7. **C13:** status RESOLVED/CLOSED mewajibkan resolution_summary, resolved_by_user_id, dan resolved_at. Incident tetap tidak mengubah status pembayaran/order secara otomatis.
8. **C15:** tepat satu sumber (incident_id XOR source_quality_check_id). FK incident mengikat business+order; incident order-level boleh menjadi sumber item rework dalam order sama, sedangkan incident item-level harus cocok ke order_item_id. FK QC mengikat business+order+item. created_by_user_id wajib; rework tetap pada order asli.
9. **Histori:** C4/C14 append-only. C11/C12 tidak dihapus; cancellation adalah koreksi beralasan dan diaudit. Snapshot C3 tidak berubah akibat perubahan master workflow.
10. **Parent schema:** kandidat key A2/B10/B11 pada Room v9 telah diperiksa menurut DOC-050. Pemeriksaan parent tidak membuktikan child C DDL, index, trigger, atau migration.

**Batas bukti:** `docs/sqlite/domain_c_schema_reconstruction.sql` adalah rekonstruksi historis, bukan DDL Room yang dihasilkan dari Entity dan bukan sumber migration. Audit 14 Desember menemukan gap pada artefak tersebut; lihat `DOMAIN_C_FINAL_PHYSICAL_AUDIT.md`. Jangan menyalin artefak itu sebagai Room v10. Kontrak M4 harus diimplementasikan dari DOC-049/DOC-050 dan diverifikasi dengan schema export Room, migration test, serta test runtime.

## Addendum C16 — order_handover_cancellations (DEC-156)

C16 merupakan tabel Domain C / LOCAL untuk menyimpan satu hasil pembatalan handover yang berhasil per C11. Definisi kolom, CHECK, UNIQUE, composite FK, RESTRICT, append-only, replay/conflict, dan transaksi atomik mengikuti addendum C16 pada DECISION_REGISTER dan DATA_DICTIONARY_FINAL. C16 tidak masuk schema v10; implementasinya telah ditambahkan melalui migration v10→v11 pada Room v11.

C16 menautkan tenant+handover ke C11 dan tenant+actor ke A2. Parent candidate keys wajib dibuktikan pada schema v10 sebelum DDL. Jika tidak tersedia, hentikan implementasi dan rancang perubahan parent-key/migration terkontrol; jangan menggunakan FK single-column yang menghilangkan isolasi tenant.

Status: SPECIFICATION APPROVED; migration, Entity/DAO, trigger, repository, tests, schema parity, CI, dan physical verification NOT IMPLEMENTED / OPEN.


**Koreksi status 15 Desember 2026:** schema v10 tetap immutable; C16 terimplementasi pada schema v11 dan CI #710 sukses. Uji upgrade v10 nyata dan uji perangkat masih wajib.