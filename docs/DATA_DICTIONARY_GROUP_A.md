> **Status verifikasi 2026-12-10:** dokumen ini adalah snapshot pendukung non-kanonis Domain A dan dapat tertinggal dari DATA_DICTIONARY_FINAL.md. Dokumen ini bukan mirror yang dijamin identik dan tidak boleh menjadi sumber implementasi atau otoritas field. Gunakan DATA_DICTIONARY_FINAL.md sebagai satu-satunya acuan kolom, tipe, nullability, default, dan ketentuan aktif. A1–A7 dan A11 adalah identitas fisik Domain A; A8–A10 hanya pointer legacy ke G1–G3 dan bukan tabel A terpisah. A11 business_security_settings disahkan melalui DEC-085. Jika ada perbedaan, Data Dictionary Final dan Decision Register terbaru yang berlaku.

# Tahap 8 — Kamus Data Final

## Kelompok A: Identitas Usaha, Pengguna, dan Hak Akses

Dokumen ini menerjemahkan ERD Induk menjadi spesifikasi struktur tabel. Setiap tabel mempunyai definisi kolom untuk menjadi dasar implementasi Room Entity dan database server tanpa menebak-nebak.

**Standar umum**
- UUID v4 sebagai ID.
- Timestamp UTC Unix milliseconds.
- Uang rupiah menggunakan INTEGER.
- Seluruh tabel operasional lokal diisolasi berdasarkan `business_id`.

## A1. `businesses`

**Identitas utama usaha**

Menyimpan identitas usaha yang menggunakan aplikasi.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| central_business_id | TEXT | Nullable, ID usaha di server |
| business_name | TEXT | Wajib |
| owner_name | TEXT | Wajib |
| owner_phone | TEXT | Nullable |
| business_address | TEXT | Nullable |
| business_status | TEXT | ACTIVE, INACTIVE, SUSPENDED |
| registration_status | TEXT | LOCAL_ONLY, PENDING, VERIFIED, REJECTED |
| identity_verified_at | INTEGER | Nullable |
| business_timezone | TEXT | Default Asia/Jakarta |
| created_at | INTEGER | Wajib |
| updated_at | INTEGER | Wajib |

**Aturan**
- Satu instalasi lokal mempunyai satu usaha utama pada MVP.
- `central_business_id` tidak boleh dibuat sendiri oleh aplikasi sebelum server mengonfirmasinya.
- Status lokal dan status lisensi tidak boleh disatukan.
- Penghapusan usaha tidak boleh menghapus histori transaksi secara otomatis.

**Catatan arsitektur:** `businesses` adalah identitas operasional lokal. Identitas pusat tetap berada pada `central_businesses`.

## A2. `users`

**Akun pemilik dan karyawan**

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | FK ke businesses |
| display_name | TEXT | Wajib |
| phone | TEXT | Nullable |
| pin_hash | TEXT | Wajib |
| pin_salt | TEXT | Wajib |
| role | TEXT | OWNER atau EMPLOYEE |
| status | TEXT | ACTIVE atau INACTIVE |
| created_at | INTEGER | Wajib |
| last_login_at | INTEGER | Nullable |

**Constraint**
- UNIQUE `(business_id, id)`.
- Composite FK ke `businesses`.
- Setiap usaha harus mempunyai minimal satu pemilik aktif.
- Nomor telepon tidak menjadi identitas unik pengguna.
- PIN tidak boleh disimpan dalam bentuk teks biasa atau hash cepat tanpa KDF.

**Keamanan PIN:** gunakan KDF yang sesuai untuk autentikasi lokal, dengan salt acak per pengguna dan parameter yang diuji pada perangkat Android kelas 4 GB RAM.

## A3. `user_permissions`

**Pengaturan izin individual**

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | Wajib |
| user_id | TEXT | FK ke users |
| permission_code | TEXT | Wajib |
| is_allowed | INTEGER | 0 atau 1 |
| created_at | INTEGER | Wajib |
| updated_at | INTEGER | Wajib |

**Constraint**
- UNIQUE `(business_id, user_id, permission_code)`.
- Composite FK `(business_id, user_id)` ke users.
- Izin sensitif menggunakan prinsip default-deny.

**Contoh `permission_code`**
- `ORDER_CREATE`
- `ORDER_EDIT`
- `ORDER_CANCEL`
- `PAYMENT_RECEIVE`
- `PAYMENT_REFUND_REQUEST`
- `CUSTOMER_VIEW`
- `INVENTORY_ADJUST`
- `REPORT_VIEW`
- `SETTINGS_MANAGE`

