# Audit Pemulihan DDL — Temuan dari Transkrip Asli

**Status dokumen:** hasil penelusuran awal; belum merupakan DDL final atau skema siap migrasi.  
**Sumber primer:** ekspor ChatGPT pengguna, percakapan `Rancang Aplikasi Laundry (10), (17), (20), (24), (26), (28)–(32)`.  
**Aturan:** contoh SQL dari percakapan lama dipertahankan sebagai bukti historis, bukan otomatis dianggap keputusan final.

## 1. Hasil pemulihan awal

Transkrip memuat beberapa tingkat artefak yang harus dibedakan:

1. Contoh SQL parsial untuk menjelaskan composite foreign key.
2. Contoh constraint dan index.
3. Blueprint SQL untuk sebagian domain.
4. Kandidat DDL SQLite Domain A (7 tabel) yang paling eksplisit.
5. DDL PostgreSQL server pusat untuk sebagian tabel.
6. Rancangan kolom/relasi yang belum pernah diterjemahkan menjadi DDL lengkap.

Dengan demikian, pernyataan bahwa “DDL tidak pernah dibahas” adalah keliru. Namun, pernyataan bahwa “seluruh DDL 172 tabel sudah lengkap dan final” juga tidak didukung transkrip.

## 2. Bukti SQL yang ditemukan

| Percakapan | Isi SQL yang ditemukan | Penilaian |
|---|---|---|
| Rancang Aplikasi Laundry (10), 7 Des 2026 | Contoh `CREATE TABLE customers` dan `orders` dengan composite FK | Contoh prinsip, bukan skema lengkap |
| (17), 7 Des 2026 | Composite FK, partial unique index untuk template nota dan langganan, contoh CHECK | Standar constraint/index |
| (20), 7 Des 2026 | Contoh `customers` dan `customer_notes` | Contoh FK tenant |
| (24), 7 Des 2026 | `PRAGMA integrity_check` dan `PRAGMA foreign_key_check` | Perintah validasi SQLite |
| (26), 7 Des 2026 | DDL beberapa tabel lokal dan server: businesses, users, user_permissions, registered_devices, audit_logs, business_registrations, central_businesses, subscription_packages, package_features, package_feature_assignments, customers, services, orders, order_items, financial_accounts, payments; serta beberapa index unik | Blueprint SQL parsial lintas domain |
| (28)–(31), 7–8 Des 2026 | Index pesanan, binding aktif, alokasi pembayaran, pergerakan stok; contoh struktur order/order_items/customers | Potongan SQL/index yang perlu dicocokkan |
| (32), 8 Des 2026 | Kandidat DDL SQLite Domain A dengan PRAGMA FK, 7 tabel dan index | Kandidat paling eksplisit untuk M1; belum FROZEN |

## 3. DDL Domain A yang pernah ditulis

Percakapan (32) memuat kandidat SQLite untuk tujuh tabel:

- `businesses`
- `users`
- `user_permissions`
- `registered_devices`
- `user_sessions`
- `audit_logs`
- `onboarding_progress`

Index yang dicantumkan:

- `idx_users_business_status`
- `idx_user_permissions_user`
- `idx_sessions_user_expiry`
- `idx_devices_business_status`
- `idx_audit_business_time`
- `idx_audit_entity`

DDL tersebut secara eksplisit diberi status DRAFT dan belum FROZEN. Catatan yang belum selesai di transkrip mencakup onboarding_progress (satu baris terkini vs histori), mekanisme autentikasi/sesi, stabilitas identitas perangkat, sanitasi snapshot audit, katalog izin, dan semantik central_business_id.

## 4. Konflik dan inkonsistensi yang ditemukan

Hal berikut tidak boleh diselesaikan dengan menimpa salah satu versi secara diam-diam.

