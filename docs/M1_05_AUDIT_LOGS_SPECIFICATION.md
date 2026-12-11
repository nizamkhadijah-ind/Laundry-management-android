# DOC-041 — Spesifikasi Pelaksanaan M1-05: Audit Logs

**Tanggal:** 11 Desember 2026  
**Status:** SPECIFICATION-READY / IMPLEMENTATION NOT VERIFIED  
**Ruang lingkup:** A6 `audit_logs`, integrasi audit pada mutasi Domain A yang telah berjalan, migration Room v5→v6, dan acceptance M1-05.  
**Otoritas:** DEC-091, DEC-116, DOC-027, DOC-037–040, Data Dictionary Final, Domain A Physical Database Specification, dan Security Specification.

## 1. Putusan dan batas milestone

M1-05 mengimplementasikan penyimpanan audit lokal append-only serta memastikan mutasi penting pada Domain A menghasilkan audit event secara atomik.

M1-05 **tidak** membangun audit server, sinkronisasi audit, dashboard analitik, export audit, atau kebijakan retensi/penghapusan. Audit viewer UI juga bukan prasyarat milestone ini; repository/query internal boleh disediakan untuk verifikasi dan penggunaan Owner berikutnya, tetapi tidak boleh membuka akses audit kepada EMPLOYEE tanpa keputusan izin yang eksplisit.

M1-05 tidak mengubah alur PIN, sesi, permission, perangkat, atau UI pegawai yang telah diuji. Perubahan yang diperlukan terbatas pada pencatatan event dan transaksi yang menaunginya.

## 2. Koreksi status baseline

Pemeriksaan `main` menunjukkan:
- Commit Room v5: `57aa1c76fefd5eb590b8f30acc659475e3028534`.
- CI GitHub Actions #144 pada commit tersebut lulus untuk `testDebugUnitTest`, `assembleDebug`, dan upload artifact.
- Schema export Room v5 telah tersedia sebagai `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/5.json`.
- `AppDatabase.kt` v5 saat diperiksa masih mendaftarkan A1–A5 dan A11; A6 `audit_logs` belum terdaftar sebagai Room Entity/DAO.

Pengujian fisik E01–E11 dan S01–S05 telah dilaporkan lulus oleh pengguna. Hasil tersebut membuktikan alur pegawai dan pergantian pengguna yang diuji, tetapi **tidak membuktikan audit DEC-091**, karena A6 belum ada pada Room v5. Karena itu, fitur pegawai tetap lulus uji fungsional yang dilaporkan, sedangkan acceptance audit akun dan M1-05 masih terbuka.

## 3. Kontrak tabel A6 `audit_logs`

Kolom kanonis mengikuti Data Dictionary Final dan DOC-027:

| Kolom | Tipe SQLite | Nullability | Ketentuan |
|---|---|---|---|
| `id` | TEXT | NOT NULL | PK, UUID v4 |
| `business_id` | TEXT | NOT NULL | FK ke `businesses(id)`, ON DELETE RESTRICT |
| `actor_user_id` | TEXT | NULL | Composite FK dengan business ke `users(business_id,id)`, ON DELETE RESTRICT |
| `actor_type` | TEXT | NOT NULL | USER, SYSTEM, ADMIN |
| `action` | TEXT | NOT NULL | Kode event stabil, non-empty |
| `entity_type` | TEXT | NOT NULL | Kode tipe target, non-empty |
| `entity_id` | TEXT | NOT NULL | ID target, non-empty |
| `before_data` | TEXT | NULL | JSON terstruktur dan berversi |
| `after_data` | TEXT | NULL | JSON terstruktur dan berversi |
| `reason` | TEXT | NULL | Alasan tindakan bila relevan |
| `device_id` | TEXT | NULL | ID perangkat dari session context; tidak diberi FK pada A6 |
| `correlation_id` | TEXT | NULL | Menghubungkan beberapa event dari satu alur operasi |
| `created_at` | INTEGER | NOT NULL | UTC Unix milliseconds |

### Constraint dan relasi

