### Tahap 8 — Kamus Data Final

> **Status ownership dan daftar tabel per 2026-12-15:** baseline aktif 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda). C16 telah masuk Room v11. Angka historis sebelum C16 tidak menjadi baseline aktif. G memiliki tiga tabel pengaturan; H memiliki 8 LOCAL+30 SERVER; E memiliki 26 LOCAL+2 SERVER; D memiliki `supplier_payments`; F memiliki `inventory_batch_allocations`. E27/E28 telah dipindahkan ke E; H-L07/H-L08 kini memiliki rancangan kolom/PK/unique key yang disetujui, tetapi belum TECH-VERIFIED; H2 dan E11–E15 dipromosikan menjadi MVP Inti terbatas untuk entitlement/order M3 sesuai DEC-132/134. A8–A10 adalah referensi legacy untuk audit variasi field terhadap G1–G3. Definisi, tipe, nullability, PK/FK, index, dan constraints belum TECH-VERIFIED.

### Kelompok A: Identitas Usaha, Pengguna, dan Hak Akses

Kita mulai menerjemahkan ERD Induk menjadi spesifikasi struktur tabel. Mulai tahap ini, setiap tabel harus mempunyai definisi kolom yang cukup jelas agar nantinya dapat dibuat menjadi Room Entity dan database server tanpa menebak-nebak.

Standar yang berlaku: UUID v4 sebagai ID, timestamp UTC Unix milliseconds, uang rupiah INTEGER, dan seluruh tabel operasional lokal terisolasi berdasarkan `business_id`.

### A1. `businesses`

MVP Inti
Identitas utama usaha

Menyimpan identitas usaha yang menggunakan aplikasi.

| Kolom                | Tipe    | Ketentuan                               |
| -------------------- | ------- | --------------------------------------- |
| id                   | TEXT    | PK, UUID                                |
| central_business_id  | TEXT    | Nullable, ID usaha di server            |
| business_name        | TEXT    | Wajib                                   |
| owner_name           | TEXT    | Wajib                                   |
| owner_phone          | TEXT    | Nullable                                |
| business_address     | TEXT    | Nullable                                |
| business_status      | TEXT    | ACTIVE, INACTIVE, SUSPENDED             |
| registration_status  | TEXT    | LOCAL_ONLY, PENDING, VERIFIED, REJECTED |
| identity_verified_at | INTEGER | Nullable                                |
| business_timezone    | TEXT    | Default Asia/Jakarta                    |
| created_at           | INTEGER | Wajib                                   |
| updated_at           | INTEGER | Wajib                                   |

Aturan:

* Satu instalasi lokal mempunyai satu usaha utama pada MVP.

* `central_business_id` tidak boleh dibuat sendiri oleh aplikasi sebelum server mengonfirmasinya.

* Status lokal dan status lisensi tidak boleh disatukan.

* Penghapusan usaha tidak boleh menghapus histori transaksi secara otomatis.

Catatan arsitektur: `businesses` adalah identitas operasional lokal. Identitas pusat tetap berada pada `central_businesses`.

### A2. `users`

MVP Inti
Akun pemilik dan karyawan

| Kolom         | Tipe    | Ketentuan            |
| ------------- | ------- | -------------------- |
| id            | TEXT    | PK, UUID             |
| business_id   | TEXT    | FK ke businesses     |
| display_name  | TEXT    | Wajib                |
| phone         | TEXT    | Nullable             |
| pin_hash      | TEXT    | Wajib                |
| pin_salt      | TEXT    | Wajib                |
| role          | TEXT    | OWNER atau EMPLOYEE  |
| status        | TEXT    | ACTIVE atau INACTIVE |
| created_at      | INTEGER | Wajib                |
| last_login_at   | INTEGER | Nullable             |
| must_change_pin | INTEGER | Wajib, default 0     |

Constraint:

* UNIQUE `(business_id, id)`.

* FK `business_id` → `businesses(id)`; `businesses` adalah root tenant dengan PK tunggal `id`. `UNIQUE (business_id, id)` menjadi parent key untuk composite FK dari tabel anak seperti `user_permissions` dan `user_sessions`.

* Setiap usaha harus mempunyai minimal satu pemilik aktif.

* Nomor telepon tidak menjadi identitas unik pengguna.

* PIN tidak boleh disimpan dalam bentuk teks biasa atau hash cepat tanpa KDF.

Keamanan PIN: gunakan KDF yang sesuai untuk autentikasi lokal, dengan salt acak per pengguna dan parameter yang diuji pada perangkat Android kelas 4 GB RAM.

### A3. `user_permissions`

MVP Inti
Pengaturan izin individual

| Kolom           | Tipe    | Ketentuan   |
| --------------- | ------- | ----------- |
| id              | TEXT    | PK, UUID    |
| business_id     | TEXT    | Wajib       |
| user_id         | TEXT    | FK ke users |
| permission_code | TEXT    | Wajib       |
| is_allowed      | INTEGER | 0 atau 1    |
| created_at      | INTEGER | Wajib       |
| updated_at      | INTEGER | Wajib       |

Constraint:

* UNIQUE `(business_id, user_id, permission_code)`.

* Composite FK `(business_id, user_id)` ke users.

* Izin sensitif menggunakan prinsip default-deny.

Contoh `permission_code`:

* `ORDER_CREATE`

* `ORDER_EDIT`

* `ORDER_CANCEL`

* `PAYMENT_RECEIVE`

* `PAYMENT_REFUND_REQUEST`

* `CUSTOMER_VIEW`

* `INVENTORY_ADJUST`

* `REPORT_VIEW`

* `SETTINGS_MANAGE`

Penting: izin karyawan tidak boleh memberikan kewenangan mengubah saldo kredit atau poin secara langsung. Persetujuan pusat tetap wajib untuk tindakan ekonomi yang memang memerlukannya.

### A4. `user_sessions`

MVP Inti

Mencatat sesi penggunaan akun pada perangkat lokal.

| Kolom            | Tipe    | Ketentuan                |
| ---------------- | ------- | ------------------------ |
| id               | TEXT    | PK, UUID                 |
| business_id      | TEXT    | Wajib                    |
| user_id          | TEXT    | FK ke users              |
| device_id        | TEXT    | FK ke registered_devices |
| started_at       | INTEGER | Wajib                    |
| last_activity_at | INTEGER | Wajib                    |
| locked_at        | INTEGER | Nullable                 |
| ended_at         | INTEGER | Nullable                 |
| status           | TEXT    | ACTIVE, LOCKED, ENDED    |

Aturan:

* Satu pengguna dapat memiliki banyak histori sesi.

* Satu sesi hanya mempunyai satu pengguna dan satu perangkat.

* Sesi berakhir ketika logout atau dinyatakan tidak aktif berdasarkan kebijakan.

* PIN tetap diperlukan untuk membuka sesi yang terkunci sesuai kebijakan keamanan.

### A5. `registered_devices`

MVP Inti

Mencatat perangkat yang terdaftar pada instalasi usaha.

| Kolom               | Tipe    | Ketentuan                 |
| ------------------- | ------- | ------------------------- |
| id                  | TEXT    | PK, UUID                  |
| business_id         | TEXT    | FK ke businesses          |
| device_name         | TEXT    | Wajib                     |
| device_type         | TEXT    | PHONE, TABLET, OTHER      |
| app_installation_id | TEXT    | Wajib                     |
| central_device_id   | TEXT    | Nullable                  |
| is_primary          | INTEGER | 0 atau 1                  |
| status              | TEXT    | ACTIVE, REVOKED, REPLACED |
| registered_at       | INTEGER | Wajib                     |
| last_seen_at        | INTEGER | Nullable                  |

Constraint:

* UNIQUE `(business_id, id)`.

* UNIQUE `(business_id, app_installation_id)`.

* Maksimal satu perangkat utama aktif pada MVP.

Jangan menggunakan IMEI atau identitas perangkat sensitif sebagai kunci utama. `app_installation_id` harus dibuat oleh aplikasi dan dapat diganti melalui prosedur registrasi perangkat.

### A11. `business_security_settings`

> **Status keputusan DEC-085 (2026-12-10):** identitas fisik resmi Domain A / LOCAL / MVP Inti. Tabel ini sudah terdaftar pada Room v4 dan dipertahankan tanpa perubahan nama atau struktur. ID A11 dipilih agar tidak bertabrakan dengan A8–A10 yang merupakan referensi legacy Domain G. Baseline diperbarui menjadi 178 identitas fisik (146 LOCAL + 32 SERVER; 177 nama berbeda). Keputusan identitas/ownership ini tidak menyatakan kolom, constraint, relasi, atau migration telah TECH-VERIFIED.

MVP Inti

Menyimpan kebijakan auto-lock per usaha di database lokal Room agar perubahan pengaturan dan validasi sesi `OWNER` berjalan atomik dalam transaksi yang dilindungi session lease.

| Kolom              | Tipe    | Ketentuan                                     |
| ------------------ | ------- | --------------------------------------------- |
| business_id        | TEXT    | PK, FK ke `businesses(id)` ON DELETE RESTRICT |
| idle_timeout       | TEXT    | Wajib, `FIVE_MINUTES`, `TEN_MINUTES`, `NEVER` |
| background_timeout | TEXT    | Wajib, `FIVE_MINUTES`, `TEN_MINUTES`, `NEVER` |
| updated_at         | INTEGER | Wajib                                         |

Constraint:

* Maksimal satu baris pengaturan keamanan per `business_id`.

* Default `idle_timeout` dan `background_timeout` adalah `FIVE_MINUTES`.

* Mutasi hanya boleh dilakukan oleh akun `OWNER` aktif dengan session lease yang masih valid.

### A6. `audit_logs`

MVP Inti
Histori tindakan penting

| Kolom          | Tipe    | Ketentuan           |
| -------------- | ------- | ------------------- |
| id             | TEXT    | PK, UUID            |
| business_id    | TEXT    | Wajib               |
| actor_user_id  | TEXT    | Nullable, FK ke users jika actor_type=USER; SYSTEM/ADMIN tanpa FK lokal |
| actor_type     | TEXT    | USER, SYSTEM, ADMIN |
| action         | TEXT    | Wajib               |
| entity_type    | TEXT    | Wajib               |
| entity_id      | TEXT    | Wajib               |
| before_data    | TEXT    | Nullable            |
| after_data     | TEXT    | Nullable            |
| reason         | TEXT    | Nullable            |
| device_id      | TEXT    | Nullable            |
| correlation_id | TEXT    | Nullable            |
| created_at     | INTEGER | Wajib               |

Aturan:

* Audit log bersifat append-only.

* Tidak boleh diedit atau dihapus melalui aplikasi biasa.

* `before_data` dan `after_data` harus menggunakan format terstruktur dan berversi.

* Jangan memasukkan PIN, token, password, atau kunci enkripsi.

* `entity_type` dan `entity_id` hanya untuk penelusuran audit, bukan pengganti foreign key transaksi.

Untuk mendeteksi perubahan tidak sah, rancangan dapat menggunakan hash chain. Namun hash chain lokal bukan jaminan mutlak terhadap manipulasi perangkat yang sudah dikuasai penyerang.

### A7. `onboarding_progress`

MVP Inti

Menyimpan kemajuan pengaturan awal usaha.

| Kolom        | Tipe    | Ketentuan                                    |
| ------------ | ------- | -------------------------------------------- |
| id           | TEXT    | PK, UUID                                     |
| business_id  | TEXT    | FK ke businesses                             |
| step_code    | TEXT    | Wajib                                        |
| status       | TEXT    | NOT_STARTED, IN_PROGRESS, COMPLETED, SKIPPED |
| completed_at | INTEGER | Nullable                                     |
| updated_at   | INTEGER | Wajib                                        |

Constraint:

\- UNIQUE `(business_id, step_code)`.

Contoh langkah:

* `BUSINESS_PROFILE`

* `SERVICE_SETUP`

* `PRODUCTION_SETUP`

* `FINANCE_SETUP`

* `STAFF_SETUP`

* `RECEIPT_SETUP`

* `BACKUP_SETUP`

Pengguna boleh menyimpan progres dan melanjutkan nanti. Pengaturan opsional boleh dilewati.

### A8. Legacy reference — `business_settings` (no separate physical table)

**Status:** arsip definisi lama, bukan spesifikasi fisik aktif. Gunakan hanya G1 di Domain G; kolom A8 tidak boleh dipakai untuk membuat tabel atau migration.

MVP Inti

Menyimpan pengaturan usaha yang berlaku saat ini.

| Kolom              | Tipe    | Ketentuan                      |
| ------------------ | ------- | ------------------------------ |
| id                 | TEXT    | PK, UUID                       |
| business_id        | TEXT    | FK ke businesses               |
| setting_key        | TEXT    | Wajib                          |
| setting_value      | TEXT    | Wajib                          |
| value_type         | TEXT    | STRING, INTEGER, BOOLEAN, JSON |
| updated_by_user_id | TEXT    | Nullable                       |
| updated_at         | INTEGER | Wajib                          |

Constraint:

* UNIQUE `(business_id, setting_key)`.

* Composite FK untuk `updated_by_user_id`.

Contoh pengaturan:

* zona waktu;

* mata uang;

* kebijakan penyerahan;

* pengaturan pengingat;

* tema tampilan;

* konfigurasi operasional sederhana.

Jangan menaruh seluruh konfigurasi bisnis sebagai satu JSON besar. Pengaturan yang membutuhkan relasi, histori, atau validasi khusus tetap menggunakan tabel domain masing-masing.

### A9. Legacy reference — `business_setting_versions` (no separate physical table)

**Status:** arsip definisi lama, bukan spesifikasi fisik aktif. Gunakan hanya G2 di Domain G; kolom A9 tidak boleh dipakai untuk membuat tabel atau migration.

MVP Inti

Mencatat versi historis pengaturan yang berdampak terhadap transaksi atau operasional.

| Kolom              | Tipe    | Ketentuan |
| ------------------ | ------- | --------- |
| id                 | TEXT    | PK, UUID  |
| business_id        | TEXT    | Wajib     |
| setting_key        | TEXT    | Wajib     |
| version_number     | INTEGER | Wajib     |
| setting_value      | TEXT    | Wajib     |
| effective_from     | INTEGER | Wajib     |
| effective_until    | INTEGER | Nullable  |
| created_by_user_id | TEXT    | Nullable  |
| created_at         | INTEGER | Wajib     |

Constraint:

* UNIQUE `(business_id, setting_key, version_number)`.

* Versi historis tidak boleh ditimpa.

* Periode berlaku tidak boleh tumpang tindih untuk pengaturan yang hanya boleh memiliki satu versi aktif.

* Transaksi menyimpan referensi versi yang digunakan jika pengaturan tersebut memengaruhi perhitungan.

### A10. Legacy reference — `document_number_sequences` (no separate physical table)

**Status:** arsip definisi lama, bukan spesifikasi fisik aktif. Gunakan hanya G3 di Domain G; kolom A10 tidak boleh dipakai untuk membuat tabel atau migration.

MVP Inti

Mengatur nomor dokumen yang ditampilkan kepada pengguna.

| Kolom         | Tipe    | Ketentuan                            |
| ------------- | ------- | ------------------------------------ |
| id            | TEXT    | PK, UUID                             |
| business_id   | TEXT    | FK ke businesses                     |
| document_type | TEXT    | ORDER, RECEIPT, OTHER                |
| period_key    | TEXT    | Wajib, gunakan '' jika tanpa periode |
| prefix        | TEXT    | Nullable                             |
| last_number   | INTEGER | Default 0                            |
| number_width  | INTEGER | Default sesuai konfigurasi           |
| updated_at    | INTEGER | Wajib                                |

Constraint:

* UNIQUE `(business_id, document_type, period_key)`.

* `last_number` tidak boleh negatif.

* Pengambilan nomor harus dilakukan atomik.

* Nomor yang sudah pernah dipakai tidak boleh digunakan ulang, termasuk nomor pesanan yang dibatalkan.

Contoh nomor pesanan:

```text
ORD-202612-000001
ORD-202612-000002
ORD-202612-000003
```

Nomor internal UUID tetap terpisah dari nomor dokumen yang dibaca pengguna.

### 8.11. Ringkasan relasi Kelompok A

```mermaid

erDiagram
    BUSINESSES ||--o{ USERS : memiliki
    BUSINESSES ||--o{ REGISTERED_DEVICES : mendaftarkan
    USERS ||--o{ USER_PERMISSIONS : menerima
    USERS ||--o{ USER_SESSIONS : menggunakan
    REGISTERED_DEVICES ||--o{ USER_SESSIONS : digunakan
    BUSINESSES ||--o{ AUDIT_LOGS : mencatat
    USERS o|--o{ AUDIT_LOGS : melakukan
    BUSINESSES ||--o{ ONBOARDING_PROGRESS : menyimpan
    BUSINESSES ||--o{ BUSINESS_SETTINGS : mengatur
    BUSINESSES ||--o{ BUSINESS_SETTING_VERSIONS : memiliki
    BUSINESSES ||--o{ DOCUMENT_NUMBER_SEQUENCES : menggunakan
```

### 8.12. Temuan audit Kelompok A

Ada tiga hal yang harus diperhatikan ketika implementasi nanti:

* Pemilik usaha tidak boleh terkunci keluar. Sistem harus menjamin setidaknya satu akun OWNER aktif, termasuk ketika akun pemilik lain dinonaktifkan.

* Nomor dokumen harus tahan terhadap aplikasi yang berhenti mendadak. Pengambilan nomor dan penyimpanan pesanan harus dirancang agar tidak menghasilkan nomor ganda.

* Pengaturan historis tidak boleh tertimpa. Perubahan harga dan aturan operasional harus menggunakan versi atau snapshot yang sesuai.

Kelompok A

8 identitas fisik diperinci (A1–A7 dan A11); A8–A10 adalah tiga referensi legacy untuk G1–G3, bukan tabel fisik tambahan.

Spesifikasi kolom, tipe data, relasi, dan aturan utama sudah disusun. Belum menjadi SQL final atau Room Entity.

Berikutnya: Kelompok B — Pelanggan, Layanan, Tarif, Pesanan, dan Revisi.

Kelompok ini sangat penting karena menjadi pusat transaksi aplikasi. Kita akan memastikan perhitungan harga, berat aktual, berat tagihan, diskon, biaya tambahan, dan revisi pesanan tidak menimbulkan ketidaksesuaian antara nota, pembayaran, dan laporan.

### Tahap 8 — Kamus Data Final

### Audit perbedaan definisi legacy A8–A10 versus G1–G3

Ownership fisik ketiga tabel sudah diputuskan berada di G. Definisi A8–A10 di bawah hanya dipertahankan untuk menelusuri perbedaan historis; jangan membuat tabel A kedua.

| Tabel | Perbedaan yang ditemukan | Status field |
|---|---|---|
| `business_settings` | A8 memakai `value_type: STRING, INTEGER, BOOLEAN, JSON`; G1 memakai `STRING, NUMBER, BOOLEAN, JSON`. | RESOLVED — gunakan G1 `NUMBER` agar mendukung nilai integer/desimal; A8 hanya legacy. `setting_value` tetap TEXT dan divalidasi sesuai `value_type`. |
| `business_setting_versions` | A9 memakai `setting_value` dan `created_by_user_id`; G2 memakai `setting_value_snapshot`, `changed_by_user_id`, serta `change_reason`. | RESOLVED — gunakan snapshot eksplisit, aktor perubahan, dan alasan opsional dari G2; A9 hanya legacy. |
| `document_number_sequences` | A10 memakai `last_number` dan `number_width`; G3 memakai `next_number`, `padding_length`, `reset_policy`, serta menambahkan tipe PAYMENT/EXPENSE. | RESOLVED — gunakan `next_number` (nomor berikutnya yang belum dipakai), `padding_length`, dan `reset_policy` dari G3; A10 hanya legacy. |

G1–G3 adalah definisi kanonis yang dipilih untuk satu tabel fisik per nama. A8–A10 tetap sebagai catatan historis, bukan tabel fisik. Perbedaan semantik yang tersisa harus diuji pada implementasi generator nomor dan validasi nilai, bukan dengan membuat tabel duplikat.

### Kelompok B: Pelanggan, Layanan, Tarif, Pesanan, dan Revisi

Kelompok ini merupakan inti operasional aplikasi. Struktur harus mampu menangani laundry kiloan, satuan, variasi layanan, biaya tambahan, diskon, dan perubahan pesanan tanpa merusak histori transaksi.

Ada 15 tabel dalam kelompok ini.

### B1. `customers`

MVP Inti

Menyimpan profil pelanggan milik satu usaha laundry.

| Kolom            | Tipe    | Ketentuan             |
| ---------------- | ------- | --------------------- |
| id               | TEXT    | PK, UUID              |
| business_id      | TEXT    | FK ke businesses      |
| customer_number  | TEXT    | Nullable; NULL = belum diberi nomor; jika terisi unik per usaha; Owner-only assignment/change (DEC-139) |
| name             | TEXT    | Wajib                 |
| normalized_name  | TEXT    | Wajib dipersist; hasil normalisasi name, dipelihara saat name berubah (DEC-094) |
| phone            | TEXT    | Nullable              |
| normalized_phone | TEXT    | Nullable; hasil normalisasi phone, dipelihara saat phone berubah (DEC-094) |
| address          | TEXT    | Nullable              |
| notes            | TEXT    | Nullable              |
| status           | TEXT    | ACTIVE, ARCHIVED      |
| credit_limit_amount | INTEGER | 0=tanpa fasilitas; positif=batas; NULL=tanpa batas |
| created_at       | INTEGER | Wajib                 |
| updated_at       | INTEGER | Wajib                 |

Constraint:

* UNIQUE `(business_id, id)`.

* UNIQUE `(business_id, customer_number)`.

* Nama dan nomor telepon tidak boleh menjadi UNIQUE.
* DEC-094/097: normalized_name memakai Unicode NFKC, trim, whitespace collapse, lowercase/case-fold locale-independent; tanda baca/diakritik dipertahankan. normalized_phone mengubah digit Unicode ke ASCII dan membuang pemisah, mempertahankan + di awal; tidak menebak kode negara. Simpan atomik bersama source field.

* Nomor telepon boleh kosong.

* Pelanggan yang mempunyai transaksi tidak boleh dihapus sembarangan.
* `credit_limit_amount` default 0; nilai positif menetapkan batas kredit; NULL berarti tanpa batas. Perubahan wajib dicatat pada `audit_logs` dengan nilai sebelum/sesudah, aktor, waktu, dan alasan.
* Pemakaian kredit yang melampaui batas ditolak secara default; pengecualian hanya melalui persetujuan pemilik yang tercatat dan divalidasi atomik.

Aturan bisnis:

* Nomor pelanggan tidak dibuat otomatis. Penetapan, penggantian, dan pengosongan hanya dilakukan OWNER aktif sesuai DEC-139; NULL berarti belum diberi nomor.

* Pencarian dapat menggunakan nama dan nomor telepon.

* Sistem boleh memberi peringatan dugaan pelanggan duplikat, tetapi tidak boleh otomatis menggabungkan profil.

### B2. `customer_notes`

MVP Inti

Menyimpan catatan hubungan dan penanganan khusus pelanggan.

| Kolom              | Tipe    | Ketentuan                          |
| ------------------ | ------- | ---------------------------------- |
| id                 | TEXT    | PK                                 |
| business_id        | TEXT    | Wajib                              |
| customer_id        | TEXT    | FK ke customers                    |
| note_type          | TEXT    | GENERAL, SERVICE, COMPLAINT, OTHER |
| content            | TEXT    | Wajib                              |
| created_by_user_id | TEXT    | Wajib untuk catatan baru; FK tenant-aware ke users |
| created_at         | INTEGER | Wajib                              |
| updated_at         | INTEGER | Wajib                              |
| status             | TEXT    | ACTIVE, ARCHIVED                   |

Catatan harus memiliki pembuat dan waktu pembuatan. Catatan historis penting tidak boleh diubah tanpa jejak audit.

### B3. `customer_preferences`

MVP Inti

Menyimpan preferensi pelanggan yang digunakan untuk pelayanan.

| Kolom              | Tipe    | Ketentuan                      |
| ------------------ | ------- | ------------------------------ |
| id                 | TEXT    | PK                             |
| business_id        | TEXT    | Wajib                          |
| customer_id        | TEXT    | FK                             |
| preference_key     | TEXT    | Wajib                          |
| preference_value   | TEXT    | Wajib                          |
| value_type         | TEXT    | STRING, INTEGER, BOOLEAN, JSON |
| updated_by_user_id | TEXT    | Nullable                       |
| updated_at         | INTEGER | Wajib                          |

Constraint:

\- UNIQUE `(business_id, customer_id, preference_key)`.

Contoh:

* pewangi pilihan;

* cara pelipatan;

* perhatian terhadap bahan tertentu;

* instruksi pelayanan.

Preferensi tidak boleh otomatis diterapkan ke pesanan tanpa dapat diperiksa dan dikonfirmasi petugas.

### B4. `customer_follow_ups`

MVP Inti

Menyimpan tindak lanjut hubungan pelanggan.

| Kolom            | Tipe    | Ketentuan                          |
| ---------------- | ------- | ---------------------------------- |
| id               | TEXT    | PK                                 |
| business_id      | TEXT    | Wajib                              |
| customer_id      | TEXT    | FK                                 |
| follow_up_type   | TEXT    | SERVICE, COMPLAINT, PAYMENT, OTHER |
| description      | TEXT    | Wajib                              |
| due_at           | INTEGER | Nullable                           |
| status           | TEXT    | PENDING, COMPLETED, CANCELLED      |
| assigned_user_id | TEXT    | Nullable                           |
| completed_at     | INTEGER | Nullable                           |
| cancelled_at     | INTEGER | Nullable; DEC-102                  |
| created_at       | INTEGER | Wajib                              |

Pengingat tindak lanjut harus dapat dinonaktifkan atau diselesaikan. Tidak boleh terus menghasilkan notifikasi setelah status selesai. DEC-102: PENDING → COMPLETED/CANCELLED; completed_at hanya terisi pada COMPLETED; cancelled_at dicatat untuk CANCELLED; due_at NULL berarti tidak dijadwalkan.

### B5. `customer_consents`

MVP Lanjutan
Riwayat persetujuan

Mencatat persetujuan pelanggan secara terpisah untuk keanggotaan dan pemasaran.

| Kolom               | Tipe    | Ketentuan             |
| ------------------- | ------- | --------------------- |
| id                  | TEXT    | PK                    |
| business_id         | TEXT    | Wajib                 |
| customer_id         | TEXT    | FK                    |
| consent_type        | TEXT    | MEMBERSHIP, MARKETING |
| consent_status      | TEXT    | GRANTED, REVOKED      |
| source              | TEXT    | FORM, STAFF, OTHER    |
| recorded_by_user_id | TEXT    | Nullable              |
| created_at          | INTEGER | Wajib                 |
| notes               | TEXT    | Nullable              |

Penting: tabel ini merupakan histori append-only. Jangan memakai UNIQUE `(business_id, customer_id, consent_type)` karena pelanggan dapat memberikan persetujuan, mencabutnya, lalu memberikan persetujuan kembali.

Status persetujuan terkini ditentukan dari peristiwa terakhir yang sah menurut `(created_at,id)`; MARKETING consent eksplisit dan terpisah dari MEMBERSHIP (DEC-102).

### B6. `service_categories`

MVP Inti

| Kolom       | Tipe    | Ketentuan        |
| ----------- | ------- | ---------------- |
| id          | TEXT    | PK               |
| business_id | TEXT    | Wajib            |
| name        | TEXT    | Wajib            |
| code        | TEXT    | Wajib            |
| description | TEXT    | Nullable         |
| sort_order  | INTEGER | Default 0        |
| status      | TEXT    | ACTIVE, INACTIVE |
| created_at  | INTEGER | Wajib            |
| updated_at  | INTEGER | Wajib            |

Constraint:

* UNIQUE `(business_id, code)`.

* Kategori yang sudah digunakan tidak dihapus, tetapi dinonaktifkan.

Contoh kategori:

* Kiloan.

* Satuan.

* Sepatu.

* Tas.

* Karpet.

### B7. `services`

MVP Inti

Menyimpan katalog layanan utama.

| Kolom                      | Tipe    | Ketentuan                   |
| -------------------------- | ------- | --------------------------- |
| id                         | TEXT    | PK                          |
| business_id                | TEXT    | Wajib                       |
| category_id                | TEXT    | FK                          |
| service_code               | TEXT    | Wajib                       |
| name                       | TEXT    | Wajib                       |
| unit_code                  | TEXT    | KG, PCS, PAIR, ITEM, dll.   |
| pricing_mode               | TEXT    | PER_WEIGHT, PER_UNIT, FIXED |
| base_price                 | INTEGER | Rupiah                      |
| estimated_duration_minutes | INTEGER | Nullable                    |
| description                | TEXT    | Nullable                    |
| status                     | TEXT    | ACTIVE, INACTIVE            |
| created_at                 | INTEGER | Wajib                       |
| updated_at                 | INTEGER | Wajib                       |

Constraint:

* UNIQUE `(business_id, service_code)`.

* `base_price` tidak boleh negatif.

* Layanan yang sudah digunakan tidak boleh dihapus.

* Harga transaksi lama tetap memakai snapshot.

### B8. `service_variants`

MVP Inti

Menyimpan variasi layanan seperti Reguler, Express, dan Same Day.

| Kolom                           | Tipe    | Ketentuan                     |
| ------------------------------- | ------- | ----------------------------- |
| id                              | TEXT    | PK                            |
| business_id                     | TEXT    | Wajib                         |
| service_id                      | TEXT    | FK                            |
| variant_code                    | TEXT    | Wajib                         |
| name                            | TEXT    | Wajib                         |
| pricing_mode                    | TEXT    | FIXED_PRICE, PRICE_ADJUSTMENT |
| fixed_price                     | INTEGER | Nullable                      |
| adjustment_type                 | TEXT    | FIXED_AMOUNT, PERCENTAGE      |
| adjustment_value                | INTEGER | Nullable                      |
| minimum_weight_grams            | INTEGER | Nullable                      |
| minimum_fee                     | INTEGER | Nullable                      |
| weight_rounding_mode            | TEXT    | NONE, UP, DOWN, NEAREST       |
| weight_rounding_increment_grams | INTEGER | Nullable                      |
| estimated_duration_minutes      | INTEGER | Nullable                      |
| cutoff_time                     | TEXT    | Nullable                      |
| status                          | TEXT    | ACTIVE, INACTIVE              |
| created_at                      | INTEGER | Wajib                         |
| updated_at                      | INTEGER | Wajib                         |

Constraint:

* UNIQUE `(business_id, service_id, variant_code)` — DEC-095.
* UNIQUE `(business_id, service_id, id)` sebagai candidate key untuk composite FK yang memastikan variant yang dipakai order item berasal dari service yang sama.

Validasi:

* `FIXED_PRICE` wajib mempunyai `fixed_price` dan tidak memakai `adjustment_type`.

* `PRICE_ADJUSTMENT` wajib mempunyai `adjustment_type` dan `adjustment_value`.

* Persentase menggunakan basis points; adjustment_value adalah Rupiah untuk FIXED_AMOUNT dan basis points untuk PERCENTAGE (DEC-098/099).

* `minimum_weight_grams` dan `minimum_fee` tidak boleh negatif.

* Jika pembulatan aktif, increment wajib lebih dari nol.

* Nilai konfigurasi harus divalidasi sesuai jenis layanan.

Contoh:

Harga Reguler Rp8.000/kg. Express menambahkan Rp3.000/kg.

* Mode: `PRICE_ADJUSTMENT`

* Adjustment: `FIXED_AMOUNT`

* Nilai: 3000

Harga akhir: Rp11.000/kg.

### B9. `service_additional_fees`

MVP Inti

Menyimpan biaya tambahan seperti layanan khusus atau biaya penanganan.

| Kolom               | Tipe    | Ketentuan                   |
| ------------------- | ------- | --------------------------- |
| id                  | TEXT    | PK                          |
| business_id         | TEXT    | Wajib                       |
| service_id          | TEXT    | Nullable                    |
| fee_code            | TEXT    | Wajib                       |
| name                | TEXT    | Wajib                       |
| applicability_scope | TEXT    | SERVICE_ITEM, ORDER         |
| calculation_type    | TEXT    | FIXED, PER_UNIT, PERCENTAGE |
| amount              | INTEGER | Wajib untuk FIXED/PER_UNIT; NULL untuk PERCENTAGE (DEC-096) |
| percentage_basis_points | INTEGER | Wajib untuk PERCENTAGE; NULL untuk FIXED/PER_UNIT (DEC-096) |
| is_optional         | INTEGER | 0 atau 1                    |
| application_mode    | TEXT    | MANUAL, AUTOMATIC           |
| description         | TEXT    | Nullable                    |
| status              | TEXT    | ACTIVE, INACTIVE            |

Aturan:

* `SERVICE_ITEM` dapat terkait dengan layanan tertentu.

* `ORDER` berlaku pada keseluruhan pesanan.

* `MANUAL` memerlukan tindakan pengguna.

* `AUTOMATIC` hanya boleh diterapkan jika syaratnya jelas dan dapat diuji.
* FIXED memakai amount sekali per scope; PER_UNIT memakai amount dikali kuantitas unit dasar; PERCENTAGE memakai percentage_basis_points dikali basis eligible / 10000.
* Basis SERVICE_ITEM: line subtotal setelah varian, sebelum order-level adjustment. Basis ORDER: subtotal semua line setelah item discount, sebelum order-level discount/fee. Fee tidak menghitung fee lain (DEC-099).
* Pembulatan standard half-up per baris; integer arithmetic 64-bit. Tidak ada cap global 10000 bps; nilai non-negatif.
* Fee yang syaratnya tidak deterministik harus MANUAL; tidak ada rule engine bebas pada MVP.

### B10. `orders`

MVP Inti

Tabel utama pesanan laundry.

| Kolom                   | Tipe    | Ketentuan             |
| ----------------------- | ------- | --------------------- |
| id                      | TEXT    | PK                    |
| business_id             | TEXT    | Wajib                 |
| customer_id             | TEXT    | FK                    |
| order_number            | TEXT    | Wajib, unik per usaha |
| idempotency_key         | TEXT    | Wajib                 |
| payload_hash            | TEXT    | Wajib, SHA-256 canonical payload (DEC-101) |
| order_status            | TEXT    | Status operasional    |
| payment_status          | TEXT    | UNPAID, PARTIAL, PAID |
| subtotal                | INTEGER | Rupiah                |
| discount_total          | INTEGER | Rupiah                |
| additional_fee_total    | INTEGER | Rupiah                |
| grand_total             | INTEGER | Rupiah                |
| estimated_completion_at | INTEGER | Nullable              |
| actual_completed_at     | INTEGER | Nullable              |
| handed_over_at          | INTEGER | Nullable              |
| notes                   | TEXT    | Nullable              |
| created_by_user_id      | TEXT    | FK ke users            |
| created_at              | INTEGER | Wajib                 |
| updated_at              | INTEGER | Wajib                 |

Constraint:

* UNIQUE `(business_id, id)`.

* UNIQUE `(business_id, order_number)`.

* UNIQUE `(business_id, idempotency_key)`.
* payload_hash sama untuk retry identik; key sama dengan hash berbeda menjadi konflik (DEC-101).
* Composite FK ke pelanggan dan pengguna.
* order_status: RECEIVED, IN_PROGRESS, READY_FOR_HANDOVER, PARTIALLY_HANDED_OVER, HANDED_OVER, CANCELLED. Tahap detail ada di Domain C (DEC-098). PARTIALLY_HANDED_OVER hanya bila partial handover aktif (DEC-093); status terminal tidak dapat dibuka ulang tanpa revision/correction.
* Nomor order dialokasikan atomik melalui G3 dan tidak pernah digunakan ulang.
* Header dan minimal satu item dibuat dalam satu transaksi; rollback jika item gagal.

### Catatan penting tentang status

`order_status` dan `payment_status` harus terpisah.

Contoh:

* Pesanan selesai, belum dibayar.