| ID | Konflik | Bukti / dampak | Tindakan |
|---|---|---|---|
| DDL-01 | Standar waktu dalam transkrip tidak konsisten: blueprint (26) memakai INTEGER epoch milliseconds, sedangkan Paket DDL M1 (32) secara eksplisit menetapkan ISO-8601 dan memakai TEXT | Room aktif memakai Long/INTEGER; kandidat (32) tidak kompatibel langsung, tetapi blueprint (26) justru sejalan | Jangan menyatakan satu standar historis sebagai konsensus; tetapkan standar implementasi berdasarkan Room aktif dan kontrak API |
| DDL-02 | Model pemilik berbeda: beberapa rancangan menyimpan owner_name/owner_phone di businesses; rancangan lain mengaitkan pemilik melalui users | Potensi duplikasi identitas dan relasi melingkar | Gunakan users sebagai akun; bedakan kontak usaha yang memang bukan identitas akun |
| DDL-03 | Komposisi Domain A berbeda: inventaris lama memuat 10 tabel, audit berikutnya menetapkan 7 tabel dan memindahkan pengaturan ke Domain G | Risiko hitungan dan cakupan tidak konsisten | Jadikan inventaris kanonis terbaru sebagai dasar; catat pemindahan tabel |
| DDL-04 | Inventaris keseluruhan berubah: beberapa bagian menyebut 139/140 tabel lokal dan 171/172 total | Total tidak dapat dipakai sebagai angka final sebelum rekonsiliasi tabel | Buat daftar nama tabel unik per domain dan hitung ulang |
| DDL-05 | Composite FK digunakan pada beberapa contoh, tetapi tidak konsisten di semua DDL yang ditulis | Isolasi tenant dapat gagal jika FK hanya memeriksa ID | Audit semua relasi lokal lintas entitas agar memakai (business_id, parent_id) |
| DDL-06 | Audit log memakai entity_type/entity_id sebagai referensi logis, sementara beberapa relasi lain mengharuskan FK nyata | Relasi polimorfik tidak bisa menjamin integritas referensial | Pertahankan referensi logis hanya untuk target audit; gunakan FK nyata untuk transaksi/domain penting |
| DDL-07 | Struktur sesi hanya mencatat issued_at/expires_at/revoked_at pada kandidat terakhir | Belum cukup untuk mengunci sesi, pergantian pengguna, atau mencabut sesi secara aman | Cocokkan dengan aturan session lifecycle dan implementasi autentikasi |
| DDL-08 | device_fingerprint_hash dan aturan perangkat utama belum lengkap | Hardware identifier Android dapat tidak stabil/terbatas | Gunakan installation ID acak yang dibuat aplikasi; hindari IMEI/serial/hardware ID |
| DDL-09 | Kandidat DDL Domain A mengandung UNIQUE (business_id, id) dan FK komposit pada child; perlu cek target key dan definisi parent | SQLite mensyaratkan parent key yang dirujuk cocok dengan PK/UNIQUE | Validasi seluruh DDL dengan SQLite aktual |
| DDL-10 | Blueprint (26) memiliki DDL lintas domain, tetapi tidak mencakup semua tabel dan tidak membuktikan urutan migrasi | Tidak dapat langsung dijalankan sebagai schema lengkap | Ekstrak setiap blok SQL, identifikasi dependensi, susun urutan create table |

## 5. Standar teknis yang muncul berulang dalam transkrip

- Android lokal: SQLite melalui Room.
- Server pusat: PostgreSQL terpisah secara fisik.
- Tidak ada foreign key lintas database; komunikasi melalui API dan ID referensi.
- ID: UUID v4 disimpan sebagai TEXT pada SQLite; PostgreSQL menggunakan UUID.
- Uang: INTEGER rupiah.
- Berat: INTEGER gram.
- Persentase: integer basis points.
- Waktu: ada dua keputusan historis yang bertentangan. Blueprint (26) memakai INTEGER epoch milliseconds; Paket DDL M1 (32) menyatakan ISO-8601 TEXT. Room aktif saat ini memakai INTEGER/Long.
- Boolean SQLite: INTEGER 0/1.
- Enum: TEXT dengan validasi.
- Data transaksi/ledger: append-only atau koreksi melalui reversal/kompensasi.
- Penghapusan transaksi penting: RESTRICT; master yang telah digunakan diarsipkan/nonaktifkan.
- Operasi penting: idempotency key.
- FK SQLite wajib diaktifkan.
- Validasi tambahan yang disebut: `PRAGMA integrity_check` dan `PRAGMA foreign_key_check`.

## 6. Yang belum boleh diberi status “DDL lulus”

