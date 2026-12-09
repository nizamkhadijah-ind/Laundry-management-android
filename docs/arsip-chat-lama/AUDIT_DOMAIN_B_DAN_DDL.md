# Audit Pemulihan Domain B — Pelanggan, CRM, Layanan, dan Pesanan

**Status:** hasil pemulihan dan rekonsiliasi awal dari transkrip; BUKAN DDL final dan belum menjadi instruksi migration.
**Branch:** main
**Sumber primer:** ekspor percakapan pengguna, terutama `Rancang Aplikasi Laundry (20)` (audit ERD fisik, 15 tabel Domain B) dan `Rancang Aplikasi Laundry (26)` (blueprint SQL parsial dan kamus data). Dibandingkan dengan `docs/DATABASE_ERD.md`, `docs/ERD_INDUK_FINAL.md`, `docs/DATABASE_INVENTORY.md`, dan `docs/DATA_DICTIONARY_FINAL.md` pada repository.

## 1. Kesimpulan eksekutif

Domain B telah dibahas secara substansial. Transkrip memuat:
- spesifikasi kolom dan aturan bisnis untuk 15 tabel;
- peta relasi pelanggan, CRM, katalog layanan, dan pesanan;
- beberapa blok SQL `CREATE TABLE` untuk `customers`, `services`, `orders`, dan `order_items`;
- contoh composite foreign key, unique constraint, CHECK, dan index.

Namun, tidak ditemukan satu paket DDL Domain B yang lengkap dan dapat dijalankan berurutan. Tidak semua 15 tabel memiliki CREATE TABLE. Bahkan beberapa dependensi dari blok SQL yang ditemukan belum didefinisikan dalam blok yang sama. Kamus data dan audit ERD fisik juga memiliki versi kolom yang berbeda. Karena itu, Domain B belum siap dibekukan sebagai schema Room/SQLite.

## 2. Cakupan 15 tabel yang dipulihkan

| No. | Tabel | Klasifikasi historis |
|---:|---|---|
| 1 | `customers` | MVP Inti |
| 2 | `customer_notes` | MVP Inti |
| 3 | `customer_preferences` | MVP Inti |
| 4 | `customer_follow_ups` | MVP Inti |
| 5 | `customer_consents` | MVP Inti |
| 6 | `service_categories` | MVP Inti |
| 7 | `services` | MVP Inti |
| 8 | `service_variants` | MVP Inti |
| 9 | `service_additional_fees` | MVP Inti |
| 10 | `orders` | MVP Inti |
| 11 | `order_items` | MVP Inti |
| 12 | `order_adjustments` | MVP Inti |
| 13 | `order_revisions` | MVP Inti |
| 14 | `order_work_groups` | MVP Lanjutan |
| 15 | `order_work_group_items` | MVP Lanjutan |

Koreksi keputusan produk: `customer_notes`, `customer_preferences`, dan `customer_follow_ups` merupakan CRM sederhana yang telah disetujui masuk MVP Inti. Label historis MVP Lanjutan pada tiga tabel tersebut digantikan oleh keputusan CRM sederhana. `customer_consents` dan `order_work_groups`/`order_work_group_items` tidak otomatis ikut berubah klasifikasinya. Implementasi tetap bertahap dan hanya membangun UI/operasi yang diperlukan pada milestone terkait.

## 3. Bukti DDL yang benar-benar ditemukan

| Tabel/objek | Artefak dalam transkrip | Status bukti |
|---|---|---|
| `customers` | Blok `CREATE TABLE customers` dengan PK, tenant, nomor pelanggan, status CHECK, unique key, FK bisnis, dua index pencarian | CREATE TABLE parsial/blueprint tersedia |
| `services` | Blok `CREATE TABLE services` dengan kategori nullable, kode layanan, unit, harga, status CHECK, composite FK ke kategori, unique partial index kode, index status | CREATE TABLE parsial/blueprint tersedia |
| `orders` | Blok `CREATE TABLE orders` dengan status, nominal, snapshot, idempotency, composite FK pelanggan, CHECK, empat index | CREATE TABLE parsial/blueprint tersedia |
| `order_items` | Blok `CREATE TABLE order_items` dengan snapshot item, berat aktual/tagihan, harga, CHECK, composite FK ke order dan service, index | CREATE TABLE parsial/blueprint tersedia |
| `customer_notes` | Contoh potongan composite FK pada pembahasan tenant; bukan DDL lengkap tabel | Snippet saja |
| `customer_preferences`, `customer_follow_ups`, `customer_consents` | Spesifikasi kolom/aturan dalam kamus data dan ERD fisik | Blueprint kolom, bukan CREATE TABLE |
| `service_categories`, `service_variants`, `service_additional_fees` | Spesifikasi kolom/aturan dalam kamus data dan ERD fisik | Blueprint kolom, bukan CREATE TABLE |
| `order_adjustments`, `order_revisions`, `order_work_groups`, `order_work_group_items` | Spesifikasi kolom/aturan dalam kamus data dan ERD fisik | Blueprint kolom, bukan CREATE TABLE |