* Pesanan sedang diproses, sudah dibayar lunas.

* Pesanan siap diambil, pembayaran masih sebagian.

Jangan menyimpulkan status produksi dari status pembayaran atau sebaliknya.

### Catatan perhitungan

Rumus dasar:

\\text{Grand Total} =
\\text{Subtotal} -
\\text{Diskon} +
\\text{Biaya Tambahan}

Nilai yang tersimpan harus merupakan hasil perhitungan yang dapat direkonstruksi dari rincian transaksi dan snapshot harga.

### B11. `order_items`

MVP Inti

Menyimpan setiap layanan yang dipesan.

| Kolom                    | Tipe    | Ketentuan |
| ------------------------ | ------- | --------- |
| id                       | TEXT    | PK        |
| business_id              | TEXT    | Wajib     |
| order_id                 | TEXT    | FK        |
| service_id               | TEXT    | FK        |
| service_name_snapshot    | TEXT    | Wajib     |
| service_code_snapshot    | TEXT    | Wajib     |
| unit_code_snapshot       | TEXT    | Wajib     |
| variant_id               | TEXT    | Nullable  |
| variant_name_snapshot    | TEXT    | Nullable  |
| quantity                 | INTEGER | Wajib     |
| actual_weight_grams      | INTEGER | Nullable  |
| billable_weight_grams    | INTEGER | Nullable  |
| unit_price               | INTEGER | Rupiah    |
| base_price_snapshot      | INTEGER | Rupiah    |
| pricing_formula_snapshot | TEXT    | Wajib     |
| line_subtotal            | INTEGER | Rupiah    |
| line_discount            | INTEGER | Rupiah    |
| line_additional_fee      | INTEGER | Rupiah    |
| line_total               | INTEGER | Rupiah    |
| created_at               | INTEGER | Wajib     |

Constraint:

* UNIQUE `(business_id, id)` untuk relasi tenant-aware yang hanya memerlukan identitas item.
* UNIQUE `(business_id, order_id, id)` sebagai candidate key bagi composite FK yang membuktikan bahwa `order_item_id` memang milik `order_id` pada baris anak.
* service_id wajib dan RESTRICT; variant_id nullable dan tenant-aware. Snapshot mempertahankan harga, layanan, varian, dan formula saat transaksi.

### Arti kolom berat

* `actual_weight_grams`: berat aktual yang ditimbang.

* `billable_weight_grams`: berat yang digunakan dalam perhitungan tagihan.

Keduanya tidak boleh dicampur.

**Semantik M3 (DEC-129):** satu baris KG mewakili satu batch timbang sehingga `quantity=1`, `actual_weight_grams` wajib positif saat order disimpan, dan `billable_weight_grams` wajib positif hasil formula snapshot. Batch timbang terpisah menjadi baris terpisah. Untuk PCS/PAIR/ITEM, `quantity` adalah hitungan integer positif dan kedua kolom berat NULL. Input kg menerima maksimal tiga digit desimal (presisi 1 gram) dan dikonversi exact; input lebih presisi ditolak, bukan dibulatkan diam-diam. Constraint nullable pada schema v7 dipertahankan untuk kompatibilitas; aturan wajib KG ditegakkan oleh M3 use case/trigger acceptance.

### Arti `unit_price`

* Untuk layanan kiloan: harga per kg dalam rupiah.

* Untuk layanan satuan: harga per unit dalam rupiah.

Nilai kuantitas tetap disimpan sesuai satuan yang digunakan. Berat disimpan dalam gram untuk menghindari masalah pembulatan desimal.

### B12. `order_adjustments`

MVP Inti

Mencatat diskon, biaya tambahan, dan koreksi harga.

| Kolom               | Tipe    | Ketentuan                                  |
| ------------------- | ------- | ------------------------------------------ |
| id                  | TEXT    | PK                                         |
| business_id         | TEXT    | Wajib                                      |
| order_id            | TEXT    | FK                                         |
| order_item_id       | TEXT    | Nullable                                   |
| adjustment_type     | TEXT    | DISCOUNT, ADDITIONAL_FEE, PRICE_CORRECTION |
| calculation_type    | TEXT    | FIXED, PERCENTAGE                          |
| calculation_value   | INTEGER | Wajib; Rupiah untuk FIXED, basis points untuk PERCENTAGE |
| calculated_amount   | INTEGER | Rupiah                                     |
| adjustment_direction | TEXT    | ADD, DEDUCT; wajib untuk PRICE_CORRECTION  |
| service_additional_fee_id | TEXT | Nullable FK ke B9, RESTRICT               |
| fee_code_snapshot    | TEXT    | Nullable snapshot                          |
| fee_name_snapshot    | TEXT    | Nullable snapshot                          |
| calculation_type_snapshot | TEXT | Nullable snapshot                       |
| calculation_value_snapshot | INTEGER | Nullable snapshot                      |
| calculation_base_amount_snapshot | INTEGER | Nullable snapshot                  |
| reason              | TEXT    | Nullable                                   |
| approved_by_user_id | TEXT    | Nullable                                   |
| created_by_user_id  | TEXT    | Wajib                                      |
| created_at          | INTEGER | Wajib                                      |

Aturan:

* Diskon persentase memakai basis point.

* Penyesuaian manual harus menyimpan alasan.

* Koreksi harga tidak menghapus nilai sebelumnya.

* DISCOUNT selalu DEDUCT; ADDITIONAL_FEE selalu ADD; PRICE_CORRECTION wajib menyatakan ADD/DEDUCT. Nilai input non-negatif; calculated_amount adalah hasil final setelah rounding.
* Jika fee berasal dari B9, simpan referensi template dan snapshot; perubahan template tidak mengubah histori (DEC-100).
* Persetujuan pemilik wajib sesuai batas kewenangan.

### B13. `order_revisions`

MVP Inti

Mencatat perubahan pesanan setelah disimpan.

| Kolom               | Tipe    | Ketentuan                         |
| ------------------- | ------- | --------------------------------- |
| id                  | TEXT    | PK                                |
| business_id         | TEXT    | Wajib                             |
| order_id            | TEXT    | FK                                |
| revision_number     | INTEGER | Wajib                             |
| revision_type       | TEXT    | EDIT, PRICE_CHANGE, CANCEL, OTHER |
| before_snapshot     | TEXT    | Wajib                             |
| after_snapshot      | TEXT    | Wajib                             |
| reason              | TEXT    | Wajib                             |
| created_by_user_id  | TEXT    | Wajib                             |
| approved_by_user_id | TEXT    | Nullable                          |
| created_at          | INTEGER | Wajib                             |

Constraint:

* UNIQUE `(business_id, order_id, revision_number)`.

* Snapshot harus mempunyai versi format.

* Perubahan tidak boleh menghapus histori pembayaran.

* Perubahan harga atau diskon di luar kewenangan harus menunggu persetujuan.

### B14. `order_work_groups`

MVP Lanjutan

Mendukung pembagian pekerjaan satu pesanan menjadi beberapa kelompok kerja.

| Kolom       | Tipe    | Ketentuan                      |
| ----------- | ------- | ------------------------------ |
| id          | TEXT    | PK                             |
| business_id | TEXT    | Wajib                          |
| order_id    | TEXT    | FK                             |
| group_name  | TEXT    | Wajib                          |
| status      | TEXT    | PENDING, PROCESSING, COMPLETED |
| created_at  | INTEGER | Wajib                          |
| updated_at  | INTEGER | Wajib                          |

Satu pesanan dapat memiliki beberapa kelompok kerja, tetapi tidak menciptakan pesanan baru. Constraint: UNIQUE `(business_id,order_id,id)` untuk composite FK B15.

### B15. `order_work_group_items`

MVP Lanjutan

Mengalokasikan bagian rincian pesanan ke kelompok kerja.

| Kolom              | Tipe    | Ketentuan |
| ------------------ | ------- | --------- |
| id                 | TEXT    | PK        |
| business_id        | TEXT    | Wajib     |
| order_id           | TEXT    | FK tenant/order ke B14 dan B11 (DEC-103) |
| work_group_id      | TEXT    | FK        |
| order_item_id      | TEXT    | FK        |
| allocated_quantity | INTEGER | Wajib; gram untuk KG, hitungan unit untuk PCS/PAIR/ITEM |
| allocation_unit_code_snapshot | TEXT | Wajib; KG/PCS/PAIR/ITEM |
| created_at         | INTEGER | Wajib     |

Constraint:

* Kuantitas harus lebih dari nol.

* Alokasi tidak boleh melebihi kuantitas pesanan.

* UNIQUE `(business_id,order_id,id)` pada B14; B15 memakai composite FK `(business_id,order_id,work_group_id)` dan `(business_id,order_id,order_item_id)`.
* UNIQUE `(business_id,work_group_id,order_item_id)`; satu item satu kali per group.
* Untuk KG, alokasi berdasarkan actual_weight_grams dan hanya setelah berat aktual tersedia; jangan memakai billable_weight_grams untuk alokasi fisik.
* Pemeriksaan kumulatif lintas group wajib atomik dan tidak boleh melebihi kuantitas operasional item.

### 8.16. Peta relasi Kelompok B

```mermaid

erDiagram
    CUSTOMERS ||--o{ ORDERS : memiliki
    SERVICE_CATEGORIES ||--o{ SERVICES : mengelompokkan
    SERVICES ||--o{ SERVICE_VARIANTS : memiliki
    SERVICES ||--o{ SERVICE_ADDITIONAL_FEES : memiliki
    ORDERS ||--|{ ORDER_ITEMS : berisi
    SERVICES ||--o{ ORDER_ITEMS : digunakan
    ORDERS ||--o{ ORDER_ADJUSTMENTS : memiliki
    ORDERS ||--o{ ORDER_REVISIONS : direvisi
    ORDERS ||--o{ ORDER_WORK_GROUPS : dibagi
    ORDER_WORK_GROUPS ||--o{ ORDER_WORK_GROUP_ITEMS : memiliki
    ORDER_ITEMS ||--o{ ORDER_WORK_GROUP_ITEMS : dialokasikan
    CUSTOMERS ||--o{ CUSTOMER_NOTES : memiliki
    CUSTOMERS ||--o{ CUSTOMER_PREFERENCES : memiliki
    CUSTOMERS ||--o{ CUSTOMER_FOLLOW_UPS : memiliki
    CUSTOMERS ||--o{ CUSTOMER_CONSENTS : memiliki
```

### 8.17. Temuan audit Kelompok B

Ada empat hal yang wajib diperhatikan saat membuat implementasi:

* Perhitungan kiloan: berat aktua
n berat tagihan harus terpisah.
Harga historis: seluruh harga, varian, biaya, dan diskon harus mempunyai snapshot.
Revisi pesanan: perubahan harus mencatat sebelum dan sesudah, bukan hanya menyimpan nilai terakhir.
Persetujuan: karyawan tidak boleh mengubah harga atau memberikan diskon di luar kewenangannya.
Ada satu hal tambahan yang perlu dibakukan pada implementasi: perubahan rincian pesanan yang sudah mempunyai pembayaran harus menghitung ulang kewajiban secara konsisten, tanpa mengubah atau menghapus transaksi pembayaran sebelumnya.
Kelompok B
Spesifikasi konseptual kolom, relasi, dan aturan utama telah disusun. Belum menjadi SQL final atau Room Entity.

### Tahap 8 — Kamus Data Final

### Kelompok C: Produksi, QC, Penyerahan, dan Insiden

Kelompok ini mengatur perjalanan pesanan sejak masuk ke proses produksi sampai seluruh barang diserahkan kepada pelanggan.

Ada 15 tabel. Sebagian besar merupakan bagian MVP Inti, sedangkan penyimpanan lokasi dan pekerjaan ulang yang lebih kompleks masuk MVP Lanjutan.

Prinsip penting: perubahan workflow tidak boleh mengubah tahapan pesanan lama. Setiap pesanan harus mempunyai snapshot alur produksi yang digunakan ketika pesanan dibuat.

### C1. `production_workflows`

MVP Inti

Menyimpan konfigurasi alur produksi milik usaha.

| Kolom          | Tipe    | Ketentuan                        |
| -------------- | ------- | -------------------------------- |
| id             | TEXT    | PK, UUID                         |
| business_id    | TEXT    | Wajib                            |
| name           | TEXT    | Wajib                            |
| workflow_type  | TEXT    | SIMPLE, MEDIUM, DETAILED, CUSTOM |
| description    | TEXT    | Nullable                         |
| is_default     | INTEGER | 0 atau 1                         |
| status         | TEXT    | ACTIVE, INACTIVE                 |
| version_number | INTEGER | Wajib                            |
| created_at     | INTEGER | Wajib                            |
| updated_at     | INTEGER | Wajib                            |

Constraint:

* UNIQUE `(business_id, id)`.

* Maksimal satu workflow default yang aktif per usaha.

* Versi workflow yang sudah digunakan tidak boleh ditimpa.

* `CUSTOM` disediakan untuk perluasan; editor workflow bebas bukan bagian MVP.

### C2. `production_stages`

MVP Inti

Menyimpan daftar tahapan dalam suatu workflow.

| Kolom           | Tipe    | Ketentuan                  |
| --------------- | ------- | -------------------------- |
| id              | TEXT    | PK                         |
| business_id     | TEXT    | Wajib                      |
| workflow_id     | TEXT    | FK ke production_workflows |
| stage_code      | TEXT    | Wajib                      |
| stage_name      | TEXT    | Wajib                      |
| sequence_number | INTEGER | Wajib                      |
| is_required     | INTEGER | 0 atau 1                   |
| is_active       | INTEGER | 0 atau 1                   |
| created_at      | INTEGER | Wajib                      |

Constraint:

* UNIQUE `(business_id, id)` sebagai candidate key untuk relasi tenant-aware.

* UNIQUE `(business_id, workflow_id, id)` sebagai candidate key untuk FK komposit yang memastikan tahap berasal dari workflow yang sama.

* UNIQUE `(business_id, workflow_id, stage_code)`.

* UNIQUE `(business_id, workflow_id, sequence_number)`.

* Urutan tahapan harus valid dan tidak boleh memiliki nomor urut ganda.

* Tahapan yang sudah digunakan dalam snapshot pesanan tidak boleh dihapus.

Contoh tahapan:

| Kode        | Nama                 |
| ----------- | -------------------- |
| RECEIVED    | Diterima             |
| SORTING     | Pemilahan            |
| WASHING     | Pencucian            |
| DRYING      | Pengeringan          |
| FINISHING   | Finishing            |
| QC          | Pemeriksaan kualitas |
| READY       | Siap diambil         |
| HANDED_OVER | Diserahkan           |

Pemilik dapat mengaktifkan atau menonaktifkan tahapan yang sudah disediakan sesuai preset.

### C3. `order_item_production_stages`

MVP Inti

Menyimpan snapshot tahapan produksi untuk setiap rincian layanan dalam pesanan.

| Kolom                | Tipe    | Ketentuan                                |
| -------------------- | ------- | ---------------------------------------- |
| id                   | TEXT    | PK                                       |
| business_id          | TEXT    | Wajib                                    |
| order_id             | TEXT    | FK ke orders                             |
| order_item_id        | TEXT    | FK ke order_items                        |
| production_stage_id  | TEXT    | FK ke master production_stages            |
| workflow_id          | TEXT    | Bagian FK komposit ke master production_stages |
| workflow_version     | INTEGER | Wajib                                    |
| stage_code_snapshot  | TEXT    | Wajib                                    |
| stage_name_snapshot  | TEXT    | Wajib                                    |
| sequence_number      | INTEGER | Wajib                                    |
| is_required_snapshot | INTEGER | 0 atau 1                                 |
| status               | TEXT    | PENDING, IN_PROGRESS, COMPLETED, SKIPPED |
| started_at           | INTEGER | Nullable                                 |
| completed_at         | INTEGER | Nullable                                 |
| updated_at           | INTEGER | Wajib                                    |

Constraint:

* UNIQUE `(business_id, id)` sebagai candidate key bagi relasi dari `production_stage_events` dan tabel lain.

* UNIQUE `(business_id, order_item_id, sequence_number)`.

* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`; constraint ini mengikat tenant, order, dan item sekaligus.



* Composite FK `(business_id, workflow_id, production_stage_id)` → `production_stages(business_id, workflow_id, id)`; constraint ini memastikan tahap snapshot berasal dari workflow yang sama. Workflow induk divalidasi melalui FK pada C2 `production_stages`.

* Referensi ke master tahap hanya untuk identitas/asal; nama, kode, urutan, dan aturan tahap yang berlaku pada pesanan tetap disimpan sebagai snapshot.

* Status `COMPLETED` membutuhkan waktu penyelesaian.

* Tahapan wajib tidak boleh dilewati tanpa aturan atau otorisasi yang sah.

Alasan memakai snapshot: jika pemilik mengubah workflow bulan depan, pesanan lama tetap mengikuti tahapan yang berlaku saat pesanan tersebut dibuat.

### C4. `production_stage_events`

MVP Inti

Menyimpan histori setiap perubahan tahapan produksi.

| Kolom                | Tipe    | Ketentuan                             |
| -------------------- | ------- | ------------------------------------- |
| id                              | TEXT    | PK                                    |
| business_id                     | TEXT    | Wajib                                 |
| order_id                         | TEXT    | FK ke orders                          |
| order_item_id                    | TEXT    | FK ke order_items                     |
| order_item_production_stage_id   | TEXT    | FK ke snapshot C3                     |
| event_type                       | TEXT    | STARTED, COMPLETED, SKIPPED, REOPENED |
| previous_status      | TEXT    | Nullable                              |
| new_status           | TEXT    | Wajib                                 |
| performed_by_user_id | TEXT    | Nullable                              |
| notes                | TEXT    | Nullable                              |
| created_at           | INTEGER | Wajib                                 |

Constraint dan aturan relasi:

* UNIQUE `(business_id, id)`.

* Composite FK `(business_id, order_item_production_stage_id)` → `order_item_production_stages(business_id, id)`.

* FK event ke snapshot tahap menggunakan `order_item_production_stage_id`; event tidak menyimpan FK langsung ke master `production_stages`. Identitas master tahap ditelusuri melalui snapshot C3.

* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)` mengikat pasangan order/item pada event. FK event ke snapshot C3 tetap dipertahankan; kedua constraint memeriksa aspek relasi yang berbeda.

* Referensi snapshot dan histori tidak boleh dihapus melalui cascade; gunakan kebijakan RESTRICT.

Aturan:

* Histori append-only.

* Perubahan status dicatat sebagai event baru.

* Koreksi dilakukan dengan event baru, bukan mengubah histori lama.

* Perubahan status harus memvalidasi tahapan sebelumnya dan aturan workflow.

### C5. `tasks`

MVP Inti

Menyimpan tugas operasional yang perlu dikerjakan karyawan. Setiap tugas mempunyai paling banyak satu target yang dinyatakan secara eksplisit melalui foreign key. Tugas umum usaha tidak wajib terkait pesanan.

| Kolom                           | Tipe    | Ketentuan                                                       |
| ------------------------------- | ------- | ---------------------------------------------------------------- |
| id                              | TEXT    | PK                                                               |
| business_id                     | TEXT    | Wajib                                                            |
| task_code                       | TEXT    | Wajib                                                            |
| idempotency_key                 | TEXT    | Wajib; unik per business pada C5                                  |
| payload_hash                    | TEXT    | Wajib; SHA-256 canonical task command tanpa idempotency_key      |
| title                           | TEXT    | Wajib                                                            |
| description                     | TEXT    | Nullable                                                         |
| task_type                       | TEXT    | PRODUCTION, QC, HANDOVER, FOLLOW_UP, OTHER                       |
| task_scope                      | TEXT    | GENERAL, ORDER, ORDER_ITEM, PRODUCTION_STAGE, INCIDENT           |
| order_id                        | TEXT    | Nullable; FK eksplisit ke orders                                 |
| order_item_id                   | TEXT    | Nullable; FK eksplisit ke order_items                            |
| order_item_production_stage_id  | TEXT    | Nullable; FK eksplisit ke order_item_production_stages           |
| incident_id                     | TEXT    | Nullable; FK eksplisit ke incidents                               |
| priority                        | TEXT    | LOW, NORMAL, HIGH, URGENT                                        |
| status                          | TEXT    | PENDING, IN_PROGRESS, COMPLETED, CANCELLED                       |
| due_at                          | INTEGER | Nullable                                                         |
| created_by_user_id              | TEXT    | Nullable                                                         |
| completed_at                    | INTEGER | Nullable                                                         |
| created_at                      | INTEGER | Wajib                                                            |
| updated_at                      | INTEGER | Wajib                                                            |

Constraint dan aturan relasi:

* UNIQUE `(business_id, id)` untuk mendukung composite FK dari tabel anak.
* UNIQUE `(business_id, idempotency_key)`; key sama + payload_hash sama adalah retry identik, key sama + hash berbeda adalah conflict.
* Composite FK `(business_id, order_id)` → `orders(business_id, id)`.
* Composite FK `(business_id, order_item_id)` → `order_items(business_id, id)`.
* Composite FK `(business_id, order_item_production_stage_id)` → `order_item_production_stages(business_id, id)`.
* Composite FK `(business_id, incident_id)` → `incidents(business_id, id)`.
* CHECK target wajib mengikuti `task_scope` secara eksklusif:
  * `GENERAL`: seluruh kolom target NULL.
  * `ORDER`: hanya `order_id` terisi.
  * `ORDER_ITEM`: hanya `order_item_id` terisi.
  * `PRODUCTION_STAGE`: hanya `order_item_production_stage_id` terisi.
  * `INCIDENT`: hanya `incident_id` terisi.
* Target tahap produksi adalah baris snapshot `order_item_production_stages`, bukan preset `production_stages`. Dari snapshot tersebut, pesanan dan rincian layanan dapat ditelusuri melalui relasi yang sudah dimiliki snapshot.
* Target insiden dapat ditelusuri ke pesanan dan, bila ada, rincian layanan melalui tabel `incidents`.
* Domain service tetap memvalidasi otorisasi dan aturan bisnis; validasi service tidak menggantikan FK dan CHECK database.
* Penghapusan target mengikuti kebijakan referential action yang ditetapkan pada Physical Specification; jangan menghapus histori task secara cascading.

### C6. `task_assignees`

MVP Inti

Menghubungkan tugas dengan karyawan yang bertanggung jawab.

| Kolom               | Tipe    | Ketentuan                  |
| ------------------- | ------- | -------------------------- |
| id                  | TEXT    | PK                         |
| business_id         | TEXT    | Wajib                      |
| task_id             | TEXT    | FK ke tasks                |
| user_id             | TEXT    | FK ke users                |
| assigned_by_user_id | TEXT    | Nullable                   |
| assigned_at         | INTEGER | Wajib                      |
| unassigned_at       | INTEGER | Nullable                   |
| status              | TEXT    | ACTIVE, COMPLETED, REMOVED |

Constraint:

* Composite FK ke tasks dan users.

* Satu karyawan tidak boleh mempunyai penugasan aktif ganda pada tugas yang sama.

* Penugasan lama tetap disimpan sebagai histori.

### C7. `quality_checks`

MVP Inti

Mencatat pemeriksaan kualitas pesanan atau rincian layanan.

| Kolom              | Tipe    | Ketentuan  |
| ------------------ | ------- | ---------- |
| id                 | TEXT    | PK         |
| business_id        | TEXT    | Wajib      |
| order_id           | TEXT    | FK         |
| order_item_id      | TEXT    | FK         |
| attempt_number     | INTEGER | Wajib      |
| check_status       | TEXT    | PASS, FAIL |
| checked_by_user_id | TEXT    | Wajib      |
| idempotency_key   | TEXT    | Wajib; unik per business pada C7          |
| payload_hash      | TEXT    | Wajib; SHA-256 canonical QC command       |
| checked_at         | INTEGER | Wajib      |
| notes              | TEXT    | Nullable   |
| created_at         | INTEGER | Wajib      |

Constraint:

* UNIQUE `(business_id, idempotency_key)`.
* UNIQUE `(business_id, order_item_id, attempt_number)`.
* Retry dengan key/hash identik mengembalikan attempt lama; hash berbeda ditolak.
* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`.

* Setiap pemeriksaan baru mendapatkan nomor percobaan berikutnya.

* Pemeriksaan gagal tidak menghapus pemeriksaan sebelumnya.

* Satu pesanan dapat mempunyai pemeriksaan berbeda untuk setiap rincian layanan.

### C8. `quality_check_findings`

MVP Inti

Menyimpan temuan spesifik dalam pemeriksaan kualitas.

| Kolom               | Tipe    | Ketentuan                         |
| ------------------- | ------- | --------------------------------- |
| id                  | TEXT    | PK                                |
| business_id         | TEXT    | Wajib                             |
| quality_check_id    | TEXT    | FK                                |
| finding_code        | TEXT    | Wajib                             |
| finding_type        | TEXT    | STAIN, DAMAGE, COLOR, ODOR, OTHER |
| description         | TEXT    | Wajib                             |
| severity            | TEXT    | LOW, MEDIUM, HIGH                 |
| resolution_status   | TEXT    | OPEN, RESOLVED, ACCEPTED          |
| resolution_notes    | TEXT    | Nullable                          |
| resolved_by_user_id | TEXT    | Nullable                          |
| resolved_at         | INTEGER | Nullable                          |
| created_at          | INTEGER | Wajib                             |

Temuan dapat berupa noda tersisa, kerusakan, warna luntur, atau bau yang belum hilang.

Jika ditemukan masalah, petugas dapat mengembalikan pekerjaan ke tahap yang relevan. Histori pemeriksaan sebelumnya tetap dipertahankan.

### C9. `storage_locations`

MVP Lanjutan

Menyimpan lokasi penyimpanan barang yang sudah selesai diproses.

| Kolom         | Tipe    | Ketentuan        |
| ------------- | ------- | ---------------- |
| id            | TEXT    | PK               |
| business_id   | TEXT    | Wajib            |
| location_code | TEXT    | Wajib            |
| location_name | TEXT    | Wajib            |
| description   | TEXT    | Nullable         |
| status        | TEXT    | ACTIVE, INACTIVE |
| created_at    | INTEGER | Wajib            |
| updated_at    | INTEGER | Wajib            |

Constraint:

* UNIQUE `(business_id, location_code)`.

* Lokasi yang pernah digunakan tidak boleh dihapus jika masih mempunyai histori penempatan barang.

### C10. `order_item_storage`

MVP Lanjutan

Mencatat penempatan dan perpindahan barang pesanan.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| order_id            | TEXT    | FK        |
| order_item_id       | TEXT    | FK        |
| storage_location_id | TEXT    | FK        |
| quantity            | INTEGER | Wajib     |
| stored_at           | INTEGER | Wajib     |
| removed_at          | INTEGER | Nullable  |
| stored_by_user_id   | TEXT    | Nullable  |
| removed_by_user_id  | TEXT    | Nullable  |
| notes               | TEXT    | Nullable  |

Constraint:

* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`.

Aturan:

* Kuantitas harus lebih dari nol.

* Penempatan dan pengeluaran barang harus tercatat.

* Kuantitas tersimpan tidak boleh melebihi sisa barang yang belum diserahkan.

* Riwayat perpindahan tidak boleh dihapus.

### C11. `order_handovers`

MVP Inti

Mencatat peristiwa penyerahan barang kepada pelanggan.

| Kolom                  | Tipe    | Ketentuan            |
| ---------------------- | ------- | -------------------- |
| id                     | TEXT    | PK                   |
| business_id            | TEXT    | Wajib                |
| order_id               | TEXT    | FK                   |
| handover_number        | INTEGER | Wajib                |
| idempotency_key        | TEXT    | Wajib; unik per business pada C11       |
| payload_hash           | TEXT    | Wajib; SHA-256 canonical handover command |
| recipient_name         | TEXT    | Nullable             |
| recipient_relation     | TEXT    | Nullable             |
| handover_status        | TEXT    | COMPLETED, CANCELLED |
| payment_override_used  | INTEGER | 0 atau 1             |
| override_reason        | TEXT    | Nullable             |
| handed_over_by_user_id | TEXT    | Wajib                |
| handed_over_at         | INTEGER | Wajib                |
| notes                  | TEXT    | Nullable             |
| created_at             | INTEGER | Wajib                |

Constraint:

* UNIQUE `(business_id, order_id, handover_number)`.
* UNIQUE `(business_id, idempotency_key)`.
* Retry identik mengembalikan handover lama; payload berbeda dengan key sama ditolak.

* Jika pembayaran belum lunas, penyerahan memerlukan izin sesuai kebijakan.

* Pembatalan pencatatan penyerahan harus menghasilkan histori koreksi.

* Pesanan baru dinyatakan sepenuhnya diserahkan jika seluruh kuantitas yang wajib diserahkan sudah terpenuhi.

### C12. `order_handover_items`

MVP Inti

Mencatat rincian barang yang diserahkan pada setiap peristiwa penyerahan.

| Kolom                | Tipe    | Ketentuan |
| -------------------- | ------- | --------- |
| id                   | TEXT    | PK        |
| business_id          | TEXT    | Wajib     |
| handover_id          | TEXT    | FK        |
| order_id             | TEXT    | FK        |
| order_item_id        | TEXT    | FK        |
| quantity_handed_over | INTEGER | Wajib     |
| notes                | TEXT    | Nullable  |
| created_at           | INTEGER | Wajib     |

Constraint:

* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`.
* UNIQUE `(business_id, order_id, handover_id, order_item_id)` — satu baris agregat per item pada setiap handover (DEC-152).

Aturan:

* Kuantitas harus lebih dari nol.

* Total kuantitas yang diserahkan tidak boleh melebihi kuantitas pesanan.

* Penyerahan sebagian diperbolehkan jika kebijakan usaha mengizinkan.

* Sisa kuantitas harus dapat dihitung dengan akurat.

* Pada milestone loyalty Domain E mendatang, earning poin hanya dapat dipicu setelah seluruh pesanan memenuhi kondisi penyerahan penuh, bukan setiap kali penyerahan sebagian. DEC-147 menunda aktivasi earning tersebut di luar rilis MVP awal.

### C13. `incidents`

MVP Inti

Menyimpan laporan kejadian atau masalah yang berkaitan dengan pesanan.

| Kolom               | Tipe    | Ketentuan                                         |
| ------------------- | ------- | ------------------------------------------------- |
| id                  | TEXT    | PK                                                |
| business_id         | TEXT    | Wajib                                             |
| order_id            | TEXT    | FK                                                |
| order_item_id       | TEXT    | Nullable, FK                                      |
| incident_number     | TEXT    | Wajib                                             |
| idempotency_key     | TEXT    | Wajib; unik per business pada C13                 |
| payload_hash        | TEXT    | Wajib; SHA-256 canonical incident command         |
| incident_type       | TEXT    | DAMAGE, LOST, STAIN, COLOR_BLEED, MISMATCH, OTHER |
| severity            | TEXT    | LOW, MEDIUM, HIGH                                 |
| description         | TEXT    | Wajib                                             |
| reported_by_user_id | TEXT    | Wajib                                             |
| assigned_to_user_id | TEXT    | Nullable                                          |
| status              | TEXT    | OPEN, INVESTIGATING, RESOLVED, CLOSED             |
| resolution_summary  | TEXT    | Nullable                                          |
| resolved_by_user_id | TEXT    | Nullable                                          |
| resolved_at         | INTEGER | Nullable                                          |
| created_at          | INTEGER | Wajib                                             |
| updated_at          | INTEGER | Wajib                                             |

Constraint:

* UNIQUE `(business_id, id)` untuk mendukung composite FK tenant-aware dari tabel anak, termasuk `tasks`.
* UNIQUE `(business_id, incident_number)`.
* UNIQUE `(business_id, idempotency_key)`; retry identik tidak membuat incident kedua.
* `order_item_id` nullable: jika terisi, composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)` wajib cocok; jika NULL, insiden berlaku untuk seluruh pesanan.

* Satu insiden dapat terkait seluruh pesanan atau satu rincian layanan.

* Status dan keputusan penyelesaian harus tercatat.

* Insiden tidak otomatis mengubah status pembayaran atau pesanan.

### C14. `incident_events`

MVP Inti

Mencatat histori penanganan insiden.

| Kolom                | Tipe    | Ketentuan                                                              |
| -------------------- | ------- | ---------------------------------------------------------------------- |
| id                   | TEXT    | PK                                                                     |
| business_id          | TEXT    | Wajib                                                                  |
| incident_id          | TEXT    | FK                                                                     |
| event_type           | TEXT    | REPORTED, ASSIGNED, INVESTIGATED, DECISION, RESOLVED, CLOSED, REOPENED |
| previous_status      | TEXT    | Nullable                                                               |
| new_status           | TEXT    | Nullable                                                               |
| description          | TEXT    | Nullable                                                               |
| decision_type        | TEXT    | Nullable                                                               |
| performed_by_user_id | TEXT    | Nullable                                                               |
| created_at           | INTEGER | Wajib                                                                  |

Contoh keputusan:

* Cuci ulang.

* Perbaikan.

* Penggantian.

* Kompensasi.

* Pengembalian uang.

* Penjelasan kepada pelanggan tanpa kompensasi.

Keputusan yang berdampak keuangan harus diteruskan ke modul keuangan melalui transaksi yang sesuai. Jangan mencatat kompensasi hanya sebagai perubahan status insiden.

### C15. `rework_jobs`

MVP Inti

Mencatat pekerjaan ulang akibat kegagalan QC atau insiden.

| Kolom                   | Tipe    | Ketentuan                                  |
| ----------------------- | ------- | ------------------------------------------ |
| id                      | TEXT    | PK                                         |
| business_id             | TEXT    | Wajib                                      |
| order_id                | TEXT    | FK                                         |
| order_item_id           | TEXT    | FK                                         |
| incident_id             | TEXT    | Nullable, FK                               |
| source_quality_check_id | TEXT    | Nullable, FK                               |
| idempotency_key         | TEXT    | Wajib; unik per business pada C15          |
| payload_hash            | TEXT    | Wajib; SHA-256 canonical rework command    |
| rework_type             | TEXT    | REWASH, REPROCESS, REPAIR, OTHER           |
| description             | TEXT    | Wajib                                      |
| status                  | TEXT    | PENDING, IN_PROGRESS, COMPLETED, CANCELLED |
| assigned_to_user_id     | TEXT    | Nullable                                   |
| created_by_user_id      | TEXT    | Wajib                                      |
| completed_at            | INTEGER | Nullable                                   |
| created_at              | INTEGER | Wajib         

Constraint:

* Composite FK `(business_id, order_id, order_item_id)` → `order_items(business_id, order_id, id)`.
* UNIQUE `(business_id, idempotency_key)`; retry identik tidak membuat rework kedua.

Aturan:
Pekerjaan ulang tetap terkait pesanan asli.
Tidak menciptakan order baru.
Tidak mengonsumsi kredit transaksi baru.
Tidak menghasilkan poin loyalitas baru.
Jika ada biaya atau kompensasi, catat melalui modul keuangan yang sesuai.

8.17. Temuan audit Kelompok C
Ada enam kontrol yang tidak boleh diabaikan saat implementasi.
Snapshot workflow: perubahan alur produksi hanya berlaku untuk pesanan baru.
Histori tahap: setiap perubahan tahap harus tercatat dan tidak boleh menghapus event lama.
QC berulang: pemeriksaan gagal tidak boleh menimpa hasil pemeriksaan sebelumnya.
Penyerahan sebagian: akumulasi barang yang diserahkan harus selalu berada dalam batas kuantitas pesanan.
Poin loyalitas (kapabilitas fase lanjutan): jika program Domain E kelak diaktifkan, poin baru diperoleh setelah penyerahan seluruh pesanan, paling banyak satu kali. Tidak aktif pada rilis MVP awal sesuai DEC-147.
Insiden dan keuangan: keputusan kompensasi atau refund harus melalui modul keuangan, bukan sekadar mengubah status insiden.
Kontrak relasi tugas setelah rekonsiliasi CG-05-01