Belum ditemukan bukti dalam transkrip bahwa:
- seluruh tabel lokal telah memiliki CREATE TABLE final;
- seluruh tabel server telah memiliki CREATE TABLE final;
- semua FK, UNIQUE, CHECK, dan index telah divalidasi bersama;
- urutan pembuatan tabel dan siklus FK telah diuji;
- DDL telah dijalankan pada versi SQLite minimum yang didukung;
- Room Entity cocok 1:1 dengan skema fisik;
- seluruh migrasi Room diuji dari versi sebelumnya;
- PostgreSQL DDL diuji pada PostgreSQL aktual;
- isolasi tenant telah dibuktikan dengan test negatif lintas business_id.

## 7. Langkah rekonsiliasi berikutnya

Urutan kerja yang disarankan:

1. Ekstrak dan simpan setiap blok SQL historis secara utuh dengan metadata percakapan/tanggal/status.
2. Bandingkan blok DDL Domain A (32) dengan skema Room yang sudah ada di repository; jangan mengganti schema aktif sebelum perbandingan selesai.
3. Rekonsiliasi nama tabel dan jumlah tabel pada ERD, inventaris, dan kamus data.
4. Bangun matriks DDL per tabel: CREATE TABLE tersedia/tidak, PK, FK, UNIQUE, CHECK, index, timestamp, nullable/default, dan prioritas MVP.
5. Validasi SQLite/Room untuk Domain A terlebih dahulu karena itu dependency implementasi M1.
6. Setelah Domain A lulus, lanjut Domain B dan seterusnya sesuai milestone; DDL server ditangani sebagai artefak PostgreSQL terpisah.

## 8. Status saat ini

**Pemulihan bukti DDL: BERHASIL DIMULAI.**  
**Rekonsiliasi DDL terhadap repository: BELUM DILAKUKAN.**  
**DDL final siap implementasi: BELUM LULUS.**

Jangan meminta AI Studio menulis ulang semua database dari dokumen ini. Dokumen ini adalah indeks audit pemulihan, bukan instruksi perubahan kode.


## 9. Perbandingan awal dengan repository GitHub (main)

**Diperiksa langsung pada repository setelah commit arsip pemulihan.** File yang diperiksa:
- `app/src/main/java/com/nizamkhadijah/laundrymanagement/data/local/database/AppDatabase.kt`
- `app/src/main/java/com/nizamkhadijah/laundrymanagement/data/local/entity/BusinessEntity.kt`
- `app/src/main/java/com/nizamkhadijah/laundrymanagement/data/local/entity/UserEntity.kt`
- `app/schemas/com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase/2.json`

Temuan terverifikasi:

| Area | Kondisi di repository saat ini | Hasil rekonsiliasi |
|---|---|---|
| Versi Room | `AppDatabase` version 2; migration 1→2 membuat tabel `users` | Database aktif masih tahap fondasi |
| Entitas terdaftar | Hanya `BusinessEntity` dan `UserEntity` | Baru 2 dari 7 tabel kandidat Domain A yang ada |
| Tabel belum ada | `user_permissions`, `registered_devices`, `user_sessions`, `audit_logs`, `onboarding_progress` | Belum diimplementasikan sebagai Room Entity |
| Waktu | Kolom `created_at`, `updated_at`, `last_login_at` memakai INTEGER/Long | Sesuai standar UTC Unix milliseconds yang ditetapkan; kandidat DDL transkrip (32) yang memakai TEXT tidak cocok |
| Identitas pemilik | `businesses` menyimpan `owner_name`/kontak; `users` menyimpan `display_name`/phone | Ada potensi data nama/kontak ganda; belum otomatis salah, tetapi sumber kebenaran harus ditetapkan sebelum fitur edit profil |
| FK pengguna | `users.business_id` → `businesses.id`, ON DELETE RESTRICT | FK satu kolom; belum menerapkan pola composite FK tenant untuk relasi turunan |
| Unique key | `users` punya unique index `(business_id, id)` | Mendukung FK komposit dari tabel anak di masa depan |
| Migrasi | Migration 1→2 eksplisit dan schema export v2 tersedia | Bukti migrasi ada; belum membuktikan seluruh migrasi berikutnya atau pengujian upgrade di perangkat |

### Keputusan sementara dari hasil perbandingan