**Catatan dependensi:** blok `services` mengacu ke `service_categories`, tetapi definisi CREATE TABLE `service_categories` tidak ditemukan pada paket SQL blueprint yang sama. Blok `order_items` mengacu ke `orders` dan `services`; urutan dan seluruh prasyarat harus dirakit dari sumber yang terpisah. Tidak ada bukti bahwa empat blok CREATE TABLE tersebut pernah dijalankan sebagai satu skrip lengkap.

## 4. Konflik versi kolom yang ditemukan

Perbandingan berikut adalah konflik antarversi sumber, bukan alasan untuk memilih salah satu secara diam-diam.

| Tabel | Kamus data (percakapan 26) | Audit ERD fisik (percakapan 20) | Dampak |
|---|---|---|---|
| `customers` | `name`, `phone`, `status`; tidak mencantumkan normalized fields | `name`, `normalized_name`, `phone`, `normalized_phone`, `status` | Tentukan apakah normalisasi disimpan atau dihitung saat query; SQL blueprint lama memakai `customer_name` dan `phone_number` |
| `customer_notes` | `content`, `status` ACTIVE/ARCHIVED, pembuat nullable | `note_content`, `is_archived`, pembuat wajib | Beda nama dan kebijakan histori/aktor |
| `customer_preferences` | `preference_key/value`, `value_type`, `updated_by_user_id`, satu nilai aktif per key | `preference_category/value`, `notes`, `is_active`, created/updated timestamps | Model key-value terkini vs daftar preferensi historis/aktif |
| `customer_follow_ups` | `description` wajib, `due_at` nullable, `status` | `title`, `description`, `scheduled_at` wajib, `follow_up_status` | Kapan jadwal wajib dan apakah title dibutuhkan |
| `customer_consents` | `source`, `created_at`; histori append-only | `consent_source`, `consent_version`, `recorded_at` | Versi persetujuan dan bukti sumber belum seragam |
| `service_categories` | `name`, `code` | `category_name`, `category_code` | Naming berbeda |
| `services` | `name`, `unit_code`, `pricing_mode`, `description` | `service_name`, `unit_code`, `base_price`, `instructions` | Blueprint SQL menggunakan `service_name`, `unit_type`, `service_instructions`; pricing model tidak konsisten |
| `service_variants` | `name` | `variant_name` | Naming; validasi pricing harus dipertahankan |
| `service_additional_fees` | `applicability_scope`, `calculation_type`, `amount` wajib | `fee_scope`, `fee_amount` nullable, `percentage_basis_points` nullable | Representasi fixed/per-unit/percentage belum satu kontrak |

## 5. Aturan bisnis yang berhasil dipulihkan

### Pelanggan dan CRM
- Nomor pelanggan dibuat otomatis, unik per usaha, dan tidak digunakan ulang.
- Nama dan nomor telepon bukan unique key; nomor telepon boleh kosong.
- Sistem boleh memperingatkan dugaan duplikasi, tetapi tidak boleh menggabungkan profil otomatis.
- Pelanggan yang memiliki transaksi diarsipkan, bukan dihapus sembarangan.
- Catatan lama tidak boleh hilang ketika catatan baru ditambahkan.
- Preferensi pelanggan tidak otomatis diterapkan ke pesanan; petugas harus memeriksa dan mengonfirmasi instruksi.
- Persetujuan membership/pemasaran adalah histori append-only. Jangan membuat unique constraint satu baris per customer+consent_type karena persetujuan dapat dicabut dan diberikan kembali.
- Follow-up yang selesai/dibatalkan tidak boleh terus memicu notifikasi. Tidak boleh mengirim promosi otomatis tanpa tindakan/persetujuan yang sah.

### Katalog layanan dan harga
- Kode kategori dan kode layanan unik dalam lingkup business.
- Master yang sudah digunakan tidak dihapus; gunakan status nonaktif/arsip.
- Perubahan harga katalog tidak boleh mengubah transaksi lama.
- Varian dapat memakai harga tetap atau penyesuaian harga. Persentase menggunakan basis points.
- Batas berat minimum, biaya minimum, dan pembulatan harus divalidasi; increment pembulatan wajib positif ketika pembulatan aktif.
- Biaya tambahan harus membedakan cakupan item/pesanan, cara hitung, serta penerapan manual/otomatis. Jangan membangun rule engine bebas untuk MVP.

### Pesanan dan histori
- `order_number` unik per business; `idempotency_key` mencegah penyimpanan ganda.
- Pesanan yang berhasil disimpan memiliki minimal satu item.
- Status operasional pesanan terpisah dari status pembayaran.
- Berat aktual dan berat tagihan disimpan terpisah.
- Item menyimpan snapshot nama layanan, varian, satuan, harga, formula, instruksi, dan total yang dipakai.
- Revisi mencatat before/after, nomor revisi, alasan, aktor, waktu, dan persetujuan yang diperlukan.
- Perubahan rincian setelah pembayaran tidak boleh mengubah atau menghapus transaksi pembayaran yang telah tercatat; kewajiban harus dihitung ulang secara konsisten.
- Work group hanya membagi pekerjaan dari satu pesanan; tidak membuat pesanan atau konsumsi kredit baru. Alokasi kuantitas harus positif, tidak boleh melebihi kuantitas item, dan divalidasi atomik.

