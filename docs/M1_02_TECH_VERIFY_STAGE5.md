# DOC-023 — TECH-VERIFY Database M1-02 (Tahap 5)

**Tanggal:** 10 Desember 2026  
**Baseline source:** `main` commit `f0ebefcf922d8a45857508e38bf2acd6970bd7ef`  
**Baseline dokumen/PR:** PR #8 head sebelum Tahap 5 `61db52a9629b061fb295d3b2c8740f6ed45b8963`  
**Keputusan bisnis:** DEC-091 (DOC-022)  
**Status deliverable Tahap 5:** COMPLETE untuk audit source, rekonsiliasi schema export, dan spesifikasi teknis kandidat M1-02.  
**Status kesiapan implementasi M1-02:** NOT PASS / BLOCKED — gap implementasi dan bukti test masih ada.  
**Batas:** tidak mengubah source aplikasi, Entity, DAO, DDL, migration, Room schema, atau menjalankan build/test.

## 1. Ringkasan keputusan teknis

Audit memverifikasi source Room yang ada, schema export CI, Data Dictionary, dan operasi repository. M1-02 mempunyai fondasi database dan sesi yang dapat digunakan, tetapi belum memiliki semua fitur/constraint yang disetujui pada DEC-091.

Hasil utama:
- Fondasi `businesses`, `users`, `registered_devices`, dan `user_sessions` tersedia pada Room v5.
- Relasi tenant untuk `user_sessions` menggunakan composite FK ke `users` dan `registered_devices`; parent key tersedia.
- Penonaktifan pegawai sudah memperbarui status dan mengakhiri sesi ACTIVE/LOCKED dalam satu transaksi database.
- `audit_logs` sudah didefinisikan pada Data Dictionary A6, tetapi belum menjadi Room Entity/DAO dan belum dipakai oleh operasi pegawai.
- Edit pegawai dan reset PIN oleh OWNER belum ditemukan pada kontrak repository/implementasi yang diperiksa.
- CHECK/validasi database untuk `users.role`, `users.status`, dan `users.must_change_pin` belum ada.
- Schema export v5 berhasil dibuat di CI artifact dan berisi `5.json`, tetapi file tersebut belum dilacak di repository.

## 2. Bukti source dan struktur fisik

### 2.1 `businesses` — root tenant

- Room Entity: `BusinessEntity`.
- PK: `id TEXT`.
- Menjadi root tenant untuk `users` dan `registered_devices`.
- Entity yang diperiksa tidak menunjukkan CHECK constraint domain bisnis pada tabel ini.
- Untuk M1-02, tabel ini hanya dependency root; tidak ada perubahan bisnis/usaha yang termasuk slice.

**Status:** struktur dasar terverifikasi dari Entity; runtime constraint belum diuji pada Tahap 5.

### 2.2 `users`

Entity saat ini memiliki kolom:
`id TEXT PK`, `business_id TEXT`, `display_name TEXT`, `phone TEXT NULL`, `pin_hash TEXT`, `pin_salt TEXT`, `role TEXT`, `status TEXT`, `created_at INTEGER`, `last_login_at INTEGER NULL`, `must_change_pin INTEGER DEFAULT 0`.

Relasi/indeks:
- FK `business_id → businesses.id ON DELETE RESTRICT`.
- UNIQUE `(business_id, id)` sebagai parent key composite FK.
- Tidak ada UNIQUE nomor telepon; sesuai Data Dictionary.
- Tidak ada CHECK/trigger role/status/must_change_pin yang ditemukan pada source saat audit.

Aturan DEC-091 yang wajib ditegakkan:
- `role IN ('OWNER','EMPLOYEE')`.
- `status IN ('ACTIVE','INACTIVE')`.
- `must_change_pin IN (0,1)`.

**Rekomendasi teknis:** gunakan trigger validasi INSERT dan UPDATE melalui installer constraint database yang sudah ada, karena source saat ini memang memakai pola trigger untuk aturan lintas baris dan nilai setting. Namun trigger baru hanya boleh diterapkan setelah test fresh database, upgrade database lama, dan jalur builder produksi membuktikan pemasangannya. Validasi domain/repository tetap wajib; trigger bukan pengganti otorisasi.

### 2.3 `registered_devices`

Kolom yang diverifikasi pada Entity:
`id`, `business_id`, `device_name`, `device_type`, `app_installation_id`, `central_device_id`, `is_primary`, `status`, `registered_at`, `last_seen_at`.

Relasi/indeks:
- FK `business_id → businesses.id ON DELETE RESTRICT`.
- UNIQUE `(business_id,id)`.
- UNIQUE `(business_id,app_installation_id)`.
- INDEX `(business_id,is_primary,status)`.
- Trigger existing membatasi maksimal satu perangkat primary ACTIVE per business.

