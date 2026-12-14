# DOC-027 — Spesifikasi Fisik Domain A: Identitas, Akses, dan Keamanan Lokal

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED WITH IMPLEMENTATION GAPS.  
**Cakupan:** seluruh identitas fisik A1–A7 dan A11. Dokumen ini adalah kontrak fisik yang harus dipakai untuk implementasi dan TECH-VERIFY; bukan bukti semua tabel/constraint sudah ada di Room.

## 1. Baseline dan sumber

Domain A memiliki 8 identitas fisik LOCAL:
- A1 `businesses`
- A2 `users`
- A3 `user_permissions`
- A4 `user_sessions`
- A5 `registered_devices`
- A6 `audit_logs`
- A7 `onboarding_progress`
- A11 `business_security_settings`

A8–A10 tetap pointer legacy ke G1–G3, bukan tabel A.

Sumber spesifikasi kolom: `DATA_DICTIONARY_FINAL.md`; relasi: `ERD_INDUK_FINAL.md`; implementasi aktual: Room Entity/DAO/`AppDatabase.kt` pada branch main yang diaudit. Data Dictionary adalah kontrak desain; Room schema adalah bukti implementasi yang harus direkonsiliasi, bukan pengganti keputusan desain.

## 2. Audit implementasi Room yang ditemukan

| Tabel | Entity/DAO | Room v5 source | Schema JSON di Git | Status |
|---|---|---|---|---|
| A1 `businesses` | Ada | Ada | 4.json | Implemented; enum/tenant invariants belum lengkap |
| A2 `users` | Ada | Ada | 4.json; v5 adds `must_change_pin` | CHECK role/status/flag belum ditegakkan DB |
| A3 `user_permissions` | Ada | Ada | 4.json | FK/unique/index ada; CHECK is_allowed belum ada |
| A4 `user_sessions` | Ada | Ada | 4.json | Composite FK/index/one-ACTIVE-per-device trigger ada; status/timestamp CHECK belum ada |
| A5 `registered_devices` | Ada | Ada | 4.json | FK/unique/index/one-primary-active trigger ada; enum/boolean CHECK belum ada |
| A6 `audit_logs` | Belum ada | Belum ada | Tidak ada | Desain saja; wajib ditambahkan untuk DEC-091/M1-02 |
| A7 `onboarding_progress` | Belum ada | Belum ada | Tidak ada | Desain saja; fase M1-06 |
| A11 `business_security_settings` | Ada | Ada | 4.json | PK/FK/default/timeout validation trigger ada |