1. FK `business_id → businesses(id)`, ON UPDATE NO ACTION, ON DELETE RESTRICT.
2. Composite FK `(business_id, actor_user_id) → users(business_id,id)`, ON UPDATE NO ACTION, ON DELETE RESTRICT.
3. CHECK `actor_type IN ('USER','SYSTEM','ADMIN')`.
4. USER wajib memiliki `actor_user_id`; SYSTEM/ADMIN wajib memiliki `actor_user_id IS NULL`.
5. Untuk event USER, actor harus merupakan user ACTIVE dalam business yang sama pada saat event dibuat. Validasi dilakukan di repository/transaksi dan, bila sesuai strategi DOC-027, trigger INSERT.
6. `entity_type/entity_id` adalah target audit heterogen, bukan polymorphic FK. Jangan menambahkan FK ke seluruh tabel domain.
7. `device_id` nullable dan tidak memiliki FK sampai ada keputusan relasi fisik baru.
8. `correlation_id` tidak UNIQUE; satu alur dapat menghasilkan beberapa event.
9. `action`, `entity_type`, dan `entity_id` divalidasi non-empty di domain. Jangan menambah CHECK enum action yang akan memaksa migration setiap kali domain menambah event.
10. Tidak ada `updated_at`; event tidak boleh diubah setelah dibuat.

### Append-only

- DAO normal hanya menyediakan INSERT dan query; tidak menyediakan UPDATE atau DELETE.
- Tambahkan proteksi database terhadap UPDATE/DELETE pada jalur aplikasi normal sesuai target schema dan constraint test.
- Tidak ada purge/retention job dalam M1-05. DEC-OPEN-09 tetap mengatur retensi/penghapusan; jangan membuat kebijakan retensi sendiri.
- Hash chain bukan prasyarat MVP dan tidak boleh diklaim sebagai perlindungan mutlak terhadap pemilik perangkat yang menguasai database lokal.

### JSON metadata

- `before_data` dan `after_data` berisi JSON object berversi, misalnya properti `schema_version` dan `data`.
- Validasi JSON dilakukan di lapisan domain/serializer. Jangan bergantung pada SQLite JSON1/`json_valid()` sebelum kompatibilitas SQLite minimum Android dibuktikan.
- Hanya field allowlist yang relevan untuk audit yang boleh diserialisasi.
- Dilarang menyimpan PIN mentah, PIN sementara, PIN lama/baru, `pin_hash`, `pin_salt`, token, password, secret, atau key material.
- PII hanya disimpan bila diperlukan untuk merekonstruksi perubahan; akses query audit dibatasi ke Owner pada lapisan repository/use case.

## 4. Katalog event minimum M1

Event berikut merupakan cakupan audit lokal M1. Event di-insert dalam transaksi yang sama dengan mutasi; row event dan perubahan bisnis baru terlihat bersama setelah COMMIT berhasil. Jika insert audit gagal, seluruh transaksi rollback. Percobaan gagal tanpa mutasi tidak dimasukkan ke audit bisnis ini dan tidak boleh direkam dengan menyimpan credential; diagnostic/security telemetry terpisah memerlukan keputusan tersendiri.

