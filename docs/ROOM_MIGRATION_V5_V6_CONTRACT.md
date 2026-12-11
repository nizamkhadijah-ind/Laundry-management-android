# DOC-042 — Kontrak Migration Room v5→v6 Domain A

**Tanggal:** 11 Desember 2026  
**Status:** MIGRATION IMPLEMENTATION PRESENT / CONTRACT HARDENED / ANDROID TECH-VERIFY OPEN  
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

**Strategi final constraint v6 (DEC-124, yang menggantikan klausul rebuild fisik DEC-116):**
1. Room Entity/schema export adalah otoritas untuk struktur tabel: kolom, tipe/affinity, nullability, default, primary key, foreign key, dan index.
2. Room Entity yang digunakan saat ini tidak mendeklarasikan table-level SQL `CHECK`. Karena itu seluruh aturan yang secara konseptual merupakan CHECK (enum, boolean 0/1, pasangan status/timestamp, dan validasi nilai lokal) ditegakkan di SQLite menggunakan pasangan trigger `BEFORE INSERT` dan `BEFORE UPDATE` dengan `RAISE(ABORT,...)`. Trigger adalah enforcement database, bukan validasi UI/repository saja. Jangan menambahkan CHECK clause pada DDL manual yang tidak dapat direpresentasikan oleh Room schema export.
3. FK, PK, NOT NULL, DEFAULT, dan UNIQUE tetap berupa constraint/index native yang dideklarasikan oleh Room Entity. Aturan agregat/lifecycle yang tidak dapat dinyatakan sebagai CHECK satu baris tetap memakai trigger atau transaksi repository sesuai spesifikasi.
4. Satu installer trigger kanonis wajib dipakai untuk fresh install dan migration. Fresh install memanggil installer dari callback `onCreate`; migration v5→v6 memanggil installer yang sama dalam transaksi migration; `onOpen` hanya boleh memastikan/menegakkan bahwa set trigger kanonis tersedia secara idempotent. Jangan memelihara dua salinan definisi trigger.
5. Semua trigger harus memiliki nama stabil dan isi SQL identik pada kedua jalur. `CREATE TRIGGER IF NOT EXISTS` tidak memperbarui definisi trigger yang sudah ada; bila definisi berubah, installer harus melakukan versioned replacement yang aman (drop/recreate terkontrol) atau gagal dengan diagnostic, bukan diam-diam mempertahankan definisi lama.

**Kesetaraan fresh install dan hasil migration adalah exit requirement**, bukan sekadar kesamaan nama tabel. Setelah Room membuka kedua database sebagai v6, keduanya wajib setara untuk:
- seluruh delapan tabel: nama kolom, affinity, nullability, default, PK, FK, dan aksi FK;
- seluruh index: nama, uniqueness, urutan kolom;
- seluruh trigger constraint/lifecycle: nama dan definisi SQL kanonis;
- Room schema validation dan identity hash v6;
- perilaku menerima/menolak operasi untuk setiap invariant.

Perbedaan data yang memang diharapkan: A6/A7 kosong pada fresh install dan pada hasil upgrade v5→v6; tabel bisnis existing pada hasil migration mempertahankan seluruh data v5. Perbandingan schema tidak boleh mensyaratkan isi data bisnis fresh install sama dengan fixture upgrade.

Tidak ada perubahan nama/tipe kolom bisnis existing yang disetujui pada slice ini. Jika audit schema v5 terhadap schema export v6 menemukan perbedaan struktur tabel A1–A5/A11 (kolom, default, PK, FK, index), hentikan migration dan dokumentasikan discrepancy sebelum coding lanjutan. Jangan menganggap trigger dapat memperbaiki ketidakcocokan struktur tabel. Data v5 yang gagal preflight CHECK/trigger harus menyebabkan migration gagal dengan laporan yang dapat ditindaklanjuti; jangan diam-diam mengubah role/status atau menghapus baris.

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
3. Trigger CHECK-equivalent pada INSERT/UPDATE membatasi `actor_type IN ('USER','SYSTEM','ADMIN')`.
4. Trigger CHECK-equivalent pada INSERT/UPDATE mewajibkan USER memiliki `actor_user_id IS NOT NULL`; SYSTEM/ADMIN wajib `actor_user_id IS NULL`.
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
3. Trigger CHECK-equivalent pada INSERT/UPDATE membatasi `status IN ('NOT_STARTED','IN_PROGRESS','COMPLETED','SKIPPED')`.
4. DEC-121 ditegakkan oleh trigger CHECK-equivalent: `COMPLETED` dan `SKIPPED` wajib memiliki `completed_at IS NOT NULL`; `NOT_STARTED` dan `IN_PROGRESS` wajib `completed_at IS NULL`.
5. Tidak ada seed progress otomatis yang mengklaim langkah telah selesai. Fitur onboarding progress tetap M1-06; migration hanya menyiapkan tabel kosong.