Fakta tambahan:
- `AppDatabase.kt` menetapkan Room version **5** dan migration 4→5 menambahkan `users.must_change_pin INTEGER NOT NULL DEFAULT 0`.
- Repository kini melacak `4.json` dan `5.json`; schema v5 ditambahkan pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534` dan CI #144 lulus. Schema tersebut harus tetap diverifikasi terhadap artifact/build Room otoritatif; jangan membuat snapshot manual.
- `installConstraintTriggers` saat ini membuat trigger satu perangkat utama aktif per business, satu sesi ACTIVE per perangkat, dan validasi timeout A11. Tidak ditemukan trigger yang memvalidasi `users.role`, `users.status`, atau `users.must_change_pin`.
- Callback Room memasang trigger pada fresh create dan onOpen; migration 3→4 juga memasangnya. Constraint yang diwajibkan harus tetap diuji pada fresh install dan seluruh jalur upgrade.

## 3. Kontrak fisik tabel

Semua ID UUID disimpan TEXT; semua timestamp UTC Unix milliseconds INTEGER; boolean SQLite INTEGER 0/1. Semua tabel child menyimpan `business_id` dan tidak boleh memiliki relasi lintas tenant. FK default ON DELETE RESTRICT dan ON UPDATE NO ACTION, kecuali keputusan spesifik menyatakan lain.

### A1 — `businesses`
Kolom (sesuai Data Dictionary):
- `id TEXT NOT NULL PRIMARY KEY`
- `central_business_id TEXT NULL`
- `business_name TEXT NOT NULL`
- `owner_name TEXT NOT NULL`
- `owner_phone TEXT NULL`
- `business_address TEXT NULL`
- `business_status TEXT NOT NULL`
- `registration_status TEXT NOT NULL`
- `identity_verified_at INTEGER NULL`
- `business_timezone TEXT NOT NULL DEFAULT 'Asia/Jakarta'`
- `created_at INTEGER NOT NULL`
- `updated_at INTEGER NOT NULL`

Constraint:
- CHECK `business_status IN ('ACTIVE','INACTIVE','SUSPENDED')`.
- CHECK `registration_status IN ('LOCAL_ONLY','PENDING','VERIFIED','REJECTED')`.
- Tidak ada UNIQUE pada nama/telepon.
- Satu usaha utama per instalasi adalah invariant onboarding/MVP; jangan membuat UNIQUE arbitrer pada kolom yang tidak disediakan.
- Root tenant; tidak memiliki FK ke dirinya sendiri.

Index: PK `id` cukup untuk kontrak saat ini. Index `central_business_id` hanya ditambahkan jika query sync/lookup benar-benar digunakan dan kontrak server diputuskan.

### A2 — `users`
Kolom sesuai Data Dictionary:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `display_name TEXT NOT NULL`
- `phone TEXT NULL`
- `pin_hash TEXT NOT NULL`
- `pin_salt TEXT NOT NULL`
- `role TEXT NOT NULL`
- `status TEXT NOT NULL`
- `created_at INTEGER NOT NULL`
- `last_login_at INTEGER NULL`
- `must_change_pin INTEGER NOT NULL DEFAULT 0`

Constraint:
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,id)` sebagai parent key composite FK.
- CHECK `role IN ('OWNER','EMPLOYEE')`.
- CHECK `status IN ('ACTIVE','INACTIVE')`.
- CHECK `must_change_pin IN (0,1)`.
- Minimal satu OWNER ACTIVE per business. Pencegahan penonaktifan/perubahan role pemilik terakhir harus atomik di repository/transaction; tidak mengasumsikan tepat satu owner.
- Phone tidak unique.
- PIN hanya berupa KDF hash dan salt acak; jangan log atau audit nilai tersebut.

Penerapan constraint: gunakan trigger INSERT/UPDATE bila table rebuild tidak diperlukan; atau CHECK saat table rebuild terencana. Strategi harus sama pada fresh DB dan upgrade. DEC-091 mewajibkan database menolak nilai enum/flag invalid; validasi UI/repository saja tidak cukup.

Index: UNIQUE `(business_id,id)`; tidak menambahkan index phone atau display_name tanpa query pencarian yang terukur.

### A3 — `user_permissions`
Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `user_id TEXT NOT NULL`
- `permission_code TEXT NOT NULL`
- `is_allowed INTEGER NOT NULL`
- `created_at INTEGER NOT NULL`
- `updated_at INTEGER NOT NULL`

Constraint:
- Composite FK `(business_id,user_id) → users(business_id,id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,user_id,permission_code)`.
- CHECK `is_allowed IN (0,1)`.
- Permission sensitif default-deny. Baris yang tidak ada tidak berarti izin diberikan.

Index Room yang sudah ada: UNIQUE `(business_id,user_id,permission_code)`; `(business_id,permission_code)`; `(user_id)`. Pertahankan dulu; evaluasi redundansi `(user_id)` hanya setelah query aktual dan data realistis tersedia.

### A4 — `user_sessions`
Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `user_id TEXT NOT NULL`
- `device_id TEXT NOT NULL`
- `started_at INTEGER NOT NULL`
- `last_activity_at INTEGER NOT NULL`
- `locked_at INTEGER NULL`
- `ended_at INTEGER NULL`
- `status TEXT NOT NULL`