Catatan:
- Domain nilai `device_type`, `status`, dan boolean `is_primary` belum termasuk keputusan DEC-091; jangan menambah constraint di luar scope M1-02 tanpa rekonsiliasi.
- Trigger unik primary perlu diuji untuk INSERT dan UPDATE serta dipastikan terpasang pada fresh dan upgraded DB.

### 2.4 `user_sessions`

Kolom:
`id`, `business_id`, `user_id`, `device_id`, `started_at`, `last_activity_at`, `locked_at`, `ended_at`, `status`.

Relasi/indeks:
- Composite FK `(business_id,user_id) → users(business_id,id) ON DELETE RESTRICT`.
- Composite FK `(business_id,device_id) → registered_devices(business_id,id) ON DELETE RESTRICT`.
- Index `(business_id,user_id)`, `(business_id,device_id)`, `(business_id,device_id,status)`, `(business_id,status)`.
- Trigger existing membatasi maksimal satu sesi ACTIVE per device.
- DAO menyediakan `endAllSessionsForUserSync` untuk mengakhiri sesi ACTIVE/LOCKED milik user dalam business yang sama.

Temuan implementasi:
- `updateEmployeeStatus` memvalidasi session OWNER, memvalidasi tenant/role target, mengubah status, dan ketika INACTIVE mengakhiri sesi target di dalam `db.runInTransaction`.
- Ini adalah fondasi yang sesuai untuk deactivation. Audit event belum ikut ditulis karena `audit_logs` belum tersedia.
- Tidak ditemukan operasi reset PIN OWNER yang menggabungkan update hash/flag dan pencabutan sesi target.

### 2.5 `audit_logs` — dependency wajib M1-02

Data Dictionary Final A6 sudah menetapkan:
- `id TEXT PK UUID`
- `business_id TEXT NOT NULL`
- `actor_user_id TEXT NULL`
- `actor_type TEXT` (USER/SYSTEM/ADMIN)
- `action TEXT`
- `entity_type TEXT`
- `entity_id TEXT`
- `before_data TEXT NULL`
- `after_data TEXT NULL`
- `reason TEXT NULL`
- `device_id TEXT NULL`
- `correlation_id TEXT NULL`
- `created_at INTEGER`

Aturan dictionary: append-only; before/after terstruktur dan berversi; jangan simpan PIN/token/password/kunci enkripsi; entity_type/entity_id untuk penelusuran, bukan pengganti FK transaksi.

Gap source:
- Tidak ditemukan `AuditLogEntity`, DAO, repository, atau tabel `audit_logs` dalam daftar Entity `AppDatabase` v5.
- Dengan demikian audit atomik yang diwajibkan DEC-091 belum dapat dipenuhi oleh source saat ini.

Rekomendasi spesifikasi relasi:
- `business_id` wajib FK ke `businesses(id)` dengan RESTRICT.
- Jika `actor_user_id` non-null, gunakan composite FK `(business_id,actor_user_id) → users(business_id,id)` agar actor tidak dapat lintas tenant. NULL actor tidak memicu FK.
- Validasi pasangan actor: USER harus mempunyai actor_user_id; SYSTEM/ADMIN tidak memakai FK user lokal. Tegaskan dengan CHECK/trigger yang diuji.
- `device_id` tetap nullable; Data Dictionary belum menyatakan FK. Jangan menambah FK device sebelum crosswalk Data Dictionary/ERD menyetujuinya.
- Audit event hanya INSERT; DAO aplikasi tidak menyediakan update/delete. Pertimbangkan trigger penolak UPDATE/DELETE untuk append-only, dengan mekanisme retensi/backup di luar slice yang tetap mengikuti keputusan keamanan.
- Indeks awal yang perlu dievaluasi dari query aktual: `(business_id,created_at)` dan `(business_id,entity_type,entity_id,created_at)`. Jangan menambah indeks lain tanpa kebutuhan query yang nyata.

Event M1-02:
- `EMPLOYEE_CREATED`: after_data hanya nama/telepon/role/status dan penanda forced-change; tanpa PIN/hash/salt.
- `EMPLOYEE_UPDATED`: before/after hanya display_name dan phone.
- `EMPLOYEE_DEACTIVATED`: before/after status; reason bila diwajibkan alur.
- `EMPLOYEE_PIN_RESET`: catat target, actor, waktu, dan hasil/forced-change; jangan catat PIN sementara, PIN lama/baru, hash, salt, atau token.

Setiap mutasi akun dan audit INSERT wajib satu transaksi lokal. Kegagalan audit harus rollback seluruh mutasi.

## 3. Crosswalk operasi dan atomicity