Tabel tasks menggunakan task_scope dan empat kolom target FK eksplisit sebagaimana didefinisikan pada C5. Setiap target memakai composite FK tenant-aware dan CHECK memastikan hanya target yang sesuai scope yang terisi. Tugas GENERAL tidak memiliki target. Validasi domain service tetap diperlukan untuk otorisasi dan aturan operasional, tetapi tidak menggantikan integritas FK database.

Kelompok C
Kamus data konseptual sudah diperinci. Constraint lintas tabel dan kesesuaian dengan tabel attachment, pembayaran, serta loyalty tetap masuk audit silang akhir.


### Tahap 8 — Kamus Data Final

### Kelompok D: Keuangan, Pembayaran, Pengeluaran, Piutang, dan Refund

Kelompok ini mencakup pencatatan uang masuk dan keluar, pembayaran pesanan, pembayaran bertahap, pengeluaran operasional, piutang, deposit pelanggan, dan pengembalian uang.

Ada 26 identitas fisik dalam rancangan Kelompok D setelah keputusan desain 2026-12-10: 25 MVP Inti dan 1 MVP Lanjutan (D20 supplier_payments).

Prinsip utamanya: saldo tidak boleh diubah langsung. Semua perubahan harus berasal dari transaksi yang tercatat dan dapat ditelusuri.

### D1. `financial_accounts`

MVP Inti

Menyimpan rekening atau tempat penyimpanan uang usaha.

| Kolom                 | Tipe    | Ketentuan                  |
| --------------------- | ------- | -------------------------- |
| id                    | TEXT    | PK, UUID                   |
| business_id           | TEXT    | Wajib                      |
| account_code          | TEXT    | Wajib, unik per usaha      |
| account_name          | TEXT    | Wajib                      |
| account_type          | TEXT    | CASH, BANK, EWALLET, PETTY_CASH, OTHER |
| provider_name         | TEXT    | Nullable                   |
| account_number_masked | TEXT    | Nullable                   |
| opening_balance       | INTEGER | Rupiah                     |
| is_default            | INTEGER | 0 atau 1                   |
| status                | TEXT    | ACTIVE, INACTIVE           |
| created_at            | INTEGER | Wajib                      |
| updated_at            | INTEGER | Wajib                      |

Aturan:

* Rekening tidak boleh dihapus jika sudah mempunyai transaksi.

* Saldo berjalan dihitung dari saldo awal dan posting transaksi.

* Nomor rekening sensitif tidak perlu disimpan lengkap jika tidak dibutuhkan.

### D2. `payment_methods`

MVP Inti

Menyimpan metode pembayaran yang dapat digunakan usaha.

| Kolom                        | Tipe    | Ketentuan                                  |
| ---------------------------- | ------- | ------------------------------------------ |
| id                           | TEXT    | PK                                         |
| business_id                  | TEXT    | Wajib                                      |
| method_code                  | TEXT    | Wajib                                      |
| method_name                  | TEXT    | Wajib                                      |
| method_type                  | TEXT    | CASH, TRANSFER, QRIS, EWALLET, CARD, OTHER |
| requires_manual_confirmation | INTEGER | 0 atau 1                                   |
| default_account_id           | TEXT    | Nullable, FK ke financial_accounts         |
| status                       | TEXT    | ACTIVE, INACTIVE                           |
| created_at                   | INTEGER | Wajib                                      |
| updated_at                   | INTEGER | Wajib                                      |

Contoh metode: tunai, transfer bank, QRIS, dompet digital, kartu debit/kredit, dan metode manual lainnya.

Metode pembayaran berbeda dari rekening penerima. Satu metode dapat diarahkan ke rekening usaha yang sesuai.

### D3A. `payment_settlements`

MVP Inti

Header yang mengelompokkan satu proses penyelesaian pembayaran. Satu settlement dapat memuat beberapa komponen pembayaran (misalnya tunai + transfer) dan/atau penggunaan saldo deposit/kredit. Tabel ini bukan sumber uang masuk; uang masuk hanya dicatat oleh `payments` yang benar-benar menerima uang.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4 |
| business_id | TEXT | Wajib, tenant pemilik |
| settlement_number | TEXT | Wajib, unik per usaha |
| idempotency_key | TEXT | Wajib, unik per usaha |
| payload_hash | TEXT | Wajib, SHA-256 canonical lowercase 64 hex |
| settlement_status | TEXT | OPEN, COMPLETED, CANCELLED |
| created_by_user_id | TEXT | Wajib, FK users |
| completed_by_user_id | TEXT | Nullable, FK users |
| completed_at | INTEGER | Nullable |
| notes | TEXT | Nullable |
| created_at | INTEGER | Wajib |

Aturan:

* **M5-A:** satu settlement hanya untuk satu order dan satu debitur/customer. Beberapa komponen metode pembayaran boleh berada pada settlement yang sama. Cross-order/customer hanya diaktifkan pada M5-B setelah approval dan audit D4 teruji.
* Setiap komponen `payments` tetap mempunyai status konfirmasi sendiri. Settlement hanya COMPLETED setelah seluruh komponen yang diwajibkan dikonfirmasi dan seluruh alokasi saldo berhasil diposting.
* Penyelesaian settlement, alokasi pembayaran, pemakaian deposit/kredit, dan pembaruan status kewajiban harus atomik. Retry tidak boleh menggandakan posting.
* Settlement COMPLETED tidak boleh diedit/dihapus; koreksi memakai reversal tertaut.
* Penggunaan saldo deposit/kredit yang sudah ada bukan penerimaan uang baru dan tidak boleh membuat posting kas.

### D3. `payments`

MVP Inti

Mencatat penerimaan pembayaran pelanggan.

| Kolom                | Tipe    | Ketentuan                              |
| -------------------- | ------- | -------------------------------------- |
| id                   | TEXT    | PK                                     |
| business_id          | TEXT    | Wajib                                  |
| payment_number       | TEXT    | Wajib, unik per usaha                  |
| idempotency_key      | TEXT    | Wajib                                  |
| payload_hash         | TEXT    | Wajib, SHA-256 canonical lowercase 64 hex |
| settlement_id        | TEXT    | Wajib, FK ke payment_settlements        |
| payer_customer_id     | TEXT    | Nullable, FK ke customers              |
| payment_method_id    | TEXT    | FK ke payment_methods                  |
| financial_account_id | TEXT    | FK ke financial_accounts               |
| payer_name           | TEXT    | Nullable                               |
| payer_type           | TEXT    | CUSTOMER, THIRD_PARTY, OTHER           |
| received_amount      | INTEGER | Rupiah                                 |
| change_amount        | INTEGER | Rupiah, default 0                      |
| net_received_amount  | INTEGER | Rupiah                                 |
| payment_status       | TEXT    | PENDING, CONFIRMED, REJECTED, REVERSED |
| reference_number     | TEXT    | Nullable                               |
| confirmed_by_user_id | TEXT    | Nullable                               |
| confirmed_at         | INTEGER | Nullable                               |
| received_by_user_id  | TEXT    | Wajib                                  |
| received_at          | INTEGER | Wajib                                  |
| notes                | TEXT    | Nullable                               |

Aturan:

* Pembayaran yang belum dikonfirmasi tidak menambah saldo kas.

* Pembayaran tunai mencatat uang diterima dan uang kembalian.

* Pembayaran non-tunai tidak memiliki uang kembalian.

* Pembayaran campuran dibuat sebagai beberapa transaksi pembayaran.

* Satu pembayaran yang sudah dikonfirmasi tidak boleh diposting dua kali.

`settlement_id` mengikat komponen pembayaran ke satu proses; `payer_customer_id` mengidentifikasi payer terdaftar bila tersedia. `payer_name` dan `payer_type` tetap disimpan sebagai snapshot historis. M5-A hanya menerima payer/debtor yang sama; pembayaran pihak ketiga/lintas customer menunggu M5-B dan approval D4.

### D4. `payment_order_allocations`

MVP Inti

Mengalokasikan pembayaran ke pesanan.

| Kolom            | Tipe    | Ketentuan |
| ---------------- | ------- | --------- |
| id               | TEXT    | PK        |
| business_id      | TEXT    | Wajib     |
| payment_id       | TEXT    | FK        |
| order_id         | TEXT    | FK        |
| allocated_amount | INTEGER | Rupiah    |
| allocation_status | TEXT | PENDING, CONFIRMED, REJECTED, REVERSED |
| approval_required | INTEGER | 0/1 |
| requested_by_user_id | TEXT | Wajib, FK A2 |
| approved_by_user_id | TEXT | Nullable, FK A2 |
| approved_at | INTEGER | Nullable |
| approval_reason | TEXT | Nullable; wajib pada approval/rejection |
| reversal_reason | TEXT | Nullable; wajib saat REVERSED |
| created_at       | INTEGER | Wajib     |

Constraint:

* Jumlah alokasi tidak boleh melebihi nilai pembayaran bersih.

* Alokasi tidak boleh melebihi kewajiban pesanan yang masih tersisa, kecuali kelebihan dialihkan ke kredit/deposit pelanggan melalui mekanisme yang sah.

* UNIQUE `(business_id,payment_id,order_id)`; satu payment/order hanya satu baris alokasi.
* PENDING dan CONFIRMED mereservasi nominal; hanya CONFIRMED masuk perhitungan B10.payment_status. REJECTED/REVERSED melepas reservasi.
* Jika payer sama dengan customer order, approval_required=0. Jika berbeda/THIRD_PARTY/OTHER, approval_required=1 dan Owner aktif wajib menyetujui.
* Source, order, amount, requester, dan tenant immutable setelah insert. Reversal wajib reason dan A6 audit; jika sebelumnya disetujui, bukti approval dipertahankan.
* Alokasi tidak membuat posting kas baru.

**Batas milestone:** M5-A hanya satu order/debitur per settlement dan menolak cross-customer. M5-B membuka alokasi lintas order/customer setelah approval dan audit D4 teruji. Ini menggantikan pernyataan lama yang mengizinkan multi-order pada settlement M5-A.

### D5. `payment_deposit_allocations`

MVP Inti
Menghubungkan pembayaran dengan transaksi deposit pelanggan.

| Kolom                  | Tipe    | Ketentuan |
| ---------------------- | ------- | --------- |
| id                     | TEXT    | PK        |
| business_id            | TEXT    | Wajib, FK ke businesses |
| payment_id             | TEXT    | FK        |
| deposit_transaction_id | TEXT    | FK        |
| allocated_amount       | INTEGER | Rupiah    |
| created_at             | INTEGER | Wajib     |

Alokasi ini digunakan ketika penerimaan pembayaran menghasilkan penambahan deposit, bukan pendapatan langsung dari layanan laundry.

### D6. `payment_credit_allocations`

MVP Inti
Menghubungkan pembayaran dengan transaksi kredit pelanggan.

| Kolom                 | Tipe    | Ketentuan |
| --------------------- | ------- | --------- |
| id                    | TEXT    | PK        |
| business_id           | TEXT    | Wajib     |
| payment_id            | TEXT    | FK        |
| credit_transaction_id | TEXT    | FK        |
| allocated_amount      | INTEGER | Rupiah    |
| created_at            | INTEGER | Wajib     |

Kredit pelanggan berbeda dari deposit dan tidak boleh digabung menjadi satu saldo.

### D7. `financial_transactions`

MVP Inti

Menjadi header setiap kejadian keuangan yang benar-benar menghasilkan pergerakan uang.

| Kolom                         | Tipe    | Ketentuan                                                    |
| ----------------------------- | ------- | ------------------------------------------------------------ |
| id                            | TEXT    | PK                                                           |
| business_id                   | TEXT    | Wajib                                                        |
| transaction_type              | TEXT    | PAYMENT, EXPENSE, REFUND, ACCOUNT_TRANSFER, ACCOUNT_ADJUSTMENT, OWNER_FUNDING (SUPPLIER_PAYMENT deferred until F6/D20) |
| payment_id                    | TEXT    | Nullable, FK                                                 |
| expense_payment_allocation_id | TEXT    | Nullable, FK                                                 |
| refund_id                     | TEXT    | Nullable, FK                                                 |
| supplier_payment_id           | TEXT    | Nullable reserved; no FK and must remain NULL until F6/D20 |
| account_transfer_id           | TEXT    | Nullable, FK                                                 |
| account_adjustment_id          | TEXT    | Nullable, FK ke account_adjustments                          |
| owner_funding_transaction_id    | TEXT    | Nullable, FK ke owner_funding_transactions                   |
| amount                        | INTEGER | Rupiah                                                       |
| direction                     | TEXT    | IN, OUT, TRANSFER                                            |
| status                        | TEXT    | POSTED, REVERSED                                             |
| idempotency_key               | TEXT    | Wajib                                                        |
| created_at                    | INTEGER | Wajib                                                        |

Constraint kritis:

Tepat satu dari enam source aktif harus terisi. Kolom supplier_payment_id adalah reserved nullable dan wajib NULL sampai D20/F6 tersedia; jangan menghitungnya sebagai source aktif pada migration v11→v12. Constraint ini wajib ditegakkan di database (CHECK/partial UNIQUE index atau mekanisme setara yang didukung engine), bukan hanya validasi UI:

* `payment_id`

* `expense_payment_allocation_id`

* `refund_id`

* `supplier_payment_id`

* `account_transfer_id`
* `account_adjustment_id`
* `owner_funding_transaction_id`

Masing-masing sumber hanya boleh menghasilkan satu posting transaksi keuangan yang sah.

`account_adjustment_id` menghubungkan posting ke entitas koreksi rekening yang memiliki alasan, aktor, persetujuan pemilik, dan jejak audit.

Jangan membuat `financial_transactions` untuk alokasi pembayaran. Alokasi hanya membagi tujuan penggunaan uang yang sudah tercatat.

### D8. `account_transactions`

MVP Inti

Mencatat pergerakan uang pada setiap rekening usaha.

| Kolom                    | Tipe    | Ketentuan       |
| ------------------------ | ------- | --------------- |
| id                       | TEXT    | PK              |
| business_id              | TEXT    | Wajib           |
| financial_transaction_id | TEXT    | FK              |
| financial_account_id     | TEXT    | FK              |
| direction                | TEXT    | IN, OUT         |
| amount                   | INTEGER | Rupiah          |
| balance_after            | INTEGER | Nullable, cache |
| created_at               | INTEGER | Wajib           |

Aturan:

* Setiap posting mengacu pada satu kejadian keuangan.

* Transfer antarrekening menghasilkan dua posting: OUT dari rekening asal dan IN ke rekening tujuan.

* Jumlah kedua sisi transfer harus sama.

* Saldo tidak boleh diperbaiki dengan mengedit posting lama.

* Koreksi menggunakan transaksi pembalik atau penyesuaian yang memiliki audit.

### D8A. `account_adjustments`

MVP Inti

Mencatat koreksi saldo rekening yang disetujui. Adjustment adalah sumber transaksi eksplisit untuk `financial_transactions`, bukan perubahan langsung pada saldo atau `account_transactions`.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4 |
| business_id | TEXT | Wajib |
| adjustment_number | TEXT | Wajib, unik per usaha |
| financial_account_id | TEXT | Wajib, FK ke financial_accounts |
| direction | TEXT | IN atau OUT |
| adjustment_category | TEXT | Wajib: OPENING_BALANCE, CASH_VARIANCE, DATA_CORRECTION, OTHER |
| amount | INTEGER | Rupiah, harus > 0 |
| reason | TEXT | Wajib, penjelasan rinci; untuk CASH_VARIANCE menjelaskan sebab/hasil pemeriksaan |
| evidence_reference | TEXT | Nullable, referensi bukti |
| adjustment_status | TEXT | PENDING, APPROVED, POSTED, REJECTED |
| requested_by_user_id | TEXT | Wajib, FK users |
| approved_by_user_id | TEXT | Nullable, FK users; wajib sebelum POSTED |
| approved_at | INTEGER | Nullable |
| created_at | INTEGER | Wajib |

Aturan:

* Adjustment hanya untuk koreksi saldo awal/selisih yang dapat dijelaskan, bukan pengganti pencatatan penerimaan atau pengeluaran normal. `adjustment_category` mengklasifikasikan sebab; cash count D23 harus menghasilkan kategori `CASH_VARIANCE`.
* Pemohon dan pemberi persetujuan harus tercatat; persetujuan pemilik diwajibkan sebelum posting.
* Hanya status APPROVED yang dapat menghasilkan satu `financial_transactions` dengan `account_adjustment_id`, lalu satu `account_transactions` pada rekening terkait.
* Perubahan status, pembuatan sumber, transaksi keuangan, dan posting rekening harus idempotent serta atomik.
* Adjustment POSTED tidak boleh dihapus atau diedit; koreksi dilakukan dengan adjustment/reversal baru yang merujuk sumber sebelumnya.

### D9. `expense_categories`

MVP Inti

| Kolom         | Tipe    | Ketentuan        |
| ------------- | ------- | ---------------- |
| id            | TEXT    | PK               |
| business_id   | TEXT    | Wajib            |
| category_code | TEXT    | Wajib            |
| category_name | TEXT    | Wajib            |
| description   | TEXT    | Nullable         |
| status        | TEXT    | ACTIVE, INACTIVE |
| created_at    | INTEGER | Wajib            |

Contoh: listrik, air, sewa, gaji, transportasi, perawatan alat, dan kebutuhan operasional.

### D10. `expenses`

MVP Inti

Mencatat kewajiban atau biaya operasional usaha.

| Kolom              | Tipe    | Ketentuan             |
| ------------------ | ------- | --------------------- |
| id                 | TEXT    | PK                    |
| business_id        | TEXT    | Wajib                 |
| expense_number     | TEXT    | Wajib                 |
| category_id        | TEXT    | FK                    |
| description        | TEXT    | Wajib                 |
| total_amount       | INTEGER | Rupiah                |
| expense_date       | INTEGER | Wajib                 |
| due_date           | INTEGER | Nullable              |
| payment_status     | TEXT    | UNPAID, PARTIAL, PAID |
| created_by_user_id | TEXT    | Wajib                 |
| created_at         | INTEGER | Wajib                 |
| updated_at         | INTEGER | Wajib                 |

Pengeluaran yang belum dibayar tidak boleh langsung mengurangi saldo kas. Pencatatan pengeluaran dan pencatatan pembayaran pengeluaran merupakan dua kejadian berbeda.

### D11. `expense_payment_allocations`

MVP Inti

Mencatat pembayaran atas pengeluaran.

| Kolom                | Tipe    | Ketentuan                    |
| -------------------- | ------- | ---------------------------- |
| id                   | TEXT    | PK                           |
| business_id          | TEXT    | Wajib                        |
| expense_id           | TEXT    | FK                           |
| financial_account_id | TEXT    | FK ke financial_accounts        |
| payment_method_id    | TEXT    | FK                           |
| paid_amount          | INTEGER | Rupiah                       |
| payment_reference    | TEXT    | Nullable                     |
| paid_by_user_id      | TEXT    | Wajib                        |
| paid_at              | INTEGER | Wajib                        |
| payment_status       | TEXT    | PENDING, CONFIRMED, REVERSED |

Setiap pembayaran yang dikonfirmasi menghasilkan satu `financial_transactions` dan posting rekening terkait.

### D12. `refunds`

MVP Inti

Mencatat pengembalian uang kepada pelanggan.

| Kolom                | Tipe    | Ketentuan                           |
| -------------------- | ------- | ----------------------------------- |
| id                   | TEXT    | PK                                  |
| business_id          | TEXT    | Wajib                               |
| refund_number        | TEXT    | Wajib                               |
| payment_id           | TEXT    | FK ke pembayaran asal               |
| order_id             | TEXT    | Nullable, FK                        |
| refund_amount        | INTEGER | Rupiah                              |
| refund_method_id     | TEXT    | FK                                  |
| refund_account_id    | TEXT    | FK                                  |
| reason               | TEXT    | Wajib                               |
| refund_status        | TEXT    | REQUESTED, APPROVED, PAID, REJECTED |
| requested_by_user_id | TEXT    | Wajib                               |
| approved_by_user_id  | TEXT    | Nullable                            |
| paid_at              | INTEGER | Nullable                            |
| created_at           | INTEGER | Wajib                               |

Aturan:

* Refund tidak boleh melebihi jumlah pembayaran yang masih dapat dikembalikan.

* Metode refund boleh berbeda dari metode pembayaran awal.

* Refund yang baru diminta atau disetujui belum mengurangi saldo kas.

* Pengurangan kas terjadi setelah refund benar-benar dibayarkan.

* Pembayaran asal tidak dihapus.

### D13. `receivables`

MVP Inti
Mencatat piutang pelanggan.

| Kolom              | Tipe    | Ketentuan                           |
| ------------------ | ------- | ----------------------------------- |
| id                 | TEXT    | PK                                  |
| business_id        | TEXT    | Wajib                               |
| customer_id        | TEXT    | FK                                  |
| order_id           | TEXT    | FK, nullable                        |
| receivable_number  | TEXT    | Wajib                               |
| original_amount    | INTEGER | Rupiah                              |
| outstanding_amount | INTEGER | Rupiah, cache                       |
| due_date           | INTEGER | Nullable                            |
| status             | TEXT    | OPEN, PARTIAL, SETTLED, WRITTEN_OFF |
| created_at         | INTEGER | Wajib                               |
| updated_at         | INTEGER | Wajib                               |

Saldo piutang harus dapat direkonstruksi dari kewajiban, alokasi pembayaran, write-off, dan koreksi yang sah.

**Catatan:** pilihan jatuh tempo 7/14/30 hari atau tanggal khusus, penanda overdue, dan reminder adalah aturan aplikasi. Credit limit disimpan per customer (belum ditetapkan lokasi fisiknya).

### D14. `receivable_write_offs`

MVP Inti
Mencatat penghapusan piutang sebagai kerugian usaha.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| receivable_id       | TEXT    | FK        |
| amount              | INTEGER | Rupiah    |
| reason              | TEXT    | Wajib     |
| approved_by_user_id | TEXT    | Wajib     |
| created_at          | INTEGER | Wajib     |

Write-off bukan pembayaran. Jika pelanggan membayar kembali utang yang sudah dihapus, catat sebagai penerimaan baru dan hubungkan dengan piutang asal.

### D15. `customer_deposits`

MVP Inti
Mencatat akun deposit pelanggan.

| Kolom          | Tipe    | Ketentuan      |
| -------------- | ------- | -------------- |
| id             | TEXT    | PK             |
| business_id    | TEXT    | Wajib          |
| customer_id    | TEXT    | FK             |
| deposit_number | TEXT    | Wajib          |
| status         | TEXT    | ACTIVE, CLOSED |
| created_at     | INTEGER | Wajib          |
| updated_at     | INTEGER | Wajib          |

Saldo deposit tidak disimpan sebagai sumber kebenaran di tabel ini. Saldo dihitung dari ledger transaksi deposit.

### D16. `customer_deposit_transactions`

MVP Inti
Mencatat mutasi deposit pelanggan.

| Kolom                    | Tipe    | Ketentuan                                     |
| ------------------------ | ------- | --------------------------------------------- |
| id                       | TEXT    | PK                                            |
| business_id              | TEXT    | Wajib                                         |
| deposit_id               | TEXT    | FK                                            |
| transaction_type         | TEXT    | TOP_UP, PAYMENT, REFUND, REVERSAL, ADJUSTMENT, TRANSFER |
| direction                | TEXT    | IN, OUT                                       |
| amount                   | INTEGER | Rupiah                                        |
| source_payment_id        | TEXT    | Nullable, FK ke payments                    |
| source_order_id          | TEXT    | Nullable, FK ke orders                       |
| reference_transaction_id | TEXT    | Nullable, FK self-reference ke customer_deposit_transactions |
| settlement_id             | TEXT    | Nullable, FK ke payment_settlements          |
| deposit_transfer_id       | TEXT    | Nullable, FK ke customer_deposit_transfers   |
| reason                   | TEXT    | Nullable                                      |
| created_by_user_id       | TEXT    | Nullable, FK ke users                         |
| created_at               | INTEGER | Wajib                                         |

Aturan:

* Tidak boleh mengubah saldo secara langsung.

* Deposit tidak kedaluwarsa otomatis.

* Refund ke deposit harus tercatat sebagai transaksi IN.

* Penggunaan deposit untuk pesanan tercatat sebagai OUT dan wajib mengisi settlement_id; settlement_id harus sama dengan D3A yang menyelesaikan kewajiban tersebut.

* TOP_UP wajib mengisi settlement_id yang sama dengan D3 sumber, harus didukung D7/D8 payment posting, dan dipasangkan tepat satu D5.

* TRANSFER D16 memakai deposit_transfer_id dan menghasilkan pasangan OUT/IN D17; transfer tidak membuat D7/D8.

* Reversal harus merujuk transaksi asal, membalik nominal penuh dengan arah berlawanan, dan hanya boleh terjadi satu kali.

### D17. `customer_deposit_transfers`

MVP Inti
Mencatat pemindahan deposit antar pelanggan. `transfer_number` wajib unik per business dan dialokasikan dari G3 `DEPOSIT_TRANSFER`; `idempotency_key` juga unik per business. Header dan nomor dibuat dalam satu transaksi atomik.

| Kolom                  | Tipe    | Ketentuan |
| ---------------------- | ------- | --------- |
| id                     | TEXT    | PK        |
| business_id            | TEXT    | Wajib, FK ke businesses |
| transfer_number        | TEXT    | Wajib; G3 DEPOSIT_TRANSFER; unik per business_id |
| source_deposit_id      | TEXT    | FK        |
| destination_deposit_id | TEXT    | FK        |
| amount                 | INTEGER | Rupiah    |
| reason                 | TEXT    | Wajib     |
| transfer_status        | TEXT    | PENDING, COMPLETED, CANCELLED |
| idempotency_key        | TEXT    | Wajib, unik per usaha |
| approved_by_user_id    | TEXT    | Wajib, FK ke users |
| created_at             | INTEGER | Wajib     |

Transfer harus atomik: debit dari deposit asal dan kredit ke deposit tujuan. Jika salah satu gagal, seluruh transfer dibatalkan. Kedua baris ledger D16 wajib mengisi `deposit_transfer_id` yang sama dan membentuk pasangan OUT/IN dengan jumlah identik. Header D17 dan kedua mutasi ledger dibuat dalam satu transaksi database.

D16 menghubungkan pasangan mutasi transfer melalui `deposit_transfer_id`; header D17 adalah sumber transfer dan harus mempunyai tepat dua mutasi ledger pasangan dengan nominal identik.

### D18. `customer_credits`

MVP Inti
Menyimpan akun kredit pelanggan yang berasal dari kelebihan pembayaran atau mekanisme lain yang sah.

| Kolom         | Tipe    | Ketentuan      |
| ------------- | ------- | -------------- |
| id            | TEXT    | PK             |
| business_id   | TEXT    | Wajib          |
| customer_id   | TEXT    | FK             |
| credit_number | TEXT    | Wajib          |
| status        | TEXT    | ACTIVE, CLOSED |
| created_at    | INTEGER | Wajib          |
| updated_at    | INTEGER | Wajib          |

Kredit pelanggan berbeda dari deposit. Jangan menyatukan kedua saldo tersebut.

### ### D19. customer_credit_transactions

MVP Inti

Mencatat mutasi kredit pelanggan.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4 |
| business_id | TEXT | Wajib |
| credit_id | TEXT | FK ke customer_credits |
| transaction_type | TEXT | TOP_UP, PAYMENT, REVERSAL, ADJUSTMENT, TRANSFER |
| direction | TEXT | IN, OUT |
| amount | INTEGER | Rupiah, harus > 0 |
| source_payment_id | TEXT | Nullable, FK ke payments |
| source_order_id | TEXT | Nullable, FK ke orders |
| reference_transaction_id | TEXT | Nullable, FK ke customer_credit_transactions |
| settlement_id | TEXT | Nullable, FK ke payment_settlements |
| credit_transfer_id | TEXT | Nullable, FK ke customer_credit_transfers |
| reason | TEXT | Nullable |
| created_by_user_id | TEXT | Nullable, FK ke users |
| created_at | INTEGER | Wajib |

Aturan:

* Semua mutasi harus mempunyai sumber yang dapat ditelusuri; saldo negatif dilarang.
* TOP_UP wajib mengisi settlement_id yang sama dengan D3 sumber, harus didukung D7/D8 payment posting, dan dipasangkan tepat satu D6.
* Mutasi penggunaan kredit untuk settlement adalah PAYMENT OUT dan wajib mengisi settlement_id; mutasi transfer ditautkan ke credit_transfer_id.
* D3A dapat selesai tanpa komponen D3 CONFIRMED hanya jika ada D16/D19 PAYMENT OUT yang sah; semua komponen D3 yang CONFIRMED tetap harus dialokasikan penuh.
* Transfer menghasilkan pasangan OUT/IN dengan nominal identik. Kedua baris harus berada pada usaha yang sama dan dibuat atomik bersama header transfer; transfer tidak membuat D7/D8.
* Reversal harus merujuk transaksi asal, membalik nominal penuh dengan arah berlawanan, hanya satu kali; mutasi historis tidak boleh diubah atau dihapus.

### D19A. `customer_credit_transfers`

MVP Inti

Header transfer saldo kredit antar pelanggan.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4 |
| business_id | TEXT | Wajib |
| transfer_number | TEXT | Wajib, unik per usaha |
| source_credit_id | TEXT | Wajib, FK ke customer_credits |
| destination_credit_id | TEXT | Wajib, FK ke customer_credits |
| amount | INTEGER | Rupiah, harus > 0 |
| reason | TEXT | Wajib |
| transfer_status | TEXT | PENDING, COMPLETED, CANCELLED |
| requested_by_user_id | TEXT | Wajib, FK users |
| approved_by_user_id | TEXT | Nullable, FK users; wajib sebelum COMPLETED |
| completed_at | INTEGER | Nullable |
| idempotency_key | TEXT | Wajib, unik per usaha |
| created_at | INTEGER | Wajib |

Aturan:

* Kredit asal dan tujuan harus berbeda serta berada pada usaha yang sama.
* Transfer antar pelanggan memerlukan persetujuan pemilik.
* Transfer COMPLETED menghasilkan tepat dua baris D19: OUT pada kredit asal dan IN pada kredit tujuan, dengan `credit_transfer_id` sama dan nominal identik.
* Header dan dua baris ledger harus dibuat atomik; saldo asal tidak boleh menjadi negatif.
* Transfer COMPLETED tidak boleh dihapus atau dibatalkan dengan mengubah histori; koreksi menggunakan reversal tertaut.

D20. supplier_payments

Mencatat pembayaran kepada pemasok.

**MVP Lanjutan** — mengikuti tahap inventory/purchasing; bukan bagian dari perluasan pembayaran pelanggan yang disetujui untuk MVP inti.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK |
| business_id | TEXT | Wajib |
| supplier_id | TEXT | FK ke suppliers |
| payment_number | TEXT | Wajib |
| financial_account_id | TEXT | FK ke financial_accounts |
| payment_method_id | TEXT | FK ke payment_methods |
| amount | INTEGER | Rupiah |
| payment_status | TEXT | PENDING, CONFIRMED, REVERSED |
| reference_number | TEXT | Nullable |
| paid_by_user_id | TEXT | Wajib, FK ke users |
| paid_at | INTEGER | Wajib |
| created_at | INTEGER | Wajib |

Pembayaran pemasok adalah uang keluar. Jangan mencampurnya dengan `payments` yang mencatat uang masuk dari pelanggan.

D21. account_transfers

Mencatat perpindahan uang antar akun usaha. Transfer adalah perpindahan internal, bukan pendapatan atau pengeluaran usaha.

**MVP Inti — implementasi bertahap M5-D**

| Kolom | Tipe | Null | Ketentuan |
|---|---|---|---|
| id | TEXT | Tidak | Primary key UUIDv4 |
| business_id | TEXT | Tidak | FK ke businesses; tenant pemilik transfer |
| transfer_number | TEXT | Tidak | Nomor transfer; unik dalam satu business |
| from_account_id | TEXT | Tidak | FK ke financial_accounts; akun asal |
| to_account_id | TEXT | Tidak | FK ke financial_accounts; akun tujuan |
| transfer_amount | INTEGER | Tidak | Nominal transfer Rupiah; harus > 0 |
| transfer_fee | INTEGER | Tidak | Biaya transfer Rupiah; nilai 0 atau lebih |
| transfer_status | TEXT | Tidak | PENDING, COMPLETED, CANCELLED |
| transfer_reference | TEXT | Ya | Referensi bank atau bukti transfer |
| transfer_reason | TEXT | Ya | Alasan/keterangan transfer |
| transferred_by | TEXT | Tidak | FK ke users; pelaksana transfer |
| completed_at | INTEGER | Ya | Waktu transfer berhasil diselesaikan |
| created_at | INTEGER | Tidak | Waktu pencatatan |

**Relasi dan integrasi ledger:**
- `businesses` 1:N `account_transfers`.
- `financial_accounts` 1:N `account_transfers` melalui dua FK berbeda: `from_account_id` dan `to_account_id`.
- `users` 1:N `account_transfers` melalui `transferred_by`.
- Transfer berstatus COMPLETED menjadi sumber satu `financial_transactions` dengan `transaction_type = ACCOUNT_TRANSFER` dan `account_transfer_id` yang mereferensikan `account_transfers.id`; gunakan FK eksplisit ini, bukan pasangan polimorfik `source_type`/`source_id`.
- Satu transfer selesai menghasilkan tepat dua posting `account_transactions`: OUT pada akun asal dan IN pada akun tujuan, dengan nominal transfer identik.
- `transfer_fee` bukan bagian dari nominal yang diterima akun tujuan. Biaya tersebut dicatat sebagai pengeluaran terpisah dan tidak boleh digabung ke dua posting transfer.

**Constraint minimum:**
- UNIQUE (`business_id`, `transfer_number`).
- CHECK (`from_account_id` <> `to_account_id`).
- CHECK (`transfer_amount` > 0).
- CHECK (`transfer_fee` >= 0).
- Kedua akun wajib berada pada `business_id` yang sama dengan transfer; gunakan composite FK/validasi database, bukan UI saja.
- `transferred_by` harus pengguna yang berwenang pada usaha yang sama.
- Status PENDING atau CANCELLED tidak menghasilkan posting ledger.
- Perubahan menjadi COMPLETED, pembuatan financial transaction, dan dua posting OUT/IN harus atomik dalam satu transaksi database.
- Transfer yang sudah COMPLETED tidak boleh diubah menjadi CANCELLED atau dihapus; koreksi dilakukan melalui reversal yang mereferensikan transaksi asli.
- Idempotency harus mencegah retry membuat financial transaction atau posting ganda.

**Rekonsiliasi sumber:** spesifikasi rinci D-21 pada transkrip “Rancang Aplikasi Laundry (29)” menetapkan nama kolom `from_account_id`, `to_account_id`, `transfer_amount`, `transfer_fee`, `transfer_status`, `transfer_reference`, `transfer_reason`, dan `transferred_by`. Ini dipilih sebagai definisi rinci terbaru dibandingkan versi awal pada percakapan (9)/(12) dan nama kolom parsial `source_account_id`/`destination_account_id` pada Data Dictionary lama. Tidak ada field tambahan yang ditebak di luar definisi tersebut.


8.23. Temuan audit Kelompok D
Ada beberapa masalah yang wajib dibereskan sebelum skema fisik dibuat.
Jangan menghitung uang dua kali. Satu pembayaran menghasilkan satu posting kas. Alokasi ke pesanan hanya membagi penggunaannya.
Pengeluaran belum dibayar bukan arus kas keluar. Posting hanya terjadi saat pembayaran benar-benar dilakukan.
Refund harus terpisah dari pembatalan pesanan. Pembatalan tidak otomatis menghapus pembayaran.