| Area | `action` | `entity_type` | Data before/after minimum |
|---|---|---|---|
| Pegawai | `EMPLOYEE_CREATED` | USER | ID target, display_name, phone bila ada, role, status, must_change_pin |
| Pegawai | `EMPLOYEE_UPDATED` | USER | Hanya display_name dan phone yang berubah |
| Pegawai | `EMPLOYEE_ACTIVATED` | USER | status sebelum/sesudah |
| Pegawai | `EMPLOYEE_DEACTIVATED` | USER | status sebelum/sesudah dan jumlah sesi yang diakhiri |
| Pegawai | `EMPLOYEE_PIN_RESET` | USER | must_change_pin dan jumlah sesi yang dicabut; tidak ada nilai/hash PIN |
| PIN | `USER_PIN_CHANGED` | USER | must_change_pin sebelum/sesudah; tidak ada nilai/hash PIN |
| Izin | `USER_PERMISSION_GRANTED` | USER_PERMISSION | permission_code dan is_allowed sebelum/sesudah |
| Izin | `USER_PERMISSION_REVOKED` | USER_PERMISSION | permission_code dan is_allowed sebelum/sesudah |
| Perangkat | `DEVICE_REGISTERED` | REGISTERED_DEVICE | ID, device_type, status, is_primary; tanpa identifier hardware sensitif |
| Perangkat | `DEVICE_REVOKED` | REGISTERED_DEVICE | status sebelum/sesudah |
| Perangkat | `DEVICE_REPLACED` | REGISTERED_DEVICE | ID perangkat terdampak dan status sebelum/sesudah |
| Sesi | `SESSION_STARTED` | USER_SESSION | session ID, user ID, device ID, status |
| Sesi | `SESSION_LOCKED` | USER_SESSION | status dan locked_at |
| Sesi | `SESSION_UNLOCKED` | USER_SESSION | status dan waktu transisi |
| Sesi | `SESSION_ENDED` | USER_SESSION | status dan ended_at |
| Sesi | `USER_SWITCHED` | USER_SESSION | ID sesi lama/baru dan user terkait; satu correlation_id |
| Keamanan | `BUSINESS_SECURITY_SETTINGS_UPDATED` | BUSINESS_SECURITY_SETTINGS | idle_timeout/background_timeout sebelum/sesudah |

Ketentuan:
- Mutasi pegawai empat jenis yang disebut DEC-091 (`EMPLOYEE_CREATED`, `EMPLOYEE_UPDATED`, `EMPLOYEE_DEACTIVATED`, `EMPLOYEE_PIN_RESET`) wajib tersedia; event aktivasi melengkapi lifecycle enable/disable.
- `USER_PIN_CHANGED` harus dicatat ketika forced PIN change berhasil.
- Event permission, session, dan security settings dicatat hanya untuk use case yang memang sudah tersedia pada M1; jangan menambah UI atau operasi perangkat baru demi memenuhi audit. `DEVICE_REVOKED` dan `DEVICE_REPLACED` adalah kode cadangan untuk slice mendatang, bukan acceptance M1-05 selama use case tersebut belum tersedia.
- Jika suatu alur masa depan memiliki pemohon dan penyetuju, catat sebagai event terpisah dengan actor masing-masing dan correlation_id yang sama; jangan menambah kolom approver polimorfik pada A6 tanpa keputusan schema baru.
- Jangan mencatat setiap heartbeat/activity update sebagai event audit. Login gagal, PIN salah, lockout counter, dan diagnostic exception bukan bagian katalog ini.
- Domain B/C/D/G menambahkan katalog event masing-masing ketika slice domain tersebut diimplementasikan; jangan membangun event bisnis domain tersebut sekarang.

## 5. Transaksi dan otorisasi

1. Business ID dan actor berasal dari verified session lease, bukan dari input UI.
2. Device ID berasal dari session/device context tervalidasi.
3. Mutasi dan INSERT audit log harus berada dalam satu transaksi Room.
4. Jika insert audit gagal, mutasi bisnis harus rollback seluruhnya (fail-closed).
5. Revalidasi actor, role/status, business, dan lease pada saat commit sesuai pola `ProcessAuthSessionStore.executeWithVerifiedLease()`.
6. Deactivation/reset PIN tetap mencabut sesi target dalam transaksi yang sama dengan perubahan user dan audit.
7. Edit pegawai hanya mencatat `display_name` dan `phone`; field ID, tenant, role, PIN, status, dan timestamp tidak boleh masuk jalur edit umum.
8. Untuk alur dengan beberapa event, gunakan satu `correlation_id` yang dibuat di awal use case dan dipakai konsisten. Jangan gunakan correlation_id sebagai pengganti idempotency key.

## 6. Index

Index awal yang diperbolehkan:
- `(business_id, created_at, id)` untuk urutan histori per usaha.
- `(business_id, entity_type, entity_id, created_at, id)` untuk histori satu entitas.
- `(business_id, actor_user_id, created_at, id)` hanya jika query filter actor benar-benar disediakan.