| Operasi | Kondisi source saat audit | Kontrak target DEC-091 |
|---|---|---|
| Create employee | Sudah ada; validasi OWNER lease dan insert user dalam transaksi. PIN sementara dibuat dan must_change_pin=1. | Tambahkan audit INSERT pada transaksi yang sama; jangan menyimpan PIN plaintext ke audit/log. |
| Edit employee | Belum ditemukan di repository. | Update hanya display_name/phone; validasi actor OWNER + tenant + target EMPLOYEE; audit before/after dalam transaksi yang sama. |
| Deactivate employee | Sudah ada; update status dan end ACTIVE/LOCKED sessions dalam transaksi. | Tambahkan audit atomik; jangan mengubah OWNER atau user tenant lain. |
| Reset PIN by OWNER | Belum ditemukan. | Generate PIN sementara dengan CSPRNG; simpan hash+salt saja; must_change_pin=1; end semua sesi target; audit atomik; tampilkan PIN satu kali pada UI. |
| Change temporary PIN by employee | Sudah ada; update hash/salt dan clear must_change_pin dalam transaksi. | Pastikan alur tetap hanya dapat dipakai oleh session target yang valid. Tidak termasuk audit event wajib DEC-091 kecuali keputusan audit yang lebih luas mensyaratkannya. |

### Transaksi target

**Reset PIN** harus menjalankan satu transaksi:
1. Validasi session OWNER dan business.
2. Baca target dan pastikan EMPLOYEE + ACTIVE + business sama.
3. Generate temporary PIN secara aman dan hash dengan KDF yang sudah disetujui.
4. Update pin_hash, pin_salt, must_change_pin=1.
5. End seluruh sesi target yang ACTIVE/LOCKED.
6. Insert audit event tanpa secret.
7. Commit; hanya setelah commit berhasil, tampilkan PIN sementara satu kali.

Jika salah satu langkah database gagal, rollback semua langkah database. PIN plaintext tidak boleh di-log atau ditulis ke database. Kegagalan commit tidak boleh menampilkan PIN seolah reset berhasil.

**Deactivation**:
1. Validasi OWNER + tenant + target EMPLOYEE.
2. Update status INACTIVE.
3. End sesi target ACTIVE/LOCKED.
4. Insert audit event.
5. Commit.

**Edit**:
1. Validasi OWNER + tenant + target EMPLOYEE.
2. Update hanya display_name/phone.
3. Insert audit before/after yang aman.
4. Commit.

## 4. Constraint strategy dan migration

### 4.1 Constraint users

Kebutuhan database:
- INSERT/UPDATE invalid `role` ditolak.
- INSERT/UPDATE invalid `status` ditolak.
- INSERT/UPDATE `must_change_pin` selain 0/1 ditolak.

Strategi kandidat:
- Tambah trigger BEFORE INSERT dan BEFORE UPDATE pada `users` dalam installer constraint AppDatabase.
- Pertahankan validasi pada domain/repository.
- Uji trigger untuk fresh install dan DB yang di-upgrade dari versi lama.
- Jangan mengandalkan Entity Kotlin atau enum parser sebagai satu-satunya enforcement.

Belum ada perubahan source atau migration dalam audit ini. Strategi trigger menjadi rekomendasi, bukan implementasi yang telah diuji.

### 4.2 Schema/migration

- `AppDatabase.version = 5`, `exportSchema = true`.
- `MIGRATION_4_5` menambah `users.must_change_pin INTEGER NOT NULL DEFAULT 0`.
- Migration v4→v5 mempertahankan users, permission, device, dan session; test source memuat skenario migrasi dan default 0.
- Schema export CI run `48573552508` pada commit `a353a10d7940bd5a2341207ae09df787e4a35307` berhasil dan artifact `laundry-management-room-schemas` (artifact ID `16418826737`) berisi file `5.json`.
- File v5 belum ada pada tree `app/schemas/.../5.json` di repository. Dengan demikian ekspor berhasil, tetapi backup jangka panjang yang dilacak Git belum lengkap.
- Artifact CI bukan pengganti snapshot schema permanen; salin hanya file 5.json yang diekstrak dari artifact terverifikasi dan cocokkan dengan generated schema dari source yang sama. Jangan mengarang JSON atau menyalin schema lama.

### 4.3 Perubahan schema berikutnya

Penambahan `audit_logs` memerlukan Entity, DAO, relasi, constraint, schema export baru, dan migration eksplisit dari versi 5. Jangan mengubah versi Room atau menulis migration sampai Entity/DDL final, strategi FK/append-only, serta migration test disetujui pada tahap implementasi.

## 5. Matriks test TECH-VERIFY wajib

