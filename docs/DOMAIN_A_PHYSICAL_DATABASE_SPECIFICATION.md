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

Penerapan final sesuai DEC-124/DOC-042: Room Entity/schema export menjadi otoritas struktur tabel. Karena Entity saat ini tidak mendeklarasikan table-level CHECK, enum/boolean/status-timestamp ditegakkan dengan trigger SQLite BEFORE INSERT/UPDATE (CHECK-equivalent) melalui installer kanonis yang sama pada fresh install dan migration. Jangan menambahkan CHECK manual atau rebuild tabel hanya untuk CHECK. DEC-091 mewajibkan database menolak nilai invalid; validasi UI/repository saja tidak cukup.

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
- DEC-121: COMPLETED dan SKIPPED wajib memiliki `completed_at IS NOT NULL`; NOT_STARTED dan IN_PROGRESS wajib memiliki `completed_at IS NULL`.
- Untuk SKIPPED, `completed_at` berarti waktu skip/terminalisasi, bukan waktu langkah dikerjakan selesai. Tidak ada kolom `skipped_at`.
- Melanjutkan langkah SKIPPED mengubah status menjadi IN_PROGRESS dan mengosongkan `completed_at` dalam transaksi yang sama.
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

- Baseline migration adalah Room v5; schema `5.json` sudah terlacak dan diverifikasi pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`.
- Migration 4→5 menambahkan `must_change_pin INTEGER NOT NULL DEFAULT 0`.
- Target v6 menambahkan A6/A7. A1–A5/A11 tidak direbuild hanya untuk CHECK; gunakan trigger CHECK-equivalent sesuai DOC-042.
- Source yang diaudit pada `1fe013adf89b21c565131cbe56b93902e0b04aa9` sudah Room v6 dan memiliki `MIGRATION_5_6`; schema export v6 belum terlacak dan migration belum TECH-VERIFIED.
- Jangan membuat snapshot JSON manual, jangan mengubah schema version hanya untuk menyelaraskan dokumentasi, dan jangan menjalankan destructive fallback.
- Migration harus diuji fresh install, upgrade dari seluruh versi yang didukung, preservasi data, parity fresh-vs-upgrade, FK check, trigger behavior, dan Room schema validation.

## 6. Acceptance Domain A

- Fresh v6 dan hasil upgrade v5→v6 memiliki parity struktur Room, FK, index, trigger kanonis, Room validation, identity hash, dan perilaku constraint.
- Seluruh 8 tabel terdaftar di inventory; A6/A7 ada di schema v6 dan kosong setelah upgrade v5.
- Database menolak enum/boolean/status-timestamp invalid untuk A1–A5, A6, A7, A11 melalui trigger CHECK-equivalent pada INSERT dan UPDATE.
- Composite FK menolak user/device lintas business.
- Trigger satu primary ACTIVE per business dan satu session ACTIVE per device berlaku pada INSERT dan UPDATE.
- State session konsisten; invalid transition ditolak.
- Audit create/edit/deactivate/reset PIN atomik dan bebas secret.
- Minimal satu OWNER ACTIVE tetap ada setelah mutasi user.
- Migration menjaga data dan tidak mengubah histori.
- Unit, integration, migration, negative, concurrency/retry tests lulus sebelum TECH-VERIFY PASS.

## 7. Putusan Domain A

**Spesifikasi fisik Domain A: SPECIFICATION-RESOLVED. Implementasi source: PRESENT / PARTIAL; TECH-VERIFY OPEN.** Source HEAD `1fe013adf89b21c565131cbe56b93902e0b04aa9` sudah memiliki Room v6, A6/A7 Entity/DAO, migration v5→v6, dan trigger CHECK-equivalent. Sisa gate: schema v6 sudah dihasilkan sebagai artifact pada CI PR #189 (`48691125421`) dan unit tests/build/schema check lulus, tetapi `6.json` belum terlacak di Git; trigger/fresh-vs-upgrade parity belum dibuktikan; migration/negative/rollback acceptance khusus dan uji fisik belum lulus. Domain A/M1-05 tidak dapat diberi PASS sampai seluruh acceptance dibuktikan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** Kontrak fisik RESOLVED; A6/A7 dan beberapa constraint masih implementation gap / TECH-VERIFY OPEN. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.

## Addendum implementasi SQLite — DOC-037

- Target migration Domain A adalah Room v6.
- Strategi final DEC-124/DOC-042: A1–A5/A11 tidak direbuild hanya untuk menambahkan CHECK; aturan enum/boolean/status-timestamp ditegakkan dengan trigger CHECK-equivalent melalui installer kanonis yang sama pada fresh install dan migration. A6/A7 dibuat baru.
- Schema export v5 sudah tracked; source v6 memiliki `MIGRATION_5_6`, Entity/DAO A6/A7, dan trigger installer. Schema export v6, parity test, serta migration/device acceptance masih belum terbukti.
- A7 COMPLETED dan SKIPPED wajib memiliki completed_at; untuk SKIPPED nilainya adalah timestamp skip. NOT_STARTED/IN_PROGRESS harus NULL. Tidak ada kolom skipped_at.
- Audit actor USER harus user ACTIVE di business yang sama; SYSTEM/ADMIN tidak menggunakan FK user lokal.
- Audit log append-only. Create/update/deactivate/reset PIN employee dan audit terkait harus satu transaksi.
- Migration implementation PRESENT / TECH-VERIFY OPEN.




## Addendum status repository — 11 Desember 2026

Pembaruan ini menggantikan catatan lama bahwa schema export v5 belum tersedia:
- Commit `57aa1c76fefd5eb590b8f30acc659475e3028534` menambahkan schema export Room v5 ke Git.
- GitHub Actions run #144 pada commit tersebut lulus untuk unit test, assembleDebug, dan upload artifact.
- Audit source terbaru pada HEAD `1fe013adf89b21c565131cbe56b93902e0b04aa9` menemukan Room v6, A6/A7 Entity/DAO, dan Migration 5→6 sudah ada.
- DOC-041 menjadi acceptance rinci M1-05, termasuk katalog event, transaksi audit atomik, redaksi rahasia, dan uji negatif.
- Schema export v6 belum terlacak; CI #188 CANCELLED saat unit test; parity test fresh-vs-upgrade dan uji fisik belum dibuktikan. Karena itu A6/M1-05 tetap NOT PASS / TECH-VERIFY OPEN.



## Addendum koreksi DEC-121 dan kontrak migration — 11 Desember 2026

DOC-042 `ROOM_MIGRATION_V5_V6_CONTRACT.md` menurunkan DEC-121 secara eksplisit untuk A7:
- COMPLETED dan SKIPPED wajib memiliki completed_at.
- NOT_STARTED dan IN_PROGRESS wajib memiliki completed_at NULL.
- Migration membuat tabel A7 kosong; tidak melakukan seed progress atau menandai langkah selesai.
A6/A7 sudah ada pada Room v6 secara struktural; alur A7 M1-06 belum lengkap. DOC-042 tidak mengubah status TECH-VERIFY OPEN.



## Addendum rekonsiliasi status A7 — 11 Desember 2026

DEC-121 dan DOC-042 tetap menjadi otoritas A7. Kontraknya berlaku untuk INSERT dan UPDATE: COMPLETED/SKIPPED → `completed_at` wajib; NOT_STARTED/IN_PROGRESS → `completed_at` harus NULL. SKIPPED tidak dianggap COMPLETED dan tidak dihitung sebagai pekerjaan selesai; `completed_at` hanya menyimpan waktu terminalisasi/skip. Source Room v6 yang diperiksa pada commit `1fe013adf89b21c565131cbe56b93902e0b04aa9` sudah memiliki trigger INSERT/UPDATE yang menegakkan pasangan status/timestamp ini. A7 tetap bagian fitur M1-06; keberadaan Entity/DAO/migration bukan bukti alur onboarding selesai.


## Addendum parity CHECK dan migration v5→v6 — 11 Desember 2026

Ketentuan yang menyebut rebuild tabel pada bagian historis dokumen ini telah superseded oleh DOC-042 §3.1, §4, dan §5. Strategi final adalah trigger CHECK-equivalent pada INSERT/UPDATE dengan satu installer kanonis untuk fresh install dan migration; A1–A5/A11 tidak direbuild hanya demi CHECK. Jika schema export v6 menunjukkan perbedaan struktur Room-managed terhadap v5, hentikan dan revisi kontrak sebelum implementasi migration dilanjutkan. Gate fresh-v6 versus migrated-v6 wajib membandingkan tabel, kolom/default/nullability, PK/FK, index, trigger SQL, Room validation/identity hash, dan perilaku positif/negatif yang sama.