Constraint:
- Composite FK `(business_id,user_id) → users(business_id,id)`, ON DELETE RESTRICT.
- Composite FK `(business_id,device_id) → registered_devices(business_id,id)`, ON DELETE RESTRICT.
- CHECK `status IN ('ACTIVE','LOCKED','ENDED')`.
- State consistency: ACTIVE mensyaratkan `locked_at IS NULL AND ended_at IS NULL`; LOCKED mensyaratkan `locked_at IS NOT NULL AND ended_at IS NULL`; ENDED mensyaratkan `ended_at IS NOT NULL`. Jika implementasi lama memiliki state lain, rekonsiliasi sebelum migrasi.
- Satu sesi ACTIVE maksimal per perangkat per business. Trigger INSERT/UPDATE sudah ada; wajib diuji.
- Satu user dapat mempunyai histori sesi; tidak membatasi satu sesi lintas perangkat.
- Jangan menghapus histori sesi saat logout/deactivate; ubah status dan isi `ended_at`.

Index Room yang sudah ada: `(business_id,user_id)`, `(business_id,device_id)`, `(business_id,device_id,status)`, `(business_id,status)`. Pertahankan dan ukur query plan sebelum mengubah.

### A5 — `registered_devices`
Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `device_name TEXT NOT NULL`
- `device_type TEXT NOT NULL`
- `app_installation_id TEXT NOT NULL`
- `central_device_id TEXT NULL`
- `is_primary INTEGER NOT NULL`
- `status TEXT NOT NULL`
- `registered_at INTEGER NOT NULL`
- `last_seen_at INTEGER NULL`

Constraint:
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,id)` sebagai parent key composite FK.
- UNIQUE `(business_id,app_installation_id)`.
- CHECK `device_type IN ('PHONE','TABLET','OTHER')`.
- CHECK `status IN ('ACTIVE','REVOKED','REPLACED')`.
- CHECK `is_primary IN (0,1)`.
- Maksimal satu perangkat dengan `is_primary=1 AND status='ACTIVE'` per business. Trigger INSERT/UPDATE sudah ada.
- Jangan gunakan IMEI atau identifier perangkat sensitif sebagai kunci.

Index Room yang sudah ada: UNIQUE `(business_id,id)`, UNIQUE `(business_id,app_installation_id)`, dan `(business_id,is_primary,status)`.

### A6 — `audit_logs`
Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `actor_user_id TEXT NULL`
- `actor_type TEXT NOT NULL`
- `action TEXT NOT NULL`
- `entity_type TEXT NOT NULL`
- `entity_id TEXT NOT NULL`
- `before_data TEXT NULL`
- `after_data TEXT NULL`
- `reason TEXT NULL`
- `device_id TEXT NULL`
- `correlation_id TEXT NULL`
- `created_at INTEGER NOT NULL`

Constraint:
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- Conditional tenant-aware FK `(business_id,actor_user_id) → users(business_id,id)`, ON DELETE RESTRICT. Karena `actor_user_id` nullable, SYSTEM/ADMIN dengan NULL tidak melanggar FK.
- CHECK `actor_type IN ('USER','SYSTEM','ADMIN')`.
- CHECK: USER wajib memiliki `actor_user_id`; SYSTEM/ADMIN wajib `actor_user_id IS NULL`.
- `entity_type/entity_id` adalah target audit heterogen, bukan polymorphic FK.
- `device_id` nullable dan tidak diberi FK sampai ERD/DD menyatakan relasi tersebut.
- Append-only pada jalur aplikasi biasa; tidak ada UPDATE/DELETE DAO untuk operasi normal. Retensi/penghapusan khusus menunggu DEC-OPEN-09 dan mekanisme backup/recovery.
- `before_data`/`after_data` adalah JSON terstruktur berversi. Dilarang memasukkan PIN, pin_hash, pin_salt, token, password, atau key.
- Setiap operasi yang diwajibkan DEC-091 harus menyimpan mutasi dan audit event dalam satu transaksi; kegagalan audit me-rollback mutasi.

Index kandidat: `(business_id,created_at)`, `(business_id,entity_type,entity_id,created_at)`, dan `(business_id,actor_user_id,created_at)`. Sebelum dibuat, cocokkan dengan query audit yang benar-benar akan tersedia; jangan menambahkan semua indeks secara otomatis.

### A7 — `onboarding_progress`
Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `step_code TEXT NOT NULL`
- `status TEXT NOT NULL`
- `completed_at INTEGER NULL`
- `updated_at INTEGER NOT NULL`

Constraint:
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- UNIQUE `(business_id,step_code)`.
- CHECK `status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED','SKIPPED')`.
- `completed_at` wajib terisi saat status COMPLETED dan null untuk status yang belum selesai; status SKIPPED dapat menyimpan waktu penyelesaian langkah jika produk memerlukan audit skip, sehingga aturan detailnya harus konsisten dengan event onboarding sebelum CHECK final dipasang.
- Tidak boleh membuat satu baris duplikat untuk step yang sama pada business yang sama.