## 4. Constraint hardening tabel existing

**Keputusan final DEC-124: A1–A5 dan A11 tidak direbuild hanya untuk menambahkan CHECK.** Struktur tabel existing dipertahankan karena Room Entity tidak memiliki deklarasi table-level CHECK yang menjadi sumber schema export; aturan CHECK-equivalent dipasang sebagai trigger database bersama pada fresh install dan migration.

Daftar invariant yang wajib ditegakkan oleh trigger kanonis:

- A1: `business_status` dan `registration_status` hanya menerima enum yang ditetapkan.
- A2: `role` OWNER/EMPLOYEE; `status` ACTIVE/INACTIVE; `must_change_pin` 0/1.
- A3: `is_allowed` 0/1.
- A4: `status` ACTIVE/LOCKED/ENDED dengan pasangan `locked_at/ended_at` konsisten.
- A5: enum `device_type`, enum `status`, dan `is_primary` 0/1.
- A11: `idle_timeout` dan `background_timeout` hanya menerima opsi yang disetujui.
- A6: actor_type USER/SYSTEM/ADMIN; USER wajib actor_user_id; SYSTEM/ADMIN wajib NULL; actor USER harus ACTIVE pada business yang sama. Audit UPDATE/DELETE ditolak.
- A7: status enum yang disetujui; COMPLETED/SKIPPED wajib `completed_at`; NOT_STARTED/IN_PROGRESS wajib NULL (DEC-121).

Aturan tambahan yang bukan CHECK satu baris:
- Maksimal satu primary ACTIVE per business dan maksimal satu session ACTIVE per device ditegakkan oleh trigger INSERT/UPDATE.
- Minimal satu OWNER ACTIVE per business dipertahankan oleh trigger pada operasi mutasi user; tidak dapat diganti CHECK satu baris.
- FK/UNIQUE tetap native constraint/index Room, bukan diganti trigger.

**Schema parity gate sebelum migration diterima:**
1. Bandingkan schema v5 `createSql`, FK, dan index untuk A1–A5/A11 dengan schema v6 hasil KSP/Room.
2. Jika definisi struktur Room-managed identik, jangan rebuild tabel existing; cukup preflight data lalu pasang trigger kanonis.
3. Jika ada perbedaan struktur Room-managed, pekerjaan berhenti. Buat rencana rebuild eksplisit per tabel dengan dependency graph FK, preservasi data, dan test terpisah; jangan menyisipkan rebuild generik ke migration ini tanpa revisi kontrak dan bukti.
4. Tidak boleh ada perubahan algoritma PIN, salt, hash, ID, role, status, timestamps, permission, session, atau device hanya demi mempermudah migration.

Dengan strategi ini, hardening CHECK tidak mengubah table SQL yang dikelola Room dan tidak menciptakan perbedaan fresh-vs-upgrade.

## 5. Protokol migration

Migration v5→v6 dijalankan atomik dan mengikuti DEC-124: tidak melakukan rebuild A1–A5/A11 hanya untuk CHECK selama parity gate §4 membuktikan struktur tabel existing identik dengan schema v6. Migration hanya membuat A6/A7, memasang trigger kanonis, dan menjalankan validasi.

Urutan wajib:

1. Room menjalankan `MIGRATION_5_6` dalam transaksi migration. Jangan membuka koneksi kedua atau mengekspos database pada state antara.
2. Jalankan preflight terhadap data v5: `PRAGMA foreign_key_check`, seluruh nilai enum/boolean, status/timestamp, dan invariant yang akan ditegakkan trigger. Query preflight wajib mendeteksi nilai NULL yang melanggar invariant, bukan hanya nilai di luar enum.
3. Jika ditemukan pelanggaran, batalkan migration dengan nama tabel/kolom dan jumlah/identitas baris yang dapat ditindaklanjuti. Jangan normalisasi otomatis, mengubah role/status, menghapus data, atau mengubah hash/salt.
4. Buat A6 dan A7 dengan DDL yang identik secara struktural terhadap `createSql` dan index pada Room schema export v6. Gunakan daftar kolom eksplisit; tidak ada seed A7 dan tidak ada audit historis sintetis.
5. Jangan rebuild A1–A5/A11 untuk menambahkan CHECK. Constraint CHECK-equivalent dipasang melalui installer trigger kanonis sebagaimana §3.1/§4. Jika parity schema existing gagal, hentikan dan revisi kontrak sebelum migration dilanjutkan.
6. Buat seluruh index A6/A7 dengan nama, uniqueness, dan urutan kolom yang sama persis dengan Room schema export v6.
7. Panggil installer trigger kanonis yang sama dengan fresh install. Installer harus menghasilkan set trigger dan SQL yang identik. Migration tidak boleh memiliki salinan DDL trigger khusus yang berbeda dari installer.
8. Pastikan foreign key aktif pada koneksi Room; jangan mencoba mematikan FK di tengah transaksi. Jalankan `PRAGMA foreign_key_check` setelah seluruh DDL/trigger terpasang.
9. Sebelum transaksi migration di-commit, Room wajib menjalankan validasi schema v6 terhadap Entity. Kegagalan validasi harus menggagalkan migration dan me-rollback transaksi; jangan menandai migration sukses lalu baru memvalidasi setelah commit.
10. Setiap kegagalan pada langkah mana pun harus me-rollback seluruh migration sehingga file tetap valid sebagai v5 dan dapat dicoba ulang.
11. Fresh install v6 menjalankan Room create lalu installer trigger yang sama. Tidak boleh ada jalur DDL/trigger khusus fresh install yang berbeda dari jalur migration.

