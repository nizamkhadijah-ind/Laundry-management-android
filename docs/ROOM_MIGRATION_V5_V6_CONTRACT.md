# DOC-042 — Kontrak Migration Room v5→v6 Domain A

**Tanggal:** 11 Desember 2026  
**Status:** MIGRATION CONTRACT READY / MIGRATION CODE NOT WRITTEN / ANDROID TECH-VERIFY OPEN  
**Baseline:** Room v5 pada `main`, schema export `5.json`  
**Target:** Room v6 sesuai DEC-116  
**Ruang lingkup:** A1–A5, A6, A7, A11. Tidak mencakup Domain B/C/D/G.

## 1. Tujuan

Menetapkan kontrak yang tidak ambigu untuk upgrade database v5→v6 tanpa kehilangan data autentikasi, izin, perangkat, sesi, dan pengaturan keamanan. Migration harus menghasilkan schema Room v6 yang sama dengan Entity, index, FK, CHECK, dan trigger yang dipakai pada fresh install.

DOC-042 melengkapi DOC-038 dan DOC-041. Jika ada perbedaan urutan migration, DEC-116 dan kontrak ini menjadi rujukan untuk slice v5→v6. Tidak ada izin untuk menambah tabel Domain B/C/D/G.

## 2. Baseline v5 yang diverifikasi

Schema JSON:
`app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json`

- Room version: 5.
- Identity hash: `c7c77f6d69d52591006a086da8836124`.
- Commit schema: `57aa1c76fefd5eb590b8f30acc659475e3028534`.
- CI run #144 pada commit tersebut dilaporkan PASS untuk unit test, assembleDebug, dan upload artifact.

Enam tabel yang tercantum dalam schema JSON v5:
1. `businesses`
2. `users`
3. `user_permissions`
4. `registered_devices`
5. `user_sessions`
6. `business_security_settings`

A6 dan A7 belum ada pada v5.

Sebelum menulis migration, implementer wajib membandingkan schema JSON ini dengan Room source, migration 1→2 sampai 4→5, callback/trigger, dan artifact CI #144. Jika ada perbedaan, hentikan pekerjaan dan dokumentasikan discrepancy; jangan mengarang schema baseline.

## 3. Target v6

### 3.1 Tabel dan versi

Room version menjadi 6. Target memuat delapan tabel Domain A:
- A1 `businesses`
- A2 `users`
- A3 `user_permissions`
- A4 `user_sessions`
- A5 `registered_devices`
- A6 `audit_logs`
- A7 `onboarding_progress`
- A11 `business_security_settings`

Tidak ada perubahan nama kolom bisnis yang sudah ada, tidak ada penghapusan data, dan tidak ada perubahan nilai enum historis kecuali validasi preflight membuktikan data lama invalid. Jika data v5 tidak memenuhi constraint target, migration wajib gagal dengan laporan yang dapat ditindaklanjuti; jangan diam-diam mengubah status/role atau menghapus baris.

### 3.2 A6 `audit_logs`

Gunakan kolom dan tipe persis dari DOC-041/Data Dictionary:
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
1. FK `business_id → businesses(id)`, ON DELETE RESTRICT, ON UPDATE NO ACTION.
2. Composite FK `(business_id, actor_user_id) → users(business_id,id)`, ON DELETE RESTRICT, ON UPDATE NO ACTION.
3. CHECK `actor_type IN ('USER','SYSTEM','ADMIN')`.
4. CHECK USER wajib `actor_user_id IS NOT NULL`; SYSTEM/ADMIN wajib `actor_user_id IS NULL`.
5. Trigger INSERT menolak actor USER yang tidak ACTIVE atau tidak berada pada business yang sama. Composite FK menegakkan tenant identity; trigger menegakkan active-at-event-time.
6. Trigger UPDATE dan DELETE menolak perubahan/penghapusan audit log pada jalur aplikasi normal.
7. `entity_type/entity_id` bukan polymorphic FK. `device_id` nullable tanpa FK sesuai DOC-027.
8. Tidak ada `updated_at`.

Index hanya dibuat jika query audit yang tersedia benar-benar memerlukannya:
- `(business_id, created_at, id)`
- `(business_id, entity_type, entity_id, created_at, id)`
- `(business_id, actor_user_id, created_at, id)` bila filter actor dipakai.

Nama index harus konsisten dengan Room-generated schema. Jangan menambah index duplikat dari prefix index lain tanpa bukti query plan.

### 3.3 A7 `onboarding_progress`