Index: UNIQUE `(business_id,step_code)` sekaligus mendukung pencarian langkah per business.

### A11 — `business_security_settings`
Kolom:
- `business_id TEXT NOT NULL PRIMARY KEY`
- `idle_timeout TEXT NOT NULL DEFAULT 'FIVE_MINUTES'`
- `background_timeout TEXT NOT NULL DEFAULT 'FIVE_MINUTES'`
- `updated_at INTEGER NOT NULL`

Constraint:
- FK `business_id → businesses(id)`, ON DELETE RESTRICT.
- CHECK kedua timeout IN `('FIVE_MINUTES','TEN_MINUTES','NEVER')`.
- Maksimal satu baris per business dijamin PK.
- Hanya OWNER aktif dengan session lease valid boleh mengubahnya; enforcement otorisasi dilakukan pada repository/transaction, bukan hanya UI.
- Trigger validasi timeout INSERT/UPDATE sudah ada pada source.

Index: PK `business_id` cukup.

## 4. Kontrak transaksi lintas tabel

1. Create employee: validasi OWNER/session/business; insert user dan audit log dalam satu transaksi.
2. Edit employee: hanya `display_name` dan `phone`; audit before/after; satu transaksi.
3. Deactivate employee: update status INACTIVE, end seluruh sesi ACTIVE/LOCKED, insert audit; satu transaksi. Pastikan business tetap memiliki minimal satu OWNER ACTIVE.
4. Reset PIN: hasil CSPRNG sementara; simpan hash+salt, set `must_change_pin=1`, end sesi target, insert audit tanpa secret; satu transaksi. PIN ditampilkan satu kali hanya setelah commit.
5. Lock/unlock/logout: transisi sesi menggunakan conditional UPDATE berdasarkan status lama dan business/session ID; periksa jumlah row terdampak untuk mencegah race.
6. Initial owner: pembuatan owner awal harus atomik terhadap pemeriksaan owner aktif agar dua proses onboarding bersamaan tidak membuat kondisi invalid.

## 5. Schema version dan migrasi

- Room source saat audit adalah version 5.
- Migration 4→5 menambahkan `must_change_pin INTEGER NOT NULL DEFAULT 0`.
- Schema JSON v4 tersedia di Git; schema v5 belum terlacak. Pulihkan dari artifact CI yang terverifikasi atau hasil export generator source yang sama.
- Penambahan A6/A7 dan constraint yang memerlukan table rebuild harus direncanakan sebagai migration terkontrol dari v5 setelah schema v5 dipulihkan.
- Jangan membuat snapshot JSON manual, jangan mengubah schema version hanya untuk menyelaraskan dokumentasi, dan jangan menjalankan destructive fallback.
- Migration harus diuji fresh install, upgrade dari seluruh versi yang didukung, preservasi data, FK check, trigger existence, dan Room schema validation.

## 6. Acceptance Domain A