**Penting:** izin karyawan tidak boleh memberikan kewenangan mengubah saldo kredit atau poin secara langsung. Persetujuan pusat tetap wajib untuk tindakan ekonomi yang memang memerlukannya.

## A4. `user_sessions`

**MVP Inti**

Mencatat sesi penggunaan akun pada perangkat lokal.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | Wajib |
| user_id | TEXT | FK ke users |
| device_id | TEXT | FK ke registered_devices |
| started_at | INTEGER | Wajib |
| last_activity_at | INTEGER | Wajib |
| locked_at | INTEGER | Nullable |
| ended_at | INTEGER | Nullable |
| status | TEXT | ACTIVE, LOCKED, ENDED |

**Aturan**
- Satu pengguna dapat memiliki banyak histori sesi.
- Satu sesi hanya mempunyai satu pengguna dan satu perangkat.
- Sesi berakhir ketika logout atau dinyatakan tidak aktif berdasarkan kebijakan.
- PIN tetap diperlukan untuk membuka sesi yang terkunci sesuai kebijakan keamanan.

## A5. `registered_devices`

**MVP Inti**

Mencatat perangkat yang terdaftar pada instalasi usaha.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | FK ke businesses |
| device_name | TEXT | Wajib |
| device_type | TEXT | PHONE, TABLET, OTHER |
| app_installation_id | TEXT | Wajib |
| central_device_id | TEXT | Nullable |
| is_primary | INTEGER | 0 atau 1 |
| status | TEXT | ACTIVE, REVOKED, REPLACED |
| registered_at | INTEGER | Wajib |
| last_seen_at | INTEGER | Nullable |

**Constraint**
- UNIQUE `(business_id, id)`.
- UNIQUE `(business_id, app_installation_id)`.
- Maksimal satu perangkat utama aktif pada MVP.

Jangan menggunakan IMEI atau identitas perangkat sensitif sebagai kunci utama. `app_installation_id` harus dibuat oleh aplikasi dan dapat diganti melalui prosedur registrasi perangkat.

## A6. `audit_logs`

**Histori tindakan penting**

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | Wajib |
| actor_user_id | TEXT | Nullable |
| actor_type | TEXT | USER, SYSTEM, ADMIN |
| action | TEXT | Wajib |
| entity_type | TEXT | Wajib |
| entity_id | TEXT | Wajib |
| before_data | TEXT | Nullable |
| after_data | TEXT | Nullable |
| reason | TEXT | Nullable |
| device_id | TEXT | Nullable |
| correlation_id | TEXT | Nullable |
| created_at | INTEGER | Wajib |

**Aturan**
- Audit log bersifat append-only.
- Tidak boleh diedit atau dihapus melalui aplikasi biasa.
- `before_data` dan `after_data` harus menggunakan format terstruktur dan berversi.
- Jangan memasukkan PIN, token, password, atau kunci enkripsi.
- `entity_type` dan `entity_id` hanya untuk penelusuran audit, bukan pengganti foreign key transaksi.

Untuk mendeteksi perubahan tidak sah, rancangan dapat menggunakan hash chain. Namun hash chain lokal bukan jaminan mutlak terhadap manipulasi perangkat yang sudah dikuasai penyerang.

## A7. `onboarding_progress`

**MVP Inti**

Menyimpan kemajuan pengaturan awal usaha.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | FK ke businesses |
| step_code | TEXT | Wajib |
| status | TEXT | NOT_STARTED, IN_PROGRESS, COMPLETED, SKIPPED |
| completed_at | INTEGER | Nullable |
| updated_at | INTEGER | Wajib |

**Constraint**
- UNIQUE `(business_id, step_code)`.

**Contoh langkah**
- `BUSINESS_PROFILE`
- `SERVICE_SETUP`
- `PRODUCTION_SETUP`
- `FINANCE_SETUP`
- `STAFF_SETUP`
- `RECEIPT_SETUP`
- `BACKUP_SETUP`

Pengguna boleh menyimpan progres dan melanjutkan nanti. Pengaturan opsional boleh dilewati.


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

## A8. Legacy duplicate pointer — `business_settings` (lihat G1; bukan tabel A terpisah)

**MVP Inti**