Kolom:
- `id TEXT NOT NULL PRIMARY KEY`
- `business_id TEXT NOT NULL`
- `step_code TEXT NOT NULL`
- `status TEXT NOT NULL`
- `completed_at INTEGER NULL`
- `updated_at INTEGER NOT NULL`

Constraint:
1. FK `business_id → businesses(id)`, ON DELETE RESTRICT, ON UPDATE NO ACTION.
2. UNIQUE `(business_id, step_code)`.
3. CHECK `status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED','SKIPPED')`.
4. DEC-121: `COMPLETED` dan `SKIPPED` wajib memiliki `completed_at IS NOT NULL`; `NOT_STARTED` dan `IN_PROGRESS` wajib `completed_at IS NULL`.
5. Tidak ada seed progress otomatis yang mengklaim langkah telah selesai. Fitur onboarding progress tetap M1-06; migration hanya menyiapkan tabel kosong.

## 4. Constraint hardening tabel existing

Sesuai DEC-116, A1–A5 dan A11 direbuild aman agar constraint database konsisten dengan DOC-027/DOC-036:

- A1: enum `business_status` dan `registration_status`.
- A2: role OWNER/EMPLOYEE; status ACTIVE/INACTIVE; `must_change_pin IN (0,1)`.
- A3: `is_allowed IN (0,1)`.
- A4: enum ACTIVE/LOCKED/ENDED dan konsistensi `locked_at/ended_at`.
- A5: enum `device_type`, enum status, `is_primary IN (0,1)`.
- A11: timeout enum yang telah ditetapkan.
- Pertahankan seluruh UNIQUE, FK, index, trigger dan default yang sah dari v5, lalu tambahkan constraint final sesuai DOC-027.
- Pertahankan trigger maksimal satu primary ACTIVE per business dan satu session ACTIVE per device pada INSERT maupun UPDATE.
- Pertahankan aturan minimal satu OWNER ACTIVE per business pada transaksi mutasi user; aturan agregat ini tidak dapat diganti CHECK satu baris.

Tidak boleh ada perubahan algoritma PIN, salt, hash, ID, role, status, created_at, last_login_at, must_change_pin, permission, session, atau device hanya demi mempermudah migration.

## 5. Protokol migration

Urutan detail DDL wajib ditetapkan setelah audit dependency FK aktual dari schema v5 dan migration source. Implementer tidak boleh menyalin urutan drop/rename generik tanpa memeriksa dependency graph.

Persyaratan prosedural:
1. Jalankan migration sebagai satu transaksi Room; tidak boleh ada intermediate schema yang terlihat oleh aplikasi.
2. Lakukan preflight terhadap data existing untuk semua nilai yang akan dikenai CHECK baru.
3. Siapkan tabel target dengan definisi yang cocok dengan Entity v6.
4. Copy data dengan daftar kolom eksplisit, bukan `SELECT *`.
5. Validasi row count, PK, nullability, nilai enum/boolean, FK tenant, index, dan trigger.
6. Rebuild dilakukan child-aware sesuai dependency graph. Pastikan tidak ada FK yang tertinggal menunjuk tabel sementara setelah rename.
7. A6 dan A7 dibuat dalam migration yang sama.
8. Pasang kembali trigger callback yang memang harus ada setelah migration; jangan membuat duplikat trigger.
9. Jalankan `PRAGMA foreign_key_check` dan pemeriksaan schema Room.
10. Bila salah satu langkah gagal, seluruh migration rollback; database v5 harus tetap dapat dibuka.
11. Jangan mematikan foreign key di tengah transaksi Room dengan PRAGMA yang tidak efektif. Strategi rebuild harus dibuktikan lewat instrumentation test menggunakan SQLite/Room Android yang dipakai aplikasi.

### Data yang wajib identik sebelum dan sesudah

- Semua business dan user ID.
- `pin_hash`, `pin_salt`, `must_change_pin`, role, status, created/last login timestamps.
- Semua permission ID, code, allowed flag, dan timestamps.
- Semua device ID, app_installation_id, central_device_id, primary/status, timestamps.
- Semua session ID, user/device/business binding, status dan timestamps.
- Semua business security settings dan timeout.
- Semua index/trigger/FK yang masih berlaku sesuai kontrak final.

A6/A7 mulai kosong setelah upgrade dari v5. Tidak boleh mengisi audit palsu untuk tindakan yang terjadi sebelum A6 tersedia.

## 6. Trigger A6 dan integrasi transaksi

Trigger A6:
- BEFORE INSERT: actor USER harus ditemukan pada `users` dengan `id`, `business_id` yang sama dan `status='ACTIVE'`.
- BEFORE UPDATE: RAISE(ABORT) untuk setiap perubahan.
- BEFORE DELETE: RAISE(ABORT) untuk setiap penghapusan.