- Fresh v5 schema dan tracked schema JSON identik.
- Seluruh 8 tabel terdaftar di inventory; untuk scope implementasi yang belum lengkap, gap A6/A7 dicatat eksplisit.
- Database menolak enum/boolean invalid untuk A1–A5, A11, termasuk DEC-091 pada A2.
- Composite FK menolak user/device lintas business.
- Trigger satu primary ACTIVE per business dan satu session ACTIVE per device berlaku pada INSERT dan UPDATE.
- State session konsisten; invalid transition ditolak.
- Audit create/edit/deactivate/reset PIN atomik dan bebas secret.
- Minimal satu OWNER ACTIVE tetap ada setelah mutasi user.
- Migration menjaga data dan tidak mengubah histori.
- Unit, integration, migration, negative, concurrency/retry tests lulus sebelum TECH-VERIFY PASS.

## 7. Putusan Domain A

**Spesifikasi fisik Domain A: SPECIFICATION-RESOLVED untuk review. Implementasi: PARTIAL / NOT TECH-VERIFIED.** Gap implementasi utama adalah A6/A7 belum ada di Room, constraint users belum ditegakkan, constraint enum/boolean sebagian belum ditegakkan, dan schema snapshot v5 belum tracked. Domain A tidak dapat diberi status PASS sampai seluruh acceptance di atas dibuktikan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Kontrak fisik RESOLVED; A6/A7 dan beberapa constraint masih implementation gap / TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

## Addendum implementasi SQLite — DOC-037

- Target migration Domain A adalah Room v6.
- A1–A5 dan A11 direbuild dari schema v5 untuk menambahkan constraint tanpa kehilangan data; A6 audit_logs dan A7 onboarding_progress dibuat baru.
- Schema export 5.json tidak ditemukan dan wajib dipulihkan sebelum Migration v5→v6 ditulis.
- A7 SKIPPED wajib memiliki completed_at sebagai timestamp skip. NOT_STARTED/IN_PROGRESS harus NULL.
- Audit actor USER harus user ACTIVE di business yang sama; SYSTEM/ADMIN tidak menggunakan FK user lokal.
- Audit log append-only. Create/update/deactivate/reset PIN employee dan audit terkait harus satu transaksi.
- Migration/Room Entity belum diimplementasikan dan belum TECH-VERIFIED.




## Addendum status repository — 11 Desember 2026

Pembaruan ini menggantikan catatan lama bahwa schema export v5 belum tersedia:
- Commit `57aa1c76fefd5eb590b8f30acc659475e3028534` menambahkan schema export Room v5 ke Git.
- GitHub Actions run #144 pada commit tersebut lulus untuk unit test, assembleDebug, dan upload artifact.
- Audit source terbaru tetap menemukan A6 `audit_logs` belum menjadi Room Entity/DAO pada `AppDatabase.kt` v5. Karena itu, status A6 masih DESIGN-ONLY / IMPLEMENTATION GAP.
- DOC-041 menjadi acceptance rinci M1-05, termasuk katalog event, transaksi audit atomik, redaksi rahasia, dan uji negatif.
- DEC-116 tetap menetapkan A6/A7 dibuat pada migration v5→v6. Schema v5 sudah tersedia; migration v5→v6 belum dibuat atau diuji.



## Addendum koreksi DEC-121 dan kontrak migration — 11 Desember 2026

DOC-042 `ROOM_MIGRATION_V5_V6_CONTRACT.md` menurunkan DEC-121 secara eksplisit untuk A7:
- COMPLETED dan SKIPPED wajib memiliki completed_at.
- NOT_STARTED dan IN_PROGRESS wajib memiliki completed_at NULL.
- Migration membuat tabel A7 kosong; tidak melakukan seed progress atau menandai langkah selesai.
A6/A7 tetap belum diimplementasikan pada Room. DOC-042 tidak mengubah status TECH-VERIFY.



## 8. M4 permission contract — Domain C

A2 tetap menyimpan role fisik OWNER atau EMPLOYEE sesuai Data Dictionary. Label operasional Cashier dan Production bukan nilai baru pada enum A2 dan tidak boleh ditambahkan sebagai role database pada M4. Keduanya adalah preset kelompok izin untuk akun EMPLOYEE; setiap pegawai tetap dapat diberi override individual melalui A3.