Menyimpan pengaturan usaha yang berlaku saat ini.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | FK ke businesses |
| setting_key | TEXT | Wajib |
| setting_value | TEXT | Wajib |
| value_type | TEXT | STRING, INTEGER, BOOLEAN, JSON |
| updated_by_user_id | TEXT | Nullable |
| updated_at | INTEGER | Wajib |

**Constraint**
- UNIQUE `(business_id, setting_key)`.
- Composite FK untuk `updated_by_user_id`.

**Contoh pengaturan**
- zona waktu;
- mata uang;
- kebijakan penyerahan;
- pengaturan pengingat;
- tema tampilan;
- konfigurasi operasional sederhana.

Jangan menaruh seluruh konfigurasi bisnis sebagai satu JSON besar. Pengaturan yang membutuhkan relasi, histori, atau validasi khusus tetap menggunakan tabel domain masing-masing.

## A9. Legacy duplicate pointer — `business_setting_versions` (lihat G2; bukan tabel A terpisah)

**MVP Inti**

Mencatat versi historis pengaturan yang berdampak terhadap transaksi atau operasional.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | Wajib |
| setting_key | TEXT | Wajib |
| version_number | INTEGER | Wajib |
| setting_value | TEXT | Wajib |
| effective_from | INTEGER | Wajib |
| effective_until | INTEGER | Nullable |
| created_by_user_id | TEXT | Nullable |
| created_at | INTEGER | Wajib |

**Constraint**
- UNIQUE `(business_id, setting_key, version_number)`.
- Versi historis tidak boleh ditimpa.
- Periode berlaku tidak boleh tumpang tindih untuk pengaturan yang hanya boleh memiliki satu versi aktif.
- Transaksi menyimpan referensi versi yang digunakan jika pengaturan tersebut memengaruhi perhitungan.

## A10. Legacy duplicate pointer — `document_number_sequences` (lihat G3; bukan tabel A terpisah)

**MVP Inti**

Mengatur nomor dokumen yang ditampilkan kepada pengguna.

| Kolom | Tipe | Ketentuan |
|---|---|---|
| id | TEXT | PK, UUID |
| business_id | TEXT | FK ke businesses |
| document_type | TEXT | ORDER, RECEIPT, OTHER |
| period_key | TEXT | Wajib, gunakan '' jika tanpa periode |
| prefix | TEXT | Nullable |
| last_number | INTEGER | Default 0 |
| number_width | INTEGER | Default sesuai konfigurasi |
| updated_at | INTEGER | Wajib |

**Constraint**
- UNIQUE `(business_id, document_type, period_key)`.
- `last_number` tidak boleh negatif.
- Pengambilan nomor harus dilakukan atomik.
- Nomor yang sudah pernah dipakai tidak boleh digunakan ulang, termasuk nomor pesanan yang dibatalkan.

**Contoh nomor pesanan**
```text
ORD-202612-000001
ORD-202612-000002
ORD-202612-000003
```

Nomor internal UUID tetap terpisah dari nomor dokumen yang dibaca pengguna.

## 8.11. Ringkasan relasi Kelompok A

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

## 8.12. Temuan audit Kelompok A

Ada tiga hal yang harus diperhatikan ketika implementasi nanti:

- Pemilik usaha tidak boleh terkunci keluar. Sistem harus menjamin setidaknya satu akun OWNER aktif, termasuk ketika akun pemilik lain dinonaktifkan.
- Nomor dokumen harus tahan terhadap aplikasi yang berhenti mendadak. Pengambilan nomor dan penyimpanan pesanan harus dirancang agar tidak menghasilkan nomor ganda.
- Pengaturan historis tidak boleh tertimpa. Perubahan harga dan aturan operasional harus menggunakan versi atau snapshot yang sesuai.

## Ringkasan Kelompok A

**10 tabel diperinci.**

Spesifikasi kolom, tipe data, relasi, dan aturan utama sudah disusun. Belum menjadi SQL final atau Room Entity.

**Berikutnya dalam dokumen kamus data:** Kelompok B — Pelanggan, Layanan, Tarif, Pesanan, dan Revisi.

Kelompok ini sangat penting karena menjadi pusat transaksi aplikasi. Kita akan memastikan perhitungan harga, berat aktual, berat tagihan, diskon, biaya tambahan, dan revisi pesanan tidak menimbulkan ketidaksesuaian antara nota, pembayaran, dan laporan.

---

**Status dokumen:** sumber spesifikasi Kelompok A yang diberikan pengguna. Belum memuat penerapan koreksi hasil audit dan belum menjadi instruksi implementasi database.