## 6. Relasi dan integritas tenant

Relasi utama yang dipulihkan:
- `businesses` → customers, service_categories, services, orders.
- `customers` → customer_notes, customer_preferences, customer_follow_ups, customer_consents, orders.
- `service_categories` → services → service_variants.
- `services` → service_additional_fees dan order_items.
- `orders` → order_items, order_adjustments, order_revisions, order_work_groups.
- `order_work_groups` + `order_items` → order_work_group_items.
- Customer notes/follow-ups dan transaksi pesanan memiliki aktor user sesuai kewenangan.

Untuk relasi antarentitas dalam satu tenant, gunakan composite FK `(business_id, parent_id)` ke `(business_id, id)` bila sesuai. Validasi bahwa work group dan order item yang dihubungkan benar-benar berasal dari order yang sama; dua FK yang masing-masing valid belum cukup untuk membuktikan konsistensi konteks.

## 7. Keputusan teknis sementara untuk rekonsiliasi

1. Pertahankan standar waktu Room aktif: INTEGER/Long UTC Unix milliseconds. Blueprint (26) juga menggunakan INTEGER. Jangan mengubah menjadi TEXT berdasarkan draft Domain A (32), yang merupakan sumber terpisah dan bertentangan.
2. Pertahankan UUID TEXT untuk PK lokal dan uang sebagai INTEGER rupiah.
3. Pertahankan composite FK tenant dan ON DELETE RESTRICT untuk relasi historis penting.
4. Jangan menganggap SQL blueprint sebagai DDL final. SQL harus direvisi agar cocok dengan kamus data kanonis dan Room aktif.
5. Jangan menambah seluruh 15 tabel hanya karena tercantum di inventaris. Terapkan subset MVP sesuai milestone, terutama M2 untuk pelanggan dan katalog layanan; fitur CRM lanjutan dapat diaktifkan bertahap.

## 8. Daftar keputusan yang masih terbuka

| ID | Keputusan |
|---|---|
| B-01 | Satu kontrak nama kolom final untuk `customers`, termasuk normalized_name/phone dan penamaan SQL lama |
| B-02 | Model `customer_preferences`: key-value terkini atau histori preferensi dengan kategori/status |
| B-03 | Model `customer_notes`: immutable/append-only atau dapat diedit dengan audit; status archive |
| B-04 | `customer_follow_ups`: jadwal wajib atau nullable; title wajib atau tidak |
| B-05 | `customer_consents`: consent_version, source enum, actor, dan aturan memperoleh status terkini |
| B-06 | `service_categories`: kode/nama kanonis dan unique index |
| B-07 | `services`: pricing_mode, unit_code, instruksi, kategori nullable atau wajib |
| B-08 | `service_variants`: aturan precedence antara harga tetap, adjustment, minimum fee, dan pembulatan |
| B-09 | `service_additional_fees`: fixed/per-unit/percentage, nullable fields, dan konsistensi MANUAL/AUTOMATIC dengan optional |
| B-10 | Snapshot penuh pada order_items dan order_adjustments, termasuk varian/biaya tambahan |
| B-11 | Constraint transaksi untuk satu pesanan minimal satu item (tidak dapat dijamin oleh CHECK sederhana pada orders) |
| B-12 | Konsistensi work_group/order_item dalam order yang sama dan alokasi parsial kuantitas |
| B-13 | Penyesuaian/revisi pesanan yang sudah mempunyai pembayaran dan proses approval |
| B-14 | Urutan DDL dan index berdasarkan query nyata, bukan menyalin seluruh index blueprint |

## 9. Status per tabel

- **CREATE TABLE ditemukan:** customers, services, orders, order_items (blueprint historis; belum final).
- **Snippet SQL saja:** composite FK customer_notes/relasi pelanggan.
- **Blueprint kolom/relasi saja:** 10 tabel lain.
- **DDL lengkap 15 tabel:** tidak ditemukan.
- **DDL Domain B tervalidasi di SQLite/Room:** belum dilakukan.
- **Room Entity Domain B pada repository:** belum diperiksa dalam audit ini; jangan menyimpulkan tidak ada implementasi hanya dari dokumen.

## 10. Langkah berikutnya

1. Simpan empat blok CREATE TABLE historis tanpa mengubahnya sebagai arsip sumber.
2. Buat matriks perbedaan kolom/constraint per tabel dan tetapkan satu kontrak Domain B.
3. Periksa kode Room dan migration aktual untuk mengetahui tabel yang sudah ada.
4. Susun DDL hanya untuk tabel yang dibutuhkan milestone aktif, dengan migration eksplisit.
5. Uji schema Room, FK tenant negatif, unique/idempotency, CHECK, dan migrasi pada perangkat Android sebelum menyatakan lulus.

**Kesimpulan:** pemulihan Domain B berhasil; DDL final belum lulus. Tidak ada kode aplikasi atau schema Room yang diubah dalam audit ini.