Permission code M4 berikut menjadi registry aplikasi yang konsisten untuk use case Domain C:

| Permission code | Fungsi |
|---|---|
| PRODUCTION_QUEUE_VIEW | Melihat antrean dan detail produksi |
| PRODUCTION_STAGE_UPDATE | Memulai, menyelesaikan, melewati tahap opsional, dan meminta reopen sesuai guard |
| PRODUCTION_TASK_MANAGE | Membuat, mengubah, menugaskan, dan menyelesaikan tugas produksi |
| PRODUCTION_QC_RECORD | Membuat attempt QC dan findings |
| PRODUCTION_QC_ACCEPT | Menerima temuan QC dengan alasan |
| PRODUCTION_INCIDENT_REPORT | Melaporkan insiden |
| PRODUCTION_INCIDENT_MANAGE | Menugaskan, menyelidiki, menyelesaikan, dan menutup insiden |
| PRODUCTION_REWORK_MANAGE | Membuat, menugaskan, memulai, menyelesaikan, dan membatalkan rework |
| PRODUCTION_PACKING_CONFIRM | Mengonfirmasi packing/ready setelah seluruh gate lolos |
| HANDOVER_EXECUTE | Mencatat penyerahan order |
| HANDOVER_CANCEL | Membatalkan pencatatan handover dengan alasan dan histori |
| HANDOVER_PAYMENT_OVERRIDE | Meminta/mencatat override pembayaran pada handover |
| PRODUCTION_WORKFLOW_CONFIGURE | Mengubah preset dan stage toggle untuk order baru |

Default preset:
- OWNER: seluruh izin operasional di atas.
- EMPLOYEE preset Cashier: PRODUCTION_QUEUE_VIEW, HANDOVER_EXECUTE; izin lain default-deny.
- EMPLOYEE preset Production: PRODUCTION_QUEUE_VIEW, PRODUCTION_STAGE_UPDATE, PRODUCTION_TASK_MANAGE, PRODUCTION_QC_RECORD, PRODUCTION_INCIDENT_REPORT, PRODUCTION_INCIDENT_MANAGE, PRODUCTION_REWORK_MANAGE, PRODUCTION_PACKING_CONFIRM; HANDOVER_EXECUTE hanya bila diaktifkan eksplisit.
- PRODUCTION_QC_ACCEPT, HANDOVER_CANCEL, HANDOVER_PAYMENT_OVERRIDE, dan PRODUCTION_WORKFLOW_CONFIGURE tidak diberikan kepada EMPLOYEE melalui preset.

Aturan otorisasi:
1. Akun INACTIVE selalu ditolak, tanpa memandang baris A3.
2. OWNER memperoleh default akses owner sesuai hard guard. EMPLOYEE default-deny untuk seluruh permission_code M4. Preset Cashier/Production adalah tindakan konfigurasi yang menulis kumpulan baris A3 secara eksplisit (is_allowed=1 untuk izin yang dipilih dan 0 untuk izin yang ditolak); preset tidak disimpan sebagai role atau kolom baru. Setelah diterapkan, perubahan individual mengubah baris A3 terkait.
3. Hard guard OWNER-only tetap mengalahkan A3: HANDOVER_PAYMENT_OVERRIDE, PRODUCTION_WORKFLOW_CONFIGURE, dan PRODUCTION_QC_ACCEPT tidak dapat didelegasikan ke EMPLOYEE hanya dengan menulis is_allowed=1. HANDOVER_CANCEL dapat diberikan individual hanya jika kebijakan owner mengizinkan; default-deny.
4. Validasi dilakukan pada use case/repository boundary dan diulang pada transaksi sebelum write; menyembunyikan tombol bukan kontrol keamanan.
5. Setiap perubahan izin/preset harus diaudit tanpa menyimpan PIN/hash/salt.

Daftar di atas memperluas contoh permission_code A3, bukan perubahan schema A2/A3. Jangan mengubah enum role A2 menjadi CASHIER/PRODUCTION. Implementasi permission registry dan test precedence tetap TECH-VERIFY OPEN.