Refund harus terpisah dari pembatalan pesanan. Pembatalan tidak otomatis menghapus pembayaran.
Deposit dan kredit pelanggan harus terpisah. Keduanya mempunyai ledger dan aturan penggunaan sendiri.
Transfer rekening bukan pendapatan atau biaya. Hanya memindahkan uang antarpos kas.
Saldo merupakan hasil ledger. Kolom saldo cache boleh dipakai untuk mempercepat tampilan, tetapi harus bisa dibangun ulang.
Alokasi lintas pelanggan dan lintas pesanan perlu memvalidasi kepemilikan pelanggan, sumber pembayaran, dan batas alokasi secara atomik.
Koreksi teknis penting
Aturan tepat satu sumber `financial_transactions` telah ditetapkan secara konseptual: satu dan hanya satu dari tujuh FK sumber harus terisi, dan setiap sumber hanya boleh menghasilkan satu posting sah. Implementasi CHECK dan unique partial index (atau mekanisme setara per database) serta pengujian negatif/konkurensi masih OPEN.
Selain itu, rancangan payment_order_allocations dan tabel alokasi deposit/kredit harus memastikan bahwa seluruh alokasi berasal dari transaksi dan usaha yang sama. Composite foreign key wajib diterapkan.

Kelompok D
Spesifikasi konseptual Domain D telah diperbarui mengikuti keputusan 2026-12-10. Struktur `payment_settlements`, `customer_credit_transfers`, dan `account_adjustments`, tujuh FK sumber `financial_transactions`, serta `customers.credit_limit_amount` telah ditetapkan dan harus dipertahankan. Ini belum merupakan SQL final atau bukti constraint runtime. Verifikasi composite FK tenant-aware, CHECK/UNIQUE/index, alokasi lintas tabel, approval, atomic posting, idempotency, dan migration masih OPEN. R-FIN-07 telah SPECIFICATION-RESOLVED melalui DEC-083/084: kas kecil menggunakan akun `PETTY_CASH`, transfer internal, pengeluaran standar, dan D23 `cash_counts` yang menautkan adjustment; lima jenis transaksi pemilik dicatat melalui D22 `owner_funding_transactions` dan FK sumber ketujuh. Ini keputusan konseptual, bukan bukti DDL/constraint runtime.
Berikutnya: Kelompok E —

Tidak otomatis. Jumlah tabel database tidak berbanding lurus dengan ukuran file APK. Aplikasi dengan 178 identitas fisik dalam rancangan belum tentu lebih besar daripada aplikasi dengan 50 tabel.

Ada beberapa hal yang perlu dibedakan.

### 1\. Dampak jumlah tabel terhadap ukuran aplikasi

| Komponen                                  | Pengaruh terhadap ukuran APK |
| ----------------------------------------- | ---------------------------- |
| Definisi tabel Room/SQLite                | Sangat kecil                 |
| Kolom, indeks, dan foreign key            | Kecil                        |
| Entity, DAO, dan Repository               | Relatif kecil                |
| Logika bisnis dan kode UI                 | Bisa bertambah signifikan    |
| Library PDF, gambar, printer, dan lainnya | Bisa besar                   |
| File gambar, font, dan aset bawaan        | Bisa besar                   |

Misalnya, definisi 178 identitas fisik yang hanya berisi struktur dan relasi biasanya jauh lebih ringan daripada satu library pemrosesan PDF atau sekumpulan aset gambar beresolusi tinggi.

### 2\. Dampak yang lebih penting justru pada performa

Untuk aplikasi laundry ini, saya lebih memperhatikan:

* Waktu membuka database dan menjalankan migrasi.

* Jumlah indeks yang benar-benar diperlukan.

* Query yang memuat terlalu banyak data sekaligus.

* Ukuran histori transaksi dan audit log.

* Proses sinkronisasi dan backup.

* Penggunaan RAM saat membuka laporan dan mengekspor data.

Dengan perangkat sasaran RAM 4 GB, kita perlu menggunakan pagination, query terukur, dan pekerjaan berat melalui background processing.

### 3\. Cara mencegah aplikasi menjadi terlalu berat

Saya merekomendasikan:

* Database lokal dan server dipisahkan. Jangan memasukkan seluruh 32 tabel server ke database Android.

* MVP hanya mengaktifkan fitur yang diperlukan. Tabel untuk fitur Lanjutan dan Roadmap tidak harus langsung dibuat pada rilis pertama.

* Tidak menyimpan foto atau PDF sebagai BLOB di SQLite. Simpan file di penyimpanan, database hanya menyimpan metadata dan referensinya.

* Indeks berdasarkan kebutuhan query. Jangan membuat indeks untuk setiap kolom.

* Laporan menggunakan agregasi database. Hindari memuat seluruh transaksi ke RAM.

* Migrasi database bertahap dan diuji. Jangan membuat seluruh struktur sekaligus jika belum dibutuhkan.

Satu hal yang perlu saya tegaskan: banyak tabel bukan berarti over-engineering. Pemisahan tabel ledger, pembayaran, dan histori justru diperlukan agar data keuangan tidak tercampur. Yang harus kita hindari adalah membuat tabel yang belum mempunyai kebutuhan nyata pada tahap MVP.

Kesimpulan: kita tidak perlu mengurangi tabel hanya demi mengecilkan APK. Kita perlu mengendalikan kode, dependensi, query, aset, dan jumlah data yang dimuat.

### Tahap 8 — Kamus Data Final

### Kelompok E: Keanggotaan, Loyalitas, Kredit Mitra, dan Reward

Kelompok ini perlu memisahkan tiga sistem ekonomi yang berbeda:

* Loyalitas pelanggan laundry: pelanggan memperoleh poin dari transaksi laundry.

* Loyalitas mitra parfum: mitra laundry memperoleh poin berdasarkan pesanan yang sudah diserahkan sepenuhnya.

* Kredit transaksi mitra parfum: kredit digunakan untuk membuat pesanan laundry, bukan sebagai poin reward.

Ketiganya tidak boleh dicampur dalam satu saldo atau satu ledger.

### E1. Program keanggotaan pelanggan laundry

### E1. `membership_programs`

MVP Lanjutan

Konfigurasi program keanggotaan milik usaha laundry.

| Kolom           | Tipe    | Ketentuan           |
| --------------- | ------- | ------------------- |
| id              | TEXT    | PK                  |
| business_id     | TEXT    | Wajib               |
| program_name    | TEXT    | Wajib               |
| is_enabled      | INTEGER | 0 atau 1            |
| enrollment_mode | TEXT    | OPTIONAL, AUTOMATIC |
| created_at      | INTEGER | Wajib               |
| updated_at      | INTEGER | Wajib               |

Program dapat dinonaktifkan tanpa menghapus histori keanggotaan.

### E2. `membership_tiers`

MVP Lanjutan

Menyimpan tingkatan keanggotaan.

| Kolom                     | Tipe    | Ketentuan        |
| ------------------------- | ------- | ---------------- |
| id                        | TEXT    | PK               |
| business_id               | TEXT    | Wajib            |
| program_id                | TEXT    | FK               |
| tier_code                 | TEXT    | Wajib            |
| tier_name                 | TEXT    | Wajib            |
| tier_level                | INTEGER | Wajib            |
| minimum_eligible_value    | INTEGER | Nullable         |
| minimum_transaction_count | INTEGER | Nullable         |
| benefit_config            | TEXT    | JSON             |
| status                    | TEXT    | ACTIVE, INACTIVE |
| created_at                | INTEGER | Wajib            |
| updated_at                | INTEGER | Wajib            |

Ketentuan:

* Tingkatan tidak boleh mempunyai level ganda dalam satu program.

* Perubahan manfaat tidak boleh mengubah histori manfaat yang sudah diperoleh.

* `benefit_config` harus memiliki versi format dan validasi.

### E3. `customer_memberships`

MVP Lanjutan

Menghubungkan pelanggan dengan program keanggotaan.

| Kolom             | Tipe    | Ketentuan                 |
| ----------------- | ------- | ------------------------- |
| id                | TEXT    | PK                        |
| business_id       | TEXT    | Wajib                     |
| customer_id       | TEXT    | FK                        |
| program_id        | TEXT    | FK                        |
| current_tier_id   | TEXT    | Nullable, FK              |
| membership_number | TEXT    | Wajib                     |
| status            | TEXT    | ACTIVE, INACTIVE, EXPIRED |
| joined_at         | INTEGER | Wajib                     |
| ended_at          | INTEGER | Nullable                  |

Constraint:

* Satu pelanggan tidak boleh mempunyai keanggotaan aktif ganda pada program yang sama.

* Keanggotaan tidak boleh dipaksakan kepada pelanggan tanpa memenuhi mekanisme persetujuan yang berlaku.

* Riwayat tetap ada ketika program dinonaktifkan.

### E4. `membership_tier_history`

MVP Lanjutan

Mencatat perubahan tingkat keanggotaan.

| Kolom            | Tipe    | Ketentuan |
| ---------------- | ------- | --------- |
| id               | TEXT    | PK        |
| business_id      | TEXT    | Wajib     |
| membership_id    | TEXT    | FK        |
| previous_tier_id | TEXT    | Nullable, FK ke membership_tiers |
| new_tier_id      | TEXT    | FK        |
| change_reason    | TEXT    | Wajib     |
| effective_at     | INTEGER | Wajib     |
| created_at       | INTEGER | Wajib     |

Histori bersifat append-only.

### E2. Loyalitas pelanggan laundry

### E5. `customer_loyalty_programs`

MVP Lanjutan

Konfigurasi sistem poin pelanggan.

| Kolom                    | Tipe    | Ketentuan                      |
| ------------------------ | ------- | ------------------------------ |
| id                       | TEXT    | PK                             |
| business_id              | TEXT    | Wajib                          |
| program_name             | TEXT    | Wajib                          |
| is_enabled               | INTEGER | 0 atau 1                       |
| earning_rate             | INTEGER | Poin per basis nilai transaksi |
| minimum_eligible_amount  | INTEGER | Rupiah                         |
| maximum_points_per_order | INTEGER | Nullable                       |
| expiry_mode              | TEXT    | NEVER, PERIOD                  |
| expiry_days              | INTEGER | Nullable                       |
| created_at               | INTEGER | Wajib                          |
| updated_at               | INTEGER | Wajib                          |

Perhitungan poin menggunakan nilai transaksi yang memenuhi syarat, bukan sekadar jumlah uang yang diterima jika pelanggan masih memiliki kewajiban pembayaran.

### E6. `customer_point_lots`

MVP Lanjutan

Menyimpan kelompok poin berdasarkan waktu dan sumber perolehan.

| Kolom            | Tipe    | Ketentuan                 |
| ---------------- | ------- | ------------------------- |
| id               | TEXT    | PK                        |
| business_id      | TEXT    | Wajib                     |
| customer_id      | TEXT    | FK                        |
| program_id       | TEXT    | FK                        |
| source_order_id  | TEXT    | Nullable                  |
| points_granted   | INTEGER | Wajib                     |
| points_remaining | INTEGER | Cache                     |
| earned_at        | INTEGER | Wajib                     |
| expires_at       | INTEGER | Nullable                  |
| status           | TEXT    | ACTIVE, EXPIRED, DEPLETED |

Aturan:

* Satu pesanan hanya boleh menghasilkan poin satu kali.

* Poin diberikan setelah pesanan diserahkan sepenuhnya.

* Poin dari pesanan batal atau belum diserahkan tidak boleh diberikan.

* Lot yang kedaluwarsa tidak dapat digunakan.

### E7. `customer_point_transactions`

MVP Lanjutan

Ledger seluruh mutasi poin pelanggan.

| Kolom                    | Tipe    | Ketentuan                                  |
| ------------------------ | ------- | ------------------------------------------ |
| id                       | TEXT    | PK                                         |
| business_id              | TEXT    | Wajib                                      |
| customer_id              | TEXT    | FK                                         |
| point_lot_id             | TEXT    | Nullable, FK                               |
| transaction_type         | TEXT    | EARN, REDEEM, EXPIRE, REVERSAL, ADJUSTMENT |
| direction                | TEXT    | IN, OUT                                    |
| points                   | INTEGER | Wajib                                      |
| source_order_id          | TEXT    | Nullable, FK ke orders                      |
| reference_transaction_id | TEXT    | Nullable, FK self-reference ke customer_point_transactions |
| reason                   | TEXT    | Nullable                                   |
| created_at               | INTEGER | Wajib                                      |

Saldo tidak boleh diedit langsung. Koreksi dilakukan dengan transaksi pembalik.

### E8. `customer_rewards`

MVP Lanjutan

Katalog hadiah pelanggan laundry.

| Kolom           | Tipe    | Ketentuan                              |
| --------------- | ------- | -------------------------------------- |
| id              | TEXT    | PK                                     |
| business_id     | TEXT    | Wajib                                  |
| reward_code     | TEXT    | Wajib                                  |
| reward_name     | TEXT    | Wajib                                  |
| reward_type     | TEXT    | DISCOUNT, FREE_SERVICE, PRODUCT, OTHER |
| points_required | INTEGER | Wajib                                  |
| reward_terms    | TEXT    | Wajib                                  |
| valid_from      | INTEGER | Nullable                               |
| valid_until     | INTEGER | Nullable                               |
| quota           | INTEGER | Nullable                               |
| status          | TEXT    | ACTIVE, INACTIVE                       |
| created_at      | INTEGER | Wajib                                  |

Reward yang sudah pernah ditukar tetap memiliki snapshot persyaratan lama meskipun katalog berubah.

### E9. `customer_reward_redemptions`

MVP Lanjutan

Mencatat permintaan dan pelaksanaan penukaran reward.

| Kolom                    | Tipe    | Ketentuan                                         |
| ------------------------ | ------- | ------------------------------------------------- |
| id                       | TEXT    | PK                                                |
| business_id              | TEXT    | Wajib                                             |
| customer_id              | TEXT    | FK                                                |
| reward_id                | TEXT    | FK                                                |
| reward_name_snapshot     | TEXT    | Wajib                                             |
| points_required_snapshot | INTEGER | Wajib                                             |
| status                   | TEXT    | PENDING, APPROVED, REJECTED, FULFILLED, CANCELLED |
| requested_by_user_id     | TEXT    | Nullable, FK ke users                            |
| approved_by_user_id      | TEXT    | Nullable, FK ke users                            |
| requested_at             | INTEGER | Wajib                                             |
| fulfilled_at             | INTEGER | Nullable                                          |

Aturan:

* Permintaan pending belum memotong poin.

* Penolakan tidak mengubah saldo.

* Pembatalan setelah poin dipotong membutuhkan transaksi reversal.

* Penukaran khusus atau bernilai besar dapat memerlukan persetujuan pemilik.

### E10. `customer_point_redemption_allocations`

MVP Lanjutan

Menghubungkan penukaran reward dengan satu atau beberapa lot poin.

| Kolom         | Tipe    | Ketentuan |
| ------------- | ------- | --------- |
| id            | TEXT    | PK        |
| business_id   | TEXT    | Wajib     |
| redemption_id | TEXT    | FK        |
| point_lot_id  | TEXT    | FK        |
| points_used   | INTEGER | Wajib     |
| created_at    | INTEGER | Wajib     |

Alokasi mengikuti FEFO: poin yang paling dahulu kedaluwarsa digunakan terlebih dahulu.

### E3. Program mitra parfum

### E11. `perfume_partner_profiles`

MVP Inti terbatas — M3 partner-credit slice (DEC-134, DEC-141).

Menghubungkan satu business lokal dengan identitas mitra pusat. Identitas usaha tidak dibuat ulang.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL; FK ke A1 businesses ON DELETE RESTRICT |
| partner_code | TEXT | NOT NULL; kode identitas mitra pusat |
| partner_status | TEXT | NOT NULL; PENDING, ACTIVE, SUSPENDED, TERMINATED |
| joined_at | INTEGER | Nullable; UTC Unix milliseconds |
| activated_at | INTEGER | Nullable; UTC Unix milliseconds |
| terminated_at | INTEGER | Nullable; UTC Unix milliseconds |
| created_at | INTEGER | NOT NULL; UTC Unix milliseconds |
| updated_at | INTEGER | NOT NULL; UTC Unix milliseconds |

Constraint dan lifecycle normatif:
- UNIQUE (business_id,id), UNIQUE (business_id,partner_code), dan partial UNIQUE (business_id) WHERE partner_status='ACTIVE'.
- business_id dan partner_code immutable.
- Transisi yang diizinkan: PENDING→ACTIVE atau TERMINATED; ACTIVE→SUSPENDED atau TERMINATED; SUSPENDED→ACTIVE atau TERMINATED. TERMINATED terminal; rejoin membuat profil baru.
- Aktivasi ACTIVE hanya berasal dari server sync yang terautentikasi dan tervalidasi; UI lokal tidak boleh mengaktifkan profil.
- Timestamp: PENDING mewajibkan activated_at dan terminated_at NULL; ACTIVE mewajibkan activated_at NOT NULL dan terminated_at NULL; SUSPENDED mewajibkan activated_at NOT NULL dan terminated_at NULL; TERMINATED mewajibkan terminated_at NOT NULL, sedangkan activated_at boleh NULL bila dihentikan saat masih PENDING atau NOT NULL bila sebelumnya aktif.
- Maksimal satu profil ACTIVE per business. Tidak ada FK lintas database ke identitas mitra pusat.

### E12. `partner_program_rules`

MVP Inti terbatas — M3 partner-credit slice (DEC-142).

Cache lokal dari aturan program yang sumber kebenarannya berada di server pusat.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL; FK ke A1 businesses ON DELETE RESTRICT |
| central_rule_id | TEXT | NOT NULL; opaque server ID, bukan FK lintas database |
| rule_version | INTEGER | NOT NULL; >0 dan monotonik per central_rule_id |
| rule_type | TEXT | NOT NULL; CREDIT, POINT, EXCHANGE, REWARD |
| rule_config | TEXT | NOT NULL; JSON valid sesuai schema rule_type |
| effective_from | INTEGER | NOT NULL; UTC Unix milliseconds |
| effective_until | INTEGER | Nullable; jika ada harus > effective_from |
| synced_at | INTEGER | Nullable; UTC Unix milliseconds |
| created_at | INTEGER | NOT NULL; UTC Unix milliseconds |

Constraint dan perilaku normatif:
- UNIQUE (business_id,id), UNIQUE (business_id,central_rule_id,rule_version); FK hanya ke A1 business.
- Untuk central_rule_id yang sama, rentang efektif antarversi tidak boleh overlap. Versi lebih rendah tidak boleh menggantikan versi lebih tinggi; konflik ditolak/diisolasi, bukan last-write-wins.
- M3 hanya boleh menggunakan rule_type=CREDIT. POINT/EXCHANGE/REWARD tetap nonaktif dalam slice ini.
- Pada waktu order harus ditemukan tepat satu aturan CREDIT yang sudah tersinkron, tervalidasi, dan efektif. Nol atau lebih dari satu kandidat berarti fail-closed.
- Tidak ada TTL cache arbitrer. Aturan tervalidasi terakhir hanya dapat digunakan selama effective interval-nya.
- Index lookup: (business_id,rule_type,effective_from,effective_until). Server tetap sumber aturan resmi; perubahan aturan tidak mengubah transaksi historis.

### E13. `partner_credit_lots`

MVP Inti terbatas — M3 partner-credit slice (DEC-143).

Satu lot mewakili satu grant kredit resmi yang ditandatangani server.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL |
| partner_profile_id | TEXT | NOT NULL; FK tenant-aware ke E11 |
| grant_reference_id | TEXT | NOT NULL; referensi grant pusat |
| credits_granted | INTEGER | NOT NULL; kredit utuh, >0 |
| credits_remaining | INTEGER | NOT NULL; 0 sampai credits_granted |
| granted_at | INTEGER | NOT NULL; UTC Unix milliseconds |
| expires_at | INTEGER | NOT NULL; UTC Unix milliseconds dan > granted_at |
| status | TEXT | NOT NULL; ACTIVE, EXPIRED, DEPLETED |
| grant_payload_json | TEXT | NOT NULL; exact versioned claims JSON yang ditandatangani |
| grant_signature | TEXT | NOT NULL; Base64 DER ECDSA P-256/SHA-256 |
| grant_signing_key_id | TEXT | NOT NULL; ID pinned verification key |

Constraint dan perilaku normatif:
- UNIQUE (business_id,id), UNIQUE (business_id,grant_reference_id); FK (business_id,partner_profile_id) ke E11 dengan ON DELETE RESTRICT.
- Tiga kolom grant proof di atas wajib untuk slice M3. Claims minimum: schema_version, grant_reference_id, business_id, partner_profile_id, credits_granted, granted_at, expires_at.
- Claims memakai RFC 8785 JCS dan signature purpose/context domain-separated dari signature H2. Verifikasi signature, pinned key, dan kecocokan semua claims dengan kolom lot wajib sebelum lot diterima/diaktifkan. Tidak ada grant manual dari UI lokal.
- Grant identik yang diterima ulang adalah idempotent no-op; grant_reference_id sama dengan payload/claims berbeda ditolak sebagai konflik. Identitas dan nilai grant immutable.
- CHECK credits_granted>0 dan credits_remaining BETWEEN 0 AND credits_granted. Perubahan remaining hanya dalam transaksi atomik dengan E14 USE, E15 allocation, dan B10 order.
- Masa berlaku 12 bulan kalender UTC dari granted_at. Pertahankan tanggal yang sama pada bulan target atau clamp ke hari terakhir bulan target jika tanggal tidak tersedia. expires_at wajib > granted_at.
- Lot eligible hanya bila status ACTIVE, credits_remaining>=1, dan expires_at > waktu order.
- FEFO deterministik: expires_at ASC, granted_at ASC, id ASC.
- Index lookup: (business_id,partner_profile_id,expires_at,granted_at,id). Koreksi grant menggunakan reversal/approval, bukan edit saldo/lot.

### E14. `partner_credit_transactions`

MVP Inti terbatas — M3 partner-credit slice (DEC-144).

Ledger append-only untuk mutasi kredit mitra. Grant awal dibuktikan oleh E13 signed lot, bukan baris E14 GRANT.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL |
| partner_profile_id | TEXT | NOT NULL; FK tenant-aware ke E11 |
| credit_lot_id | TEXT | Nullable secara domain; NOT NULL untuk USE; FK tenant-aware ke E13 |
| transaction_type | TEXT | GRANT, USE, EXPIRE, RESTORE, EXCHANGE, REVERSAL |
| direction | TEXT | IN atau OUT |
| credits | INTEGER | NOT NULL; kredit utuh positif |
| source_order_id | TEXT | Nullable secara domain; NOT NULL untuk USE; FK tenant-aware ke B10 |
| reference_transaction_id | TEXT | Nullable; self-reference tenant-aware ke E14 |
| central_approval_id | TEXT | Nullable; opaque server ID, bukan FK lintas database |
| created_at | INTEGER | NOT NULL; UTC Unix milliseconds |

Constraint dan perilaku normatif:
- UNIQUE (business_id,id). Semua relasi lokal tenant-aware dan tidak boleh melintasi business.
- Slice M3 hanya mengimplementasikan USE: transaction_type='USE', direction='OUT', credits=1, credit_lot_id NOT NULL, source_order_id NOT NULL.
- USE harus menunjuk E13 lot dan B10 order pada business yang sama serta partner_profile_id yang sama dengan lot. Partial UNIQUE (business_id,source_order_id) WHERE transaction_type='USE' membatasi maksimal satu USE per order.
- USE normal tidak memerlukan central approval. Jenis mutasi lain tetap tercantum sebagai enum domain, tetapi tidak diimplementasikan dalam slice M3.
- CHECK credits>0 dan CHECK kondisional USE ditegakkan DB-side.
- UPDATE/DELETE ditolak trigger. Koreksi/restore/reversal hanya sebagai baris kompensasi baru dengan reference_transaction_id dan approval pusat; saat offline hanya boleh mengantrekan permintaan approval, tidak mengubah saldo.

### E15. `partner_credit_usage_allocations`

MVP Inti terbatas — M3 partner-credit slice (DEC-145).

Mengikat satu E14 USE ke satu lot dan satu order.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL |
| credit_transaction_id | TEXT | NOT NULL; FK tenant-aware ke E14 |
| credit_lot_id | TEXT | NOT NULL; FK tenant-aware ke E13 |
| order_id | TEXT | NOT NULL; FK tenant-aware ke B10 |
| credits_used | INTEGER | NOT NULL; tepat 1 pada M3 |
| created_at | INTEGER | NOT NULL; UTC Unix milliseconds |

Constraint dan perilaku normatif:
- UNIQUE (business_id,id), UNIQUE (business_id,order_id), UNIQUE (business_id,credit_transaction_id); semua FK tenant-aware dan ON DELETE RESTRICT.
- CHECK credits_used=1.
- Baris E14 yang direferensikan wajib USE/OUT/1, memiliki credit_lot_id dan source_order_id yang sama dengan E15, serta business_id dan partner_profile_id yang cocok dengan E13 lot. B10 order juga wajib berada pada business yang sama.
- Gunakan composite FK sejauh candidate key memungkinkan. Trigger BEFORE INSERT harus menolak pasangan yang tidak cocok; E15 append-only dan UPDATE/DELETE ditolak.
- Setiap E14 USE harus memiliki tepat satu E15 yang cocok sebelum transaksi Room di-commit. Karena SQLite tidak menyediakan deferred assertion umum, trigger memvalidasi konsistensi saat insert E15 dan use case/repository wajib melakukan pemeriksaan akhir jumlah allocation dalam transaksi yang sama sebelum commit. Jangan mengklaim trigger immediate dapat membuktikan keberadaan E15 sebelum baris E15 dibuat.
- Satu order menggunakan tepat satu lot dan satu kredit. Multi-lot allocation tidak termasuk M3.
- Debit E13, insert E14, insert E15, B10/B11/B12, G3, dan A6 harus satu transaksi atomik; kegagalan di titik mana pun membatalkan semuanya.

### E16. `partner_point_lots`

MVP Lanjutan

Menyimpan kelompok poin mitra parfum.

| Kolom              | Tipe    | Ketentuan                 |
| ------------------ | ------- | ------------------------- |
| id                 | TEXT    | PK                        |
| business_id        | TEXT    | Wajib                     |
| partner_profile_id | TEXT    | FK                        |
| source_order_id    | TEXT    | Nullable                  |
| points_granted     | INTEGER | Wajib                     |
| points_remaining   | INTEGER | Cache                     |
| earned_at          | INTEGER | Wajib                     |
| expires_at         | INTEGER | Nullable                  |
| status             | TEXT    | ACTIVE, EXPIRED, DEPLETED |

Poin mitra diberikan setelah pesanan diserahkan sepenuhnya. Satu pesanan hanya menghasilkan poin satu kali.

### E17. `partner_point_transactions`

MVP Lanjutan

Ledger seluruh mutasi poin mitra.

| Kolom                    | Tipe    | Ke
edger seluruh mutasi poin mitra.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
partner_profile_id TEXT FK
point_lot_id TEXT Nullable, FK
transaction_type TEXT EARN, REDEEM, EXPIRE, REVERSAL, ADJUSTMENT
direction TEXT IN, OUT
points INTEGER Wajib
source_order_id TEXT Nullable, FK ke orders
reference_transaction_id TEXT Nullable, FK self-reference ke partner_point_transactions
central_approval_id TEXT Nullable
created_at INTEGER 

Poin mitra tidak dapat dikonversi menjadi kredit transaksi. Ini mencegah siklus reward tanpa batas.
E18. partner_credit_exchange_requests
MVP Lanjutan
Mencatat permintaan penukaran kredit transaksi menjadi parfum atau produk yang memenuhi program.

Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
partner_profile_id TEXT FK
request_number TEXT Wajib
product_reference_id TEXT Referensi katalog pusat
product_name_snapshot TEXT Wajib
quantity INTEGER Wajib
credits_required INTEGER Wajib
status TEXT PENDING, APPROVED, REJECTED, FULFILLED, CANCELLED
requested_at INTEGER Wajib
approved_at INTEGER Nullable
fulfilled_at INTEGER Nullable
Permintaan harus menyimpan snapshot produk, jumlah, kredit yang diperlukan, dan syarat penukaran.
E19. partner_credit_exchange_allocations
MVP Lanjutan
Menghubungkan permintaan penukaran dengan lot kredit yang digunakan.

Permintaan harus menyimpan snapshot produk, jumlah, kredit yang diperlukan, dan syarat penukaran.
E19. partner_credit_exchange_allocations
Menghubungkan permintaan penukaran dengan lot kredit yang digunakan.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
exchange_request_id TEXT FK
credit_lot_id TEXT FK
credits_used INTEGER Wajib
created_at INTEGER Wajib
Penggunaan kredit dilakukan setelah persetujuan sesuai kebijakan pusat. Penolakan tidak boleh memotong saldo kredit.
E20. partner_rewards
MVP Lanjutan
Cache katalog reward yang sumber kebenarannya berada di server.
Kolom Tipe Ketentuan

Cache katalog reward yang sumber kebenarannya berada di server.
Kolom Tipe Ketentuan
id TEXT PK lokal
business_id TEXT Wajib, FK ke businesses
central_reward_id TEXT ID reward pusat
reward_version INTEGER Wajib
reward_name TEXT Wajib
reward_type TEXT PRODUCT, DISCOUNT, OTHER
points_required INTEGER Wajib
reward_terms TEXT Wajib
valid_from INTEGER Nullable
valid_until INTEGER Nullable
status TEXT ACTIVE, INACTIVE
synced_at INTEGER Nullable
Katalog lokal tidak boleh menjadi sumber kebenaran untuk perubahan harga, syarat, atau ketersediaan reward pusat.
E21. partner_reward_redemptions

MVP Lanjutan
Mencatat penukaran poin mitra menjadi reward.
Kolom Tipe Ketentuan

id TEXT PK
business_id TEXT Wajib

Mencatat penukaran poin mitra menjadi reward.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
partner_profile_id TEXT FK
reward_id TEXT FK
reward_name_snapshot TEXT Wajib
points_required_snapshot INTEGER Wajib
status TEXT PENDING, APPROVED, REJECTED, FULFILLED, CANCELLED
requested_at INTEGER Wajib
approved_at INTEGER Nullable
fulfilled_at INTEGER Nullable
Katalog boleh berubah, tetapi histori penukaran harus tetap mempertahankan persyaratan ketika permintaan dibuat.
E22. partner_point_redemption_allocations
MVP Lanjutan
Menghubungkan penukaran reward dengan lot poin mitra.

Katalog boleh berubah, tetapi histori penukaran harus tetap mempertahankan persyaratan ketika permintaan dibuat.
E22. partner_point_redemption_allocations
Menghubungkan penukaran reward dengan lot poin mitra.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
redemption_id TEXT FK
point_lot_id TEXT FK
points_used INTEGER Wajib
created_at INTEGER Wajib
Alokasi mengikuti FEFO dan tidak boleh memakai poin milik mitra lain.
E4. Promosi dan segmentasi pelanggan
E23. promotions
MVP Lanjutan
Menyimpan program promosi usaha laundry.

Menyimpan program promosi usaha laundry.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
promotion_code TEXT Wajib
promotion_name TEXT Wajib
promotion_type TEXT DISCOUNT, REWARD, OTHER
promotion_config TEXT JSON
start_at INTEGER Wajib
end_at INTEGER Wajib
status TEXT DRAFT, SCHEDULED, ACTIVE, ENDED, CANCELLED
created_at INTEGER Wajib
updated_at INTEGER Wajib
Snapshot promosi yang digunakan transaksi harus disimpan pada transaksi terkait, bukan hanya mengandalkan konfigurasi promosi saat ini.
E24. promotion_audiences
MVP Lanjutan
Menentukan target pelanggan promosi.

E24. promotion_audiences
Menentukan target pelanggan promosi.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
promotion_id TEXT FK
audience_type TEXT ALL, SEGMENT, SELECTED_CUSTOMERS
segment_id TEXT Nullable, FK ke customer_segments
customer_id TEXT Nullable, FK ke customers
created_at INTEGER Wajib

Validasi harus memastikan bentuk target konsisten. Misalnya, target SELECTED_CUSTOMERS harus mempunyai customer_id.
E25. customer_segments
MVP Lanjutan
Menyimpan definisi segmentasi pelanggan.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
segment_code TEXT Wajib
segment_name TEXT Wajib
criteria_config TEXT JSON
is_system_segment INTEGER 0 atau 1
status TEXT ACTIVE, INACTIVE
created_at INTEGER Wajib
updated_at INTEGER Wajib
Contoh:
Pelanggan baru.
Pelanggan aktif.
Pelanggan tidak aktif.
Pelanggan sering bertransaksi.
Pelanggan anggota.
Kriteria segmentasi dapat berubah, tetapi perubahan tidak boleh mengubah histori promosi yang telah dikirim.

E26. promotion_communications
MVP Lanjutan
Mencatat pelaksanaan komunikasi promosi.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
promotion_id TEXT FK
customer_id TEXT FK
status TEXT PREPARED, OPENED, CONFIRMED_SENT, CANCELLED
prepared_at INTEGER Wajib
opened_at INTEGER Nullable
confirmed_sent_at INTEGER Nullable
created_by_user_id TEXT Nullable, FK ke users
Membuka WhatsApp tidak berarti pesan sudah dikirim. Pengiriman dikonfirmasi secara manual oleh petugas.
8.27. Catatan konsolidasi jumlah tabel
Rekonsiliasi Domain E: terdapat 26 tabel LOCAL (E1–E26) dan 2 tabel SERVER (E27–E28). Dua tabel server tersebut merupakan kebijakan mitra dan katalog hadiah pusat.

29. Temuan audit Kelompok E
Ada tujuh kontrol penting:
Tiga saldo terpisah: poin pelanggan, poin mitra, dan kredit transaksi mitra.
Pemberian poin satu kali: pesanan yang sudah diserahkan sepenuhnya tidak boleh menghasilkan poin dua kali.
FEFO: penggunaan lot kredit dan poin harus memprioritaskan lot yang paling dahulu kedaluwarsa.
Persetujuan pusat: pengembalian kredit transaksi dan tindakan ekonomi tertentu tidak boleh diselesaikan hanya oleh aplikasi offline.
Reward snapshot: perubahan katalog tidak mengubah permintaan reward yang sudah dibuat.
Tidak ada loop ekonomi: poin tidak dapat dikonversi menjadi kredit transaksi.
Offline dan idempotensi: setiap permintaan penukaran, pemberian poin, dan pemakaian kredit membutuhkan identitas operasi unik agar sinkronisasi ulang tidak menggandakan transaksi.

Kelompok E
Domain E memiliki 26 tabel LOCAL (E1–E26) dan 2 tabel SERVER (E27–E28). Ownership telah diputuskan; audit kolom, relasi, dan constraints masih OPEN.
Berikutnya: Kelompok F 

### E27. `partner_program_rules` — SERVER authoritative

**MVP Lanjutan**

Sumber resmi kebijakan kredit, poin, pertukaran, dan reward mitra yang dikelola pusat. E12 LOCAL tetap menjadi cache versi aturan untuk penggunaan offline; kedua tabel berada di database berbeda dan tidak mempunyai FK lintas database.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| rule_code | TEXT | Wajib |
| version_number | INTEGER | Wajib |
| rule_snapshot | TEXT | JSON |
| effective_from | INTEGER | Wajib |
| effective_until | INTEGER | Nullable |
| status | TEXT | DRAFT, ACTIVE, INACTIVE |
| created_by_admin_id | TEXT | FK ke central_admin_users |
| created_at | INTEGER | Wajib |

Aturan: satu versi kebijakan tidak boleh ditimpa; kebijakan baru berlaku sesuai tanggal efektif dan tidak mengubah histori kredit/poin yang sudah terbentuk.

### E28. `central_partner_rewards` — SERVER authoritative

**MVP Lanjutan**

Katalog hadiah resmi yang dikelola pusat. `partner_rewards` pada LOCAL adalah cache; snapshot hadiah, biaya, dan ketentuan wajib disimpan pada transaksi penukaran.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| reward_code | TEXT | Wajib, unik |
| reward_name | TEXT | Wajib |
| description | TEXT | Nullable |
| reward_type | TEXT | PRODUCT, VOUCHER, OTHER |
| point_cost | INTEGER | Nullable |
| credit_cost | INTEGER | Nullable |
| reward_snapshot | TEXT | JSON |
| status | TEXT | ACTIVE, INACTIVE |
| effective_from | INTEGER | Wajib |
| effective_until | INTEGER | Nullable |
| created_at | INTEGER | Wajib |
| updated_at | INTEGER | Wajib |