**Kesetaraan yang wajib dibuktikan automated test:**
- Buat satu database fresh v6 dan satu database dari fixture v5 yang di-upgrade ke v6 menggunakan versi kode yang sama.
- Bandingkan normalized `sqlite_master` untuk seluruh tabel A1–A5/A6/A7/A11, seluruh index, dan seluruh trigger; abaikan hanya objek internal Room/SQLite yang memang berbeda karena data/runtime dan dokumentasikan pengecualian eksplisit.
- Bandingkan `PRAGMA table_info`, `foreign_key_list`, `index_list/index_info`, trigger name+SQL, Room schema validation, dan Room identity hash v6.
- Jalankan suite operasi positif/negatif yang sama pada kedua database. Setiap invariant harus menerima/menolak input yang sama pada fresh dan migrated.
- Kedua jalur harus menghasilkan A6/A7 kosong; tidak boleh ada seed atau audit sintetis saat migration.

DDL/urutan detail pembuatan A6/A7 mengikuti Room schema export v6 yang dihasilkan KSP. Jangan menebak SQL atau membuat schema JSON secara manual.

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
- Perbandingan fresh v6 versus hasil upgrade v5→v6 membuktikan parity `sqlite_master`, `table_info`, FK, index, trigger, Room validation, identity hash, dan hasil suite constraint (lihat §5).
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

DOC-042 adalah kontrak migration. Pada source yang diaudit, migration v5→v6 sudah ditulis; status yang benar adalah **IMPLEMENTATION PRESENT / TECH-VERIFY OPEN**, bukan “migration code not written”. TECH-VERIFY tetap OPEN sampai:
- Source migration class v5→v6, Room Entities/DAOs A6/A7, dan trigger installer direview terhadap kontrak final ini;
- schema export v6 dihasilkan oleh KSP/Room;
- unit, migration, instrumentation, negative, concurrency, dan CI tests lulus;
- uji fisik upgrade lulus.

Tidak ada kode aplikasi, Entity/DAO, DDL migration, schema version, build, atau test yang dibuat/dijalankan oleh dokumen ini.

## Addendum status implementasi v5→v6 — 11 Desember 2026

Source HEAD yang diperiksa pada `1fe013adf89b21c565131cbe56b93902e0b04aa9` memiliki `MIGRATION_5_6`, Entity/DAO A6 dan A7, serta trigger installer untuk fresh install dan migration. Karena itu status kontrak adalah IMPLEMENTATION PRESENT / TECH-VERIFY OPEN. Implementasi belum dianggap sesuai kontrak final sampai parity test fresh-vs-upgrade dan constraint test Android lulus. Namun TECH-VERIFY belum PASS: schema export v6 sudah dihasilkan dan diunggah sebagai artifact pada CI PR #189 (`48691125421`) di commit `9206c4879c714f7a5c77e942700b650fbe3a9672`, tetapi `6.json` belum terlacak di Git. Run #189 SUCCESS untuk unit tests, assembleDebug, dan schema v6 check; belum membuktikan parity fresh-vs-upgrade, migration/rollback acceptance khusus, atau uji fisik. Run #188 pada HEAD awal v6 CANCELLED; #187 SUCCESS berada pada parent v5. PR CI terbaru setelah revisi dokumentasi masih harus dipastikan final.

DEC-121 tetap: A7 COMPLETED/SKIPPED memiliki `completed_at`; NOT_STARTED/IN_PROGRESS NULL. SKIPPED berarti waktu skip, bukan langkah selesai. M1-06 tetap terpisah dari pembuatan tabel A7 pada migration.