| ID | Uji | Expected result |
|---|---|---|
| DB-M102-01 | Insert users role di luar OWNER/EMPLOYEE | Ditolak database |
| DB-M102-02 | Update users role di luar enum | Ditolak database |
| DB-M102-03 | Insert/update status selain ACTIVE/INACTIVE | Ditolak database |
| DB-M102-04 | Insert/update must_change_pin selain 0/1 | Ditolak database |
| DB-M102-05 | Session dengan business_id tidak sama dengan user | Ditolak composite FK |
| DB-M102-06 | Session dengan business_id tidak sama dengan device | Ditolak composite FK |
| DB-M102-07 | Deactivate employee | Status INACTIVE + sesi ACTIVE/LOCKED berakhir + satu audit event, atomik |
| DB-M102-08 | Reset PIN employee | Hash/salt berubah, forced flag=1, sesi target berakhir, satu audit event, atomik |
| DB-M102-09 | Simulasikan audit INSERT gagal | Mutasi user dan session rollback |
| DB-M102-10 | Query audit event | Event tersedia per business/actor/target/waktu; tidak ada PIN/hash/salt/token |
| DB-M102-11 | UPDATE/DELETE audit log | Ditolak sesuai append-only policy |
| DB-M102-12 | Fresh DB dan upgrade v4→v5 | Schema dan trigger terpasang sesuai source; data lama tetap utuh |
| DB-M102-13 | Export Room schema | Snapshot versi yang dihasilkan cocok dengan Entity/migration dan dilacak di Git |

Test source yang ada menunjukkan skenario migration v4→v5 dan default `must_change_pin=0`; audit ini tidak menjalankan test. Test trigger, audit, edit, dan reset PIN belum terbukti tersedia/lulus.

## 6. Risiko dan batas teknis

1. **Audit dependency blocker:** tanpa Entity/DAO/migration audit_logs, DEC-091 tidak dapat dipenuhi. Jangan menyiasati dengan logcat atau in-memory event.
2. **Constraint belum enforce:** data invalid masih dapat masuk melalui jalur SQL yang tidak melewati repository.
3. **Schema snapshot belum permanen:** artifact v5 tersedia, tetapi repository belum menyimpan file 5.json.
4. **PIN security parameters:** KDF, iteration/work factor, PIN format/length, rate limit/lockout tetap mengikuti keputusan keamanan OPEN. Jangan memilih angka baru pada Tahap 5.
5. **Atomicity audit:** transaksi saat ini untuk create/deactivate belum menulis audit; edit/reset belum tersedia.
6. **Append-only audit:** perlu proteksi update/delete dan kebijakan retensi yang tidak bertentangan dengan backup/privacy.
7. **No execution evidence:** tidak ada Gradle test, migration test, APK build, atau uji perangkat yang dijalankan oleh audit ini.

## 7. Status tabel M1-02

| Tabel | Struktur source | Tenant FK/relasi | Constraint DEC-091 | Operasi atomik | Status |
|---|---|---|---|---|---|
| businesses | Ada | Root tenant | Tidak relevan untuk DEC-091 | Tidak diubah M1-02 | PARTIAL — runtime belum diuji |
| users | Ada | FK business + unique parent key | Role/status/must_change_pin belum enforced | Create/deactivate ada tanpa audit; edit/reset belum ada | BLOCKED |
| registered_devices | Ada | FK business + unique parent key | Trigger existing untuk satu primary aktif | Fondasi sesi tersedia | PARTIAL — trigger runtime belum diverifikasi |
| user_sessions | Ada | Composite FK ke user/device | Trigger existing satu sesi ACTIVE/device | End sessions ada; reset belum ada | PARTIAL — trigger/runtime belum diverifikasi |
| audit_logs | Belum ada Room Entity/DAO | Dictionary menetapkan relasi konseptual | Append-only belum ada di source | Belum ada | BLOCKED |

## 8. Putusan Tahap 5

**Tahap 5 COMPLETE sebagai deliverable audit dan spesifikasi teknis.** Source, dependency, relasi tenant, migration v4→v5, dan artifact schema export telah diperiksa. DOC-023 mencatat kontrak target dan test yang wajib dibuat.

**M1-02 tetap NOT PASS / BLOCKED untuk implementasi final** sampai:
- constraint role/status/must_change_pin ditegakkan dan negative tests lulus;
- `audit_logs` ditambahkan sesuai Data Dictionary dan transaksi atomik;
- edit employee dan owner PIN reset diimplementasikan;
- file schema v5 dipulihkan ke repository dari artifact yang terverifikasi;
- schema/migration tests lulus.

Tidak ada kode, Entity, DAO, DDL, migration, schema version, atau CI workflow yang diubah pada Tahap 5. Global schema freeze tetap NOT PASSED. Tahap berikutnya hanya boleh mengimplementasikan slice M1-02 setelah spesifikasi dan review implementasi siap; jangan menganggap seluruh Domain A atau tabel di luar slice telah lolos.