### Tahap 8 — Kamus Data Final

### Kelompok F: Inventaris, Pembelian, Stok, Pemasok, dan Aset Usaha

Kelompok ini mengatur dua hal yang berbeda:

* Inventaris: barang habis pakai dan bahan operasional laundry, seperti deterjen, parfum, pewangi, plastik, dan kemasan.

* Aset usaha: barang atau peralatan berumur panjang, seperti mesin cuci, mesin pengering, setrika, timbangan, dan kendaraan.

Keduanya perlu dipisahkan karena perlakuan stok, pemakaian, perawatan, dan pencatatan biayanya berbeda.

Ada 23 tabel dalam rancangan Kelompok F.

### F1. Kategori dan master inventaris

### F1. `inventory_categories`

MVP Inti terbatas — M3 partner-credit slice (DEC-134)

| Kolom         | Tipe    | Ketentuan             |
| ------------- | ------- | --------------------- |
| id            | TEXT    | PK, UUID              |
| business_id   | TEXT    | Wajib                 |
| category_code | TEXT    | Wajib, unik per usaha |
| category_name | TEXT    | Wajib                 |
| description   | TEXT    | Nullable              |
| status        | TEXT    | ACTIVE, INACTIVE      |
| created_at    | INTEGER | Wajib                 |
| updated_at    | INTEGER | Wajib                 |

Kategori digunakan untuk mengelompokkan bahan dan barang inventaris. Kategori yang sudah digunakan tidak boleh dihapus sembarangan.

### F2. `inventory_items`

MVP Lanjutan

Master barang inventaris.

| Kolom          | Tipe    | Ketentuan             |
| -------------- | ------- | --------------------- |
| id             | TEXT    | PK                    |
| business_id    | TEXT    | Wajib                 |
| category_id    | TEXT    | FK                    |
| item_code      | TEXT    | Wajib, unik per usaha |
| item_name      | TEXT    | Wajib                 |
| base_unit_code | TEXT    | Wajib                 |
| minimum_stock  | INTEGER | Default 0             |
| track_expiry   | INTEGER | 0 atau 1              |
| track_batch    | INTEGER | 0 atau 1              |
| status         | TEXT    | ACTIVE, INACTIVE      |
| created_at     | INTEGER | Wajib                 |
| updated_at     | INTEGER | Wajib                 |

Aturan:

* Satuan dasar harus konsisten, misalnya ml, gram, pcs, atau liter.

* Kuantitas stok disimpan dalam satuan dasar menggunakan angka integer.

* Satuan dasar tidak boleh diubah sembarangan setelah barang memiliki transaksi.

* Jika konversi satuan diperlukan, konversi harus memiliki faktor dan snapshot yang jelas.

* Barang yang pernah digunakan hanya boleh dinonaktifkan, bukan dihapus.

### F2. Mutasi dan pemakaian stok

### F3. `inventory_movements`

MVP Lanjutan

Ledger seluruh pergerakan stok.

| Kolom                           | Tipe    | Ketentuan           |
| ------------------------------- | ------- | ------------------- |
| id                              | TEXT    | PK                  |
| business_id                     | TEXT    | Wajib               |
| inventory_item_id               | TEXT    | FK                  |
| movement_type                   | TEXT    | IN, OUT, ADJUSTMENT |
| quantity                        | INTEGER | Wajib, positif      |
| direction                       | TEXT    | IN, OUT             |
| source_purchase_receipt_item_id | TEXT    | Nullable, FK        |
| source_inventory_usage_item_id  | TEXT    | Nullable, FK        |
| source_stocktake_item_id        | TEXT    | Nullable, FK        |
| source_adjustment_item_id       | TEXT    | Nullable, FK        |
| unit_cost_snapshot              | INTEGER | Nullable, rupiah    |
| created_by_user_id              | TEXT    | Wajib, FK ke users     |
| created_at                      | INTEGER | Wajib               |

Constraint kritis:

* Tepat satu dari empat referensi sumber harus terisi.

* Setiap sumber hanya boleh menghasilkan satu pergerakan stok yang sah.

* Perubahan stok harus dibuat dalam transaksi database yang atomik.

* Tidak boleh mengubah histori pergerakan lama untuk memperbaiki stok.

### F4. `inventory_usages`

MVP Lanjutan

Header pencatatan pemakaian barang.

| Kolom                 | Tipe    | Ketentuan                            |
| --------------------- | ------- | ------------------------------------ |
| id                    | TEXT    | PK                                   |
| business_id           | TEXT    | Wajib                                |
| usage_number          | TEXT    | Wajib                                |
| usage_type            | TEXT    | OPERATIONAL, PRODUCTION, MAINTENANCE |
| order_id              | TEXT    | Nullable, FK                         |
| maintenance_record_id | TEXT    | Nullable, FK                         |
| usage_date            | INTEGER | Wajib                                |
| notes                 | TEXT    | Nullable                             |
| created_by_user_id    | TEXT    | Wajib, FK ke users                   |
| created_at            | INTEGER | Wajib                                |

Aturan:

* Pemakaian operasional tidak harus terkait pesanan.

* Pemakaian produksi dapat dihubungkan ke pesanan.

* Pemakaian untuk perawatan harus merujuk catatan perawatan.

* Tipe pemakaian harus konsisten dengan referensinya.

### F5. `inventory_usage_items`

MVP Lanjutan

Detail barang yang digunakan.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| usage_id            | TEXT    | FK        |
| inventory_item_id   | TEXT    | FK        |
| quantity            | INTEGER | Wajib     |
| unit_cost_snapshot  | INTEGER | Nullable  |
| total_cost_snapshot | INTEGER | Nullable  |
| created_at          | INTEGER | Wajib     |

Saat pemakaian disimpan, stok harus berkurang melalui `inventory_movements` dalam satu transaksi atomik.

### F3. Pemasok dan pembelian inventaris

### F6. `suppliers`

MVP Lanjutan

| Kolom         | Tipe    | Ketentuan        |
| ------------- | ------- | ---------------- |
| id            | TEXT    | PK               |
| business_id   | TEXT    | Wajib            |
| supplier_code | TEXT    | Wajib            |
| supplier_name | TEXT    | Wajib            |
| phone         | TEXT    | Nullable         |
| address       | TEXT    | Nullable         |
| notes         | TEXT    | Nullable         |
| status        | TEXT    | ACTIVE, INACTIVE |
| created_at    | INTEGER | Wajib            |
| updated_at    | INTEGER | Wajib            |

Pemasok yang sudah terkait pembelian tidak dihapus, melainkan dinonaktifkan.

### F7. `inventory_purchases`

MVP Lanjutan

Header pembelian barang.

| Kolom              | Tipe    | Ketentuan                       |
| ------------------ | ------- | ------------------------------- |
| id                 | TEXT    | PK                              |
| business_id        | TEXT    | Wajib                           |
| purchase_number    | TEXT    | Wajib                           |
| supplier_id        | TEXT    | FK                              |
| purchase_date      | INTEGER | Wajib                           |
| total_amount       | INTEGER | Rupiah                          |
| received_status    | TEXT    | NOT_RECEIVED, PARTIAL, COMPLETE |
| payment_status     | TEXT    | UNPAID, PARTIAL, PAID           |
| notes              | TEXT    | Nullable                        |
| created_by_user_id | TEXT    | Wajib                           |
| created_at         | INTEGER | Wajib                           |
| updated_at         | INTEGER | Wajib                           |

Pembelian dan penerimaan barang merupakan kejadian berbeda. Barang belum boleh menambah stok hanya karena dokumen pembelian dibuat.

### F8. `inventory_purchase_items`

MVP Lanjutan

Detail barang dalam pembelian.

| Kolom                       | Tipe    | Ketentuan               |
| --------------------------- | ------- | ----------------------- |
| id                          | TEXT    | PK                      |
| business_id                 | TEXT    | Wajib                   |
| purchase_id                 | TEXT    | FK                      |
| inventory_item_id           | TEXT    | FK                      |
| item_name_snapshot          | TEXT    | Wajib                   |
| ordered_quantity            | INTEGER | Wajib                   |
| base_unit_quantity          | INTEGER | Wajib                   |
| unit_cost                   | INTEGER | Rupiah per satuan dasar |
| line_total                  | INTEGER | Rupiah                  |
| package_conversion_snapshot | TEXT    | Nullable                |
| created_at                  | INTEGER | Wajib                   |

Jika pemasok menjual barang per jeriken, botol, atau karton, jumlah dan harga harus dikonversi ke satuan dasar. Faktor konversinya disimpan sebagai snapshot agar histori tidak berubah ketika konfigurasi satuan diperbarui.

### F9. `inventory_purchase_receipts`

MVP Lanjutan

Header penerimaan barang dari pemasok.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| receipt_number      | TEXT    | Wajib     |
| purchase_id         | TEXT    | FK        |
| received_at         | INTEGER | Wajib     |
| received_by_user_id | TEXT    | Wajib     |
| notes               | TEXT    | Nullable  |
| created_at          | INTEGER | Wajib     |

Satu pembelian dapat diterima dalam beberapa pengiriman.

### F10. `inventory_purchase_receipt_items`

MVP Lanjutan

Detail barang yang benar-benar diterima.

| Kolom              | Tipe    | Ketentuan                   |
| ------------------ | ------- | --------------------------- |
| id                 | TEXT    | PK                          |
| business_id        | TEXT    | Wajib                       |
| receipt_id         | TEXT    | FK                          |
| purchase_item_id   | TEXT    | FK                          |
| received_quantity  | INTEGER | Wajib                       |
| unit_cost_snapshot | INTEGER | Rupiah                      |
| condition_status   | TEXT    | ACCEPTED, REJECTED, PARTIAL |
| batch_reference    | TEXT    | Nullable                    |
| expiry_date        | INTEGER | Nullable                    |
| created_at         | INTEGER | Wajib                       |

Constraint:

* Kombinasi `receipt_id` dan `purchase_item_id` harus unik dalam satu penerimaan.

* Jumlah kumulatif penerimaan tidak boleh melebihi jumlah pesanan tanpa mekanisme persetujuan khusus.

* Barang yang ditolak tidak boleh menambah stok tersedia.

### F11. `inventory_purchase_payments`

MVP Lanjutan

Menghubungkan pembayaran pemasok dengan pembelian.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| purchase_id         | TEXT    | FK        |
| supplier_payment_id | TEXT    | FK        |
| allocated_amount    | INTEGER | Rupiah    |
| created_at          | INTEGER | Wajib     |

Satu pembayaran pemasok dapat dialokasikan ke beberapa pembelian jika memang pembayaran tersebut mencakup beberapa tagihan.

`Supplier_payments` sendiri berada pada domain keuangan Kelompok D. Tabel ini hanya menghubungkan pembayaran tersebut dengan pembelian, bukan membuat transaksi kas baru.

### F4. Stock opname dan penyesuaian

### F12. `stocktakes`

MVP Lanjutan

Header pemeriksaan stok fisik.

| Kolom               | Tipe    | Ketentuan                                     |
| ------------------- | ------- | --------------------------------------------- |
| id                  | TEXT    | PK                                            |
| business_id         | TEXT    | Wajib                                         |
| stocktake_number    | TEXT    | Wajib                                         |
| status              | TEXT    | DRAFT, COUNTING, REVIEW, COMPLETED, CANCELLED |
| started_at          | INTEGER | Wajib                                         |
| completed_at        | INTEGER | Nullable                                      |
| created_by_user_id  | TEXT    | Wajib                                         |
| approved_by_user_id | TEXT    | Nullable                                      |
| notes               | TEXT    | Nullable                                      |
| created_at          | INTEGER | Wajib                                         |

### F13. `stocktake_items`

MVP Lanjutan

Detail hasil pemeriksaan fisik.

| Kolom                    | Tipe    | Ketentuan |
| ------------------------ | ------- | --------- |
| id                       | TEXT    | PK        |
| business_id              | TEXT    | Wajib     |
| stocktake_id             | TEXT    | FK        |
| inventory_item_id        | TEXT    | FK        |
| system_quantity_snapshot | INTEGER | Wajib     |
| physical_quantity        | INTEGER | Nullable  |
| difference_quantity      | INTEGER | Nullable  |
| counted_by_user_id       | TEXT    | Nullable  |
| counted_at               | INTEGER | Nullable  |
| notes                    | TEXT    | Nullable  |

Masalah teknis yang harus diperhatikan: stok dapat berubah ketika pemeriksaan fisik berlangsung. Karena itu, stock opname tidak boleh sekadar menimpa jumlah stok sistem dengan jumlah hasil hitung.

Penerapan harus memakai snapshot dan menghitung perubahan pergerakan stok setelah snapshot. Selisih final kemudian dibuat sebagai penyesuaian.

### F14. `inventory_adjustments`

MVP Lanjutan

Header penyesuaian stok.

| Kolom               | Tipe    | Ketentuan                              |
| ------------------- | ------- | -------------------------------------- |
| id                  | TEXT    | PK                                     |
| business_id         | TEXT    | Wajib                                  |
| adjustment_number   | TEXT    | Wajib                                  |
| adjustment_type     | TEXT    | CORRECTION, DAMAGE, LOSS, FOUND, OTHER |
| reason              | TEXT    | Wajib                                  |
| status              | TEXT    | DRAFT, APPROVED, REJECTED              |
| created_by_user_id  | TEXT    | Wajib                                  |
| approved_by_user_id | TEXT    | Nullable                               |
| created_at          | INTEGER | Wajib                                  |
| approved_at         | INTEGER | Nullable                               |

### F15. `inventory_adjustment_items`

MVP Lanjutan

Detail penyesuaian.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| business_id         | TEXT    | Wajib     |
| adjustment_id       | TEXT    | FK        |
| inventory_item_id   | TEXT    | FK        |
| quantity_difference | INTEGER | Wajib     |
| unit_cost_snapshot  | INTEGER | Nullable  |
| created_at          | INTEGER | Wajib     |

Penyesuaian hanya menambah atau mengurangi stok setelah disetujui sesuai kewenangan pengguna.

### F5. Batch dan kedaluwarsa stok

### F16. `inventory_stock_batches`

MVP Lanjutan

Menyimpan batch barang yang memiliki identitas dan masa berlaku tersendiri.

| Kolom              | Tipe    | Ketentuan                          |
| ------------------ | ------- | ---------------------------------- |
| id                 | TEXT    | PK                                 |
| business_id        | TEXT    | Wajib                              |
| inventory_item_id  | TEXT    | FK                                 |
| batch_number       | TEXT    | Wajib                              |
| manufactured_at    | INTEGER | Nullable                           |
| received_at        | INTEGER | Wajib                              |
| expiry_date        | INTEGER | Nullable                           |
| initial_quantity   | INTEGER | Wajib                              |
| unit_cost_snapshot | INTEGER | Nullable                           |
| status             | TEXT    | ACTIVE, EXPIRED, DEPLETED, BLOCKED |
| created_at         | INTEGER | Wajib                              |

Kombinasi barang dan nomor batch harus unik per usaha.

### F17. `inventory_batch_allocations`

MVP Lanjutan

Menghubungkan pergerakan stok dengan batch tertentu.

| Kolom                 | Tipe    | Ketentuan |
| --------------------- | ------- | --------- |
| id                    | TEXT    | PK        |
| business_id           | TEXT    | Wajib     |
| inventory_movement_id | TEXT    | FK        |
| stock_batch_id        | TEXT    | FK        |
| allocated_quantity    | INTEGER | Wajib     |
| created_at            | INTEGER | Wajib     |

Tabel ini diperlukan untuk memastikan pemakaian stok benar-benar mengurangi batch yang sesuai.

Aturan:

* Batch yang lebih dahulu kedaluwarsa diprioritaskan.

* Batch kedaluwarsa tidak boleh dipakai.

* Batch rusak atau diblokir tidak boleh digunakan.

* Total alokasi harus sama dengan jumlah pergerakan yang terkait.

* Batch tidak boleh mempunyai stok negatif.

Catatan: FEFO tidak cukup hanya dengan menyimpan tanggal kedaluwarsa. Alokasi batch harus benar-benar dicatat dan dikendalikan.

### F6. Aset dan pemeliharaan

### F18. `asset_categories`

MVP Lanjutan

| Kolom         | Tipe    | Ketentuan        |
| ------------- | ------- | ---------------- |
| id            | TEXT    | PK               |
| business_id   | TEXT    | Wajib            |
| category_code | TEXT    | Wajib            |
| category_name | TEXT    | Wajib            |
| description   | TEXT    | Nullable         |
| status        | TEXT    | ACTIVE, INACTIVE |
| created_at    | INTEGER | Wajib            |

Contoh kategori: mesin laundry, peralatan kerja, kendaraan, dan perlengkapan toko.

### F19. `business_assets`

MVP Lanjutan

Master aset usaha.

| Kolom                | Tipe    | Ketentuan                              |
| -------------------- | ------- | -------------------------------------- |
| id                   | TEXT    | PK                                     |
| business_id          | TEXT    | Wajib                                  |
| asset_category_id    | TEXT    | FK                                     |
| asset_code           | TEXT    | Wajib                                  |
| asset_name           | TEXT    | Wajib                                  |
| brand                | TEXT    | Nullable                               |
| model                | TEXT    | Nullable                               |
| serial_number        | TEXT    | Nullable                               |
| purchase_date        | INTEGER | Nullable                               |
| purchase_cost        | INTEGER | Nullable, rupiah                       |
| warranty_until       | INTEGER | Nullable                               |
| asset_status         | TEXT    | ACTIVE, DAMAGED, MAINTENANCE, DISPOSED |
| location_description | TEXT    | Nullable                               |
| created_at           | INTEGER | Wajib                                  |
| updated_at           | INTEGER | Wajib                                  |

Aset yang telah memiliki histori tidak dihapus. Perubahan status harus dicatat.

### F20. `asset_incidents`

MVP Lanjutan

Mencatat kerusakan atau kejadian pada aset.

| Kolom               | Tipe    | Ketentuan                           |
| ------------------- | ------- | ----------------------------------- |
| id                  | TEXT    | PK                                  |
| business_id         | TEXT    | Wajib                               |
| asset_id            | TEXT    | FK                                  |
| incident_type       | TEXT    | DAMAGE, FAILURE, LOST, OTHER        |
| description         | TEXT    | Wajib                               |
| severity            | TEXT    | LOW, MEDIUM, HIGH, CRITICAL         |
| status              | TEXT    | OPEN, IN_PROGRESS, RESOLVED, CLOSED |
| reported_by_user_id | TEXT    | Wajib, FK ke users                  |
| reported_at         | INTEGER | Wajib                               |

Mencatat kerusakan atau kejadian pada aset.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
asset_id TEXT FK
incident_type TEXT DAMAGE, FAILURE, LOST, OTHER
description TEXT Wajib
severity TEXT LOW, MEDIUM, HIGH, CRITICAL
status TEXT OPEN, IN_PROGRESS, RESOLVED, CLOSED
reported_by_user_id TEXT Wajib, FK ke users
reported_at INTEGER Wajib
resolved_at INTEGER Nullable
created_at INTEGER Wajib
Foto kerusakan disimpan melalui sistem attachment Kelompok G, bukan BLOB di tabel ini.
F21. asset_maintenance_schedules

F21. asset_maintenance_schedules
MVP Lanjutan
Jadwal pemeliharaan rutin aset.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
asset_id TEXT FK
schedule_name TEXT Wajib
maintenance_interval_type TEXT DAYS, WEEKS, MONTHS, USAGE_BASED
interval_value INTEGER Wajib
next_due_at INTEGER Nullable
last_completed_at INTEGER Nullable
is_enabled INTEGER 0 atau 1
created_at INTEGER Wajib
updated_at INTEGER Wajib
Untuk interval berbasis pemakaian mesin, diperlukan pencatatan meter atau counter. Fitur ini tidak perlu dipaksakan masuk MVP Inti.
F22. asset_maintenance_records
MVP Lanjutan

Mencatat kegiatan perawatan atau perbaikan aset.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
asset_id TEXT FK
schedule_id TEXT Nullable, FK
incident_id TEXT Nullable, FK
maintenance_type TEXT PREVENTIVE, CORRECTIVE, INSPECTION
description TEXT Wajib
performed_by TEXT Nullable
started_at INTEGER Nullable
completed_at INTEGER Nullable
status TEXT PLANNED, IN_PROGRESS, COMPLETED, CANCELLED
created_by_user_id TEXT Wajib, FK ke users
created_at INTEGER Wajib
F23. asset_maintenance_costs
Mencatat biaya pemeliharaan aset.

F23. asset_maintenance_costs
MVP Lanjutan
Mencatat biaya pemeliharaan aset.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
maintenance_record_id TEXT FK
expense_id TEXT Nullable, FK
cost_type TEXT PARTS, LABOR, SERVICE, OTHER
description TEXT Wajib
amount INTEGER Rupiah
created_at INTEGER Wajib
Biaya yang sudah dicatat sebagai expenses tidak boleh kembali diposting sebagai pengeluaran kedua. Relasi expense_id berfungsi menghubungkan biaya perawatan dengan pengeluaran keuangan.
8.30. Peta relasi Kelompok F

.31. Hasil audit Kelompok F
Ada beberapa hal yang harus dijaga dalam implementasi:
Stok hanya berubah melalui ledger. Jangan mengizinkan pengguna mengubah angka stok langsung.
Pembelian berbeda dari penerimaan. Barang baru masuk stok ketika benar-benar diterima.
Penerimaan parsial didukung. Satu pembelian dapat datang beberapa kali.
Stock opname tidak boleh menimpa transaksi terbaru. Gunakan snapshot dan perhitungan delta.
Batch dan FEFO harus benar-benar terhubung dengan mutasi stok. Kolom tanggal kedaluwarsa saja tidak cukup.
Biaya perawatan tidak boleh dihitung dua kali. Pengeluaran keuangan dan biaya aset harus saling terhubung.
Satuan dasar harus stabil. Mengubah kg menjadi gram atau liter menjadi ml harus menggunakan mekanisme konversi yang eksplisit.
Pemakaian stok harus atomik. Jika stok tidak mencukupi, transaksi pemakaian harus ditolak seluruhnya.
8.32. Batas implementasi — dikoreksi melalui DOC-032 berdasarkan Master Table Inventory/DOC-003
Fitur Prioritas
Kategori dan master inventaris MVP Lanjutan
Mutasi stok MVP Lanjutan
Pemakaian stok manual MVP Lanjutan
Pembelian dan pemasok MVP Lanjutan
Penerimaan barang parsial MVP Lanjutan
Stock opname dan penyesuaian MVP Lanjutan
Batch dan FEFO MVP Lanjutan
Data aset dan pemeliharaan MVP Lanjutan
Multi-gudang Roadmap
Kelompok F
Rincian konseptual kolom, relasi, dan aturan utama telah disusun. Belum menjadi SQL final atau implementasi Room.
Berikutnya: Kelompok G — Pengaturan Usaha, Nota, Pengingat, Notifikasi, Lampiran, Backup, Restore, dan Ekspor Data.

### Tahap 8 — Kamus Data Final

### Kelompok G: Pengaturan Usaha, Nota, Pengingat, Notifikasi, Lampiran, Backup, Restore, dan Ekspor Data

Kelompok G menjadi fondasi pengaturan operasional dan perlindungan data aplikasi.

Ada 25 tabel dalam inventaris Kelompok G. Rinciannya mencakup pengaturan, versi konfigurasi, dokumen transaksi, pengingat, komunikasi, lampiran, backup, pemulihan, dan ekspor.

### G1. Pengaturan usaha

### G1. `business_settings`

MVP Inti

Menyimpan konfigurasi usaha yang digunakan aplikasi.

| Kolom              | Tipe    | Ketentuan                     |
| ------------------ | ------- | ----------------------------- |
| id                 | TEXT    | PK, UUID                      |
| business_id        | TEXT    | Wajib, FK ke businesses      |
| setting_key        | TEXT    | Wajib, unik per usaha         |
| setting_value      | TEXT    | JSON atau nilai sederhana     |
| value_type         | TEXT    | STRING, NUMBER, BOOLEAN, JSON |
| updated_by_user_id | TEXT    | Nullable, FK ke users       |
| updated_at         | INTEGER | Wajib                         |

Allowlist setting aktif M1-07 hanya `business.operating_hours` (JSON), dengan default belum dikonfigurasi dan validasi terperinci pada `docs/M1_07_SETTINGS_CONTRACT_AND_ACCEPTANCE.md`. Key lain tidak boleh ditulis sampai ditetapkan oleh milestone dan keputusan tersendiri.

Nama/alamat/telepon/timezone usaha berada pada A1; timezone menggunakan `businesses.business_timezone`. Tema tampilan adalah preferensi UI lokal dan bukan G1. Format nomor dokumen berada pada G3/M1-08. Workflow produksi, template nota, kebijakan pengambilan, dan preferensi pengingat mengikuti domain/milestone pemiliknya.

Jangan memasukkan seluruh data usaha ke satu JSON besar. Data yang memiliki relasi, histori, atau aturan bisnis khusus tetap harus mempunyai tabel tersendiri.

### G2. `business_setting_versions`

MVP Inti

Mencatat versi perubahan pengaturan penting.

| Kolom                  | Tipe    | Ketentuan |
| ---------------------- | ------- | --------- |
| id                     | TEXT    | PK        |
| business_id            | TEXT    | Wajib, FK ke businesses |
| setting_key            | TEXT    | Wajib     |
| version_number         | INTEGER | Wajib     |
| setting_value_snapshot | TEXT    | Wajib     |
| effective_from         | INTEGER | Wajib     |
| changed_by_user_id     | TEXT    | Nullable, FK ke users |
| change_reason          | TEXT    | Nullable  |
| created_at             | INTEGER | Wajib     |

Constraint:

* Kombinasi usaha, kunci pengaturan, dan nomor versi harus unik.

* Versi lama tidak boleh di-UPDATE atau dihapus; G2 append-only.
* Tidak ada kolom fisik `effective_until`. Akhir masa berlaku versi dihitung dari `effective_from` versi berikutnya untuk business/key yang sama.
* Perubahan G1 current dan insert G2 versi baru wajib atomik; nilai canonical yang sama adalah no-op dan tidak membuat versi baru.
* Perubahan pengaturan tidak mengubah transaksi historis.

### G3. `document_number_sequences`

MVP Inti

Mengatur nomor otomatis dokumen usaha secara monotonik dan atomik.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL; FK businesses(id), ON DELETE RESTRICT |
| document_type | TEXT | NOT NULL; ORDER/RECEIPT/PAYMENT/EXPENSE/SETTLEMENT/REFUND/RECEIVABLE/DEPOSIT_TRANSFER/CREDIT_TRANSFER/ACCOUNT_TRANSFER/ACCOUNT_ADJUSTMENT/OWNER_FUNDING/CASH_COUNT/SUPPLIER_PAYMENT; OTHER disabled |
| period_key | TEXT | NOT NULL; NEVER='', YEARLY=YYYY, MONTHLY=YYYY-MM |
| prefix | TEXT | Nullable; ORDER NULL secara semantik berarti ORD |
| next_number | INTEGER | NOT NULL DEFAULT 1; kandidat berikutnya, awal 1; rentang 1..Long.MAX_VALUE |
| padding_length | INTEGER | NOT NULL; ORDER semantic default 6; 1–12; tanpa SQL DEFAULT |
| reset_policy | TEXT | NOT NULL; ORDER semantic default MONTHLY; NEVER/YEARLY/MONTHLY; tanpa SQL DEFAULT |
| updated_at | INTEGER | NOT NULL; UTC epoch milliseconds |

Constraint dan perilaku normatif:
- PK(id), UNIQUE(business_id,id), UNIQUE(business_id,document_type,period_key), FK tenant ke A1 RESTRICT.
- Prefix non-NULL wajib 1–10 karakter ASCII uppercase A–Z/0–9 tanpa spasi.
- period_key harus sesuai reset_policy; bulan MONTHLY 01–12.
- Long.MAX_VALUE boleh tersimpan sebagai sentinel exhausted tetapi tidak boleh dialokasikan. Allocator hanya increment jika next_number<Long.MAX_VALUE; nomor hasil = nilai setelah increment dikurangi satu. Nomor terbesar yang dapat diterbitkan adalah Long.MAX_VALUE-1.
- Konfigurasi (prefix,padding_length,reset_policy) dibekukan setelah nomor pertama committed, berlaku lintas semua period_key untuk business_id+document_type. ORDER NULL dan ORD ekuivalen. Saat alokasi pertama, trigger membandingkan konfigurasi dengan seluruh row periode lain termasuk row unused; ketidaksesuaian harus direkonsiliasi sebelum alokasi.
- next_number hanya boleh meningkat; row tidak boleh dihapus/reset; identity (id,business_id,document_type,period_key) immutable.
- Periode memakai businesses.business_timezone, bukan timezone perangkat.
- Increment dan insert dokumen sumber wajib satu transaksi Room; rollback mengembalikan sequence; committed number tidak pernah dipakai ulang; gap diperbolehkan.
- SQL DEFAULT hanya berlaku pada `next_number=1`; allocator wajib mengirim eksplisit prefix/padding/reset ORDER sehingga nilai ORDER tidak bocor menjadi default global document_type lain.
- Trigger installer yang sama wajib berjalan pada fresh DB dan migration. Migration v7→v8 hanya G3, tidak membuat H2/E11–E15.
- Detail DDL/trigger/allocator/migration/acceptance normatif: [M1-08 Document Number Sequence Contract](./M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md), DEC-127/128/135/136.

### G2. Nota dan dokumen transaksi

### G4. `receipt_templates`

MVP Inti

Menyimpan identitas dan konfigurasi template nota.

| Kolom         | Tipe    | Ketentuan                             |
| ------------- | ------- | ------------------------------------- |
| id            | TEXT    | PK                                    |
| business_id   | TEXT    | Wajib                                 |
| template_name | TEXT    | Wajib                                 |
| document_type | TEXT    | ORDER_RECEIPT, PAYMENT_RECEIPT (MVP) |
| is_default    | INTEGER | 0 atau 1                              |
| status        | TEXT    | ACTIVE, INACTIVE                      |
| created_at    | INTEGER | Wajib                                 |
| updated_at    | INTEGER | Wajib                                 |

### G5. `receipt_template_versions`

MVP Inti

Menyimpan versi konfigurasi template nota.

| Kolom              | Tipe    | Ketentuan |
| ------------------ | ------- | --------- |
| id                 | TEXT    | PK        |
| business_id        | TEXT    | Wajib     |
| template_id        | TEXT    | FK        |
| version_number     | INTEGER | Wajib     |
| template_config    | TEXT    | JSON      |
| effective_from     | INTEGER | Wajib     |
| effective_until    | INTEGER | Nullable  |
| created_by_user_id | TEXT    | Nullable  |
| created_at         | INTEGER | Wajib     |

Constraint:

* UNIQUE `(business_id,template_id,version_number)` dan `version_number` strictly consecutive per template.
* `effective_from` strictly increasing; interval versi tidak boleh overlap.
* `template_config` wajib JSON tervalidasi dengan `schema_version`; isi dan identitas versi immutable setelah dibuat.
* `effective_until` hanya boleh diisi satu kali saat versi berikutnya dibuat, dan nilainya harus sama dengan `effective_from` versi berikutnya.

Konfigurasi dapat berisi:

* Logo dan identitas usaha.

* Susunan informasi nota.

* Informasi pelanggan dan pesanan.

* Rincian harga dan pembayaran.

* Catatan khusus.

* Footer dan ketentuan usaha.

Perubahan template hanya berlaku untuk dokumen baru.

### G6. `receipt_documents`

MVP Inti

Menyimpan snapshot dokumen yang sudah diterbitkan.

| Kolom               | Tipe    | Ketentuan                             |
| ------------------- | ------- | ------------------------------------- |
| id                  | TEXT    | PK                                    |
| business_id         | TEXT    | Wajib                                 |
| document_number     | TEXT    | Wajib                                 |
| document_type       | TEXT    | ORDER_RECEIPT, PAYMENT_RECEIPT (MVP) |
| template_version_id | TEXT    | FK                                    |
| order_id            | TEXT    | Nullable, FK                          |
| payment_id          | TEXT    | Nullable, FK                          |
| document_snapshot   | TEXT    | Wajib                                 |
| file_attachment_id  | TEXT    | Nullable, FK                          |
| issued_at           | INTEGER | Wajib                                 |
| created_by_user_id  | TEXT    | Nullable, FK ke users                 |

Aturan:

* MVP hanya ORDER_RECEIPT dan PAYMENT_RECEIPT; OTHER dilarang.
* ORDER_RECEIPT wajib order_id dan payment_id NULL. PAYMENT_RECEIPT wajib payment_id dan order_id NULL; payment harus CONFIRMED.
* Template version G5 harus berasal dari G4 dengan document_type yang sama dan interval effective_at yang mencakup issued_at.
* Snapshot wajib berisi schema_version dan salinan final isi dokumen; bukan render ulang dari data/template mutable.
* Tepat satu sumber transaksi harus terisi sesuai jenis dokumen.

* Isi nota lama tidak boleh berubah ketika template diperbarui.

* Dokumen dapat dibuat ulang dari snapshot, bukan dari konfigurasi terbaru.

* File PDF dapat disimpan sebagai lampiran jika memang diperlukan.

### G3. Pengingat dan notifikasi

### G7. `reminder_rules`

MVP Inti

Menyimpan aturan pengingat operasional.

| Kolom                   | Tipe    | Ketentuan                                      |
| ----------------------- | ------- | ---------------------------------------------- |
| id                      | TEXT    | PK                                             |
| business_id             | TEXT    | Wajib                                          |
| rule_code               | TEXT    | Wajib                                          |
| rule_name               | TEXT    | Wajib                                          |
| target_type             | TEXT    | ORDER, PAYMENT, PICKUP, DELIVERY, OTHER        |
| trigger_type            | TEXT    | BEFORE_DUE, AFTER_DUE, STATUS_BASED, SCHEDULED |
| delay_minutes           | INTEGER | Default 0                                      |
| repeat_interval_minutes | INTEGER | Nullable                                       |
| maximum_repeats         | INTEGER | Nullable                                       |
| is_enabled              | INTEGER | 0 atau 1                                       |
| created_at              | INTEGER | Wajib                                          |
| updated_at              | INTEGER | Wajib                                          |

Contoh aturan:

* Pesanan melewati estimasi selesai.

* Pesanan selesai tetapi belum diambil.

* Pembayaran masih tertunda.

* Jadwal pengambilan atau pengantaran.

Pemilik dapat mengatur frekuensi agar pengingat tidak berlebihan.

### G8. `reminder_instances`

MVP Inti

Mencatat kejadian pengingat yang dihasilkan dari aturan.

| Kolom              | Tipe    | Ketentuan                                       |
| ------------------ | ------- | ----------------------------------------------- |
| id                 | TEXT    | PK                                              |
| business_id        | TEXT    | Wajib                                           |
| reminder_rule_id   | TEXT    | FK                                              |
| target_order_id    | TEXT    | Nullable, FK                                    |
| target_payment_id  | TEXT    | Nullable, FK                                    |
| target_entity_type | TEXT    | Nullable                                        |
| target_entity_id   | TEXT    | Nullable                                        |
| scheduled_at       | INTEGER | Wajib                                           |
| status             | TEXT    | PENDING, SHOWN, DISMISSED, COMPLETED, CANCELLED |
| repeat_number      | INTEGER | Default 0                                       |
| created_at         | INTEGER | Wajib                                           |

Catatan desain:

* Referensi target yang penting harus menggunakan FK eksplisit.

* `target_entity_type/entity_id` hanya boleh dipakai untuk navigasi terhadap objek yang tidak membutuhkan integritas FK.

* Pengingat untuk pesanan yang sudah diambil harus dihentikan.

* Pengingat yang sudah diselesaikan tidak boleh dibuat ulang akibat sinkronisasi berulang.