Trigger actor tidak menggantikan verified session lease. Repository tetap wajib memvalidasi actor, role, business, dan session lease sebelum mutasi.

Semua use case yang diwajibkan DEC-091 harus memasukkan perubahan data dan audit row dalam transaksi yang sama. Audit row belum terlihat di luar transaksi sampai COMMIT berhasil; jika INSERT audit gagal, seluruh mutasi rollback.

## 7. Acceptance test migration v5→v6

### Fixture dan data preservation
- Fresh install v6 membentuk seluruh delapan tabel A.
- Upgrade fixture v5 kosong berhasil.
- Upgrade fixture v5 dengan OWNER, EMPLOYEE, permission, device, session ACTIVE/LOCKED/ENDED, dan security settings berhasil.
- Seluruh row count dan seluruh nilai kolom lama identik setelah upgrade.
- Hash/salt PIN tidak berubah; login dengan PIN yang sebelumnya valid tetap valid.
- Tidak ada audit row historis sintetis.
- Tidak ada data orphan; `foreign_key_check` kosong.

### Constraint positive/negative
- Role/status/enum/boolean invalid ditolak.
- Session state/timestamp mismatch ditolak.
- Tenant mismatch pada permission/session/device/audit ditolak.
- Actor USER inactive ditolak; SYSTEM/ADMIN dengan actor_user_id non-NULL ditolak; USER dengan actor_user_id NULL ditolak.
- Audit UPDATE/DELETE ditolak.
- A7 COMPLETED tanpa completed_at ditolak; SKIPPED tanpa completed_at ditolak; NOT_STARTED/IN_PROGRESS dengan completed_at ditolak.
- Duplikat (business_id, step_code) A7 ditolak.
- Minimal satu OWNER ACTIVE tetap terjaga pada operasi mutasi user.

### Atomicity dan failure
- Simulasikan kegagalan pada setiap tahap migration; database tidak boleh tertinggal dalam schema parsial.
- Proses dihentikan saat migration: setelah restart, database harus berada utuh pada v5 atau v6.
- Insert audit gagal harus me-rollback mutasi user/sesi.
- Dua mutasi bersamaan tidak boleh menghasilkan dua state yang melanggar invariant.

### Android
- Instrumentation test Room schema validation v6.
- `PRAGMA foreign_keys` aktif pada koneksi Room.
- `PRAGMA foreign_key_check` kosong.
- Uji upgrade pada perangkat Android fisik dengan fixture salinan, bukan database produksi satu-satunya.
- Setelah upgrade, verifikasi cold-start PIN, switch-user, permission check, lock/logout, dan settings timeout tanpa mengubah perilaku.

## 8. Batas status

DOC-042 hanya kontrak migration. Status tetap **MIGRATION CODE NOT WRITTEN / TECH-VERIFY OPEN** sampai:
- Migration class v5→v6 diimplementasikan;
- Room Entities/DAOs A6/A7 dan hardening existing entities selesai;
- schema export v6 dihasilkan oleh KSP/Room;
- unit, migration, instrumentation, negative, concurrency, dan CI tests lulus;
- uji fisik upgrade lulus.

Tidak ada kode aplikasi, Entity/DAO, DDL migration, schema version, build, atau test yang dibuat/dijalankan oleh dokumen ini.

## Addendum status implementasi v5→v6 — 11 Desember 2026

Source HEAD yang diperiksa pada `1fe013adf89b21c565131cbe56b93902e0b04aa9` kini memiliki `MIGRATION_5_6`, Entity/DAO A6 dan A7, serta trigger A7 yang menegakkan DEC-121 pada INSERT dan UPDATE. Dengan demikian kalimat status historis “migration code not written” pada §8 telah superseded oleh source tersebut. Namun TECH-VERIFY belum PASS: schema export v6 belum terlacak di Git, CI run #188 pada HEAD ini CANCELLED ketika unit test, workflow masih memeriksa versi 5 (dikoreksi dalam PR dokumentasi/CI ini), dan migration/device acceptance belum dibuktikan. Run #187 SUCCESS berada pada parent v5 dan tidak dapat dipakai sebagai bukti v6.

DEC-121 tetap: A7 COMPLETED/SKIPPED memiliki `completed_at`; NOT_STARTED/IN_PROGRESS NULL. SKIPPED berarti waktu skip, bukan langkah selesai. M1-06 tetap terpisah dari pembuatan tabel A7 pada migration.