Index harus dicocokkan dengan DAO/query aktual dan diuji menggunakan EXPLAIN QUERY PLAN. Jangan membuat index spekulatif.

## 7. Migration dan hubungan dengan DEC-116

- Baseline Room v5/schema export v5 adalah input migration yang otoritatif.
- DEC-116 menetapkan migration v5→v6 untuk hardening A1–A5/A11 dan pembuatan A6/A7.
- Pembuatan tabel A7 pada schema v6 **tidak** berarti fitur M1-06 `onboarding_progress` telah selesai. Entity/schema boleh tersedia sebagai bagian migration yang telah dibekukan, tetapi repository/UI/flow M1-06 tetap ditunda ke milestone-nya.
- Jangan mengubah mapping migration v5→v10 tanpa keputusan baru.
- Rebuild harus mempertahankan seluruh data A1–A5/A11, seluruh ID, hash/salt credential, timestamps, status, FK, index, dan trigger yang sah.
- Dilarang destructive migration atau pembuatan schema snapshot manual.
- Schema export v6 harus dihasilkan oleh Room/KSP yang sama dengan source Entity dan dilacak di Git.

## 8. Acceptance M1-05

### Schema/migration
- Fresh install v6 dan upgrade fixture v5→v6 lulus.
- Room schema validation cocok dengan Entity/migration.
- Seluruh data v5 dipertahankan; `PRAGMA foreign_key_check` kosong.
- FK actor menolak actor lintas business; actor USER tanpa user ID ditolak; SYSTEM/ADMIN dengan user ID ditolak.
- actor USER inactive ditolak pada INSERT.
- UPDATE/DELETE audit ditolak pada jalur aplikasi normal.
- JSON metadata valid dan berversi; payload berisi field di luar allowlist ditolak.

### Integrasi transaksi
- Create/edit/activate/deactivate/reset PIN employee menghasilkan tepat satu event yang sesuai.
- Forced PIN change sukses menghasilkan event; kegagalan tidak menghapus flag atau membuka App Shell.
- Permission grant/revoke, device lifecycle, session lifecycle, dan perubahan security settings menghasilkan event yang benar.
- Audit failure menyebabkan rollback mutasi dan sesi terkait; tidak ada kondisi mutasi berhasil tanpa event wajib.
- Retry/double tap tidak membuat event ganda untuk satu mutasi yang sama.
- Actor, business, device, target, timestamp, before/after, reason, dan correlation_id konsisten.
- Tidak ada PIN/hash/salt/token/password/key pada database audit, Logcat, crash report, atau analytics.

### Pengujian Android fisik
- Owner membuat, mengedit, mengaktifkan, menonaktifkan, dan reset PIN pegawai; periksa audit tersimpan tepat sekali.
- Employee forced PIN change; periksa event hanya setelah perubahan sukses.
- Owner grant/revoke permission; periksa actor dan target.
- Lock, unlock, logout, switch-user; periksa urutan event dan correlation.
- Matikan aplikasi secara paksa saat mutasi berjalan; hasil harus commit lengkap atau rollback lengkap.
- Simulasikan kegagalan insert audit; perubahan bisnis tidak boleh tersimpan.
- Restart aplikasi dan pastikan histori audit tetap tersedia serta tidak dapat diedit/dihapus melalui API aplikasi.

## 9. Gate

M1-05 berstatus **NOT PASS** sampai Entity, DAO, repository/use case integration, migration v5→v6, Room schema export, automated tests, CI evidence, dan uji fisik yang relevan tersedia.

E01–E11 dan S01–S05 tetap tercatat lulus sebagai pengujian alur yang telah dilakukan; pengujian audit tambahan tidak membatalkan hasil tersebut, tetapi wajib dilakukan untuk menutup DEC-091 dan M1-05.

Tidak ada perubahan kode aplikasi, Entity/DAO, DDL, migration, schema version, build, atau test yang dibuat/dijalankan oleh dokumen ini.