### G9. `reminder_delivery_attempts`

MVP Inti

Mencatat percobaan penyampaian pengingat.

| Kolom                | Tipe    | Ketentuan                        |
| -------------------- | ------- | -------------------------------- |
| id                   | TEXT    | PK                               |
| business_id          | TEXT    | Wajib                            |
| reminder_instance_id | TEXT    | FK                               |
| delivery_channel     | TEXT    | IN_APP, WHATSAPP_INTENT, OTHER   |
| attempt_status       | TEXT    | SUCCESS, FAILED, OPENED, UNKNOWN |
| attempted_at         | INTEGER | Wajib                            |
| error_code           | TEXT    | Nullable                         |
| error_message        | TEXT    | Nullable                         |

Membuka WhatsApp tidak berarti pesan berhasil dikirim.

### G10. `notifications`

MVP Inti

Menyimpan notifikasi di dalam aplikasi.

| Kolom             | Tipe    | Ketentuan                               |
| ----------------- | ------- | --------------------------------------- |
| id                | TEXT    | PK                                      |
| business_id       | TEXT    | Wajib                                   |
| user_id           | TEXT    | Nullable, FK                            |
| notification_type | TEXT    | ORDER, PAYMENT, REMINDER, SYSTEM, OTHER |
| title             | TEXT    | Wajib                                   |
| message           | TEXT    | Wajib                                   |
| reference_type    | TEXT    | Nullable                                |
| reference_id      | TEXT    | Nullable                                |
| priority          | TEXT    | LOW, NORMAL, HIGH, CRITICAL             |
| is_read           | INTEGER | 0 atau 1                                |
| created_at        | INTEGER | Wajib                                   |
| read_at           | INTEGER | Nullable                                |

Notifikasi dapat ditujukan kepada satu pengguna atau seluruh pengguna sesuai hak akses.

### G11. `notification_delivery_logs`

MVP Inti

Mencatat penyampaian notifikasi melalui kanal tertentu.

| Kolom           | Tipe    | Ketentuan                           |
| --------------- | ------- | ----------------------------------- |
| id              | TEXT    | PK                                  |
| business_id     | TEXT    | Wajib                               |
| notification_id | TEXT    | FK                                  |
| channel         | TEXT    | IN_APP, ANDROID_LOCAL, OTHER        |
| delivery_status | TEXT    | PENDING, DELIVERED, FAILED, UNKNOWN |
| attempted_at    | INTEGER | Nullable                            |
| delivered_at    | INTEGER | Nullable                            |
| error_code      | TEXT    | Nullable                            |

Jangan menyamakan notifikasi yang dibuat dengan notifikasi yang benar-benar diterima sistem operasi.

### G4. Template pesan dan komunikasi

### G12. `message_templates`

MVP Inti

Template pesan untuk WhatsApp atau kanal komunikasi lain.

| Kolom            | Tipe    | Ketentuan                |
| ---------------- | ------- | ------------------------ |
| id               | TEXT    | PK                       |
| business_id      | TEXT    | Wajib                    |
| template_code    | TEXT    | Wajib                    |
| template_name    | TEXT    | Wajib                    |
| message_category | TEXT    | OPERATIONAL, PROMOTIONAL |
| message_content  | TEXT    | Wajib                    |
| status           | TEXT    | ACTIVE, INACTIVE         |
| created_at       | INTEGER | Wajib                    |
| updated_at       | INTEGER | Wajib                    |

Template operasional dan promosi harus dipisahkan. Pesan promosi hanya boleh ditujukan kepada pelanggan yang memiliki persetujuan pemasaran yang berlaku.

### G13. `communication_logs`

MVP Inti

Mencatat riwayat komunikasi dengan pelanggan.

| Kolom                      | Tipe    | Ketentuan                                   |
| -------------------------- | ------- | ------------------------------------------- |
| id                         | TEXT    | PK                                          |
| business_id                | TEXT    | Wajib                                       |
| customer_id                | TEXT    | Nullable, FK                                |
| message_template_id        | TEXT    | Nullable, FK                                |
| promotion_communication_id | TEXT    | Nullable, FK                                |
| channel                    | TEXT    | WHATSAPP, SMS, OTHER                        |
| message_category           | TEXT    | OPERATIONAL, PROMOTIONAL                    |
| message_snapshot           | TEXT    | Wajib                                       |
| status                     | TEXT    | PREPARED, OPENED, CONFIRMED_SENT, CANCELLED |
| prepared_by_user_id        | TEXT    | Nullable                                    |
| prepared_at                | INTEGER | Wajib                                       |
| opened_at                  | INTEGER | Nullable                                    |
| confirmed_sent_at          | INTEGER | Nullable                                    |

Pesan yang dibuka tetapi belum dikonfirmasi terkirim tidak boleh dihitung sebagai pesan terkirim dalam laporan.

### G5. Lampiran dan dokumen pendukung

### G14. `attachments`

MVP Inti

Menyimpan metadata file, bukan isi file.

| Kolom              | Tipe    | Ketentuan                             |
| ------------------ | ------- | ------------------------------------- |
| id                 | TEXT    | PK                                    |
| business_id        | TEXT    | Wajib                                 |
| file_name          | TEXT    | Wajib                                 |
| mime_type          | TEXT    | Wajib                                 |
| file_size_bytes    | INTEGER | Wajib                                 |
| storage_path       | TEXT    | Wajib                                 |
| checksum_sha256    | TEXT    | Wajib                                 |
| attachment_type    | TEXT    | PHOTO, PAYMENT_PROOF, DOCUMENT, OTHER |
| status             | TEXT    | ACTIVE, MISSING, DELETED              |
| created_by_user_id | TEXT    | Nullable                              |
| created_at         | INTEGER | Wajib                                 |

File disimpan di penyimpanan perangkat. Database hanya menyimpan referensi dan metadata.

### G15. `order_attachments`

MVP Inti

| Kolom              | Tipe    | Ketentuan        |
| ------------------ | ------- | ---------------- |
| id                 | TEXT    | PK               |
| business_id        | TEXT    | Wajib            |
| order_id           | TEXT    | FK               |
| attachment_id      | TEXT    | FK               |
| attachment_purpose | TEXT    | CONDITION, OTHER |
| created_at         | INTEGER | Wajib            |

### G16. `incident_attachments`

MVP Inti

| Kolom         | Tipe    | Ketentuan |
| ------------- | ------- | --------- |
| id            | TEXT    | PK        |
| business_id   | TEXT    | Wajib     |
| incident_id   | TEXT    | FK        |
| attachment_id | TEXT    | FK        |
| created_at    | INTEGER | Wajib     |

### G17. `payment_attachments`

MVP Inti

| Kolom              | Tipe    | Ketentuan    |
| ------------------ | ------- | ------------ |
| id                 | TEXT    | PK           |
| business_id        | TEXT    | Wajib        |
| payment_id         | TEXT    | FK           |
| attachment_id      | TEXT    | FK           |
| attachment_purpose | TEXT    | PROOF, OTHER |
| created_at         | INTEGER | Wajib        |

### G18. `asset_attachments`

MVP Lanjutan

| Kolom         | Tipe    | Ketentuan |
| ------------- | ------- | --------- |
| id            | TEXT    | PK        |
| business_id   | TEXT    | Wajib     |
| asset_id      | TEXT    | FK        |
| attachment_id | TEXT    | FK        |
| created_at    | INTEGER | Wajib     |

### G19. `maintenance_attachments`

MVP Lanjutan

| Kolom                 | Tipe    | Ketentuan |
| --------------------- | ------- | --------- |
| id                    | TEXT    | PK        |
| business_id           | TEXT    | Wajib     |
| maintenance_record_id | TEXT    | FK        |
| attachment_id         | TEXT    | FK        |
| created_at            | INTEGER | Wajib     |

### G20. `attachment_revisions`

MVP Inti

Mencatat perubahan atau penggantian file lampiran.

| Kolom              | Tipe    | Ketentuan                |
| ------------------ | ------- | ------------------------ |
| id                 | TEXT    | PK                       |
| business_id        | TEXT    | Wajib                    |
| attachment_id      | TEXT    | FK                       |
| previous_checksum  | TEXT    | Nullable                 |
| new_checksum       | TEXT    | Nullable                 |
| revision_action    | TEXT    | REPLACE, DELETE, RESTORE |
| reason             | TEXT    | Wajib                    |
| changed_by_user_id | TEXT    | Wajib                    |
| created_at         | INTEGER | Wajib                    |

File bukti transaksi atau kondisi barang tidak boleh diganti tanpa jejak perubahan.

### G6. Backup dan pemulihan data

### G21. `backup_jobs`

MVP Inti

Mencatat proses backup.

| Kolom              | Tipe    | Ketentuan                          |
| ------------------ | ------- | ---------------------------------- |
| id                 | TEXT    | PK                                 |
| business_id        | TEXT    | Wajib                              |
| backup_type        | TEXT    | MANUAL, AUTOMATIC                  |
| backup_scope       | TEXT    | FULL, SELECTIVE                    |
| status             | TEXT    | QUEUED, RUNNING, COMPLETED, FAILED |
| started_at         | INTEGER | Nullable                           |
| completed_at       | INTEGER | Nullable                           |
| total_size_bytes   | INTEGER | Nullable                           |
| manifest_checksum  | TEXT    | Nullable                           |
| error_code         | TEXT    | Nullable                           |
| created_by_user_id | TEXT    | Nullable                           |
| created_at         | INTEGER | Wajib                              |

Backup harus mencakup database, file lampiran, manifest, dan antrean operasi yang perlu dipertahankan.


G22. backup_files
MVP Inti
Daftar file dalam satu paket backup.
Kolom Tipe Ketentuan


Daftar file dalam satu paket backup.
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
backup_job_id TEXT FK
file_category TEXT DATABASE, ATTACHMENT, MANIFEST, SYNC_QUEUE
file_path TEXT Wajib
file_size_bytes INTEGER Wajib
checksum_sha256 TEXT Wajib
encryption_version TEXT Wajib
created_at INTEGER Wajib
Manifest harus memuat daftar file, checksum, versi format backup, identitas usaha, dan informasi kompatibilitas.
G23. restore_jobs
MVP Inti
Mencatat pemulihan backup.
Kolom Tipe Ketentuan
id TEXT PK

Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
backup_job_id TEXT Nullable, FK
source_manifest_checksum TEXT Wajib
status TEXT PREFLIGHT, VALIDATED, CONFIRMED, RUNNING, COMPLETED, FAILED, ROLLED_BACK
validation_result TEXT Nullable
started_at INTEGER Nullable
completed_at INTEGER Nullable
initiated_by_user_id TEXT Wajib
created_at INTEGER Wajib
Pemulihan wajib melewati tahapan:
Validasi identitas usaha dan versi backup.
Verifikasi checksum dan kelengkapan file.
Verifikasi password pengguna dan autentisitas arsip.
Konfirmasi pengguna.
Pemulihan ke lingkungan sementara.
Pemeriksaan integritas.
Penggantian database aktif secara aman.

G7. Ekspor data
G24. export_jobs
MVP Inti
Mencatat permintaan ekspor.
Tipe Ketentuan
TEXT PK
business_id TEXT Wajib
export_type TEXT CUSTOMERS, ORDERS, PAYMENTS, INVENTORY, REPORT, FULL_DATA
file_format TEXT CSV, XLSX, PDF
filter_snapshot TEXT JSON
TEXT QUEUED, RUNNING, COMPLETED, FAILED
requested_by_user_id TEXT Wajib
started_at INTEGER Nullable
completed_at INTEGER Nullable
created_at INTEGER Wajib
G25. data_export_files

MVP Inti
Kolom Tipe Ketentuan
id TEXT PK
business_id TEXT Wajib
export_job_id TEXT FK
file_name TEXT Wajib
file_path TEXT Wajib
file_size_bytes INTEGER Wajib
checksum_sha256 TEXT Wajib
created_at INTEGER Wajib
expires_at INTEGER Nullable
Hak ekspor data tetap berlaku meskipun langganan berakhir. File hasil ekspor tidak boleh menjadi satu-satunya salinan data usaha.
8.33. Peta relasi Kelompok G

Snapshot nota: transaksi lama harus mempertahankan isi nota ketika template berubah.
File terpisah dari database: SQLite hanya menyimpan metadata dan referensi file.
Relasi lampiran eksplisit: jangan mengandalkan entity_type/entity_id sebagai satu-satunya penghubung file penting.
Backup harus utuh: database tanpa file lampiran bukan backup lengkap.
Restore harus aman: backup yang rusak tidak boleh menimpa database aktif.
Ekspor tidak tergantung langganan: pelanggan tetap memiliki hak atas data usahanya.
WhatsApp manual: aplikasi menyiapkan pesan, pengguna mengirimnya sendiri.
Riwayat pengaturan: perubahan konfigurasi tidak boleh mengubah transaksi yang sudah terjadi.
Koreksi arsitektur penting
Ada satu hal yang tidak boleh kita abaikan: storage_path pada lampiran dan file_path pada backup tidak boleh dianggap sebagai jalur file permanen yang selalu valid. Android dapat membatasi akses penyimpanan, pengguna dapat memindahkan file, dan izin SAF dapat dicabut.

Ada satu hal yang tidak boleh kita abaikan: storage_path pada lampiran dan file_path pada backup tidak boleh dianggap sebagai jalur file permanen yang selalu valid. Android dapat membatasi akses penyimpanan, pengguna dapat memindahkan file, dan izin SAF dapat dicabut.
Karena itu:
Simpan referensi URI atau lokasi penyimpanan yang dikelola aplikasi secara konsisten.
Periksa keberadaan file sebelum menampilkan atau mengekspornya.
Backup harus mengemas file yang benar-benar tersedia.
Jika file hilang, tampilkan status MISSING, bukan membuat file kosong seolah-olah berhasil.
8.35. Prioritas implementasi
Fitur Prioritas
Pengaturan usaha dan versi konfigurasi MVP Inti
Nomor dokumen otomatis MVP Inti
Template dan snapshot nota MVP Inti
Pengingat dan notifikasi lokal MVP Inti
Template dan log komunikasi MVP Inti
Foto pesanan, insiden, bukti pembayaran MVP Inti

Fitur Prioritas
Pengaturan usaha dan versi konfigurasi MVP Inti
Nomor dokumen otomatis MVP Inti
Template dan snapshot nota MVP Inti
Pengingat dan notifikasi lokal MVP Inti
Template dan log komunikasi MVP Inti
Foto pesanan, insiden, bukti pembayaran MVP Inti
Backup terenkripsi dan restore MVP Inti
Ekspor CSV, Excel, PDF MVP Inti
Lampiran aset dan perawatan MVP Lanjutan
Pengumuman pusat dan riwayat update aplikasi MVP Lanjutan
Kelompok G
Kamus data konseptual sudah diperinci. Belum menjadi implementasi Room atau SQL final.
Berikutnya: Kelompok H — Registrasi Pusat, Paket Langganan, Lisensi, Admin, Persetujuan, dan Sinkronisasi Offline–Online. Setelah Kelompok H, kita akan melakukan rekonsiliasi jumlah tabel dan audit akhir seluruh kamus data sebelum membekukan ERD fisik.

Ya. Tabel MVP Lanjutan tetap kita masukkan ke rancangan ERD sekarang, tetapi bukan berarti seluruh fiturnya langsung dibuat dalam aplikasi.

Kita perlu membedakan tiga hal:

* ERD induk: mencakup tabel MVP Inti, MVP Lanjutan, dan kebutuhan roadmap yang memang sudah disepakati.

* Implementasi MVP Inti: hanya membuat tabel dan fitur yang diperlukan untuk rilis pertama.

* Implementasi bertahap berikutnya: tabel MVP Lanjutan dibuat ketika milestone fiturnya dimulai.

Ada alasan teknis mengapa tabel lanjutan perlu dirancang dari sekarang: kita bisa memeriksa relasi dan mencegah desain MVP Inti menghambat pengembangan berikutnya.

Namun, saya tidak akan menyarankan membuat seluruh 178 identitas fisik sekaligus di database aplikasi. Itu justru menambah beban migrasi, pengujian, dan pemeliharaan tanpa manfaat langsung.

Jadi, kita bekukan desain ERD induk secara menyeluruh, tetapi implementasi database dilakukan bertahap sesuai prioritas.

### Tahap 8 — Kamus Data Final

### Kelompok H: Registrasi Pusat, Paket, Lisensi, Admin, Persetujuan, dan Sinkronisasi

Kelompok H menghubungkan aplikasi Android yang bekerja offline dengan layanan pusat yang bekerja online.

Pemisahan ini penting: database lokal tetap dapat menjalankan operasional usaha, sedangkan server menjadi sumber kebenaran untuk identitas pusat, lisensi, paket, hak fitur, dan persetujuan yang membutuhkan otorisasi pusat.

Kelompok H memiliki:

* 8 tabel lokal (H-L01–H-L08)

* 30 tabel server (H7–H36)

* Total 38 identitas fisik

Tidak semua tabel ini harus dibuat pada rilis pertama. Tabel yang diperlukan untuk registrasi, lisensi dasar, dan antrean sinkronisasi diprioritaskan.

### H1. Database lokal Android

### H1. `business_registration_requests`

MVP Lanjutan

Antrean permintaan registrasi usaha ketika perangkat offline.

| Kolom                   | Tipe    | Ketentuan                                     |
| ----------------------- | ------- | --------------------------------------------- |
| id                      | TEXT    | PK                                            |
| business_id             | TEXT    | FK ke businesses                              |
| request_idempotency_key | TEXT    | Wajib, unik                                   |
| business_name_snapshot  | TEXT    | Wajib                                         |
| owner_name_snapshot     | TEXT    | Wajib                                         |
| phone_snapshot          | TEXT    | Wajib                                         |
| address_snapshot        | TEXT    | Nullable                                      |
| service_types_snapshot  | TEXT    | JSON                                          |
| request_status          | TEXT    | QUEUED, SUBMITTED, APPROVED, REJECTED, FAILED |
| central_business_id     | TEXT    | Nullable                                      |
| submitted_at            | INTEGER | Nullable                                      |
| resolved_at             | INTEGER | Nullable                                      |
| error_code              | TEXT    | Nullable                                      |
| created_at              | INTEGER | Wajib                                         |

Aturan:

* Registrasi offline boleh disimpan sebagai permintaan lokal.

* Hak lisensi pusat belum aktif sebelum validasi berhasil.

* Pengiriman ulang menggunakan idempotency key yang sama.

* Penolakan registrasi tidak boleh menghapus data lokal.

### H2. `license_cache`

**MVP Inti terbatas — prerequisite entitlement pembuatan order M3 (DEC-132).** Bukan implementasi penuh registrasi, subscription, atau admin pusat.

Menyimpan snapshot lisensi dan entitlement yang ditandatangani server. Server H24/H17 tetap authoritative; H2 hanya cache lokal terverifikasi dan tidak memiliki FK lintas database.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | NOT NULL; FK A1 businesses(id); tenant scope |
| central_license_id | TEXT | NOT NULL; opaque server ID, bukan FK |
| license_status | TEXT | NOT NULL; ACTIVE/EXPIRED/SUSPENDED/REVOKED |
| package_code | TEXT | Nullable snapshot |
| feature_entitlements_snapshot | TEXT | NOT NULL JSON schema v1; wajib memuat order_create.enabled dan order_create.mode (UNLIMITED/PARTNER_CREDIT) |
| license_version | INTEGER | NOT NULL; >0; monotonik, versi cache tidak boleh mundur |
| issued_at | INTEGER | NOT NULL; UTC epoch milliseconds |
| valid_until | INTEGER | Nullable; UTC epoch milliseconds |
| last_validated_at | INTEGER | NOT NULL untuk entitlement order; UTC epoch milliseconds |
| signature_payload | TEXT | NOT NULL; Base64 DER ECDSA signature atas canonical versioned claims |
| signature_algorithm | TEXT | NOT NULL; ECDSA_P256_SHA256 pada MVP |
| signing_key_id | TEXT | NOT NULL; menunjuk pinned public key yang disediakan aplikasi |
| created_at | INTEGER | NOT NULL; UTC epoch milliseconds |
| updated_at | INTEGER | NOT NULL; UTC epoch milliseconds |

Aturan:
- Signature diverifikasi sebelum cache dipakai; business, license ID/version, entitlement payload, dan key ID harus cocok. Key rotation memerlukan app release dengan overlap key; dynamic keyset/server deployment di luar scope M3.
- Untuk order create, license_status harus ACTIVE; order_create.enabled=true; mode harus tepat UNLIMITED atau PARTNER_CREDIT. Hilang/unknown/disabled menolak order.
- Offline validity berakhir pada batas lebih awal dari valid_until (bila ada) dan last_validated_at + 30 hari. last_validated_at yang tidak ada atau batas terlewati menolak order baru.
- Cache tidak boleh menambah hak fitur; H24/H17 server tetap sumber kebenaran. Tidak ada FK ke server.
- Jika lisensi tidak valid/kedaluwarsa, histori dan data usaha tidak dihapus; backup/export tetap dapat diakses.
- H2 migration Room v8→v9 bersama E11–E15 sebagai slice entitlement minimum M3; DDL server tidak termasuk.

### H3. `central_approval_request_queue`

MVP Lanjutan

Antrean permintaan persetujuan yang membutuhkan otorisasi pusat.

| Kolom                   | Tipe    | Ketentuan                                     |
| ----------------------- | ------- | --------------------------------------------- |
| id                      | TEXT    | PK                                            |
| business_id             | TEXT    | Wajib, FK ke businesses                          |
| request_idempotency_key | TEXT    | Wajib, unik                                   |
| request_type            | TEXT    | CREDIT_RESTORE, CREDIT_ADJUSTMENT, OTHER      |
| target_entity_id        | TEXT    | Wajib                                         |
| request_payload         | TEXT    | JSON                                          |
| reason                  | TEXT    | Wajib                                         |
| requested_by_user_id    | TEXT    | Wajib, FK ke users                          |
| request_status          | TEXT    | QUEUED, SUBMITTED, APPROVED, REJECTED, FAILED |
| central_request_id      | TEXT    | Nullable                                      |
| decision_snapshot       | TEXT    | Nullable                                      |
| created_at              | INTEGER | Wajib                                         |
| submitted_at            | INTEGER | Nullable                                      |
| resolved_at             | INTEGER | Nullable                                      |

Aturan:

* Permintaan tidak langsung mengubah saldo kredit atau poin.

* Keputusan pusat harus dapat diverifikasi.

* Persetujuan yang diterima tidak boleh diterapkan dua kali.

* Permintaan offline tetap tersimpan sampai dapat dikirim atau diselesaikan.

### H4. `sync_operations`

MVP Lanjutan

Antrean operasi lokal yang harus dikirim ke server.

| Kolom            | Tipe    | Ketentuan                                     |
| ---------------- | ------- | --------------------------------------------- |
| id               | TEXT    | PK                                            |
| business_id      | TEXT    | Wajib, FK ke businesses                          |
| operation_type   | TEXT    | Wajib                                         |
| entity_type      | TEXT    | Wajib                                         |
| entity_id        | TEXT    | Wajib                                         |
| idempotency_key  | TEXT    | Wajib                                         |
| payload          | TEXT    | JSON                                          |
| payload_hash     | TEXT    | Wajib                                         |
| operation_status | TEXT    | PENDING, PROCESSING, SYNCED, FAILED, CONFLICT |
| retry_count      | INTEGER | Default 0                                     |
| last_error_code  | TEXT    | Nullable                                      |
| created_at       | INTEGER | Wajib                                         |
| last_attempt_at  | INTEGER | Nullable                                      |
| synced_at        | INTEGER | Nullable                                      |

Aturan:

* Setiap operasi penting memiliki identitas unik.

* Pengiriman ulang tidak boleh membuat transaksi ganda.

* Payload hash mencegah penggunaan ulang idempotency key dengan isi berbeda.

* Operasi yang gagal tidak boleh diam-diam dihapus.

### H5. `sync_cursors`

MVP Lanjutan

Menyimpan posisi sinkronisasi terakhir.

| Kolom                   | Tipe    | Ketentuan |
| ----------------------- | ------- | --------- |
| id                      | TEXT    | PK        |
| business_id             | TEXT    | Wajib, FK ke businesses |
| sync_stream             | TEXT    | Wajib     |
| last_server_cursor      | TEXT    | Nullable  |
| last_successful_sync_at | INTEGER | Nullable  |
| updated_at              | INTEGER | Wajib     |

UNIQUE: `(business_id, sync_stream)`.

Cursor harus diperbarui hanya setelah data yang terkait berhasil diproses.

### H6. `sync_conflicts`

MVP Lanjutan

Menyimpan konflik sinkronisasi yang memerlukan penyelesaian.

| Kolom              | Tipe    | Ketentuan                                |
| ------------------ | ------- | ---------------------------------------- |
| id                 | TEXT    | PK                                       |
| business_id        | TEXT    | Wajib, FK ke businesses             |
| operation_id       | TEXT    | FK ke sync_operations                    |
| entity_type        | TEXT    | Wajib                                    |
| entity_id          | TEXT    | Wajib                                    |
| local_payload      | TEXT    | JSON                                     |
| server_payload     | TEXT    | JSON                                     |
| conflict_type      | TEXT    | VERSION, DUPLICATE, INVALID_STATE, OTHER |
| resolution_status  | TEXT    | OPEN, RESOLVED, REJECTED                 |
| resolution_payload | TEXT    | Nullable                                 |
| resolved_by        | TEXT    | Nullable                                 |
| resolved_at        | INTEGER | Nullable                                 |
| created_at         | INTEGER | Wajib                                    |

Tidak boleh menggunakan strategi last-write-wins untuk transaksi keuangan, kredit, poin, dan data historis penting.

### H-L07. `central_announcement_cache`

MVP Lanjutan

**Database:** LOCAL — Domain H.

**Status:** SPECIFICATION-RESOLVED / PARTIAL TECHNICAL — definisi konseptual dan rancangan kolom disepakati; DDL, tipe fisik final, indeks, dan kebijakan retensi operasional belum diuji.

**Primary key:** `id TEXT NOT NULL PRIMARY KEY`, UUIDv4.

| Kolom | Tipe rancangan | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4, NOT NULL |
| announcement_id | TEXT | NOT NULL; ID pengumuman authoritative di server |
| announcement_version | INTEGER | NOT NULL; versi konten pengumuman |
| content_snapshot_json | TEXT | NOT NULL; snapshot konten untuk akses offline |
| category | TEXT | NOT NULL |
| is_mandatory | INTEGER | NOT NULL; boolean 0/1 |
| valid_from | INTEGER | NOT NULL; UTC Unix milliseconds |
| expires_at | INTEGER | NULL; batas berlaku jika ditetapkan server |
| target_snapshot_json | TEXT | NOT NULL; snapshot target audiens |
| content_signature | TEXT | NOT NULL; signature yang diverifikasi sesuai kontrak server |
| server_updated_at | INTEGER | NOT NULL; waktu versi authoritative diperbarui |
| cached_at | INTEGER | NOT NULL; waktu cache lokal diperbarui |
| withdrawn_at | INTEGER | NULL; penanda penarikan tanpa menghapus histori |

Constraint dan aturan:
- UNIQUE (`announcement_id`, `announcement_version`).
- Cache hanya salinan baca; server tetap authoritative untuk konten, versi, dan status publikasi.
- Penarikan dicatat melalui `withdrawn_at`; jangan menghapus snapshot yang masih diperlukan untuk menjelaskan acknowledgement historis.
- Konten yang kedaluwarsa/ditarik tidak ditampilkan sebagai pengumuman aktif. Kebijakan retensi/purge fisik harus mempertahankan referensi yang dibutuhkan antrean ACK dan audit.
- Signature wajib diverifikasi sebelum snapshot dipercaya; format/algoritme signature mengikuti kontrak server dan belum dibekukan di dokumen ini.

### H-L08. `announcement_acknowledgement_queue`

MVP Lanjutan

**Database:** LOCAL — Domain H.

**Status:** SPECIFICATION-RESOLVED / PARTIAL TECHNICAL — definisi konseptual, kolom rancangan, unique key, dan pembagian tanggung jawab retry disepakati; DDL dan kontrak API belum diuji.

**Primary key:** `id TEXT NOT NULL PRIMARY KEY`, UUIDv4.

| Kolom | Tipe rancangan | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUIDv4, NOT NULL |
| announcement_id | TEXT | NOT NULL; ID pengumuman server |
| announcement_version | INTEGER | NOT NULL; versi yang dibaca |
| user_id | TEXT | NOT NULL, FK lokal ke A2 `users`; bukan FK lintas database ke identitas pengguna pusat |
| idempotency_key | TEXT | NOT NULL; UUID/token stabil untuk satu ACK |
| sync_operation_id | TEXT | NULL, FK lokal ke H4 `sync_operations`; mengaitkan ACK dengan operasi sinkronisasi |
| read_at | INTEGER | NOT NULL; waktu pengguna membaca |
| sent_at | INTEGER | NULL; waktu pengiriman terakhir yang dicatat |
| acknowledged_at | INTEGER | NULL; hanya diisi setelah konfirmasi server |
| ack_status | TEXT | NOT NULL; PENDING, SENT, ACKNOWLEDGED, FAILED |
| created_at | INTEGER | NOT NULL; UTC Unix milliseconds |

Constraint dan aturan:
- UNIQUE (`announcement_id`, `announcement_version`, `user_id`).
- UNIQUE (`idempotency_key`).
- ACK resmi hanya setelah server mengonfirmasi; `acknowledged_at` tidak boleh diisi hanya karena request berhasil dikirim.
- Retry/backoff, jumlah percobaan, dan detail error dikelola oleh H-L04 `sync_operations`; jangan membuat retry engine kedua pada tabel ini.
- `user_id` adalah ID lokal; pemetaan ke identitas user/device pusat dilakukan oleh lapisan sinkronisasi terautentikasi, bukan FK lintas database.
- Retensi: pertahankan bukti ACK sampai sinkronisasi server terkonfirmasi dan kebijakan retensi audit terpenuhi; penghapusan lokal tidak boleh mengubah bukti authoritative server.
- Untuk ACK yang belum terkonfirmasi, data antrean tidak boleh dihapus saat offline, logout, atau aplikasi ditutup.


### H2. Database server pusat

Bagian ini adalah rancangan tabel server. Tabel-tabel berikut tidak menjadi tabel Room di Android.

### H2.1 Identitas pusat dan registrasi

### H7. `central_businesses`

MVP Lanjutan

Identitas usaha resmi di server.

| Kolom         | Tipe    | Ketentuan                 |
| ------------- | ------- | ------------------------- |
| id            | TEXT    | PK                        |
| business_code | TEXT    | Wajib, unik               |
| business_name | TEXT    | Wajib                     |
| owner_name    | TEXT    | Wajib                     |
| owner_phone   | TEXT    | Wajib                     |
| address       | TEXT    | Nullable                  |
| status        | TEXT    | ACTIVE, SUSPENDED, CLOSED |
| verified_at   | INTEGER | Nullable                  |
| created_at    | INTEGER | Wajib                     |
| updated_at    | INTEGER | Wajib                     |

### H8. `business_registrations`

MVP Lanjutan

Riwayat proses registrasi.

| Kolom                   | Tipe    | Ketentuan                   |
| ----------------------- | ------- | --------------------------- |
| id                      | TEXT    | PK                          |
| central_business_id     | TEXT    | FK                          |
| registration_number     | TEXT    | Unik                        |
| request_idempotency_key | TEXT    | Unik                        |
| registration_status     | TEXT    | PENDING, APPROVED, REJECTED |
| submitted_at            | INTEGER | Wajib                       |
| reviewed_by_admin_id    | TEXT    | Nullable, FK ke central_admin_users         |
| reviewed_at             | INTEGER | Nullable                    |
| rejection_reason        | TEXT    | Nullable                    |
| created_at              | INTEGER | Wajib                       |

### H9. `business_registration_services`

MVP Lanjutan

Jenis layanan laundry yang didaftarkan.

| Kolom                 | Tipe    | Ketentuan |
| --------------------- | ------- | --------- |
| id                    | TEXT    | PK        |
| registration_id       | TEXT    | FK        |
| service_type_code     | TEXT    | Wajib     |
| service_name_snapshot | TEXT    | Wajib     |
| created_at            | INTEGER | Wajib     |

Satu registrasi dapat memiliki beberapa jenis layanan.

### H2.2 Paket dan hak fitur

### H10. `subscription_packages`

MVP Lanjutan

| Kolom          | Tipe    | Ketentuan              |
| -------------- | ------- | ---------------------- |
| id             | TEXT    | PK                     |
| package_code   | TEXT    | Unik                   |
| package_name   | TEXT    | Wajib                  |
| description    | TEXT    | Nullable               |
| price_amount   | INTEGER | Rupiah                 |
| billing_period | TEXT    | MONTHLY, YEARLY, OTHER |
| status         | TEXT    | ACTIVE, INACTIVE       |
| created_at     | INTEGER | Wajib                  |
| updated_at     | INTEGER | Wajib                  |

### H11. `package_features`

MVP Lanjutan

| Kolom        | Tipe | Ketentuan             |
| ------------ | ---- | --------------------- |
| id           | TEXT | PK                    |
| feature_code | TEXT | Unik                  |
| feature_name | TEXT | Wajib                 |
| description  | TEXT | Nullable              |
| feature_type | TEXT | BOOLEAN, LIMIT, QUOTA |
| status       | TEXT | ACTIVE, INACTIVE      |

### H12. `package_feature_assignments`

MVP Lanjutan

| Kolom         | Tipe    | Ketentuan |
| ------------- | ------- | --------- |
| id            | TEXT    | PK        |
| package_id    | TEXT    | FK        |
| feature_id    | TEXT    | FK        |
| feature_value | TEXT    | Wajib     |
| created_at    | INTEGER | Wajib     |

UNIQUE: `(package_id, feature_id)`.

### H13. `business_subscriptions`

MVP Lanjutan

| Kolom               | Tipe    | Ketentuan                  |
| ------------------- | ------- | -------------------------- |
| id                  | TEXT    | PK                         |
| central_business_id | TEXT    | FK                         |
| package_id          | TEXT    | FK                         |
| subscription_status | TEXT    | ACTIVE, EXPIRED, CANCELLED |
| starts_at           | INTEGER | Wajib                      |
| expires_at          | INTEGER | Nullable                   |
| created_at          | INTEGER | Wajib                      |

### H14. `subscription_history`

MVP Lanjutan

Mencatat perubahan paket dan langganan.

| Kolom               | Tipe    | Ketentuan                                         |
| ------------------- | ------- | ------------------------------------------------- |
| id                  | TEXT    | PK                                                |
| subscription_id     | TEXT    | FK                                                |
| previous_package_id | TEXT    | Nullable, FK ke subscription_packages        |
| new_package_id      | TEXT    | Nullable, FK ke subscription_packages        |
| change_type         | TEXT    | CREATED, UPGRADED, DOWNGRADED, RENEWED, CANCELLED |
| reason              | TEXT    | Nullable                                          |
| changed_by_admin_id | TEXT    | Nullable, FK ke central_admin_users          |
| created_at          | INTEGER | Wajib                                             |

### H15. `package_addons`

MVP Lanjutan

Katalog tambahan fitur berbayar.

| Kolom        | Tipe    | Ketentuan        |
| ------------ | ------- | ---------------- |
| id           | TEXT    | PK               |
| addon_code   | TEXT    | Unik             |
| addon_name   | TEXT    | Wajib            |
| description  | TEXT    | Nullable         |
| price_amount | INTEGER | Rupiah           |
| status       | TEXT    | ACTIVE, INACTIVE |
| created_at   | INTEGER | Wajib            |

### H16. `business_addon_subscriptions`

MVP Lanjutan

| Kolom               | Tipe    | Ketentuan                  |
| ------------------- | ------- | -------------------------- |
| id                  | TEXT    | PK                         |
| central_business_id | TEXT    | FK                         |
| addon_id            | TEXT    | FK                         |
| status              | TEXT    | ACTIVE, EXPIRED, CANCELLED |
| starts_at           | INTEGER | Wajib                      |
| expires_at          | INTEGER | Nullable                   |
| created_at          | INTEGER | Wajib                      |