1. Jangan menyalin DDL Domain A (32) mentah-mentah ke Room. Skema aktif sudah memiliki dua entitas dan migrasi; perubahan harus melanjutkan versi 2 secara eksplisit.
2. Pertahankan tipe waktu INTEGER/Long pada database Android. Jangan mengubahnya menjadi TEXT hanya untuk mengikuti satu draft lama.
3. Sebelum menambahkan tabel Domain A yang tersisa, selesaikan sumber kebenaran nama/kontak pemilik dan rancangan relasi komposit.
4. Kandidat Domain A perlu direvisi agar konsisten dengan model PIN yang benar-benar digunakan sekarang: `pin_hash` dan `pin_salt` berada pada `users`.
5. Belum ada alasan untuk mengubah kode aplikasi pada tahap audit ini. Perubahan kode database hanya dilakukan setelah matriks DDL Domain A selesai dan diuji.

**Status rekonsiliasi Domain A:** sebagian cocok; belum lulus.  
**Status skema aktif repository:** Room v2, 2 entitas; tidak boleh disamakan dengan DDL Domain A 7 tabel.


## 10. Koreksi akurasi arsip historis

File `sql/domain-a-chat32-candidate-historical.sql` sudah dikoreksi agar sama dengan blok DDL yang benar-benar muncul pada pesan transkrip Paket DDL M1 (32). Versi sebelumnya sempat memasukkan kolom PIN yang tidak ada pada kandidat historis tersebut. Kolom PIN aktif berasal dari implementasi Room saat ini, bukan dari DDL kandidat (32).

Perbedaan standar waktu juga harus dicatat dengan tepat:
- Blueprint SQL lintas domain pada percakapan (26) menggunakan `INTEGER` untuk waktu lokal.
- Paket DDL M1 pada percakapan (32) menyebut ISO-8601 dan menggunakan `TEXT`.
- Room aktif menggunakan `Long` / SQLite `INTEGER`.

Jadi, konflik waktu adalah konflik antarversi rancangan, bukan kesimpulan bahwa seluruh transkrip menyepakati Unix milliseconds.

## 11. Temuan skema M1 dari tiga sumber

| Elemen | Blueprint SQL (26) | Paket DDL M1 (32) | Room aktif v2 | Penilaian |
|---|---|---|---|---|
| `businesses` | application_code, owner_user_id, status, INTEGER timestamps | owner_name, phone, address, timezone, currency_code, TEXT timestamps | business_name, owner_name, owner_phone, address, business_status, registration_status, timezone, INTEGER timestamps | Tiga bentuk berbeda; perlu satu kontrak identitas usaha |
| `users` | display_name, phone_number, user_status, INTEGER timestamps | full_name, role, account_status, TEXT timestamps | display_name, phone, pin_hash, pin_salt, role, status, INTEGER timestamps | Room sudah menambah data autentikasi PIN; kandidat (32) tidak mencakupnya |
| `user_permissions` | granted_at, granted_by | is_granted, updated_at | Belum ada | Dua model izin berbeda: grant event vs effective state |
| `registered_devices` | installation_id, INTEGER timestamps | device_fingerprint_hash, is_primary, TEXT timestamps | Belum ada | installation_id lebih sesuai daripada hardware fingerprint; tetapkan identitas instalasi acak |
| `user_sessions` | Tidak ada dalam blok SQL (26) | issued_at, expires_at, revoked_at | Belum ada | Struktur kandidat belum memuat hash token/session secret; perlu ditinjau terhadap autentikasi lokal berbasis PIN |
| `audit_logs` | before_snapshot, after_snapshot, INTEGER timestamp; FK hanya business | before_summary, after_summary, operation_id, TEXT timestamp; FK aktor komposit | Belum ada | Kandidat (32) lebih lengkap untuk idempotensi dan relasi aktor; sanitasi data sensitif wajib |
| `onboarding_progress` | Tidak ada dalam blok SQL (26) | satu row per business, JSON completed steps | Belum ada | Belum diimplementasikan; cek apakah status onboarding sebenarnya sudah tersimpan di repository melalui alur setup |
| Server pusat | business_registrations, central_businesses, subscription_packages, package_features, package_feature_assignments (PostgreSQL) | Tidak dibahas dalam kandidat lokal M1 | Tidak ada di Room | Benar dipisahkan dari database lokal; belum cukup untuk kontrak API/server lengkap |

### Temuan teknis tambahan