### H17. `business_feature_entitlements`

MVP Lanjutan

Hak fitur efektif yang dimiliki usaha.

| Kolom                        | Tipe    | Ketentuan |
| ---------------------------- | ------- | --------- |
| id                           | TEXT    | PK        |
| central_business_id          | TEXT    | FK        |
| feature_id                   | TEXT    | FK        |
| feature_value                | TEXT    | Wajib     |
| source_subscription_id       | TEXT    | Nullable, FK ke business_subscriptions |
| source_addon_subscription_id | TEXT    | Nullable, FK ke business_addon_subscriptions |
| source_trial_id              | TEXT    | Nullable, FK ke business_trials |
| source_manual_grant_id       | TEXT    | Nullable, FK ke manual_feature_grants |
| effective_from               | INTEGER | Wajib     |
| effective_until              | INTEGER | Nullable  |
| created_at                   | INTEGER | Wajib     |

Constraint: tepat satu sumber pemberian hak fitur harus terisi.

### H18. `manual_feature_grants`

MVP Lanjutan

Pemberian hak fitur khusus oleh administrator pusat.

| Kolom               | Tipe    | Ketentuan |
| ------------------- | ------- | --------- |
| id                  | TEXT    | PK        |
| central_business_id | TEXT    | FK        |
| feature_id          | TEXT    | FK        |
| feature_value       | TEXT    | Wajib     |
| reason              | TEXT    | Wajib     |
| granted_by_admin_id | TEXT    | FK        |
| starts_at           | INTEGER | Wajib     |
| expires_at          | INTEGER | Nullable  |
| created_at          | INTEGER | Wajib     |

### H2.3 Program trial

### H19. `trial_policies`

MVP Lanjutan

Kebijakan trial yang dapat dikonfigurasi pusat.

| Kolom             | Tipe    | Ketentuan        |
| ----------------- | ------- | ---------------- |
| id                | TEXT    | PK               |
| policy_name       | TEXT    | Wajib            |
| duration_days     | INTEGER | Wajib            |
| feature_snapshot  | TEXT    | JSON             |
| device_limit      | INTEGER | Nullable         |
| employee_limit    | INTEGER | Nullable         |
| extension_allowed | INTEGER | 0 atau 1         |
| status            | TEXT    | ACTIVE, INACTIVE |
| created_at        | INTEGER | Wajib            |

### H20. `business_trials`

MVP Lanjutan

Riwayat trial usaha.

| Kolom               | Tipe    | Ketentuan                             |
| ------------------- | ------- | ------------------------------------- |
| id                  | TEXT    | PK                                    |
| central_business_id | TEXT    | FK                                    |
| trial_policy_id     | TEXT    | FK                                    |
| trial_status        | TEXT    | ACTIVE, EXPIRED, CONVERTED, CANCELLED |
| starts_at           | INTEGER | Wajib                                 |
| expires_at          | INTEGER | Wajib                                 |
| extended_until      | INTEGER | Nullable                              |
| created_at          | INTEGER | Wajib                                 |

### H2.4 Tagihan dan pembayaran langganan

### H21. `subscription_invoices`

MVP Lanjutan

| Kolom               | Tipe    | Ketentuan                               |
| -------------

H2.4 Tagihan dan pembayaran langganan
H21. subscription_invoices
Kolom Tipe Ketentuan
id TEXT PK
central_business_id TEXT FK
invoice_number TEXT Unik
total_amount INTEGER Rupiah
invoice_status TEXT DRAFT, ISSUED, PAID, OVERDUE, CANCELLED
issued_at INTEGER Wajib
due_at INTEGER Nullable
created_at INTEGER Wajib
H22. subscription_invoice_items
MVP Lanjutan
Kolom Tipe Ketentuan
id TEXT PK
invoice_id TEXT FK
item_type TEXT PACKAGE, ADDON, OTHER
reference_id TEXT Nullable

Kolom Tipe Ketentuan
id TEXT PK
invoice_id TEXT FK
payment_reference TEXT Unik
amount INTEGER Rupiah
payment_method TEXT Wajib
payment_status TEXT PENDING, CONFIRMED, FAILED, REFUNDED

unit_price INTEGER Rupiah
line_total INTEGER Rupiah
H23. subscription_payments
MVP Lanjutan
Kolom Tipe Ketentuan
id TEXT PK
invoice_id TEXT FK
payment_reference TEXT Unik
amount INTEGER Rupiah
payment_method TEXT Wajib
payment_status TEXT PENDING, CONFIRMED, FAILED, REFUNDED
provider_reference TEXT Nullable
paid_at INTEGER Nullable
created_at INTEGER Wajib
H2.5 Lisensi dan perangkat
H24. business_licenses
MVP Lanjutan
Lisensi utama usaha.
Kolom Tipe Ketentuan

Kolom Tipe Ketentuan
id TEXT PK
central_business_id TEXT FK
license_code TEXT Unik
license_status TEXT ACTIVE, EXPIRED, SUSPENDED, REVOKED
issued_at INTEGER Wajib
expires_at INTEGER Nullable
license_version INTEGER Wajib
created_at INTEGER Wajib
H25. central_devices
MVP Lanjutan
Perangkat yang terdaftar pada layanan pusat.
Kolom Tipe Ketentuan
id TEXT PK
device_uuid TEXT Unik
platform TEXT ANDROID, OTHER
device_label TEXT Nullable
app_version TEXT Nullable

Perangkat yang terdaftar pada layanan pusat.
Kolom Tipe Ketentuan
id TEXT PK
device_uuid TEXT Unik
platform TEXT ANDROID, OTHER
device_label TEXT Nullable
app_version TEXT Nullable
device_status TEXT ACTIVE, BLOCKED, REVOKED
first_registered_at INTEGER Wajib
last_seen_at INTEGER Nullable
Identitas perangkat menggunakan ID aplikasi, bukan IMEI atau identitas hardware sensitif.
H26. device_license_bindings
MVP Lanjutan
Hubungan lisensi dengan perangkat.
Kolom Tipe Ketentuan
id TEXT PK
license_id TEXT FK
device_id TEXT FK

Hubungan lisensi dengan perangkat.
Kolom Tipe Ketentuan
id TEXT PK
license_id TEXT FK
device_id TEXT FK
binding_status TEXT ACTIVE, REVOKED
bound_at INTEGER Wajib
revoked_at INTEGER Nullable
H27. license_claims
MVP Lanjutan
Riwayat klaim atau aktivasi lisensi.
Kolom Tipe Ketentuan
id TEXT PK
license_id TEXT FK
device_id TEXT FK
claim_idempotency_key TEXT Unik
claim_status TEXT PENDING, APPROVED, REJECTED
claimed_at INTEGER Wajib
resolved_at INTEGER Nullable

resolved_at INTEGER Nullable
H2.6 Administrasi pusat
H28. central_admin_users
MVP Lanjutan
Akun administrator pusat.
Kolom Tipe Ketentuan
id TEXT PK
username TEXT Unik
email TEXT Unik
password_hash TEXT Wajib
password_salt TEXT Wajib
mfa_enabled INTEGER 0 atau 1
admin_status TEXT ACTIVE, LOCKED, DISABLED
created_at INTEGER Wajib
last_login_at INTEGER Nullable
Struktur disiapkan agar dapat berkembang, meskipun pada tahap awal hanya ada satu Super Admin.
H29. central_admin_sessions
MVP Lanjutan

admin_user_id TEXT FK
session_token_hash TEXT Wajib
started_at INTEGER Wajib
last_activity_at INTEGER Wajib
expires_at INTEGER Wajib
revoked_at INTEGER Nullable
Token sesi tidak disimpan dalam bentuk teks biasa.
H30. central_admin_audit_logs
MVP Lanjutan
Kolom Tipe Ketentuan
id TEXT PK
admin_user_id TEXT Nullable, FK
action_code TEXT Wajib
entity_type TEXT Wajib
entity_id TEXT Nullable
before_snapshot TEXT Nullable
after_snapshot TEXT Nullable
reason TEXT Nullable
ip_address TEXT Nullable
created_at INTEGER Wajib

created_at INTEGER Wajib
Log administratif bersifat append-only.
H2.7 Persetujuan pusat
H31. central_approval_requests
MVP Lanjutan
Permintaan persetujuan yang diterima server.
Kolom Tipe Ketentuan
id TEXT PK
central_business_id TEXT FK
request_idempotency_key TEXT Unik
request_type TEXT Wajib
target_entity_id TEXT Wajib
request_payload TEXT JSON
reason TEXT Wajib
request_status TEXT PENDING, APPROVED, REJECTED
submitted_at INTEGER Wajib
created_at INTEGER Wajib
H32. central_approval_decisions
MVP Lanjutan

H32. central_approval_decisions
Keputusan resmi pusat.
Kolom Tipe Ketentuan
id TEXT PK
approval_request_id TEXT FK
decision TEXT APPROVED, REJECTED
decision_payload TEXT JSON
decided_by_admin_id TEXT FK
decision_reason TEXT Nullable
decision_signature TEXT Wajib
decided_at INTEGER Wajib
Keputusan harus ditandatangani server dan dapat diverifikasi aplikasi.
H2.8 Sinkronisasi pusat
H33. sync_events
MVP Lanjutan
Catatan operasi yang diterima dan diproses server.
Kolom Tipe Ketentuan

Kolom Tipe Ketentuan
id TEXT PK
central_business_id TEXT FK
operation_id TEXT Wajib
operation_type TEXT Wajib
payload_hash TEXT Wajib
processing_status TEXT RECEIVED, PROCESSED, REJECTED
server_sequence INTEGER Wajib
received_at INTEGER Wajib
processed_at INTEGER Nullable
UNIQUE: (central_business_id, operation_id).
Server harus mengembalikan hasil operasi sebelumnya jika menerima operasi identik yang dikirim ulang.
H2.9 Pengumuman pusat
H34. central_announcements
MVP Lanjutan
Kolom Tipe Ketentuan

content TEXT Wajib
category TEXT GENERAL, UPDATE, POLICY, CRITICAL
priority TEXT LOW, NORMAL, HIGH, CRITICAL
is_mandatory INTEGER 0 atau 1
published_at INTEGER Nullable
expires_at INTEGER Nullable
created_by_admin_id TEXT FK
created_at INTEGER Wajib
H35. announcement_targets
MVP Lanjutan
Menentukan penerima pengumuman.
Kolom Tipe Ketentuan
id TEXT PK
announcement_id TEXT FK
target_type TEXT ALL, PACKAGE, BUSINESS, PARTNER
target_reference_id TEXT Nullable
created_at INTEGER Wajib

Menentukan penerima pengumuman.
Kolom Tipe Ketentuan
id TEXT PK
announcement_id TEXT FK
target_type TEXT ALL, PACKAGE, BUSINESS, PARTNER
target_reference_id TEXT Nullable
created_at INTEGER Wajib
H36. announcement_acknowledgements
MVP Lanjutan
Bukti bahwa pengumuman wajib telah dibaca atau diakui.
Kolom Tipe Ketentuan
id TEXT PK
announcement_id TEXT FK
central_business_id TEXT FK
user_reference_id TEXT Nullable
acknowledged_at INTEGER Wajib
announcement_version INTEGER Wajib
Pengumuman wajib tidak boleh menghalangi akses backup dan ekspor data.

Pengumuman wajib tidak boleh menghalangi akses backup dan ekspor data.
8.36. Peta hubungan lokal dan server
Alur yang harus dijaga:

Operasi yang membutuhkan server masuk antrean.
Server memvalidasi identitas, izin, idempotency key, dan aturan bisnis.
Server mengembalikan hasil yang dapat diverifikasi.
Aplikasi memperbarui status lokal.
Konflik masuk antrean penyelesaian, bukan ditimpa secara otomatis.
8.37. Klasifikasi prioritas Kelompok H
Bagian Prioritas
Registrasi usaha dan antrean registrasi MVP Inti
Lisensi utama dan validasi MVP Inti
Satu perangkat utama MVP Inti
Sinkronisasi operasi dasar MVP Inti
Persetujuan pusat untuk kredit MVP Inti untuk mitra
Kebijakan program mitra MVP Inti untuk mitra
Katalog hadiah pusat MVP Inti untuk mitra
Paket dan add-on fleksibel MVP Lanjutan
Trial terkonfigurasi MVP Lanjutan

Satu perangkat utama MVP Inti
Sinkronisasi operasi dasar MVP Inti
Persetujuan pusat untuk kredit MVP Inti untuk mitra
Kebijakan program mitra MVP Inti untuk mitra
Katalog hadiah pusat MVP Inti untuk mitra
Paket dan add-on fleksibel MVP Lanjutan
Trial terkonfigurasi MVP Lanjutan
Tagihan dan pembayaran otomatis MVP Lanjutan
Panel admin yang lebih lengkap MVP Lanjutan
Pengumuman dan acknowledgement MVP Lanjutan
Multi-perangkat dan multi-platform Roadmap
Catatan: satu Super Admin tetap menjadi konfigurasi operasional awal. Struktur tabel tidak berarti kita harus membuat sistem multi-admin kompleks sejak awal.
8.38. Audit integrasi Kelompok H
Ada enam kontrol penting:
Identitas lokal dan pusat berbeda. businesses.id adalah identitas lokal, sedangkan central_businesses.id adalah identitas server. Hubungannya menggunakan central_business_id, tanpa FK lintas database.

Identitas lokal dan pusat berbeda. businesses.id adalah identitas lokal, sedangkan central_businesses.id adalah identitas server. Hubungannya menggunakan central_business_id, tanpa FK lintas database.
Lisensi diverifikasi server. Aplikasi tidak boleh memberikan hak fitur hanya berdasarkan nilai lokal yang dapat diubah.
Persetujuan tidak boleh dipalsukan. Keputusan pusat harus memiliki tanda tangan digital dan identitas permintaan.
Sinkronisasi harus idempotent. Pengiriman ulang tidak boleh membuat transaksi ganda.
Konflik tidak boleh diselesaikan dengan menimpa histori. Keuangan, kredit, dan poin harus memiliki aturan resolusi khusus.
Kebijakan harus berversi. Perubahan aturan berlaku ke depan sesuai tanggal efektif, bukan mengubah transaksi masa lalu.
8.39. Hasil Kelompok H
Database lokal
8 tabel
Database server
30 tabel

Domain E mempunyai 26 tabel LOCAL dan 2 tabel SERVER (E27–E28).

Sekarang kita memiliki rancangan kamus data untuk delapan kelompok domain. Sebelum membekukan ERD, ada satu pekerjaan yang wajib dilakukan: rekonsiliasi seluruh tabel dan audit konsistensi antar-kelompok.
Baseline inventaris yang telah direkonsiliasi pada 2026-12-12 adalah 178 identitas fisik (146 LOCAL + 32 SERVER; 177 nama berbeda). `app_update_records` tetap kandidat dan tidak dihitung. Pemeriksaan constraint fisik per tabel tetap menjadi pekerjaan terpisah.
Tahap berikutnya:
Rekonsiliasi seluruh tabel lokal dan server.
Periksa ulang FK, UNIQUE, indeks, dan aturan penghapusan.
Periksa hubungan antara tabel MVP Inti dan MVP Lanjutan.
Periksa tabel yang hanya menjadi cache agar tidak dianggap sebagai sumber data utama.
Bekukan ERD induk dan susun dokumen spesifikasi yang akan disimpan di GitHub sebagai sumber kebenaran proyek.
Status saat ini: kamus data konseptual A–H telah disusun; ERD fisik dan SQL final belum dibekukan.

## Keputusan field kanonis Domain G — 2026-12-10

- **G1 `business_settings`:** gunakan `value_type` ENUM `STRING/NUMBER/BOOLEAN/JSON`; `NUMBER` mencakup bilangan bulat maupun desimal. Nilai disimpan sebagai TEXT, tetapi harus divalidasi dan diparse sesuai tipe sebelum dipakai. `updated_by_user_id` nullable dan merujuk pengguna lokal.
- **G2 `business_setting_versions`:** gunakan `setting_value_snapshot`, `changed_by_user_id`, dan `change_reason`; versi bersifat append-only dan tidak ditimpa. Periode efektif tidak boleh tumpang tindih untuk satu `business_id + setting_key`.
- **G3 `document_number_sequences`:** gunakan `next_number` sebagai angka berikutnya yang belum diterbitkan, `padding_length`, dan `reset_policy` (`NEVER/YEARLY/MONTHLY`). Alokasi nomor harus atomik dalam transaksi yang menerbitkan dokumen; nomor yang sudah diterbitkan tidak boleh dipakai ulang. `period_key` harus konsisten dengan reset policy.
- Ketiga tabel tetap LOCAL, tenant-scoped dengan `business_id`, dan tidak boleh menyimpan rahasia mentah. Perubahan konfigurasi yang memengaruhi transaksi tetap memerlukan snapshot pada transaksi.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)
Kas kecil menggunakan akun PETTY_CASH; top-up melalui transfer internal; pengeluaran melalui expenses/expense_payment_allocations; setiap pemeriksaan disimpan sebagai D23 `cash_counts`; selisih nonnol yang disetujui owner menghasilkan satu `account_adjustments` tertaut. Kontribusi modal, return modal, prive, pinjaman pemilik, dan pembayaran kembali memakai D22 owner_funding_transactions serta FK sumber ketujuh financial_transactions. Klasifikasi ekuitas/kewajiban dipisahkan dari pendapatan/biaya. Status spesifikasi selesai; DDL, constraints, atomicity/idempotency, reversal, dan pengujian teknis tetap terbuka.


### D22. `owner_funding_transactions` — MVP Inti

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | Wajib, tenant pemilik |
| transaction_number | TEXT | Wajib, unik per usaha |
| owner_user_id | TEXT | Wajib, FK users |
| financial_account_id | TEXT | Wajib, FK financial_accounts |
| owner_transaction_type | TEXT | CAPITAL_CONTRIBUTION, CAPITAL_RETURN, OWNER_DRAWING, OWNER_LOAN_RECEIVED, OWNER_LOAN_REPAYMENT |
| amount | INTEGER | Rupiah, > 0 |
| transaction_date | INTEGER | Wajib |
| description | TEXT | Wajib |
| evidence_reference | TEXT | Nullable |
| transaction_status | TEXT | PENDING, APPROVED, POSTED, REJECTED, REVERSED |
| requested_by_user_id | TEXT | Wajib, FK users |
| approved_by_user_id | TEXT | Nullable, FK users; wajib sebelum POSTED |
| approved_at | INTEGER | Nullable |
| idempotency_key | TEXT | Wajib, unik per usaha |
| created_at | INTEGER | Wajib |

D22 menjadi sumber transaksi eksplisit untuk kontribusi modal, pengembalian modal, prive, pinjaman pemilik yang diterima, dan pembayaran kembali pinjaman. Arah kas: kontribusi modal dan pinjaman diterima = IN; pengembalian modal, prive, dan repayment = OUT. Hanya POSTED menghasilkan tepat satu `financial_transactions` dengan `transaction_type=OWNER_FUNDING` melalui `owner_funding_transaction_id` dan satu posting `account_transactions`. Approval owner sebelum POSTED, bukti, audit, atomicity/idempotency, larangan saldo akun negatif, serta reversal wajib. Kontribusi/return/prive memengaruhi ekuitas; pinjaman diterima/repayment memengaruhi kewajiban. Bukan pendapatan atau biaya. Repayment tidak boleh melebihi saldo pinjaman pemilik yang masih terutang; pengembalian modal tidak boleh melebihi kontribusi modal bersih yang tersedia.


### D23. `cash_counts` — MVP Inti

Mencatat setiap pemeriksaan fisik kas kecil, termasuk pemeriksaan tanpa selisih. Ini adalah snapshot kontrol, bukan sumber transaksi uang.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK UUIDv4 |
| business_id | TEXT | Wajib, tenant pemilik |
| cash_count_number | TEXT | Wajib, unik per usaha |
| financial_account_id | TEXT | Wajib, FK financial_accounts; account_type harus PETTY_CASH |
| ledger_balance_snapshot | INTEGER | Rupiah; saldo ledger saat pemeriksaan dimulai |
| physical_amount | INTEGER | Rupiah; hasil hitung fisik, >= 0 |
| variance_amount | INTEGER | Rupiah; physical_amount - ledger_balance_snapshot |
| counted_by_user_id | TEXT | Wajib, FK users |
| counted_at | INTEGER | Wajib |
| reason | TEXT | Wajib jika variance_amount != 0 |
| evidence_reference | TEXT | Nullable |
| count_status | TEXT | RECORDED, PENDING_APPROVAL, ADJUSTED, REJECTED |
| approved_by_user_id | TEXT | Nullable, FK users |
| approved_at | INTEGER | Nullable |
| account_adjustment_id | TEXT | Nullable, FK account_adjustments; unik, maksimal satu adjustment per count |
| created_at | INTEGER | Wajib |

Aturan: setiap cash count menyimpan snapshot ledger dan hasil fisik pada satu transaksi database dengan snapshot saldo yang konsisten pada `counted_at`. `variance_amount` dihitung sistem, bukan dipercaya dari input. Jika nol, status RECORDED dan tidak membuat posting. Jika tidak nol, wajib alasan dan approval owner; setelah disetujui, satu `account_adjustment` dibuat atomik dan direferensikan oleh `account_adjustment_id`. Nilai positif menghasilkan adjustment IN (surplus), nilai negatif OUT (shortage) sebesar nilai absolut. Penolakan menyimpan hasil hitung tanpa mengubah saldo. Cash count tidak mengubah ledger secara langsung; cash count dan adjustment POSTED tidak diedit/dihapus. Koreksi memakai count baru dan reversal adjustment jika sudah diposting.


## Suplemen relasi CG-05-04 — pemetaan target FK dan kardinalitas

Suplemen ini melengkapi target relasi yang sebelumnya hanya ditulis sebagai `FK` generik atau belum digambarkan pada ERD. Kardinalitas berikut dibaca dari nullability kolom anak: FK wajib berarti setiap baris anak menunjuk tepat satu parent; FK nullable berarti baris anak boleh tidak memiliki parent. Satu parent dapat direferensikan banyak baris anak kecuali ada UNIQUE yang secara eksplisit membatasi.

| Identitas yang dicakup | Kolom relasi pada tabel tersebut / relasi masuk | Target relasi dan kardinalitas |
|---|---|---|
| G2 `business_setting_versions` | `business_id` | `businesses(id)`; satu usaha memiliki banyak versi pengaturan. `setting_key` tetap menjadi identitas pengaturan historis; suplemen ini tidak menambahkan FK ke G1 karena versi historis harus tetap dapat bertahan sebagai snapshot. |
| C9 `storage_locations` | Relasi masuk `order_item_storage.storage_location_id` | `storage_locations` 1:N `order_item_storage`; setiap baris penempatan wajib menunjuk satu lokasi. |
| D9 `expense_categories` | Relasi masuk `expenses.category_id` | `expense_categories` 1:N `expenses`; setiap pengeluaran menunjuk satu kategori. |
| D2 `payment_methods` | `default_account_id`; relasi masuk `expense_payment_allocations.payment_method_id` | `financial_accounts` 0..1:N `payment_methods` (akun default nullable); `payment_methods` 1:N `expense_payment_allocations`. |
| E5 `customer_loyalty_programs` | Relasi masuk `customer_point_lots.program_id` | `customer_loyalty_programs` 1:N `customer_point_lots`; setiap lot poin memakai satu program poin pelanggan. |
| E4 `membership_tier_history` | `membership_id`, `previous_tier_id`, `new_tier_id` | `customer_memberships` 1:N histori; `membership_tiers` 0..1:N sebagai tier sebelumnya (nullable) dan 1:N sebagai tier baru (wajib). |
| E23 `promotions` | Relasi masuk `promotion_audiences.promotion_id` dan `promotion_communications.promotion_id` | `promotions` 1:N audiens promosi dan 1:N komunikasi promosi. |
| E24 `promotion_audiences` | `promotion_id`, `segment_id` nullable, `customer_id` nullable | Setiap baris wajib menunjuk satu promosi; dapat menunjuk nol/satu segmen atau nol/satu pelanggan sesuai `audience_type`. Bentuk target wajib divalidasi agar konsisten. |
| E25 `customer_segments` | Relasi masuk `promotion_audiences.segment_id` | `customer_segments` 0..1:N `promotion_audiences`; satu audiens dapat tidak memakai segmen atau memakai satu segmen. |
| E26 `promotion_communications` | `promotion_id`, `customer_id` | Wajib menunjuk satu promosi dan satu pelanggan. Satu komunikasi promosi dapat menghasilkan nol atau banyak baris G13 `communication_logs`; E26 tidak menyimpan FK balik ke G13. |
| F21 `asset_maintenance_schedules` | `asset_id`; relasi masuk `asset_maintenance_records.schedule_id` nullable | `business_assets` 1:N jadwal; satu jadwal dapat dipakai 0..N catatan perawatan; setiap catatan dapat tanpa jadwal atau menunjuk satu jadwal. |
| F6 `suppliers` | Relasi masuk `inventory_purchases.supplier_id` | `suppliers` 1:N `inventory_purchases`; setiap pembelian menunjuk satu pemasok sesuai definisi FK saat ini. |
| G20 `attachment_revisions` | `attachment_id` | `attachments` 1:N `attachment_revisions`; setiap revisi menunjuk satu lampiran. |
| G12 `message_templates` | Relasi masuk `communication_logs.message_template_id` nullable | `message_templates` 0..1:N `communication_logs`; log komunikasi boleh tidak memakai template. |
| H28 `central_admin_users` | Relasi masuk `central_admin_sessions.admin_user_id`, `central_admin_audit_logs.admin_user_id`, `business_registrations.reviewed_by_admin_id`, `subscription_history.changed_by_admin_id` | Satu admin memiliki banyak sesi; dapat menjadi aktor pada banyak audit log, registrasi, dan histori langganan. Referensi aktor pada tiga relasi terakhir nullable. |
| H29 `central_admin_sessions` | `admin_user_id` | Setiap sesi wajib menunjuk satu `central_admin_users`; satu admin dapat memiliki banyak sesi. |
| H30 `central_admin_audit_logs` | `admin_user_id` nullable | Setiap log dapat tanpa admin yang teridentifikasi atau menunjuk satu `central_admin_users`; satu admin dapat menghasilkan banyak log. `entity_type/entity_id` tetap metadata audit, bukan FK polimorfik. |
| H15 `package_addons` | Relasi masuk `business_addon_subscriptions.addon_id` | `package_addons` 1:N `business_addon_subscriptions`; satu langganan add-on menunjuk satu katalog add-on. |
| C10 `order_item_storage` | `order_id`, `order_item_id`, `storage_location_id` | Relasi item dijamin oleh composite FK ke B11 `order_items(business_id, order_id, id)`; setiap catatan penempatan menunjuk satu lokasi penyimpanan. |
| D5 `payment_deposit_allocations` | `payment_id`, `deposit_transaction_id` | `payments` 1:N alokasi deposit; `customer_deposit_transactions` 1:N alokasi deposit. |
| D6 `payment_credit_allocations` | `payment_id`, `credit_transaction_id` | `payments` 1:N alokasi kredit; `customer_credit_transactions` 1:N alokasi kredit. |
| G10 `notifications` | `user_id` nullable; relasi masuk `notification_delivery_logs.notification_id` | Notifikasi dapat ditujukan ke nol/satu pengguna atau ke seluruh pengguna; satu notifikasi memiliki banyak delivery log. |
| G11 `notification_delivery_logs` | `notification_id` | Setiap delivery log wajib menunjuk satu notifikasi; satu notifikasi dapat memiliki banyak delivery log. |
| G13 `communication_logs` | `customer_id` nullable, `message_template_id` nullable, `promotion_communication_id` nullable | Setiap log dapat tidak terkait komunikasi promosi atau menunjuk tepat satu E26 `promotion_communications`; satu komunikasi promosi dapat menghasilkan nol atau banyak log. |

**Keputusan relasi promosi–komunikasi:** G13 `communication_logs.promotion_communication_id` adalah satu-satunya FK kanonis menuju E26 `promotion_communications`. Relasi E26 1:N G13; FK nullable pada G13 memungkinkan log operasional yang tidak terkait promosi. E26 tidak menyimpan `communication_log_id`.


## Suplemen relasi Langkah 4 — rekonsiliasi FK tambahan lintas domain

Pemetaan berikut melengkapi CG-05-04. Target FK dan kardinalitas dibaca bersama definisi kolom di tabel masing-masing. FK nullable berarti child dapat tanpa parent; relasi berperan ganda dibedakan berdasarkan nama kolom. Ini kontrak spesifikasi, bukan bukti DDL/runtime.

| Tabel child | Kolom/peran | Parent | Kardinalitas dan ketentuan |
|---|---|---|---|
| A11 business_security_settings | business_id PK/FK | businesses | Satu business memiliki 0..1 pengaturan; setiap pengaturan wajib milik satu business. |
| G3 document_number_sequences | business_id | businesses | Satu business memiliki 0..N sequence. |
| D3A payment_settlements | created_by_user_id, completed_by_user_id | users | Pembuat wajib; penyelesai opsional. |
| D3 payments | settlement_id | payment_settlements | Setiap payment wajib pada satu settlement; settlement 0..N payments. |
| D8A account_adjustments | financial_account_id, requested_by_user_id, approved_by_user_id | financial_accounts, users | Akun dan pemohon wajib; approver opsional sebelum POSTED. |
| D7 financial_transactions | account_adjustment_id nullable | D8A account_adjustments | Setiap financial transaction yang bersumber dari adjustment menunjuk satu adjustment; satu adjustment menghasilkan 0..1 financial transaction. |
| D23 cash_counts | financial_account_id, counted_by_user_id, approved_by_user_id | financial_accounts, users | Akun dan penghitung wajib; approver opsional. |
| D23 cash_counts | account_adjustment_id nullable UNIQUE | D8A account_adjustments | Count menghasilkan 0..1 adjustment; adjustment maksimal ditautkan ke satu count. |


| A6 audit_logs | actor_user_id nullable saat actor_type=USER | users | Aktor USER boleh menunjuk 0..1 user; actor_type SYSTEM/ADMIN tidak memakai FK lokal. |
| B1 customers | business_id | businesses | Setiap customer wajib milik satu business; satu business memiliki banyak customer. |
| B10 orders | created_by_user_id | users | Setiap order menunjuk satu pembuat; satu user dapat membuat banyak order. |
| D21 account_transfers | business_id | businesses | Setiap transfer wajib berada pada satu business lokal. |
| H3 central_approval_request_queue LOCAL | requested_by_user_id | users | Setiap permintaan lokal wajib menunjuk satu user pemohon. |
| D20 supplier_payments | supplier_id, financial_account_id, payment_method_id, paid_by_user_id | suppliers, financial_accounts, payment_methods, users | Setiap pembayaran pemasok wajib menunjuk satu pemasok, satu akun, satu metode pembayaran, dan satu pelaksana. |
| D21 account_transfers | from_account_id, to_account_id, transferred_by | financial_accounts (dua peran), users | Setiap transfer menunjuk satu akun asal, satu akun tujuan yang berbeda, dan satu pelaksana; satu financial transaction sumber 0..1 per transfer selesai. |
| D7 financial_transactions | payment_id, expense_payment_allocation_id, refund_id, supplier_payment_id (reserved NULL), account_transfer_id, account_adjustment_id, owner_funding_transaction_id | payments, expense_payment_allocations, refunds, (supplier_payments deferred), account_transfers, account_adjustments, owner_funding_transactions | Tepat satu dari enam FK sumber aktif wajib terisi; supplier_payment_id wajib NULL sampai F6/D20 tersedia. Setiap sumber aktif menghasilkan maksimal satu financial transaction. |
| D22 owner_funding_transactions | owner_user_id, requested_by_user_id, approved_by_user_id, financial_account_id | users, financial_accounts | Owner, pemohon, akun wajib; approver opsional. |
| D7 financial_transactions | owner_funding_transaction_id nullable | D22 owner_funding_transactions | Setiap financial transaction yang bersumber dari owner funding menunjuk satu transaksi funding; satu owner funding menghasilkan 0..1 financial transaction. |
| D17 customer_deposit_transfers | source_deposit_id, destination_deposit_id | D15 customer_deposits | Transfer menunjuk satu deposit asal dan satu deposit tujuan. |
| D16 customer_deposit_transactions | deposit_transfer_id nullable | D17 customer_deposit_transfers | Setiap mutasi transfer menunjuk satu header transfer; transfer COMPLETED menghasilkan tepat dua mutasi OUT/IN dengan nominal identik. |
| D16 customer_deposit_transactions | created_by_user_id nullable | users | Aktor pencatat opsional. |

| D19A customer_credit_transfers | source_credit_id, destination_credit_id | D18 customer_credits | Transfer menunjuk satu kredit asal dan satu kredit tujuan yang berbeda. |
| D19 customer_credit_transactions | credit_transfer_id nullable | D19A customer_credit_transfers | Setiap mutasi transfer menunjuk satu header transfer; transfer COMPLETED menghasilkan tepat dua mutasi OUT/IN dengan nominal identik. |
| E4 membership_tier_history | membership_id, previous_tier_id nullable, new_tier_id | customer_memberships, membership_tiers | Membership dan tier baru wajib; tier sebelumnya opsional. |
| E17 partner_point_transactions | partner_profile_id, point_lot_id nullable, source_order_id nullable, reference_transaction_id nullable | perfume_partner_profiles, partner_point_lots, orders, self-reference | Profil wajib; lot/order/reversal reference opsional sesuai jenis mutasi. |
| E12 partner_program_rules LOCAL cache | business_id | businesses | Cache aturan lokal milik satu business; central_rule_id adalah ID pusat eksternal, bukan FK lintas database. |
| E20 partner_rewards LOCAL cache | business_id | businesses | Cache reward lokal milik satu business; central_reward_id adalah ID pusat eksternal, bukan FK lintas database. |
| E18 partner_credit_exchange_requests | partner_profile_id | perfume_partner_profiles | Setiap permintaan menunjuk satu profil mitra. |
| E19 partner_credit_exchange_allocations | exchange_request_id, credit_lot_id | partner_credit_exchange_requests, partner_credit_lots | Setiap alokasi menunjuk satu permintaan dan satu lot. |
| E21 partner_reward_redemptions | partner_profile_id, reward_id | perfume_partner_profiles, partner_rewards LOCAL cache | Setiap penukaran menunjuk satu profil dan satu reward cache. |
| E22 partner_point_redemption_allocations | redemption_id, point_lot_id | partner_reward_redemptions, partner_point_lots | Setiap alokasi menunjuk satu penukaran dan satu lot poin. |
| E24 promotion_audiences | promotion_id, segment_id nullable, customer_id nullable | promotions, customer_segments, customers | Promosi wajib; segmen/pelanggan opsional sesuai audience_type. |
| E26 promotion_communications | promotion_id, customer_id, created_by_user_id nullable | promotions, customers, users | Promosi/pelanggan wajib; pembuat opsional. |
| E27 partner_program_rules SERVER | created_by_admin_id | central_admin_users SERVER | Setiap versi aturan dibuat satu admin; tidak ada FK lintas database ke E12 LOCAL cache. |
| F11 inventory_purchase_payments | purchase_id, supplier_payment_id | inventory_purchases, supplier_payments | Setiap alokasi menunjuk satu pembelian dan satu pembayaran pemasok. |
| F17 inventory_batch_allocations | inventory_movement_id, stock_batch_id | inventory_movements, inventory_stock_batches | Setiap alokasi menunjuk satu mutasi dan satu batch. |
| F20 asset_incidents | asset_id, reported_by_user_id | business_assets, users | Insiden menunjuk satu aset dan satu pelapor. |
| F22 asset_maintenance_records | asset_id, schedule_id nullable, incident_id nullable, created_by_user_id | business_assets, asset_maintenance_schedules, asset_incidents, users | Aset/pembuat wajib; jadwal/insiden opsional. |
| F23 asset_maintenance_costs | maintenance_record_id, expense_id nullable | asset_maintenance_records, expenses | Catatan perawatan wajib; setiap cost dapat tanpa expense atau menunjuk satu expense. Satu expense dapat direferensikan 0..N cost rows karena tidak ada UNIQUE pada expense_id. |
| G1 business_settings | business_id, updated_by_user_id nullable | businesses, users | Business wajib; updater opsional. |
| G2 business_setting_versions | business_id, changed_by_user_id nullable | businesses, users | Business wajib; aktor perubahan opsional. |
| G17 payment_attachments | payment_id, attachment_id | payments, attachments | Setiap relasi lampiran menunjuk satu payment dan satu attachment. |
| G18 asset_attachments | asset_id, attachment_id | business_assets, attachments | Setiap relasi lampiran menunjuk satu aset dan satu attachment. |
| G19 maintenance_attachments | maintenance_record_id, attachment_id | asset_maintenance_records, attachments | Setiap relasi lampiran menunjuk satu catatan perawatan dan satu attachment. |
| G22 backup_files | backup_job_id | backup_jobs | Setiap file backup milik satu job. |
| G23 restore_jobs | backup_job_id nullable | G21 backup_jobs | Setiap restore dapat merujuk 0..1 job backup; satu job backup dapat digunakan oleh 0..N restore jobs. |
| G25 data_export_files | export_job_id | export_jobs | Setiap file ekspor milik satu job. |
| H1 business_registration_requests LOCAL | business_id | businesses | Setiap permintaan registrasi lokal milik satu business. |
| H2 license_cache LOCAL | business_id | businesses | Cache lisensi lokal wajib milik satu business; central_license_id adalah ID lisensi server eksternal, bukan FK lintas database. |
| H3 central_approval_request_queue LOCAL | business_id, requested_by_user_id | businesses, users | Setiap permintaan lokal milik satu business dan dibuat satu user. target_entity_id tetap metadata target, bukan FK polimorfik. |
| H4 sync_operations LOCAL | business_id | businesses | Setiap operasi sinkronisasi lokal milik satu business; entity_type/entity_id adalah metadata operasi, bukan FK polimorfik. |
| H5 sync_cursors LOCAL | business_id | businesses | Setiap cursor milik satu business; UNIQUE (business_id, sync_stream). |
| H6 sync_conflicts LOCAL | business_id, operation_id | businesses, sync_operations | Setiap konflik milik satu business dan menunjuk satu operasi sinkronisasi. |
| H6 sync_conflicts LOCAL | operation_id | sync_operations | Setiap konflik menunjuk satu operasi sinkronisasi. |
| H-L08 announcement_acknowledgement_queue LOCAL | sync_operation_id nullable, user_id | sync_operations, users LOCAL | Operasi sinkronisasi opsional; user lokal wajib. announcement_id tetap ID eksternal server. |
| H8 business_registrations SERVER | central_business_id, reviewed_by_admin_id nullable | central_businesses, central_admin_users | Business pusat wajib; reviewer opsional. |
| H9 business_registration_services SERVER | registration_id | business_registrations | Setiap layanan milik satu registrasi. |
| H12 package_feature_assignments SERVER | package_id, feature_id | subscription_packages, package_features | Setiap assignment menunjuk satu paket dan satu fitur. |
| H13 business_subscriptions SERVER | central_business_id, package_id | central_businesses, subscription_packages | Setiap langganan menunjuk satu business dan satu paket. |
| H14 subscription_history SERVER | subscription_id, previous_package_id nullable, new_package_id nullable, changed_by_admin_id nullable | business_subscriptions, subscription_packages, central_admin_users | Histori wajib menunjuk satu langganan; paket lama/baru dan admin opsional. |
| H16 business_addon_subscriptions SERVER | central_business_id, addon_id | central_businesses, package_addons | Setiap langganan add-on menunjuk satu business dan satu add-on. |
| H17 business_feature_entitlements SERVER | central_business_id, feature_id, empat source_*_id nullable | central_businesses, package_features, business_subscriptions, business_addon_subscriptions, business_trials, manual_feature_grants | Business/fitur wajib; tepat satu dari empat FK sumber wajib terisi. |
| H18 manual_feature_grants SERVER | central_business_id, feature_id, granted_by_admin_id | central_businesses, package_features, central_admin_users | Business, fitur, admin pemberi wajib. |
| H20 business_trials SERVER | central_business_id, trial_policy_id | central_businesses, trial_policies | Setiap trial menunjuk satu business dan satu kebijakan trial. |
| H21 subscription_invoices SERVER | central_business_id | central_businesses | Setiap invoice milik satu business pusat. |
| H22 subscription_invoice_items SERVER | invoice_id | subscription_invoices | Setiap item milik satu invoice. |
| H23 subscription_payments SERVER | invoice_id | subscription_invoices | Setiap pembayaran milik satu invoice. |
| H24 business_licenses SERVER | central_business_id | central_businesses | Setiap lisensi milik satu business pusat. |
| H26 device_license_bindings SERVER | license_id, device_id | business_licenses, central_devices | Setiap binding menunjuk satu lisensi dan satu perangkat. |
| H27 license_claims SERVER | license_id, device_id | business_licenses, central_devices | Setiap klaim menunjuk satu lisensi dan satu perangkat. |
| H29 central_admin_sessions SERVER | admin_user_id | central_admin_users | Setiap sesi menunjuk satu admin. |
| H30 central_admin_audit_logs SERVER | admin_user_id nullable | central_admin_users | Log boleh tanpa admin teridentifikasi. |
| H31 central_approval_requests SERVER | central_business_id | central_businesses | Setiap permintaan milik satu business; target_entity_id bukan FK polimorfik. |
| H32 central_approval_decisions SERVER | approval_request_id, decided_by_admin_id | central_approval_requests, central_admin_users | Setiap keputusan menunjuk satu permintaan dan satu admin. |
| H33 sync_events SERVER | central_business_id | central_businesses | Setiap event sinkronisasi milik satu business. |
| H34 central_announcements SERVER | created_by_admin_id | central_admin_users | Setiap pengumuman dibuat satu admin. |
| H35 announcement_targets SERVER | announcement_id | central_announcements | Setiap target milik satu pengumuman; target_reference_id bukan FK. |
| H36 announcement_acknowledgements SERVER | announcement_id, central_business_id | central_announcements, central_businesses | Setiap ACK menunjuk satu pengumuman dan satu business. |


| D3 payments / D11 expense_payment_allocations | payment_method_id, financial_account_id; D2 default_account_id | payment_methods, financial_accounts | Setiap payment dan alokasi expense menunjuk metode dan akun; default account pada metode pembayaran opsional. |
| D12 refunds | payment_id, order_id nullable, refund_method_id, refund_account_id | payments, orders, payment_methods, financial_accounts | Payment asal dan metode/akun refund wajib; order opsional. |
| D13 receivables | customer_id, order_id nullable | customers, orders | Setiap receivable milik satu customer; dapat terkait 0..1 order. |
| D15 customer_deposits | customer_id | customers | Setiap akun deposit milik satu customer. |
| D16 customer_deposit_transactions | deposit_id, source_payment_id nullable, source_order_id nullable, reference_transaction_id nullable, settlement_id nullable, deposit_transfer_id nullable | customer_deposits, payments, orders, self-reference, payment_settlements, customer_deposit_transfers | Deposit wajib; sumber dan referensi mutasi opsional sesuai transaction_type. |
| D18 customer_credits | customer_id | customers | Setiap akun kredit milik satu customer. |
| D19 customer_credit_transactions | credit_id, source_payment_id nullable, source_order_id nullable, reference_transaction_id nullable, settlement_id nullable, credit_transfer_id nullable, created_by_user_id nullable | customer_credits, payments, orders, self-reference, payment_settlements, customer_credit_transfers, users | Kredit wajib; sumber/referensi dan aktor opsional sesuai transaction_type. |
| E3 customer_memberships | customer_id, program_id, current_tier_id nullable | customers, membership_programs, membership_tiers | Customer/program wajib; current tier opsional. |
| E6 customer_point_lots | customer_id, program_id | customers, customer_loyalty_programs | Setiap lot menunjuk satu customer dan satu program loyalitas. |
| E7 customer_point_transactions | customer_id, point_lot_id nullable, source_order_id nullable, reference_transaction_id nullable | customers, customer_point_lots, orders, self-reference | Customer wajib; lot/order/reversal reference opsional sesuai jenis mutasi. |
| E9 customer_reward_redemptions | customer_id, reward_id, requested_by_user_id nullable, approved_by_user_id nullable | customers, customer_rewards, users | Customer/reward wajib; requester/approver opsional. |
| E11 perfume_partner_profiles | business_id | businesses | Setiap profil mitra terhubung ke satu usaha lokal. |
| E14 partner_credit_transactions | partner_profile_id, credit_lot_id nullable, source_order_id nullable, reference_transaction_id nullable | perfume_partner_profiles, partner_credit_lots, orders, self-reference | Profil wajib; lot/order/reversal reference opsional. central_approval_id adalah ID pusat eksternal, bukan FK lokal. |
| E15 partner_credit_usage_allocations | credit_transaction_id, credit_lot_id, order_id | partner_credit_transactions, partner_credit_lots, orders | Setiap alokasi menunjuk satu mutasi kredit, satu lot, dan satu order. |
| E16 partner_point_lots | partner_profile_id | perfume_partner_profiles | Setiap lot poin milik satu profil mitra. |
| F3 inventory_movements | inventory_item_id, source_purchase_receipt_item_id nullable, source_inventory_usage_item_id nullable, source_stocktake_item_id nullable, source_adjustment_item_id nullable, created_by_user_id | inventory_items, inventory_purchase_receipt_items, inventory_usage_items, stocktake_items, inventory_adjustment_items, users | Item dan pembuat wajib; empat sumber opsional secara kolom, dengan aturan tepat satu sumber terisi. |
| F4 inventory_usages | order_id nullable, maintenance_record_id nullable, created_by_user_id | orders, asset_maintenance_records, users | Order/perawatan opsional; pembuat wajib. |
| G6 receipt_documents | template_version_id, order_id nullable, payment_id nullable, file_attachment_id nullable | receipt_template_versions, orders, payments, attachments | Template wajib; order/payment/file opsional sesuai document_type dan aturan tepat satu sumber transaksi. |
| G8 reminder_instances | reminder_rule_id, target_order_id nullable, target_payment_id nullable | reminder_rules, orders, payments | Rule wajib; target order/payment opsional dan mengikuti target_type. |

| C4 production_stage_events | order_item_id (bagian composite FK bersama order_id) | B11 order_items | Setiap event menunjuk satu item; satu item dapat memiliki banyak event. Pasangan order/item dijamin oleh DEC-088. |
| C6 task_assignees | user_id | A2 users | Setiap assignment wajib menunjuk satu user; satu user dapat memiliki banyak assignment. |
| C13 incidents | order_item_id nullable (bagian composite FK bersama order_id) | B11 order_items | Insiden dapat berlaku pada seluruh order atau menunjuk satu item; jika item terisi, pasangan order/item wajib cocok. |
| C15 rework_jobs | source_quality_check_id nullable | C7 quality_checks | Rework dapat tidak memiliki sumber QC atau menunjuk satu pemeriksaan QC; satu QC dapat menjadi sumber banyak rework jobs. |
| D17 customer_deposit_transfers | approved_by_user_id | A2 users | Setiap transfer wajib menunjuk satu user approver. |
| D19A customer_credit_transfers | requested_by_user_id, approved_by_user_id nullable | A2 users | Pemohon wajib; approver opsional saat PENDING dan wajib sebelum COMPLETED. |
| E10 customer_point_redemption_allocations | point_lot_id | E6 customer_point_lots | Setiap alokasi menggunakan satu lot poin pelanggan; satu lot dapat dipakai pada banyak alokasi. |
| E22 partner_point_redemption_allocations | point_lot_id | E16 partner_point_lots | Setiap alokasi menggunakan satu lot poin mitra; satu lot dapat dipakai pada banyak alokasi. |
| F8 inventory_purchase_items | inventory_item_id | F2 inventory_items | Setiap baris pembelian menunjuk satu item inventaris; satu item dapat muncul pada banyak baris pembelian. |
| F13 stocktake_items | inventory_item_id | F2 inventory_items | Setiap baris stocktake menunjuk satu item inventaris; satu item dapat muncul pada banyak stocktake. |
| F15 inventory_adjustment_items | inventory_item_id | F2 inventory_items | Setiap baris penyesuaian menunjuk satu item inventaris; satu item dapat muncul pada banyak penyesuaian. |
| G6 receipt_documents | created_by_user_id nullable | A2 users | Dokumen dapat tidak memiliki user pembuat atau menunjuk satu user; satu user dapat membuat banyak dokumen. |

Referensi eksternal non-FK: E12 central_rule_id, E20 central_reward_id, E17 central_approval_id, E18 product_reference_id, H-L07/H-L08 announcement_id, H31 target_entity_id, dan H35 target_reference_id menunjuk identitas/payload pusat atau target heterogen. Tidak dibuat FK lintas database atau FK polimorfik palsu. Audit tipe, composite FK tenant-aware, UNIQUE/CHECK, index, dan referential action tetap terpisah.

## Addendum atribut fisik dan constraint — DOC-036 (11 Desember 2026)

Addendum ini menjadi pelengkap Data Dictionary dan mengesampingkan definisi lama yang bertentangan. Nama tabel/ownership tidak berubah.

### Domain C — candidate key dan source constraint
- C3: tambahkan candidate key UNIQUE(business_id,order_id,order_item_id,id).
- C7: tambahkan candidate key UNIQUE(business_id,order_id,order_item_id,id).
- C11: tambahkan candidate key UNIQUE(business_id,order_id,id).
- C15: tepat satu dari incident_id atau source_quality_check_id wajib terisi; kedua composite FK wajib mengikat business/order/item yang sama. Tidak boleh dua sumber atau tanpa sumber.

### Domain D — source mapping
- D16 TOP_UP: source_payment_id wajib, direction IN; PAYMENT: source_order_id wajib, direction OUT; REFUND: source_order_id wajib, direction IN; REVERSAL: reference_transaction_id wajib dan direction kebalikan asal; ADJUSTMENT: seluruh source FK NULL dan reason wajib.
- D19 TOP_UP: source_payment_id wajib, direction IN; PAYMENT: source_order_id wajib, direction OUT; REVERSAL: reference_transaction_id wajib dan direction kebalikan asal; ADJUSTMENT: seluruh source FK NULL dan reason wajib.
- D17/D19A COMPLETED masing-masing membuat tepat dua ledger rows OUT/IN dengan nominal sama dan FK transfer header yang sama. Transfer header + dua ledger rows satu transaksi.

### Domain F — cutoff stocktake
- F3: tambahkan movement_sequence INTEGER NOT NULL, monoton per (business_id,inventory_item_id), UNIQUE(business_id,inventory_item_id,movement_sequence).
- F13: tambahkan snapshot_movement_sequence INTEGER NOT NULL sebagai watermark per item yang termasuk dalam system_quantity_snapshot. Reconciliation wajib memperhitungkan movement setelah watermark.
- DEC-OPEN-04/05 tetap berlaku: belum ada metode valuasi atau unit conversion implisit.

### Domain H — announcement contract
- H-L07 central_announcement_cache: tambahkan content_hash, signing_key_id, signature_algorithm, dan content_signature; announcement_id+announcement_version tetap unique. Snapshot content/target immutable per version.
- H34 central_announcements: tambahkan announcement_version, content_format_version, content_hash, signing_key_id, signature_algorithm, content_signature, server_updated_at, withdrawn_at. Setiap perubahan konten membuat version baru.
- H35 announcement_targets: ganti target_reference_id polimorfik dengan nullable package_id, central_business_id, partner_id. CHECK target_type ALL/PACKAGE/BUSINESS/PARTNER harus memastikan tepat satu target FK sesuai tipe; ALL tidak memiliki target.
- H36 announcement_acknowledgements: partial unique untuk (announcement_id,announcement_version,central_business_id,user_reference_id) saat user_reference_id NOT NULL dan unique business-level (announcement_id,announcement_version,central_business_id) saat user_reference_id IS NULL.

### Domain G — storage semantics
- G14 storage_path adalah relative path di app-private storage; SAF URI bukan lokasi permanen file lampiran. Import harus copy+checksum sebelum metadata ACTIVE.

Seluruh constraint di atas adalah kontrak desain; TECH-VERIFY tetap membutuhkan DDL/schema aktual dan tes negatif/konkurensi.

### Domain D — batas reversal deposit/kredit (DEC-108)
- D16/D19 REVERSAL adalah reversal penuh pada MVP: amount sama dengan transaksi asal, direction kebalikan, dan deposit_id/credit_id serta business_id sama.
- Partial UNIQUE (business_id,reference_transaction_id) untuk baris REVERSAL mencegah transaksi asal direversal lebih dari sekali.
- Reversal hanya untuk transaksi asal yang belum direversal. Partial/multiple reversal memerlukan tabel alokasi/model baru dan keputusan eksplisit.

### Domain G — document number and receipt source (DEC-111)
- G3 allocation is monotonic per business/document_type/period_key. Number allocation and source document insert are one transaction; committed numbers are never reused. Gaps are allowed. Do not expose a number before commit.
- G6 supports only ORDER_RECEIPT with order_id as its sole source and PAYMENT_RECEIPT with payment_id as its sole source. document_type OTHER is prohibited until an explicit source FK and whitelist are added.

### Domain D — customer balance ledger vs cash ledger
D16/D19 tidak membuat D7/D8. TOP_UP hanya mereferensikan D3 payment yang sudah diposting; PAYMENT mengurangi saldo deposit/credit untuk order; D17/D19A hanya memindahkan saldo antar akun pelanggan. D16 REFUND mengembalikan nilai ke saldo deposit (IN), bukan refund kas. Refund kas nyata tetap melalui D12 dan posting finansialnya. Reversal/adjustment saldo pelanggan tidak otomatis membuat cash posting kedua.

### Domain D — transaction_type TRANSFER pada D16/D19 (DEC-108)
- Tambahkan TRANSFER pada enum D16 dan D19. D16 TRANSFER mewajibkan deposit_transfer_id; D19 TRANSFER mewajibkan credit_transfer_id. Setiap transfer header COMPLETED memiliki tepat dua baris TRANSFER: satu OUT dari sumber dan satu IN ke tujuan, amount identik, satu transaksi atomik. Source payment/order/reversal NULL. Transfer tidak membuat D7/D8.

### Domain D — D5/D6 allocation to D16/D19 ledger
- D5 payment_deposit_allocations menunjuk D16 TOP_UP melalui deposit_transaction_id; business_id/payment_id/source_payment_id dan allocated_amount/amount harus cocok. UNIQUE(business_id,deposit_transaction_id) mencegah ledger top-up dialokasikan dua kali.
- D6 payment_credit_allocations menunjuk D19 TOP_UP melalui credit_transaction_id; business_id/payment_id/source_payment_id dan allocated_amount/amount harus cocok. UNIQUE(business_id,credit_transaction_id) mencegah ledger top-up dialokasikan dua kali.
- D16 TOP_UP partial UNIQUE (business_id,source_payment_id,deposit_id); D19 TOP_UP partial UNIQUE (business_id,source_payment_id,credit_id), agar satu payment dapat dibagi ke beberapa akun tetapi tidak menggandakan top-up pada akun yang sama.
- Konfirmasi payment/settlement, allocation D5/D6, dan ledger top-up D16/D19 satu transaksi atomik; tidak ada D7/D8 kedua.

## Addendum implementasi SQLite lokal A/B/C/D/G — DOC-037 (11 Desember 2026)

- **Room migration — status historis DOC-037 telah digantikan (15 Desember 2026):** Room v11 adalah baseline aktif setelah C16 (DEC-156). Urutan aktif berikutnya adalah v11→v12 Domain D; v12→v13 G1/G2; v13→v14 G4/G5/G6/G14, pembaruan allowlist trigger G3, serta seed template ORDER_RECEIPT dan PAYMENT_RECEIPT. Rincian normatif, seed, guard, dan acceptance mengikuti `DATABASE_PHYSICAL_SPECIFICATION.md` bagian “Baseline aktif dan urutan migration terkini”. Jangan memakai rencana lama v8→v12 sebagai urutan aktif. Room v1→v11 adalah histori yang tidak boleh dinomori ulang atau diubah. Migration yang direncanakan tidak otomatis berarti sudah diimplementasikan atau TECH-VERIFIED; bukti schema, upgrade nyata, tes negatif/rollback, dan uji perangkat tetap wajib.
- A7: status SKIPPED diputuskan memiliki completed_at sebagai waktu skip; NOT_STARTED/IN_PROGRESS tidak boleh memiliki completed_at.
- B1 normalized_name: Unicode NFKC + trim + collapse whitespace + locale-independent lowercase/case-fold; tanda baca dan diakritik dipertahankan. normalized_phone: digit Unicode→ASCII, hapus separator, pertahankan satu + di awal; jangan infer kode negara.
- B10 idempotency key sama + payload_hash sama berarti dedupe; key sama + hash berbeda berarti conflict.
- B8 service_variants memperoleh candidate key UNIQUE(business_id,service_id,id) untuk composite FK order_items.
- D21 account_transfers memperoleh idempotency_key NOT NULL + UNIQUE(business_id,idempotency_key).
- D22 owner_funding_transactions: CAPITAL_RETURN dibatasi kontribusi modal bersih per owner/business; OWNER_LOAN_REPAYMENT dibatasi pinjaman bersih per owner/business. Perhitungan memakai transaksi POSTED dan dilakukan atomik.
- D5.payment_deposit_allocations.deposit_transaction_id dan D6.payment_credit_allocations.credit_transaction_id harus UNIQUE per tenant dan FK DEFERRABLE INITIALLY DEFERRED ke D16/D19 agar pasangan allocation+TOP_UP satu transaksi.
- D20 supplier_payments ditunda sampai F6 suppliers tersedia. D7 supplier_payment_id dicadangkan, tetapi posting SUPPLIER_PAYMENT ditolak sampai FK D20 ditambahkan melalui migration rebuild.
- G22 backup_files memperoleh attachment_id nullable dengan composite FK ke G14 attachments. Baris file_category ATTACHMENT wajib menunjuk attachment_id; kategori lain wajib NULL. Ini membuat kelengkapan backup FULL dapat diverifikasi.
- G21–G23 backup/restore mengikuti DEC-164/165/166: arsip lintas perangkat memakai password pengguna, AES-256-GCM + PBKDF2-HMAC-SHA256; iterasi KDF ditentukan melalui benchmark perangkat minimum. Password tidak disimpan aplikasi. Backup otomatis maksimal 7 harian; SAF manual dikecualikan dari retensi otomatis. Restore hanya menerima schema sama/lebih lama dengan migration lengkap dan wajib staging/safe activation. Ini keputusan kebijakan; Room entity/DDL, migration, dan test M6 tetap harus diverifikasi/diimplementasikan.
- G13 promotion_communication_id tetap NULL sampai E26 tersedia; tidak boleh menyimpan ID tanpa FK.
- G18/G19 ditunda sampai parent F19/F22 tersedia.
- G3 sequence: increment dan insert source document satu transaksi; implementasi tidak boleh bergantung pada SQLite RETURNING sebelum versi SQLite minimum perangkat dibuktikan.

Status: keputusan teknis lokal di atas APPROVED-USER (delegated technical recommendation). DDL/Room migration masih harus dibuktikan lewat TECH-VERIFY.


## Addendum kontrak fisik Domain B — 11 Desember 2026

Untuk menghilangkan konflik/ketidaklengkapan yang menghalangi implementasi, gunakan [DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md](./DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md) sebagai kontrak normatif untuk scope migration 6→7, tenant-aware composite FK, CHECK/UNIQUE, normalisasi, formula integer, indeks, append-only, atomicity, dan acceptance. Koreksi B2: `created_by_user_id` wajib untuk catatan baru; ketentuan nullable historis digantikan karena bertentangan dengan aturan eksplisit bahwa catatan harus memiliki pembuat. B5/B14/B15 tetap terdaftar tetapi ditunda dan tidak masuk migration MVP. Spesifikasi ini belum membuktikan DDL/Room implementation atau TECH-VERIFY PASS.


## Addendum keputusan loyalty — DEC-147/148 (14 Desember 2026)

Uraian earning poin pelanggan/mitra dan redemption pada kelompok E tetap dipertahankan sebagai rancangan kapabilitas jangka panjang. DEC-147 menunda customer/partner earning dan redemption ke milestone Domain E setelah MVP; DEC-148 menunda point earning dari credit-to-perfume exchange. E6/E7/E16/E17 dan tabel loyalty/reward terkait tidak dipromosikan ke MVP Core oleh keputusan ini. M4 hanya menyimpan fakta full handover di C11/C12 dan B10; tidak ada point grant/ledger/redeem pada rilis MVP awal. Formula, eligibility, expiry, reversal, approval, dan idempotency wajib difinalkan sebelum milestone loyalty.

## Addendum C16 — order_handover_cancellations (DEC-156, 15 Desember 2026)

Identitas: C16, Domain C / LOCAL SQLite Room, MVP Inti. C16 adalah koreksi terkontrol setelah schema v10, bukan bagian dari 13 tabel C pada migration v9→v10.

| Kolom | Tipe | Nullability | Kontrak |
|---|---|---|---|
| id | TEXT | NOT NULL | UUID primary key; UNIQUE bersama business_id |
| business_id | TEXT | NOT NULL | Tenant pemilik record |
| handover_id | TEXT | NOT NULL | Referensi C11 order_handovers |
| idempotency_key | TEXT | NOT NULL | Key command pembatalan; unik per business |
| payload_hash | TEXT | NOT NULL | SHA-256 lowercase hex, tepat 64 karakter |
| reason | TEXT | NOT NULL | Alasan pembatalan; tidak kosong setelah trim |
| cancelled_by_user_id | TEXT | NOT NULL | Aktor A2 yang melakukan pembatalan |
| created_at | INTEGER | NOT NULL | UTC Unix milliseconds |

Constraint normatif:
- PK id; UNIQUE (business_id,id).
- UNIQUE (business_id,idempotency_key).
- UNIQUE (business_id,handover_id), karena C11 COMPLETED→CANCELLED bersifat terminal dan hanya satu pembatalan berhasil per handover.
- Composite FK (business_id,handover_id) → C11 (business_id,id).
- Composite FK (business_id,cancelled_by_user_id) → A2 (business_id,id).
- FK RESTRICT. Candidate key parent wajib diverifikasi pada schema v10 sebelum DDL v11; jika tidak tersedia, hentikan implementasi dan selaraskan parent key, jangan melemahkan FK tenant-aware.
- Validasi database pada Room v11 (melalui **managed validation triggers**, bukan SQL table-level `CHECK` constraint): `payload_hash` panjang 64 karakter `0-9a-f`, kolom `id`/`business_id`/`handover_id`/`idempotency_key`/`reason`/`cancelled_by_user_id` nonblank setelah trim/whitespace normalization, serta `created_at` integer non-negatif.
- Append-only: UPDATE dan DELETE ditolak oleh managed trigger database (`trg_c16_order_handover_cancellations_no_update`, `trg_c16_order_handover_cancellations_no_delete`).
- Indeks tambahan hanya berdasarkan query nyata; jangan menduplikasi indeks UNIQUE.

Transaksi pembatalan: validasi tenant, actor aktif, session/permission OWNER/A3, reason, dan payload; hitung hash sesuai DEC-146; cari key; klasifikasikan replay/conflict; pastikan C11 masih COMPLETED; insert C16; ubah C11 menjadi CANCELLED; hitung ulang agregat C12; perbarui C3/C4 dan B10; tulis A6 audit; commit. Semua satu transaksi. Jika race/constraint conflict, baca ulang C16 untuk klasifikasi; jangan mengulang side effect.

Hasil command: IdempotentReplay untuk key/hash sama; IdempotencyConflict untuk key sama/hash berbeda; StateConflict untuk key berbeda ketika handover sudah dibatalkan. Replay tetap harus memvalidasi tenant dan otorisasi pemanggil. Tidak ada C16 untuk transaksi gagal/rollback. A6 tetap audit trail satu kali, bukan idempotency store.

Status implementasi: C16 Entity/DAO/repository, migration v10→v11, schema export v11, dan automated test telah ditambahkan pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 SUCCESS. Physical migration acceptance pada database v10 nyata dan uji tablet tetap OPEN.


**Koreksi status C16 — 15 Desember 2026:** spesifikasi DEC-156 telah direalisasikan pada Room v11. CI #710 pada commit `06ca833698151a295256113654a1daaa6d8a6e4a` sukses. Jangan menafsirkan status CI sebagai bukti migrasi fisik atau acceptance perangkat.

## Addendum field-level Domain D — D3A/D3/D4 (DEC-158/159)

Definisi kolom kanonis tambahan:
- D3A payment_settlements: tambahkan payload_hash TEXT NOT NULL, SHA-256 lowercase 64 hex; settlement_number memakai G3 SETTLEMENT.
- D3 payments: tambahkan payload_hash TEXT NOT NULL, SHA-256 lowercase 64 hex; payment_number memakai G3 PAYMENT.
- D4 payment_order_allocations: tambahkan allocation_status TEXT NOT NULL (PENDING, CONFIRMED, REJECTED, REVERSED), approval_required INTEGER NOT NULL (0/1), requested_by_user_id TEXT NOT NULL FK A2, approved_by_user_id TEXT nullable FK A2, approved_at INTEGER nullable, approval_reason TEXT nullable. Tambahkan UNIQUE(business_id,payment_id,order_id). D4 PENDING menahan reservasi nominal tetapi tidak masuk payment_status. D4 CONFIRMED masuk kalkulasi DEC-149. D4 REJECTED/REVERSED tidak dihitung dan melepas reservasi sesuai transaksi koreksi.
- CHECK awal DEC-158 untuk approval_required=0 kemudian disempurnakan oleh DEC-160: status CONFIRMED atau REVERSED diperbolehkan dengan approver fields NULL. approval_required=1: PENDING hanya requester; CONFIRMED/REJECTED memerlukan approver, timestamp, approval_reason non-empty; REVERSED memerlukan reversal_reason non-empty dan audit A6. Field reversal_reason adalah alasan koreksi tersendiri, bukan pengganti approval_reason.
- Bila payer terdaftar sama dengan B10.customer_id, approval_required=0. Bila payer berbeda atau payer pihak ketiga/OTHER, approval_required=1 dan Owner approval wajib. M5-A menolak kondisi lintas pelanggan; M5-B mengaktifkannya.
- PENDING allocation tidak mengubah B10.payment_status, tetapi nominalnya direservasi pada batas agregat payment/order. Approval/rejection, D4 state, A6 audit, settlement state, dan recalculation harus atomik.


## Addendum koreksi fisik Domain D/G — 15 Desember 2026

Artefak SQL rekonstruksi `docs/sqlite/domain_d_schema_reconstruction.sql` dan `docs/sqlite/domain_g_schema_reconstruction.sql` telah dikoreksi agar mencerminkan keputusan terbaru. Keduanya tetap baseline rekonstruksi untuk audit desktop, bukan migration Room atau schema export.

- D3A/D3 payload_hash SHA-256 lowercase 64 hex.
- D4 menyimpan approval state, requester/approver, approval reason, reversal reason, UNIQUE payment/order, dan dua actor FK tenant-aware.
- D16/D19 menerima TRANSFER dengan source shape khusus; transfer D17/D19A menghasilkan pasangan OUT/IN, reversal penuh satu kali, dan tidak membuat D7/D8.
- D5/D6 unique one-to-one terhadap TOP_UP; source-payment + deposit/credit mencegah retry top-up ganda.
- G4/G6 MVP hanya ORDER_RECEIPT/PAYMENT_RECEIPT. G5 version order/interval dan G6 template/source/payment confirmation diperketat.
- G1/G2 current/history version ordering, actor OWNER aktif, append-only, dan current/history pairing diperketat.
- G3 trigger allowlist mencerminkan DEC-157 pada rekonstruksi terkini; migration v7→v8 tetap immutable dan perubahan aktual direncanakan pada v13→v14.

Belum ada hasil eksekusi ulang validator setelah koreksi ini. Semua angka hitungan objek SQL dari laporan lama harus dianggap historis sampai validator dijalankan ulang. Room v11, migration v11→v12/v12→v13/v13→v14, schema export, dan uji fisik tetap OPEN.

## Addendum constraint D4/D7 dan seed minimum — DEC-160/161/162

- D4 menambahkan `reversal_reason` nullable; wajib non-empty saat allocation_status=REVERSED. Source/payment/order/amount/requester/approval mode immutable. Jika sebelumnya CONFIRMED, approved_by_user_id, approved_at, dan approval_reason dipertahankan pada reversal.
- D4 approval_required=0 mengizinkan allocation_status CONFIRMED/REVERSED dengan approver fields NULL. approval_required=1: PENDING hanya requester; CONFIRMED/REJECTED memerlukan approver, timestamp, reason; REVERSED memerlukan reason/A6 audit dan mempertahankan approval historis. PENDING+CONFIRMED mereservasi nominal; hanya CONFIRMED masuk B10.payment_status.
- D7.supplier_payment_id pada v11→v12 adalah nullable reserved tanpa FK karena D20 belum ada. DB guard wajib menolak non-NULL sampai F6/D20 migration masa depan menambahkan composite FK. D20 tidak boleh dibuat placeholder.
- v11→v12 seed akun CASH_MAIN dan metode CASH aktif per business. v13→v14 seed template G4/G5 version 1 untuk ORDER_RECEIPT dan PAYMENT_RECEIPT. Seed konfigurasi bukan transaksi dummy.
- D17 customer_deposit_transfers memakai G3 DEPOSIT_TRANSFER untuk transfer_number; D19A memakai CREDIT_TRANSFER; D21 memakai ACCOUNT_TRANSFER; D8A memakai ACCOUNT_ADJUSTMENT; D22 memakai OWNER_FUNDING; D23 memakai CASH_COUNT; D13 memakai RECEIVABLE; D12 memakai REFUND; D10 memakai EXPENSE; D20 memakai SUPPLIER_PAYMENT setelah F6.


## Addendum D17 sequence field — DEC-157 / DEC-163

D17 customer_deposit_transfers menambahkan transfer_number TEXT NOT NULL, UNIQUE(business_id,transfer_number), dialokasikan melalui G3 document_type=DEPOSIT_TRANSFER dengan konfigurasi kanonis terkunci DEC-163 (`prefix='DTR'`, `padding_length=6`, `reset_policy='NEVER'`, contoh `DTR-000001`, non-overridable, tidak memakai default `ORDER`). Nomor dialokasikan dalam transaksi yang sama dengan header transfer; retry menggunakan idempotency_key yang sama tidak mengonsumsi nomor baru. G3 sequence yang sudah committed tidak boleh dipakai ulang. Note: contoh `'DTR-000001'` pada validator SQL lama bukan sumber keputusan; sumber kanonis adalah DEC-163.


## Addendum keputusan nomor pelanggan — DEC-139 (15 Desember 2026)

Kontrak kanonis B1 `customers.customer_number`:
- Kolom nullable; `NULL` berarti pelanggan belum diberi nomor.
- Tidak ada auto-generation, allocator, counter, prefix, fallback, atau auto-fill. Pembuatan pelanggan tidak boleh mengisi nomor otomatis.
- Hanya akun OWNER aktif pada tenant yang sama boleh menetapkan, mengganti, atau mengosongkan nomor. Staff hanya boleh melihat.
- Nilai non-NULL unik dalam satu `business_id`; validasi duplikat dan penyimpanan harus atomik serta tenant-scoped.
- Catat actor, timestamp, nilai lama/baru, dan reason pada audit.
- **Status schema/migration OPEN:** perubahan fisik B1 dan migration Room belum dialokasikan versi/slot. Jangan menebak versi dan jangan menyisipkan perubahan ke migration v11→v12, v12→v13, atau v13→v14. Tentukan migration tersendiri setelah audit schema aktual; jangan mengubah histori v1→v11.