1. **Blueprint (26) tidak dapat dianggap sebagai satu skrip siap eksekusi.** Contoh `order_items` merujuk `services`, dan `services` merujuk `service_categories`; definisi penuh dan urutan seluruh dependensi belum terkumpul dalam satu artefak.
2. **FK komposit perlu konsisten.** Tabel induk harus memiliki `UNIQUE(business_id, id)`; semua tabel anak tenant harus memakai FK `(business_id, parent_id)`. Contoh `customers` di blueprint (26) hanya FK ke `businesses(id)`, sedangkan relasi anak menggunakan FK komposit.
3. **`businesses.owner_user_id` pada blueprint (26) belum diberi FK** dalam blok yang ditemukan. Jangan menambahkan FK sebelum diputuskan apakah pemilik adalah user pertama atau akun pemilik khusus.
4. **`user_permissions` belum diputuskan sebagai current-state atau event history.** Bila satu row per permission, perlu aturan revoke/update dan katalog izin. Bila append-only, model tabel harus berbeda.
5. **Pembatasan satu perangkat utama** disebut sebagai koreksi setelah kandidat (32), tetapi partial unique index belum ada dalam SQL kandidat. Ini masih acceptance item, bukan implementasi DDL.
6. **Sesi autentikasi** pada kandidat (32) hanya menyimpan waktu dan relasi user/device. Belum ada session token hash, last activity, atau mekanisme revocation yang cukup untuk menyimpulkan sesi aman.
7. **Room v2 memiliki dua entity aktif, bukan tujuh.** Setup usaha dan OWNER saat ini menyimpan data bisnis dan akun; jangan membuat tabel duplikat hanya karena inventaris lama memuat nama tabel.

## 12. Prioritas rekonsiliasi berikutnya

Pekerjaan berikutnya bukan menulis ulang seluruh 171/172 tabel. Prioritas yang terukur:

1. Bekukan keputusan fisik yang sudah benar-benar dipakai Room v2: tipe waktu INTEGER/Long, tabel `businesses` dan `users`, kolom PIN hash/salt, serta migrasi 1→2.
2. Bandingkan rancangan 5 tabel Domain A yang belum ada dengan kebutuhan MVP aktual. Jangan otomatis membuat `registered_devices` atau `user_sessions` bila satu perangkat dan autentikasi PIN lokal belum memerlukan tabel terpisah.
3. Rekonsiliasi nama kolom dan status bisnis sebelum migrasi v3.
4. Setelah Domain A diputuskan, lanjutkan ke Domain B yang dibutuhkan untuk milestone M2: customers, customer_notes/preferences/follow-ups/consents, service_categories, services.
5. Tabel server pusat tetap di dokumen PostgreSQL terpisah; jangan pernah menambahkannya ke Room hanya untuk menyamakan inventaris.


## 13. Uji sintaks kandidat DDL Domain A (32)

Blok SQL kandidat dari transkrip dijalankan pada SQLite in-memory dengan foreign key diaktifkan.

- Eksekusi seluruh `CREATE TABLE` dan `CREATE INDEX`: **PASS**.
- Jumlah tabel terbentuk: 7.
- Jumlah index eksplisit terbentuk: 6.
- `PRAGMA foreign_key_check`: tidak menemukan pelanggaran pada database kosong.

Batas hasil uji:
- Ini hanya membuktikan sintaks dan deklarasi FK kandidat dapat dibuat oleh SQLite yang tersedia pada lingkungan audit.
- Ini bukan bukti kompatibilitas dengan versi SQLite minimum Android, Room schema validation, migrasi dari Room v2, atau perilaku aplikasi.
- Pengujian database kosong tidak membuktikan tenant isolation saat insert/update data nyata.

### Satu acceptance item terbukti belum ada di DDL

Bagian koreksi teknis pada pesan sumber meminta satu usaha hanya mempunyai satu perangkat utama aktif. Namun kandidat SQL tidak memiliki partial unique index untuk aturan tersebut. Bentuk yang perlu dievaluasi (belum disetujui sebagai DDL final):

```sql
CREATE UNIQUE INDEX uq_one_primary_active_device
ON registered_devices(business_id)
WHERE is_primary = 1 AND device_status = 'ACTIVE';
```

Aturan ini baru tepat bila bisnis memang boleh memiliki perangkat non-utama dan hanya satu perangkat utama aktif. Jika MVP mengunci satu perangkat total, aturan uniknya perlu berbeda.
