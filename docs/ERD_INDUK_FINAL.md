> **Baseline direkonsiliasi per 2026-12-12:** ownership A–H dan 178 identitas fisik pada baseline 12 Desember 2026 (146 LOCAL+32 SERVER; 177 nama berbeda) tetap snapshot historis; baseline aktif setelah C16 adalah 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda). DEC-132/134 menetapkan H2 dan E11–E15 sebagai MVP Inti terbatas khusus entitlement/kredit order M3. B5 `customer_consents`, B14 `order_work_groups`, dan B15 `order_work_group_items` adalah MVP Lanjutan sesuai DEC-126. `app_update_records` belum disetujui dan tidak dihitung. **Daftar relasi, kolom, PK/FK, index, dan constraints tetap belum TECH-VERIFIED.**
> **Baseline aktif setelah C16 (15 Desember 2026):** 179 identitas fisik = 147 LOCAL + 32 SERVER; 178 nama berbeda. Angka pada baris pertama adalah snapshot historis pra-C16.

### Tahap 7 — Penyusunan ERD Induk Final

### Bagian 1: Konvensi Database dan Pemisahan Lokal–Server

Mulai tahap ini, kita tidak lagi menambahkan fitur baru. Kita mengubah seluruh keputusan yang sudah disepakati menjadi spesifikasi teknis yang konsisten dan nantinya dapat dijadikan acuan Google AI Studio.

Dokumen ERD Induk akan menjadi sumber referensi untuk:

* struktur database;

* hubungan antartabel;

* aturan integritas;

* pembagian MVP;

* implementasi Room dan database server;

* migrasi versi database.

### 7.1. Konvensi identitas dan tipe data

Konvensi berikut menjadi standar seluruh database proyek.

| Jenis data       | Standar        | Keterangan                                        |
| ---------------- | -------------- | ------------------------------------------------- |
| Primary key      | UUID v4        | Disimpan sebagai TEXT                             |
| Foreign key      | UUID yang sama | Mengikuti ID induk                                |
| ID usaha         | UUID           | Wajib pada tabel lokal milik usaha                |
| Uang             | INTEGER        | Rupiah utuh                                       |
| Berat            | INTEGER        | Gram                                              |
| Kuantitas stok   | INTEGER        | Satuan dasar                                      |
| Poin             | INTEGER        | Tidak menggunakan pecahan                         |
| Kredit transaksi | INTEGER        | Tidak menggunakan pecahan                         |
| Persentase       | INTEGER        | Basis points                                      |
| Waktu            | INTEGER        | Unix timestamp UTC milidetik                      |
| Boolean          | INTEGER        | 0 atau 1 pada SQLite                              |
| Enum             | TEXT           | Nilai dibatasi oleh validasi                      |
| JSON snapshot    | TEXT           | Untuk snapshot terstruktur yang memang diperlukan |

### A. UUID

Semua entitas utama menggunakan UUID v4.

Contoh:

```text
business_id = 7b5c...
customer_id = 9a2e...
order_id    = 4f8d...
```

Keuntungannya:

* aman dibuat ketika offline;

* mengurangi ketergantungan pada server;

* mendukung sinkronisasi;

* menghindari benturan ID saat pemulihan perangkat.

ID tidak boleh berubah ketika data disinkronkan atau dipulihkan dari backup.

### B. Uang

Semua nilai uang menggunakan INTEGER rupiah.

Contoh:

| Nilai uang | Penyimpanan |
| ---------- | ----------- |
| Rp5.000    | 5000        |
| Rp12.500   | 12500       |
| Rp125.000  | 125000      |

Jangan menggunakan FLOAT atau DOUBLE untuk perhitungan uang.

Pembulatan dilakukan pada setiap detail perhitungan sesuai aturan yang sudah ditetapkan, kemudian nilai detail dijumlahkan.

### C. Berat dan kuantitas

Berat kiloan disimpan dalam gram.

| Berat   | Penyimpanan |
| ------- | ----------- |
| 0,5 kg  | 500         |
| 2,5 kg  | 2500        |
| 4,75 kg | 4750        |

Pemisahan berat:

* `actual_weight_grams`: berat aktual.

* `billable_weight_grams`: berat yang dikenakan biaya.

Keduanya tidak boleh disatukan karena aturan pembulatan atau minimum berat dapat berubah.

### D. Persentase

Persentase disimpan dalam basis points.

| Persentase | Nilai |
| ---------- | ----- |
| 1%         | 100   |
| 5%         | 500   |
| 10%        | 1000  |
| 100%       | 10000 |

Ini menghindari penggunaan angka desimal yang tidak konsisten.

### E. Waktu

Semua timestamp transaksi disimpan dalam UTC Unix milliseconds.

Zona waktu usaha disimpan terpisah, dengan default Indonesia:

`Asia/Jakarta`

Tampilan tanggal dan jam mengikuti zona waktu usaha, bukan zona waktu perangkat secara otomatis.

### 7.2. Konvensi struktur tabel

Setiap tabel lokal yang menyimpan data usaha wajib mengikuti pola berikut:

| Kolom       | Fungsi                                    |
| ----------- | ----------------------------------------- |
| id          | Primary key                               |
| business_id | Identitas pemilik data                    |
| created_at  | Waktu pembuatan                           |
| updated_at  | Waktu perubahan, jika tabel dapat berubah |

Tidak semua tabel harus memiliki `updated_at`.

Untuk tabel ledger dan audit yang bersifat append-only, perubahan data tidak diperbolehkan setelah posting. Karena itu, `updated_at` tidak diperlukan kecuali ada alasan teknis khusus.

### Composite foreign key

Setiap tabel induk yang menjadi referensi tabel lain wajib menyediakan:

```sql
UNIQUE (business_id, id)
```

Relasi anak menggunakan:

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

Pola ini wajib diterapkan pada seluruh hubungan antarentitas milik usaha.

### Pengecualian

Tabel berikut tidak harus memiliki `business_id` karena sifatnya global atau berada pada server pusat:

* katalog fitur global;

* kebijakan paket global;

* konfigurasi sistem pusat;

* akun administrasi pusat;

* tabel referensi global.

Jika sebuah tabel server merupakan data milik usaha, identitas pusatnya tetap harus menjadi bagian dari aturan relasi.

### 7.3. Pemisahan database lokal dan server

Kita akan mempertahankan dua lingkungan database yang berbeda.

Database lokal Android

Operasional offline-first

* Identitas usaha lokal

* Pengguna dan hak akses

* Pelanggan dan pesanan

* Produksi dan serah terima

* Pembayaran laundry

* Persediaan dan aset

* Ledger poin dan kredit lokal

* Pengaturan dan dokumen

* Backup dan restore

* Antrean sinkronisasi

Database server pusat

Otoritas pusat

* Identitas usaha pusat

* Registrasi dan verifikasi

* Paket dan langganan

* Lisensi perangkat

* Kebijakan program parfum

* Grant kredit dan poin

* Persetujuan pusat

* Akun Super Admin

* Pengumuman pusat

* Event sinkronisasi

Tidak ada foreign key langsung antara kedua database.

Hubungan dilakukan melalui ID pusat, API, operasi sinkronisasi, dan validasi server.

### Alasan pemisahan

Aplikasi harus tetap dapat digunakan untuk pekerjaan laundry ketika internet terputus.

Namun, perangkat offline tidak boleh memiliki kewenangan untuk:

* menerbitkan lisensi resmi;

* mengubah kebijakan pusat;

* mengesahkan pengembalian kredit;

* membuat keputusan administrasi pusat;

* mengubah hak paket secara sepihak.

### 7.4. Aturan nama tabel dan kolom

Kita gunakan standar berikut:

* Nama tabel: `snake_case`, bentuk jamak.

* Nama kolom: `snake_case`.

* Primary key: `id`.

* Foreign key: nama entitas ditambah `_id`.

* Waktu: akhiran `_at`.

* Status: akhiran `_status` jika menunjukkan status.

* Boolean: awalan `is_`, `has_`, atau `allow_`.

* Jumlah: gunakan nama eksplisit seperti `quantity`, `points`, `credits`, atau `amount`.

Contoh:

```text
customers
customer_notes
orders
order_items
payment_order_allocations
inventory_movements
partner_credit_transactions
```

Nama tabel harus konsisten di ERD, Kamus Data, Room Entity, DAO, dan migrasi.

### 7.5. Aturan penghapusan dan perubahan data

| Jenis data                  | Kebijakan                           |
| --------------------------- | ----------------------------------- |
| Master yang belum digunakan | Boleh dihapus jika aman             |
| Master yang sudah digunakan | Nonaktifkan atau arsipkan           |
| Transaksi operasional       | RESTRICT                            |
| Pembayaran                  | Tidak boleh dihapus setelah posting |
| Ledger                      | Append-only                         |
| Audit log                   | Append-only                         |
| Snapshot dokumen            | Dipertahankan                       |
| Permintaan persetujuan      | Histori dipertahankan               |
| Cache server                | Boleh dibangun ulang                |
| File lampiran               | Penghapusan terkontrol dan tercatat |

Gunakan `ON DELETE RESTRICT` sebagai default untuk hubungan yang menyangkut transaksi dan histori.

`CASCADE` hanya diperbolehkan untuk data turunan yang benar-benar aman dihapus bersama induknya, bukan untuk ledger atau transaksi bisnis.

### 7.6. Indeks dan unique constraint

Indeks dibuat berdasarkan kebutuhan pencarian dan relasi, bukan sebanyak mungkin.

### Indeks wajib

| Kebutuhan                  | Indeks                                           |
| -------------------------- | ------------------------------------------------ |
| Pencarian pelanggan        | (business_id, normalized_name)                   |
| Nomor member pelanggan     | (business_id, customer_number) UNIQUE; nullable; Owner-assigned only |
| Pencarian nomor pesanan    | (business_id, order_number) UNIQUE               |
| Histori pesanan pelanggan  | (business_id, customer_id, created_at)           |
| Pesanan berdasarkan status | (business_id, order_status, created_at)          |
| Pembayaran per order       | (business_id, order_id, created_at)              |
| Histori ledger             | (business_id, account_or_program_id, created_at) |
| Operasi sinkronisasi       | (business_id, sync_status, created_at)           |

Indeks final setiap tabel akan ditentukan pada Kamus Data, setelah pola query dan constraint masing-masing tabel diperiksa.

### Idempotensi

Setiap operasi penting harus mempunyai idempotency key yang unik dalam ruang lingkup usaha dan jenis operasi.

Contoh:

```text
UNIQUE (
    business_id,
    operation_type,
    idempotency_key
)
```

Simpan juga `payload_hash`.

Jika key yang sama dikirim ulang dengan payload berbeda, sistem harus menolak operasi tersebut. Jangan menganggapnya sebagai pengulangan transaksi yang sah.

### 7.7. Standar migrasi database

Karena aplikasi berjalan offline dan menyimpan data penting, migrasi database tidak boleh menggunakan pendekatan yang menghapus database lama ketika terjadi kesalahan.

Ketentuan wajib:

* Setiap perubahan skema mempunyai nomor versi.

* Setiap migrasi mempunyai skrip eksplisit.

* Migrasi harus mempertahankan data lama.

* Perubahan kolom harus menangani nilai default dan data historis.

* Migrasi ledger tidak boleh mengubah nilai transaksi yang sudah diposting.

* Tidak menggunakan destructive migration sebagai solusi otomatis.

* Uji migrasi dari versi sebelumnya ke versi baru.

* Uji restore backup dari versi lama yang masih didukung.

Untuk Android, gunakan Room Migration dengan pengujian migrasi terpisah.

### 7.8. Batas performa untuk perangkat Android

Karena perangkat sasaran termasuk perangkat dengan RAM terbatas, desain database harus menghindari operasi yang membebani memori.

Ketentuan teknis:

* Gunakan pagination untuk daftar besar.

* Jangan memuat seluruh histori pesanan sekaligus.

* Jangan menyimpan file foto atau PDF sebagai BLOB.

* Gunakan pemrosesan batch untuk ekspor dan sinkronisasi.

* Operasi backup dan restore dijalankan melalui background worker.

* Transaksi database harus singkat dan atomik.

* Indeks harus mendukung pencarian utama.

* Hindari query berulang yang menghasilkan N+1 query.

### Hasil Bagian 1

Konvensi ERD

Ditetapkan

UUID, uang, berat, dan waktu

Composite foreign key

Pemisahan lokal dan server

Penghapusan dan histori

Indeks dan idempotensi

Migrasi dan performa

### Berikutnya: Bagian 2 — Daftar Tabel Final Database Lokal

Kita akan menggabungkan seluruh tabel lokal dari kelompok A sampai G, menghapus duplikasi nama, memastikan seluruh FK memiliki induk yang benar, lalu memberikan klasifikasi MVP Inti, MVP Inti terbatas, dan Roadmap.

Setelah daftar lokal selesai, baru kita susun daftar tabel server secara terpisah.

### Tahap 7 — Penyusunan ERD Induk Final

### Bagian 2: Daftar Tabel Final Database Lokal Android

Bagian ini menginventarisasi tabel yang berada di database lokal Android. Tujuannya memastikan tidak ada tabel yang terlewat, terduplikasi, atau salah ditempatkan antara database lokal dan server.

Prinsip: tabel yang tercantum di sini adalah rancangan struktur database, bukan berarti semuanya harus dibuat pada milestone MVP pertama.

Klasifikasi:

* Dibutuhkan untuk rilis awal.

* Dibangun setelah fondasi inti stabil.

* Disiapkan untuk pengembangan berikutnya.

### 2.1. Kelompok A — Identitas, pengguna, dan akses

| No. | Nama tabel                | Fungsi                       | Klasifikasi |
| --- | ------------------------- | ---------------------------- | ----------- |
| 1   | businesses                | Identitas usaha lokal        | MVP Inti    |
| 2   | users                     | Pemilik dan pegawai          | MVP Inti    |
| 3   | user_permissions          | Hak akses per pengguna       | MVP Inti    |
| 4   | user_sessions             | Sesi dan penguncian pengguna | MVP Inti    |
| 5   | registered_devices        | Identitas perangkat aplikasi | MVP Inti    |
| 6   | audit_logs                | Histori aktivitas penting    | MVP Inti    |
| 7   | onboarding_progress       | Progres konfigurasi awal     | MVP Inti    |
| 8   | business_security_settings | Kebijakan auto-lock per usaha | MVP Inti    |

> **Catatan DEC-085 (2026-12-10):** `business_security_settings` disahkan sebagai identitas fisik A11 Domain A / LOCAL / MVP Inti. ID A11 dipilih karena A8–A10 tetap legacy pointer untuk G1–G3. Tabel telah ada pada Room v4; keputusan ini merekonsiliasi identitas dan tidak mengesahkan ulang detail schema fisik.

Keputusan final:

* Tidak membuat `business_profiles` karena identitas usaha sudah berada di `businesses`.

* Data pegawai tidak digabung dengan data pelanggan.

* Satu perangkat utama dapat digunakan beberapa pegawai melalui akun masing-masing.

* Audit log tidak boleh menyimpan PIN, password, token, atau rahasia autentikasi.

### 2.2. Kelompok B — Pelanggan, layanan, dan pesanan

> **Koreksi klasifikasi 2026-12-10:** `customer_notes`, `customer_preferences`, dan `customer_follow_ups` adalah CRM sederhana yang telah disetujui sebagai MVP Inti. Klasifikasi ini mengikuti keputusan pengguna dan Data Dictionary Final; label MVP Inti terbatas pada versi ERD sebelumnya sudah tidak berlaku.


| No. | Nama tabel              | Fungsi                                | Klasifikasi  |
| --- | ----------------------- | ------------------------------------- | ------------ |
| 11  | customers               | Data pelanggan laundry                | MVP Inti     |
| 12  | customer_notes          | Catatan hubungan pelanggan            | MVP Inti     |
| 13  | customer_preferences    | Preferensi pelanggan                  | MVP Inti     |
| 14  | customer_follow_ups     | Tindak lanjut pelanggan               | MVP Inti     |
| 15  | customer_consents       | Persetujuan keanggotaan dan pemasaran | MVP Lanjutan |
| 16  | service_categories      | Kategori layanan                      | MVP Inti     |
| 17  | services                | Master layanan                        | MVP Inti     |
| 18  | service_variants        | Varian tarif dan estimasi             | MVP Inti     |
| 19  | service_additional_fees | Biaya tambahan layanan                | MVP Inti     |
| 20  | orders                  | Header pesanan                        | MVP Inti     |
| 21  | order_items             | Rincian layanan pesanan               | MVP Inti     |
| 22  | order_adjustments       | Diskon, biaya, dan penyesuaian        | MVP Inti     |
| 23  | order_revisions         | Histori perubahan pesanan             | MVP Inti     |
| 24  | order_work_groups       | Kelompok pekerjaan dalam order        | MVP Lanjutan |
| 25  | order_work_group_items  | Alokasi item ke kelompok kerja        | MVP Lanjutan |

> **Keputusan batas kredit pelanggan — 2026-12-10:** entitas `customers` memuat `credit_limit_amount` (INTEGER Rupiah): `0` berarti tanpa fasilitas kredit, nilai positif adalah batas kredit, dan `NULL` berarti tanpa batas. Perubahan batas wajib tercatat di `audit_logs`; pelampauan ditolak secara default dan hanya dapat dikecualikan melalui persetujuan pemilik yang tercatat.

Koreksi yang harus diterapkan pada struktur final:

* `service_variants` harus memiliki `fixed_price` untuk mode harga tetap.

* Mode penyesuaian harga menggunakan `adjustment_type` dan nilai penyesuaian.

* Biaya tambahan harus mempunyai cakupan penerapan dan cara penerapan yang jelas.

* `orders` harus memiliki mekanisme idempotensi.

* `order_revisions` harus menyimpan snapshot sebelum dan sesudah perubahan.

* `customer_consents` harus menyimpan histori persetujuan dan pencabutan, bukan menimpa satu status lama.

* Snapshot harga order harus mempertahankan versi aturan perhitungan.

### 2.3. Kelompok C — Produksi, QC, dan serah terima

> **Koreksi klasifikasi 2026-12-10:** `rework_jobs` termasuk MVP Inti karena DOC-003 M4 secara eksplisit mencakup rework setelah QC/insiden. Label MVP Lanjutan pada versi ERD sebelumnya tidak berlaku.


| No. | Nama tabel                   | Fungsi                     | Klasifikasi  |
| --- | ---------------------------- | -------------------------- | ------------ |
| 26  | production_workflows         | Preset alur produksi       | MVP Inti     |
| 27  | production_stages            | Tahapan produksi           | MVP Inti     |
| 28  | order_item_production_stages | Snapshot tahapan per item  | MVP Inti     |
| 29  | production_stage_events      | Histori perubahan tahapan  | MVP Inti     |
| 30  | tasks                        | Tugas operasional          | MVP Inti     |
| 31  | task_assignees               | Penugasan pegawai          | MVP Inti     |
| 32  | quality_checks               | Pemeriksaan kualitas       | MVP Inti     |
| 33  | quality_check_findings       | Temuan pemeriksaan         | MVP Inti     |
| 34  | storage_locations            | Lokasi penyimpanan         | MVP Lanjutan |
| 35  | order_item_storage           | Lokasi item pesanan        | MVP Lanjutan |
| 36  | order_handovers              | Transaksi serah terima     | MVP Inti     |
| 37  | order_handover_items         | Item yang diserahkan       | MVP Inti     |
| 38  | incidents                    | Insiden dan keluhan        | MVP Inti     |
| 39  | incident_events              | Histori penanganan insiden | MVP Inti     |
| 40  | rework_jobs                  | Pekerjaan ulang            | MVP Inti     |

Catatan penting: snapshot tahapan produksi harus tetap tersedia meskipun pemilik mengubah preset untuk pesanan baru.

Serah terima parsial harus mencatat kuantitas yang diserahkan dan tidak boleh melebihi kuantitas yang masih tersisa.

### 2.4. Kelompok D — Keuangan laundry

> **Koreksi klasifikasi 2026-12-10:** seluruh tabel keuangan D1–D23 termasuk `payment_settlements`, `customer_credit_transfers`, `account_adjustments`, `account_transfers`, `owner_funding_transactions`, dan `cash_counts` termasuk MVP Inti sesuai keputusan eksplisit keuangan DEC-068–DEC-084. `supplier_payments` D20 tetap MVP Lanjutan karena mengikuti modul pembelian/pemasok. Tahap implementasi keuangan tetap bertahap M5-A sampai M5-D.


| No. | Nama tabel                    | Fungsi                                 | Klasifikasi  |
| --- | ----------------------------- | -------------------------------------- | ------------ |
| 41  | financial_accounts            | Rekening dan sumber kas                | MVP Inti     |
| 42  | payment_methods               | Metode pembayaran                      | MVP Inti     |
| 43  | payment_settlements           | Header proses penyelesaian pembayaran  | MVP Inti     |
| 44  | payments                      | Komponen penerimaan uang                | MVP Inti     |
| 45 | payment_order_allocations | Alokasi pembayaran ke order            | MVP Inti     |
| 46 | payment_deposit_allocations | Alokasi pembayaran ke deposit          | MVP Inti     |
| 47 | payment_credit_allocations | Alokasi pembayaran ke kredit pelanggan | MVP Inti     |
| 48 | financial_transactions | Header peristiwa keuangan              | MVP Inti     |
| 49 | account_transactions | Posting ke rekening                    | MVP Inti     |
| 50 | account_adjustments | Sumber koreksi saldo rekening | MVP Inti |
| 51 | expense_categories | Kategori pengeluaran                   | MVP Inti     |
| 52 | expenses | Pencatatan pengeluaran                 | MVP Inti     |
| 53 | expense_payment_allocations | Pembayaran pengeluaran                 | MVP Inti     |
| 54 | refunds | Pengembalian uang                      | MVP Inti     |
| 55 | receivables | Piutang pelanggan                      | MVP Inti     |
| 56 | receivable_write_offs | Penghapusan piutang                    | MVP Inti     |
| 57 | customer_deposits | Saldo deposit pelanggan                | MVP Inti     |
| 58 | customer_deposit_transactions | Ledger deposit                         | MVP Inti     |
| 59 | customer_deposit_transfers | Pemindahan deposit                     | MVP Inti     |
| 60 | customer_credits | Kredit saldo pelanggan                 | MVP Inti     |
| 61 | customer_credit_transactions | Ledger kredit pelanggan                | MVP Inti     |
| 62 | customer_credit_transfers | Transfer kredit antar pelanggan | MVP Inti |
| 63 | supplier_payments | Pembayaran kepada pemasok              | MVP Lanjutan |
| 64 | account_transfers | Transfer antar rekening                | MVP Inti     |
| D22 | owner_funding_transactions | Transaksi modal, prive, dan pinjaman pemilik | MVP Inti |
| D23 | cash_counts | Snapshot pemeriksaan fisik kas kecil | MVP Inti |





Catatan: settlement, komponen pembayaran, alokasi pembayaran, deposit, kredit, transfer saldo pelanggan, dan koreksi rekening termasuk rancangan MVP Inti sesuai keputusan Domain D. `supplier_payments` tetap MVP Lanjutan. Implementasi bertahap pada M5-A sampai M5-D.

`financial_transactions` dan `account_transactions` tetap menjadi dua lapisan berbeda: peristiwa transaksi dan posting ke rekening.

**Relasi fisik konseptual D21 `account_transfers` (direkonsiliasi dari spesifikasi rinci transkrip Rancang Aplikasi Laundry (29)):**
- `businesses` 1:N `account_transfers` melalui `business_id`.
- `financial_accounts` 1:N `account_transfers` melalui dua relasi terpisah: `from_account_id` (asal) dan `to_account_id` (tujuan).
- `users` 1:N `account_transfers` melalui `transferred_by`.
- Transfer COMPLETED menjadi sumber satu `financial_transactions` dengan `transaction_type = ACCOUNT_TRANSFER` dan `account_transfer_id` sebagai FK eksplisit ke `account_transfers.id`; jangan gunakan pasangan polimorfik `source_type`/`source_id`.
- Satu transfer COMPLETED menghasilkan tepat dua `account_transactions`: OUT dari akun asal dan IN ke akun tujuan, nominal transfer sama. `transfer_fee` dicatat sebagai pengeluaran terpisah.
- UNIQUE `(business_id, transfer_number)`; CHECK akun asal berbeda dari tujuan, `transfer_amount > 0`, dan `transfer_fee >= 0`. Validasi tenant menggunakan composite FK.
- Posting transfer harus atomik dan idempotent. Transfer PENDING/CANCELLED tidak menghasilkan posting; transfer COMPLETED dikoreksi melalui reversal, bukan penghapusan atau perubahan status langsung.

**Nomenklatur final D21:** `from_account_id`, `to_account_id`, `transfer_amount`, `transfer_fee`, `transfer_status`, `transfer_reference`, `transfer_reason`, `transferred_by`. Nomenklatur lama `source_account_id`/`destination_account_id` pada Data Dictionary parsial digantikan berdasarkan spesifikasi rinci yang lebih lengkap.


### 2.5. Kelompok E — Keanggotaan, poin, dan program mitra parfum

> **Koreksi klasifikasi berdasarkan DEC-134 (2026-12-12):** E11–E15 LOCAL dipromosikan menjadi MVP Inti terbatas sebagai fondasi mode PARTNER_CREDIT pada M3. E1–E10 dan E16–E26 LOCAL, E27/E28 SERVER, serta membership/loyalty/poin/reward/penukaran/promosi tetap MVP Lanjutan. Ini bukan persetujuan membangun program mitra penuh.


| No. | Nama tabel                            | Fungsi                      | Klasifikasi                            |
| --- | ------------------------------------- | --------------------------- | -------------------------------------- |
| 65 | membership_programs | Program keanggotaan laundry | MVP Lanjutan                           |
| 66 | membership_tiers | Level keanggotaan           | MVP Lanjutan                           |
| 67 | customer_memberships | Keanggotaan pelanggan       | MVP Lanjutan                           |
| 68 | membership_tier_history | Histori perubahan level     | MVP Lanjutan                           |
| 69 | customer_loyalty_programs | Program poin pelanggan      | MVP Lanjutan                           |
| 70 | customer_point_lots | Lot poin pelanggan          | MVP Lanjutan                           |
| 71 | customer_point_transactions | Ledger poin pelanggan       | MVP Lanjutan                           |
| 72 | customer_rewards | Katalog hadiah pelanggan    | MVP Lanjutan                           |
| 73 | customer_reward_redemptions | Penukaran hadiah pelanggan  | MVP Lanjutan                           |
| 74 | customer_point_redemption_allocations | Alokasi lot poin pelanggan  | MVP Lanjutan                           |
| 75 | perfume_partner_profiles | Profil mitra parfum lokal   | MVP Inti terbatas |
| 76 | partner_credit_lots | Lot kredit transaksi mitra  | MVP Inti terbatas |
| 77 | partner_credit_transactions | Ledger kredit mitra         | MVP Inti terbatas |
| 78 | partner_credit_usage_allocations | Alokasi kredit ke pesanan   | MVP Inti terbatas |
| 79 | partner_point_lots | Lot poin mitra              | MVP Lanjutan |
| 80 | partner_point_transactions | Ledger poin mitra           | MVP Lanjutan |
| 81 | partner_credit_exchange_requests | Permintaan penukaran kredit | MVP Lanjutan                           |
| 82 | partner_credit_exchange_allocations | Alokasi kredit penukaran    | MVP Lanjutan                           |
| 83 | partner_rewards | Hadiah mitra                | MVP Lanjutan                           |
| 84 | partner_reward_redemptions | Penukaran hadiah mitra      | MVP Lanjutan                           |
| 85 | partner_point_redemption_allocations | Alokasi lot poin mitra      | MVP Lanjutan                           |
| 86 | partner_program_rules | Cache aturan program mitra  | MVP Inti terbatas |
| 87 | promotions | Program promosi laundry     | MVP Lanjutan                           |
| 88 | promotion_audiences | Sasaran promosi             | MVP Lanjutan                           |
| 89 | customer_segments | Segmentasi pelanggan        | MVP Lanjutan                           |
| 90 | promotion_communications | Riwayat komunikasi kampanye | MVP Lanjutan                           |

Pemisahan penting:

* Poin pelanggan laundry tidak sama dengan poin mitra parfum.

* Kredit transaksi mitra tidak sama dengan saldo uang pelanggan.

* `partner_program_rules` merupakan data pusat, bukan tabel lokal otoritatif.

* Antrean persetujuan lokal tidak boleh menjadi tempat menyimpan keputusan persetujuan pusat.

* Saldo lot adalah cache; ledger tetap menjadi sumber kebenaran.

### 2.6. Kelompok F — Persediaan dan aset

> **Koreksi klasifikasi 2026-12-10:** seluruh Domain F (persediaan, penggunaan stok, pembelian, stocktake, batch, dan aset) termasuk MVP Lanjutan sesuai DOC-003. Lima tabel stok dasar yang sebelumnya berlabel MVP Inti pada ERD tidak mengubah keputusan bahwa modul inventaris belum menjadi bagian MVP lokal awal.


| No. | Nama tabel                       | Fungsi                              | Klasifikasi               |
| --- | -------------------------------- | ----------------------------------- | ------------------------- |
| 91 | inventory_categories | Kategori persediaan                 | MVP Lanjutan |
| 92 | inventory_items | Master barang                       | MVP Lanjutan |
| 93 | inventory_movements | Ledger stok                         | MVP Lanjutan |
| 94 | suppliers | Master pemasok                      | MVP Lanjutan              |
| 95 | inventory_purchases | Pembelian barang                    | MVP Lanjutan              |
| 96 | inventory_purchase_items | Detail pembelian                    | MVP Lanjutan              |
| 97 | inventory_purchase_receipts | Penerimaan barang                   | MVP Lanjutan              |
| 98 | inventory_purchase_receipt_items | Detail penerimaan                   | MVP Lanjutan              |
| 99 | inventory_purchase_payments | Penghubung pembelian dan pembayaran | MVP Lanjutan              |
| 100 | inventory_batch_allocations | Alokasi stok dari batch             | MVP Lanjutan              |
| 101 | inventory_usages | Header pemakaian barang             | MVP Lanjutan |
| 102 | inventory_usage_items | Detail pemakaian barang             | MVP Lanjutan |
| 103 | stocktakes | Proses stock opname                 | MVP Lanjutan              |
| 104 | stocktake_items | Detail penghitungan fisik           | MVP Lanjutan              |
| 105 | inventory_adjustments | Header penyesuaian stok             | MVP Lanjutan              |
| 106 | inventory_adjustment_items | Detail penyesuaian stok             | MVP Lanjutan              |
| 107 | inventory_stock_batches | Batch dan kedaluwarsa               | MVP Lanjutan |
| 108 | asset_categories | Kategori aset                       | MVP Lanjutan              |
| 109 | business_assets | Master aset usaha                   | MVP Lanjutan              |
| 110 | asset_incidents | Insiden aset                        | MVP Lanjutan              |
| 111 | asset_maintenance_schedules | Jadwal perawatan                    | MVP Lanjutan              |
| 112 | asset_maintenance_records | Histori perawatan                   | MVP Lanjutan              |
| 113 | asset_maintenance_costs | Biaya perawatan                     | MVP Lanjutan              |

Koreksi final: `inventory_purchase_payments` wajib masuk daftar karena sebelumnya sudah ditetapkan sebagai penghubung antara pembelian dan pembayaran pemasok. Jangan membuat pembayaran pemasok seolah-olah bagian dari penerimaan barang.

### 2.7. Kelompok G — Pengaturan, dokumen, backup, dan ekspor

| No. | Nama tabel                         | Fungsi                         | Klasifikasi  |
| --- | ---------------------------------- | ------------------------------ | ------------ |
| 114 | receipt_templates | Template nota                  | MVP Inti     |
| 115 | receipt_template_versions | Versi template nota            | MVP Inti     |
| 116 | receipt_documents | Snapshot nota transaksi        | MVP Inti     |
| 117 | reminder_rules | Aturan pengingat               | MVP Inti     |
| 118 | reminder_instances | Kejadian pengingat             | MVP Inti     |
| 119 | reminder_delivery_attempts | Percobaan pengiriman pengingat | MVP Inti     |
| 120 | notifications | Notifikasi aplikasi            | MVP Inti     |
| 121 | notification_delivery_logs | Histori penyampaian notifikasi | MVP Inti     |
| 122 | message_templates | Template pesan                 | MVP Inti     |
| 123 | communication_logs | Histori komunikasi             | MVP Inti     |
| 124 | attachments | Metadata file                  | MVP Inti     |
| 125 | order_attachments | Lampiran order                 | MVP Inti     |
| 126 | incident_attachments | Lampiran insiden               | MVP Inti     |
| 127 | payment_attachments | Bukti pembayaran               | MVP Inti     |
| 128 | asset_attachments | Lampiran aset                  | MVP Lanjutan |
| 129 | maintenance_attachments | Lampiran perawatan             | MVP Lanjutan |
| 130 | attachment_revisions | Histori revisi lampiran        | MVP Inti     |
| 131 | backup_jobs | Proses backup                  | MVP Inti     |
| 132 | backup_files | Daftar file backup             | MVP Inti     |
| 133 | restore_jobs | Proses pemulihan               | MVP Inti     |
| 134 | export_jobs | Proses ekspor data             | MVP Inti     |
| 135 | data_export_files | File hasil ekspor              | MVP Inti     |
| 136 | business_settings | Pengaturan usaha               | MVP Inti     |
| 137 | business_setting_versions | Histori versi pengaturan       | MVP Inti     |
| 138 | document_number_sequences | Pembentuk nomor dokumen        | MVP Inti     |


### 2.8. Kelompok H — Integrasi lokal Android

> **Koreksi klasifikasi berdasarkan DEC-132 (2026-12-12):** H-L02 `license_cache` dipromosikan menjadi MVP Inti terbatas khusus entitlement order M3. Tujuh tabel LOCAL H lainnya dan seluruh tabel SERVER H tetap MVP Lanjutan. Promosi ini tidak mengaktifkan registrasi pusat, sinkronisasi umum, panel admin, atau integrasi server penuh.


| No. | Nama tabel | Fungsi | Klasifikasi |
|---:|---|---|---|
| H-L01 | business_registration_requests | Antrean registrasi usaha offline | MVP Lanjutan |
| H-L02 | license_cache | Cache lisensi signed untuk entitlement order M3 | MVP Inti terbatas |
| H-L03 | central_approval_request_queue | Antrean permintaan persetujuan pusat | MVP Lanjutan |
| H-L04 | sync_operations | Transactional outbox operasi lokal | MVP Lanjutan |
| H-L05 | sync_cursors | Posisi sinkronisasi | MVP Lanjutan |
| H-L06 | sync_conflicts | Catatan konflik sinkronisasi | MVP Lanjutan |
| H-L07 | central_announcement_cache | Cache pengumuman pusat | MVP Lanjutan |
| H-L08 | announcement_acknowledgement_queue | Antrean acknowledgement offline | MVP Lanjutan |

**Definisi rancangan H-L07/H-L08 yang disetujui — 2026-12-10:**
- H-L07 `central_announcement_cache`: PK `id` UUIDv4; kolom rancangan `announcement_id`, `announcement_version`, `content_snapshot_json`, `category`, `is_mandatory`, `valid_from`, `expires_at`, `target_snapshot_json`, `content_signature`, `server_updated_at`, `cached_at`, `withdrawn_at`. UNIQUE `(announcement_id, announcement_version)`. Cache bersifat read-only; server authoritative. Withdrawal memakai soft marker; snapshot yang masih dirujuk ACK/audit tidak boleh dihapus.
- H-L08 `announcement_acknowledgement_queue`: PK `id` UUIDv4; kolom rancangan `announcement_id`, `announcement_version`, `user_id`, `idempotency_key`, `sync_operation_id`, `read_at`, `sent_at`, `acknowledged_at`, `ack_status`, `created_at`. UNIQUE `(announcement_id, announcement_version, user_id)` dan UNIQUE `(idempotency_key)`. ACK resmi hanya setelah konfirmasi server.
- Retry/backoff/error lifecycle dikelola H-L04 `sync_operations`; tidak membuat retry engine kedua. `user_id` lokal dipetakan ke identitas pusat oleh lapisan sinkronisasi terautentikasi; tidak ada FK lintas database.
- Definisi di atas menyelesaikan rancangan konseptual dan nama kolom, tetapi tipe fisik final, indeks, signature verification, API, DDL, dan uji retensi masih harus diverifikasi. Jangan membuat migration sebelum gerbang schema freeze.

**Kandidat yang belum disahkan:** `app_update_records` muncul pada salah satu daftar ERD yang dibuat assistant, tetapi tidak ditemukan sebagai keputusan eksplisit pengguna atau definisi Data Dictionary. Karena belum ada kebutuhan bisnis yang terverifikasi, tabel ini tidak dihitung dan tidak masuk baseline fisik.

### 2.9. Ringkasan inventaris database lokal

### 146 tabel

Jumlah inventaris database lokal yang telah didukung daftar ERD dan Data Dictionary setelah mengecualikan kandidat `app_update_records` yang belum mempunyai sumber persetujuan pengguna. Baris H-L01 sampai H-L08 adalah tabel lokal; tabel server tidak dihitung di subtotal ini.

| Kelompok | Jumlah LOCAL |
|---|---:|
| A — Identitas dan akses | 8 |
| B — Pelanggan dan pesanan | 15 |
| C — Produksi dan serah terima | 15 |
| D — Keuangan | 26 |
| E — Loyalitas dan mitra | 26 |
| F — Persediaan dan aset | 23 |
| G — Pengaturan dan dokumen | 25 |
| H — Integrasi lokal | 8 |
| **Total LOCAL** | **146** |

Catatan audit: jumlah di atas adalah inventaris tabel rancangan, bukan jumlah tabel yang harus langsung dibuat dalam Room. Ada tabel yang hanya diperlukan ketika fitur lanjutan diaktifkan.

### 2.9. Temuan yang harus diperiksa sebelum daftar ini dikunci

Ada tiga hal yang sengaja saya tandai agar tidak menjadi kesalahan ketika nanti dibuatkan SQL:

* `inventory_purchase_payments` merupakan tabel penghubung. Relasinya harus memastikan pembayaran yang dialokasikan benar-benar terkait dengan pembelian dan pemasok yang sesuai.

* `inventory_stock_batches` memerlukan relasi detail penerimaan yang jelas dan alokasi batch pada detail pemakaian. Tidak cukup hanya menyimpan nomor batch.

* `announcement_acknowledgement_queue` merupakan antrean lokal. Tabel server `announcement_acknowledgements` tidak boleh dimasukkan ke database Android sebagai sumber kebenaran.

Selain itu, seluruh tabel anak tetap wajib memiliki composite FK dan isolasi `business_id` sesuai konvensi Bagian 1.

### Langkah berikutnya

Bagian 3 — Daftar Tabel Final Database Server Pusat.

Setelah inventaris server selesai, kita akan:

* memeriksa seluruh hubungan lokal–server;

* memastikan tidak ada tabel server yang tertinggal di lokal;

* menetapkan daftar final seluruh tabel;

* menyusun diagram ERD lintas domain.

Belum ada database atau file dokumentasi yang dibuat pada tahap ini.

### Tahap 7 — Penyusunan ERD Induk Final

### Bagian 3: Daftar Tabel Final Database Server Pusat

Sekarang kita inventarisasi database server. Berbeda dengan database Android, server bertanggung jawab atas identitas pusat, langganan, lisensi, kebijakan program mitra, persetujuan, dan penerimaan sinkronisasi.

Aturan utama: server tidak mengambil alih seluruh transaksi operasional laundry. Data pelanggan, pesanan, produksi, dan pembayaran laundry tetap berada di database lokal.

### 3.1. Kelompok H1 — Identitas dan registrasi pusat

**Tahap produk:** seluruh 30 tabel SERVER Domain H merupakan MVP Lanjutan; admin pusat, paket/langganan, lisensi, approval, sinkronisasi pusat, dan pengumuman tidak menjadi dependensi MVP lokal awal.


| No. | Nama tabel                     | Fungsi                          |
| --- | ------------------------------ | ------------------------------- |
| 1   | central_businesses             | Identitas resmi usaha di server |
| 2   | business_registrations         | Histori proses registrasi       |
| 3   | business_registration_services | Jenis layanan saat registrasi   |

Relasi:

```text
central_businesses
        │
        └── business_registrations
                    │
                    └── business_registration_services
```

Ketentuan:

* `central_businesses` adalah identitas pusat resmi.

* `business_registrations` menyimpan proses dan histori, bukan identitas utama.

* Permintaan registrasi yang dikirim ulang harus dikenali melalui idempotency key.

* Registrasi tidak otomatis mengaktifkan lisensi atau langganan.

### 3.2. Kelompok H2 — Paket dan hak fitur

| No. | Nama tabel                    | Fungsi                         |
| --- | ----------------------------- | ------------------------------ |
| 4   | subscription_packages         | Paket langganan                |
| 5   | package_features              | Katalog fitur                  |
| 6   | package_feature_assignments   | Fitur yang tersedia pada paket |
| 7   | business_subscriptions        | Langganan usaha                |
| 8   | subscription_history          | Histori perubahan langganan    |
| 9   | package_addons                | Katalog add-on                 |
| 10  | business_addon_subscriptions  | Add-on yang digunakan usaha    |
| 11  | business_feature_entitlements | Hak fitur efektif              |
| 12  | manual_feature_grants         | Pemberian hak fitur khusus     |

Relasi utama:

```text
subscription_packages
        │
        └── package_feature_assignments
                       │
                       └── package_features

central_businesses
        │
        ├── business_subscriptions
        │       └── subscription_history
        │
        ├── business_addon_subscriptions
        │
        ├── manual_feature_grants
        │
        └── business_feature_entitlements
```

### Aturan final

`business_feature_entitlements` merupakan hasil pemberian hak fitur, bukan pengganti histori sumbernya.

Satu entitlement harus memiliki tepat satu sumber:

* `subscription_id`;

* `addon_subscription_id`;

* `trial_id`;

* `manual_feature_grant_id`.

Pemeriksaan ini wajib diterapkan menggunakan CHECK constraint dan indeks unik parsial.

Perubahan paket tidak boleh menghapus histori hak fitur sebelumnya.

### 3.3. Kelompok H3 — Masa uji coba

| No. | Nama tabel      | Fungsi                      |
| --- | --------------- | --------------------------- |
| 13  | trial_policies  | Aturan masa uji coba        |
| 14  | business_trials | Riwayat masa uji coba usaha |

Relasi:

```text
trial_policies
       │
       └── business_trials
                    │
                    └── business_feature_entitlements
```

Aturan:

* Durasi dan fitur trial dikonfigurasi pusat.

* Perpanjangan harus tercatat.

* Trial yang berakhir tidak menghapus data usaha.

* Pembatasan akses tidak boleh menghilangkan hak ekspor dan backup.

### 3.4. Kelompok H4 — Tagihan dan pembayaran langganan

| No. | Nama tabel                 | Fungsi               |
| --- | -------------------------- | -------------------- |
| 15  | subscription_invoices      | Tagihan langganan    |
| 16  | subscription_invoice_items | Rincian tagihan      |
| 17  | subscription_payments      | Pembayaran langganan |

Relasi:

```text
central_businesses
        │
        └── subscription_invoices
                    │
                    ├── subscription_invoice_items
                    │
                    └── subscription_payments
```

Pembayaran ini merupakan transaksi penyedia aplikasi. Jangan menggabungkannya dengan tabel pembayaran pelanggan laundry pada database lokal.

### 3.5. Kelompok H5 — Lisensi dan perangkat

| No. | Nama tabel              | Fungsi                                    |
| --- | ----------------------- | ----------------------------------------- |
| 18  | business_licenses       | Lisensi usaha                             |
| 19  | central_devices         | Identitas perangkat di server             |
| 20  | device_license_bindings | Hubungan lisensi dengan perangkat         |
| 21  | license_claims          | Permintaan klaim atau perubahan perangkat |

Relasi:

```text
central_businesses
        │
        ├── business_licenses
        │       └── device_license_bindings
        │
        └── central_devices
                    │
                    └── device_license_bindings
```

`license_claims` mencatat permintaan perubahan atau klaim lisensi yang memerlukan validasi.

Ketentuan:

* Lisensi yang dicabut tidak dihapus.

* Binding perangkat mempunyai histori.

* Satu usaha hanya boleh memiliki satu perangkat utama aktif pada MVP.

* Perubahan perangkat harus melalui prosedur validasi.

* Server menjadi sumber kebenaran status lisensi.

### 3.6. Kelompok H6 — Administrasi pusat

| No. | Nama tabel               | Fungsi                         |
| --- | ------------------------ | ------------------------------ |
| 22  | central_admin_users      | Akun administrator pusat       |
| 23  | central_admin_sessions   | Sesi administrator             |
| 24  | central_admin_audit_logs | Histori tindakan administrator |

Walaupun tahap awal hanya menggunakan satu Super Admin, struktur ini tetap dapat dikembangkan.

Ketentuan:

* Autentikasi pusat terpisah dari autentikasi aplikasi laundry.

* Sesi dapat dicabut.

* Tindakan sensitif masuk audit log.

* MFA direkomendasikan.

* Kredensial admin tidak boleh berada di database Android.

### 3.7. Kelompok H7 — Persetujuan pusat

| No. | Nama tabel                 | Fungsi                 |
| --- | -------------------------- | ---------------------- |
| 25  | central_approval_requests  | Permintaan persetujuan |
| 26  | central_approval_decisions | Keputusan persetujuan  |

Relasi:

```text
central_approval_requests
          │
          └── central_approval_decisions
```

Antrean lokal tetap berada di Android melalui `central_approval_request_queue`.

Server menyimpan permintaan dan keputusan resminya.

### Ketentuan integritas

Setiap keputusan harus terkait dengan:

* ID permintaan;

* usaha yang mengajukan;

* jenis operasi;

* nilai atau payload yang disetujui;

* administrator yang memutuskan;

* waktu keputusan;

* bukti autentikasi keputusan.

Keputusan tidak boleh digunakan untuk permintaan lain.

### 3.8. Kelompok H8 — Sinkronisasi

| No. | Nama tabel  | Fungsi                                    |
| --- | ----------- | ----------------------------------------- |
| 27  | sync_events | Histori penerimaan dan event sinkronisasi |

`sync_operations`, `sync_cursors`, dan `sync_conflicts` tetap berada di database lokal Android.

Relasi konseptual:

```text
ANDROID
sync_operations
sync_cursors
sync_conflicts
       │
       ▼
      API
       │
       ▼
SERVER
sync_events
```

Aturan:

* Operasi yang diterima harus dikenali berdasarkan ID operasi.

* Pengiriman ulang tidak boleh membuat transaksi ganda.

* Payload berbeda dengan idempotency key sama harus ditolak.

* Konflik ekonomi harus divalidasi berdasarkan domain.

* Server tidak boleh menganggap perubahan saldo lokal sebagai fakta yang otomatis sah.

### 3.9. Domain E — Tabel server program mitra parfum

**Tahap produk:** MVP Lanjutan (mendukung program mitra parfum yang dijadwalkan setelah MVP lokal awal).


| No. | Nama tabel | Fungsi | Database |
|---:|---|---|---|
| E-S01 | partner_program_rules | Kebijakan resmi program mitra | SERVER |
| E-S02 | central_partner_rewards | Katalog hadiah mitra pusat | SERVER |

`partner_program_rules` pada database lokal E12 adalah cache untuk penggunaan offline; tabel SERVER di sini merupakan sumber aturan resmi. `central_partner_rewards` merupakan katalog pusat, sedangkan `partner_rewards` lokal adalah cache. Tidak ada foreign key langsung lintas database.

Data yang perlu mempunyai versi:

* rasio pembelian parfum terhadap kredit transaksi;

* masa berlaku setiap lot kredit;

* aturan penukaran kredit;

* formula poin mitra;

* batas pemberian poin;

* aturan pembatalan dan pemulihan kredit;

* aturan hadiah dan penukaran.

Aplikasi lokal boleh menyimpan cache kebijakan, tetapi cache tidak boleh menjadi sumber perubahan kebijakan resmi.

Catatan audit: grant kredit dan keputusan ekonomi harus memiliki identitas operasi pusat yang dapat ditelusuri pada ledger lokal. Jangan membuat saldo kredit lokal hanya berdasarkan angka yang dikirim tanpa referensi grant yang unik.

### 3.10. Kelompok H10 — Pengumuman pusat

| No. | Nama tabel                    | Fungsi                         |
| --- | ----------------------------- | ------------------------------ |
| 29  | central_announcements         | Konten pengumuman              |
| 30  | announcement_targets          | Sasaran penerima               |
| 31  | announcement_acknowledgements | Pengakuan penerimaan/pembacaan |

Relasi:

```text
central_announcements
        │
        ├── announcement_targets
        │
        └── announcement_acknowledgements
```

Aplikasi lokal mempunyai:

* `central_announcement_cache`;

* `announcement_acknowledgement_queue`.

Keduanya bukan sumber data resmi server.

### 3.11. Ringkasan inventaris server

### 32 tabel SERVER

Inventaris server gabungan: 30 tabel Domain H dan 2 tabel Domain E untuk program mitra.

| Kelompok                 | Jumlah |
| ------------------------ | ------ |
| Identitas dan registrasi | 3      |
| Paket dan hak fitur      | 9      |
| Masa uji coba            | 2      |
| Tagihan dan pembayaran   | 3      |
| Lisensi dan perangkat    | 4      |
| Administrasi pusat       | 3      |
| Persetujuan              | 2      |
| Sinkronisasi             | 1      |
| Kebijakan mitra (E)      | 2      |
| Pengumuman (H)           | 3      |
| **Total SERVER**         | **32** |

### 3.12. Audit batas database lokal dan server

Berikut beberapa tabel yang harus tetap berada di tempat yang tepat.

| Tabel                          | Lokasi final | Alasan                     |
| ------------------------------ | ------------ | -------------------------- |
| businesses                     | Lokal        | Identitas operasional      |
| central_businesses             | Server       | Identitas pusat            |
| registered_devices             | Lokal        | Identitas aplikasi         |
| central_devices                | Server       | Registrasi perangkat pusat |
| license_cache                  | Lokal        | Cache hak lisensi          |
| business_licenses              | Server       | Sumber lisensi resmi       |
| central_approval_request_queue | Lokal        | Antrean offline            |
| central_approval_requests      | Server       | Permintaan resmi           |
| central_approval_decisions     | Server       | Keputusan resmi            |
| sync_operations                | Lokal        | Outbox operasi             |
| sync_events                    | Server       | Event penerimaan           |
| central_announcement_cache     | Lokal        | Cache pengumuman           |
| central_announcements          | Server       | Konten resmi               |

Koreksi penting: tabel lokal yang sudah disebutkan pada Bagian 2 tidak boleh dimasukkan kembali ke database server hanya karena server menerima salinan metadata atau event-nya.

### 3.13. Temuan yang perlu ditutup sebelum daftar server dikunci

Ada dua hal yang perlu diperhatikan saat menyusun Kamus Data final:

* `partner_program_rules` harus mempunyai versi kebijakan yang tidak dapat ditimpa begitu saja. Perubahan aturan hanya berlaku sesuai tanggal efektif.

* Pemberian kredit dan poin mitra harus memiliki referensi grant atau operasi pusat yang unik. Ledger lokal harus dapat membuktikan sumber pemberian tersebut dan mencegah penerapan ulang.

Tidak perlu menambahkan tabel server untuk menyimpan salinan seluruh pesanan laundry. Itu akan memperbesar kompleksitas dan membuat sinkronisasi data pribadi menjadi lebih luas tanpa kebutuhan MVP yang jelas.

### Hasil Bagian 3

Inventaris database lokal

135 tabel

Inventaris database server

32 tabel

Total inventaris

### 178 tabel

Jumlah ini masih merupakan inventaris rancangan. Belum seluruhnya menjadi skema SQL atau Room Entity.

### Berikutnya: Bagian 4 — Audit Total 166 Tabel

Tahap berikutnya akan memeriksa:

* nama dan fungsi tabel yang mungkin tumpang tindih;

* relasi induk-anak yang belum mempunyai induk;

* tabel penghubung yang belum tercatat;

* tabel yang seharusnya lokal tetapi masuk server, atau sebaliknya;

* tabel yang sebenarnya belum diperlukan untuk MVP;

* kekurangan entitas yang bisa menyebabkan aturan bisnis tidak dapat diterapkan.

Setelah audit itu selesai, kita tetapkan daftar tabel final dan mulai menyusun diagram ERD lintas domain.

### Tahap 7 — ERD Induk Final

### Bagian 4: Audit Total Tabel Lokal dan Server

Catatan historis: jumlah 166 tabel pada draf sebelumnya belum memasukkan seluruh tabel integrasi lokal. Angka tersebut telah disupersede oleh baseline final 178 identitas fisik (146 LOCAL + 32 SERVER) yang dirinci pada Bagian 8.1.

### 4.1. Koreksi jumlah inventaris

Rinciannya setelah menghapus duplikasi `supplier_payments` dan memasukkan tabel integrasi lokal yang belum tercantum:

| Database      | Jumlah final inventaris |
| ------------- | ----------------------- |
| Android lokal | 146                     |
| Server pusat  | 32                      |
| Total         | 178                     |

Koreksi pengelompokan:

* `supplier_payments` hanya satu tabel, ditempatkan di kelompok keuangan. `inventory_purchase_payments` tetap menjadi tabel penghubung pembayaran pembelian persediaan.

* `central_approval_request_queue` berada di Domain H LOCAL, bukan Domain E.

* Delapan tabel integrasi lokal H tercantum pada bagian 2.8, termasuk dua cache pengumuman.

* `supplier_payments` hanya tercantum di D; `inventory_batch_allocations` hanya di F.

* Dua tabel server program mitra (`partner_program_rules`, `central_partner_rewards`) dimiliki Domain E, bukan H.

Angka 178 ini adalah jumlah identitas fisik dalam inventaris rancangan, bukan jumlah tabel yang wajib dibuat pada MVP.

### 4.2. Audit duplikasi dan kepemilikan tabel

Berikut hasil pemeriksaan berdasarkan daftar yang telah kita susun.

| Objek yang diperiksa                      | Hasil                               | Keputusan                                      |
| ----------------------------------------- | ----------------------------------- | ---------------------------------------------- |
| Identitas usaha                           | Tidak perlu tabel profil duplikat   | businesses lokal dan central_businesses server |
| Identitas perangkat                       | Lokal dan server berbeda fungsi     | Pertahankan keduanya                           |
| Lisensi                                   | Cache lokal dan sumber resmi server | Pertahankan keduanya                           |
| Persetujuan pusat                         | Antrean lokal dan keputusan server  | Pertahankan pemisahan                          |
| Sinkronisasi                              | Outbox lokal dan event server       | Pertahankan pemisahan                          |
| Pengumuman                                | Cache lokal dan data resmi server   | Pertahankan pemisahan                          |
| Pembayaran laundry dan langganan aplikasi | Berbeda domain ekonomi              | Jangan digabung                                |
| Pembayaran pemasok                        | Satu tabel sumber                   | Hapus duplikasi inventaris                     |
| Nota transaksi dan template nota          | Berbeda fungsi                      | Pertahankan keduanya                           |
| Backup dan ekspor                         | Berbeda proses dan hasil            | Pertahankan tabel terpisah                     |

Kesimpulan: tidak ditemukan alasan untuk menggabungkan tabel-tabel tersebut hanya karena namanya mirip. Pemisahan lokal dan server memang diperlukan karena keduanya memiliki kewenangan berbeda.

### 4.3. Audit relasi dan foreign key

Ini bagian yang lebih penting daripada sekadar menghitung tabel. Tabel yang ada belum tentu bisa menjamin integritas data jika hubungan antartabelnya salah.

A. Relasi yang wajib memiliki integritas kuat

* Usaha → seluruh data operasional

    Setiap tabel operasional lokal harus memiliki `business_id` dan foreign key komposit yang memastikan data tidak dapat mengacu ke entitas milik usaha lain.

* Pesanan → pelanggan dan rincian pesanan

    Setiap pesanan harus mempunyai identitas usaha dan referensi pelanggan yang valid. Rincian pesanan tidak boleh terlepas dari pesanan induknya.

* Pembayaran → alokasi dan transaksi keuangan

    Satu pembayaran yang sudah dikonfirmasi hanya menghasilkan satu pencatatan penerimaan uang. Alokasi ke beberapa pesanan tidak boleh membuat penerimaan uang tercatat berulang.

* Kredit dan poin → lot dan ledger

    Pengurangan, pemberian, pemulihan, serta penukaran harus mempunyai referensi transaksi. Saldo tidak boleh menjadi satu-satunya bukti.

* Persediaan → sumber pergerakan stok

    Setiap pergerakan stok harus mempunyai satu sumber yang jelas, seperti penerimaan pembelian, pemakaian, stock opname, atau penyesuaian.

* Lampiran → dokumen pemiliknya

    Foto dan berkas harus menggunakan tabel penghubung eksplisit, bukan hanya `entity_type` dan `entity_id` tanpa foreign key.

B. Relasi lokal–server

Tidak boleh menggunakan foreign key SQLite/Room yang menyeberang ke database server. Hubungan dilakukan melalui ID pusat, referensi operasi, dan validasi API.

### 4.4. Audit risiko tabel yang belum cukup jelas

Saya menemukan beberapa hal yang perlu ditutup sebelum ERD dinyatakan final.

| Temuan                     | Risiko                                                 | Tindakan desain                                                               |
| -------------------------- | ------------------------------------------------------ | ----------------------------------------------------------------------------- |
| Katalog hadiah mitra       | Daftar hadiah lokal dapat berbeda dari kebijakan pusat | Tetapkan server sebagai sumber katalog resmi dan lokal sebagai cache/snapshot |
| Harga dan formula layanan  | Perubahan harga dapat mengubah histori pesanan         | Simpan snapshot per rincian pesanan                                           |
| Persetujuan koreksi kredit | Permintaan offline dapat diproses dua kali             | Gunakan ID permintaan dan keputusan unik                                      |
| Pembayaran campuran        | Saldo akun dapat tercatat ganda                        | Pisahkan pembayaran, alokasi, dan posting akun                                |
| Penerimaan stok bertahap   | Jumlah diterima dapat melebihi jumlah pembelian        | Validasi akumulasi penerimaan secara transaksional                            |
| Penyerahan sebagian        | Jumlah yang diserahkan dapat melebihi jumlah pesanan   | Validasi kuantitas tersisa secara atomik                                      |
| Pemulihan backup           | Restore dapat merusak database aktif                   | Gunakan staging, validasi, lalu pergantian database dengan rollback           |

### Temuan khusus: katalog hadiah mitra

Saat ini `partner_rewards` ada di daftar tabel lokal, sementara `partner_program_rules` ada di server.

Keduanya harus dibedakan:

* `partner_program_rules`: kebijakan program, misalnya rasio poin, masa berlaku, batas penukaran.

* `partner_rewards`: definisi hadiah yang ditampilkan dan dapat ditukarkan.

Katalog hadiah sebaiknya memiliki sumber resmi di server. Aplikasi Android menyimpan cache dan snapshot saat penukaran supaya histori tidak berubah ketika katalog diperbarui.

Saya tandai ini sebagai kewajiban arsitektur, tetapi belum menambahkan tabel baru ke angka 170 sebelum struktur katalog pusat dan hubungan produk/fulfillment-nya dipastikan. Kita tidak perlu membuat tabel hanya untuk mengejar kelengkapan inventaris.

### 4.5. Audit kelengkapan MVP

Satu koreksi penting: daftar 170 tabel tidak berarti seluruh tabel harus masuk aplikasi versi pertama.

Pembagian yang sudah kita sepakati tetap berlaku:

| Kelompok                                                   | Prioritas                          |
| ---------------------------------------------------------- | ---------------------------------- |
| Identitas usaha, pengguna, dan izin                        | MVP Inti                           |
| Pelanggan, layanan, dan pesanan dasar                      | MVP Inti                           |
| Produksi, QC, dan penyerahan dasar                         | MVP Inti                           |
| Pembayaran dasar pesanan                                   | MVP Inti                           |
| Kredit mitra dan poin dasar                                | Sesuai kebutuhan program mitra MVP |
| Persediaan dasar dan pemakaian stok                        | MVP Inti                           |
| Pembelian pemasok dan penerimaan bertahap                  | MVP Lanjutan                       |
| Deposit, kredit pelanggan, dan alokasi pembayaran kompleks | MVP Lanjutan                       |
| Keanggotaan dan promosi lanjutan                           | MVP Lanjutan                       |
| Multi-perangkat dan multi-platform                         | Roadmap                            |
| Integrasi pembayaran otomatis                              | Roadmap                            |
| Analitik lintas usaha                                      | Roadmap                            |

Klasifikasi ini juga mencegah kesalahan implementasi: membuat semua tabel sekarang hanya karena sudah masuk ERD jangka panjang.

### 4.6. Hasil audit Bagian 4

Duplikasi tabel

Dikoreksi

Pemisahan lokal–server

Konsisten

Integritas relasi

Aturan ditetapkan

Katalog hadiah mitra

Perlu finalisasi

Batas MVP dan roadmap

Ditetapkan

Keputusan tahap ini: kita tidak mengunci ERD hanya berdasarkan jumlah tabel. Katalog hadiah mitra dan beberapa detail relasi tetap harus masuk daftar penyelesaian sebelum skema final dibekukan.

### Tahap berikutnya: Bagian 5 — Peta Relasi ERD Induk

Saya akan menyusun peta relasi berdasarkan domain, mulai dari identitas usaha, pelanggan, layanan, dan pesanan, lalu menghubungkannya dengan produksi, keuangan, loyalitas, persediaan, serta server pusat. Tujuannya memastikan seluruh alur bisnis memiliki jalur relasi yang jelas sebelum diterjemahkan menjadi diagram dan kamus data final.

### Tahap 7 — ERD Induk Final

### Bagian 5: Peta Relasi Antar-Domain

Pada bagian ini kita mulai menghubungkan seluruh kelompok tabel. Fokusnya bukan mengulang kamus data, melainkan memastikan alur bisnis dapat ditelusuri dari awal sampai akhir.

Saya membaginya menjadi sembilan peta relasi agar mudah diperiksa dan nantinya diterjemahkan menjadi diagram ERD.

### 5.1. Identitas usaha dan pengguna

```mermaid

erDiagram
    BUSINESSES ||--o{ USERS : memiliki
    BUSINESSES ||--o{ USER_PERMISSIONS : mengatur
    USERS ||--o{ USER_PERMISSIONS : menerima
    USERS ||--o{ USER_SESSIONS : menggunakan
    REGISTERED_DEVICES ||--o{ USER_SESSIONS : digunakan
    BUSINESSES ||--o{ REGISTERED_DEVICES : mendaftarkan
    BUSINESSES ||--o{ AUDIT_LOGS : mencatat
    USERS o|--o{ AUDIT_LOGS : melakukan
    BUSINESSES ||--o{ BUSINESS_SETTINGS : memiliki
    BUSINESSES ||--o{ BUSINESS_SETTING_VERSIONS : memiliki_riwayat
    BUSINESSES ||--o{ ONBOARDING_PROGRESS : menyimpan
```

Aturan relasi:

* Satu usaha mempunyai banyak pengguna, tetapi setiap pengguna terikat pada satu usaha.

* Pengguna mempunyai sesi penggunaan.

* Beberapa pengguna dapat menggunakan perangkat utama yang sama.

* Setiap tindakan penting dapat ditelusuri melalui audit log.

* Pengaturan usaha tidak boleh mengubah snapshot transaksi historis.

Catatan: `USER_PERMISSIONS` merupakan izin tambahan per pengguna. Peran OWNER dan EMPLOYEE tetap menjadi identitas dasar kewenangan.

### 5.2. Pelanggan, layanan, dan pesanan

```mermaid

erDiagram
    BUSINESSES ||--o{ CUSTOMERS : memiliki
    CUSTOMERS ||--o{ ORDERS : membuat
    USERS ||--o{ ORDERS : created_by
    SERVICE_CATEGORIES ||--o{ SERVICES : mengelompokkan
    SERVICES ||--o{ SERVICE_VARIANTS : memiliki
    SERVICES ||--o{ SERVICE_ADDITIONAL_FEES : memiliki
    ORDERS ||--|{ ORDER_ITEMS : berisi
    SERVICES ||--o{ ORDER_ITEMS : digunakan
    SERVICE_VARIANTS o|--o{ ORDER_ITEMS : dipilih
    ORDERS ||--o{ ORDER_ADJUSTMENTS : memiliki
    ORDERS ||--o{ ORDER_REVISIONS : direvisi
    ORDERS ||--o{ ORDER_WORK_GROUPS : dibagi
    ORDER_WORK_GROUPS ||--o{ ORDER_WORK_GROUP_ITEMS : berisi
    ORDER_ITEMS ||--o{ ORDER_WORK_GROUP_ITEMS : dialokasikan
    CUSTOMERS ||--o{ CUSTOMER_NOTES : memiliki
    CUSTOMERS ||--o{ CUSTOMER_PREFERENCES : memiliki
    CUSTOMERS ||--o{ CUSTOMER_FOLLOW_UPS : memiliki
    CUSTOMERS ||--o{ CUSTOMER_CONSENTS : memiliki
```

Aturan relasi:

* Satu pelanggan dapat memiliki banyak pesanan.

* Satu pesanan memiliki satu atau lebih rincian layanan.

* Harga dan deskripsi layanan disalin sebagai snapshot ke rincian pesanan.

* Perubahan harga katalog tidak mengubah pesanan lama.

* Catatan, preferensi, tindak lanjut, dan persetujuan pelanggan terhubung ke satu pelanggan.

* Work group hanya mengatur pembagian pekerjaan. Tidak menciptakan pesanan baru dan tidak mengonsumsi kredit transaksi tambahan.

### 5.3. Produksi, QC, insiden, dan penyerahan

```mermaid

erDiagram
    PRODUCTION_WORKFLOWS ||--|{ PRODUCTION_STAGES : memiliki
    ORDERS ||--|{ ORDER_ITEMS : diproses
    ORDER_ITEMS ||--o{ ORDER_ITEM_PRODUCTION_STAGES : memiliki
    PRODUCTION_STAGES ||--o{ ORDER_ITEM_PRODUCTION_STAGES : menjadi
    ORDER_ITEM_PRODUCTION_STAGES ||--o{ PRODUCTION_STAGE_EVENTS : mencatat
    ORDER_ITEMS ||--o{ PRODUCTION_STAGE_EVENTS : item_scope
    ORDERS o|--o{ TASKS : target_order_opsional
    ORDER_ITEMS o|--o{ TASKS : target_order_item_opsional
    ORDER_ITEM_PRODUCTION_STAGES o|--o{ TASKS : target_stage_opsional
    INCIDENTS o|--o{ TASKS : target_incident_opsional
    TASKS ||--o{ TASK_ASSIGNEES : ditugaskan
    USERS ||--o{ TASK_ASSIGNEES : assignee_user
    ORDER_ITEMS ||--o{ QUALITY_CHECKS : diperiksa
    QUALITY_CHECKS ||--o{ QUALITY_CHECK_FINDINGS : menghasilkan
    ORDERS ||--o{ ORDER_HANDOVERS : diserahkan
    ORDER_HANDOVERS ||--|{ ORDER_HANDOVER_ITEMS : berisi
    ORDER_ITEMS ||--o{ ORDER_HANDOVER_ITEMS : diserahkan
    ORDER_ITEMS ||--o{ ORDER_ITEM_STORAGE : disimpan
    STORAGE_LOCATIONS ||--o{ ORDER_ITEM_STORAGE : lokasi_simpan
    ORDERS ||--o{ INCIDENTS : mengalami
    ORDER_ITEMS o|--o{ INCIDENTS : item_target_opsional
    INCIDENTS ||--o{ INCIDENT_EVENTS : memiliki
    INCIDENTS ||--o{ REWORK_JOBS : menyebabkan
    QUALITY_CHECKS o|--o{ REWORK_JOBS : sumber_qc_opsional
    ORDER_ITEMS ||--o{ REWORK_JOBS : dikerjakan_ulang
```

Aturan relasi:

* Setiap `order_item_production_stages` menyimpan `workflow_id` dan `production_stage_id` sebagai composite FK tenant-aware ke satu baris master `production_stages` dalam workflow yang sama, sekaligus menyimpan kode, nama, urutan, dan aturan tahap sebagai snapshot historis.
* Setiap `production_stage_events` wajib menunjuk tepat ke snapshot tahap yang dicatat melalui `order_item_production_stage_id`; event tidak menunjuk langsung ke master `production_stages`.
* Relasi ERD `ORDER_ITEM_PRODUCTION_STAGES ||--o{ PRODUCTION_STAGE_EVENTS` berarti satu snapshot tahap dapat memiliki nol atau banyak event, dan setiap event berasal dari satu snapshot tahap.
* Referensi master hanya menjaga identitas asal; perubahan master tidak mengubah snapshot pesanan yang sudah dibuat.
* Workflow dan tahap produksi disalin sebagai snapshot untuk pesanan baru.
* Pada setiap tabel anak yang menyimpan `order_id` dan `order_item_id`, composite FK tenant-aware `(business_id, order_id, order_item_id)` harus menunjuk `order_items(business_id, order_id, id)`. Candidate key tiga kolom tersedia pada `order_items`; aturan ini mencegah item dari pesanan lain dipasangkan meskipun masih dalam tenant yang sama. Pada `incidents`, `order_item_id` boleh NULL untuk insiden tingkat pesanan; jika terisi, pasangan wajib cocok.

* Riwayat tahap tidak boleh ditimpa ketika status berubah.

* QC dapat dilakukan lebih dari sekali.

* Insiden tidak otomatis membatalkan pesanan atau mengubah pembayaran.

* Penyerahan sebagian dicatat per rincian dan kuantitas.

* Pada milestone loyalty Domain E mendatang, poin loyalitas dapat diberikan setelah seluruh pesanan selesai diserahkan; DEC-147 menunda earning tersebut di luar rilis MVP awal.

### 5.4. Pembayaran dan keuangan

```mermaid

erDiagram
    FINANCIAL_ACCOUNTS ||--o{ ACCOUNT_TRANSACTIONS : memiliki
    PAYMENTS ||--o{ PAYMENT_ORDER_ALLOCATIONS : dialokasikan
    ORDERS ||--o{ PAYMENT_ORDER_ALLOCATIONS : menerima
    PAYMENTS ||--o{ PAYMENT_DEPOSIT_ALLOCATIONS : alokasi_deposit
    CUSTOMER_DEPOSIT_TRANSACTIONS ||--o{ PAYMENT_DEPOSIT_ALLOCATIONS : menerima_alokasi
    PAYMENTS ||--o{ PAYMENT_CREDIT_ALLOCATIONS : alokasi_kredit
    CUSTOMER_CREDIT_TRANSACTIONS ||--o{ PAYMENT_CREDIT_ALLOCATIONS : menerima_alokasi
    FINANCIAL_ACCOUNTS o|--o{ PAYMENT_METHODS : akun_default_opsional
    PAYMENT_METHODS ||--o{ EXPENSE_PAYMENT_ALLOCATIONS : metode_pembayaran
    EXPENSE_CATEGORIES ||--o{ EXPENSES : mengategorikan
    PAYMENTS o|--o| FINANCIAL_TRANSACTIONS : source_payment_optional_unique
    FINANCIAL_TRANSACTIONS ||--o{ ACCOUNT_TRANSACTIONS : diposting
    EXPENSES ||--o{ EXPENSE_PAYMENT_ALLOCATIONS : dibayar
    FINANCIAL_ACCOUNTS ||--o{ EXPENSE_PAYMENT_ALLOCATIONS : paid_from_account
    EXPENSE_PAYMENT_ALLOCATIONS o|--o| FINANCIAL_TRANSACTIONS : source_expense_allocation_optional_unique
    REFUNDS o|--o| FINANCIAL_TRANSACTIONS : source_refund_optional_unique
    CUSTOMER_DEPOSITS ||--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : memiliki
    CUSTOMER_CREDITS ||--o{ CUSTOMER_CREDIT_TRANSACTIONS : memiliki
    RECEIVABLES ||--o{ RECEIVABLE_WRITE_OFFS : dikoreksi
```

Penting: diagram ini merupakan gambaran relasi domain, bukan pengganti seluruh foreign key dan constraint.

Alur uang harus tetap dipisahkan:

* Pembayaran diterima.

* Pembayaran dikonfirmasi.

* Transaksi keuangan dicatat.

* Posting masuk ke akun keuangan.

* Alokasi pembayaran mengurangi tagihan terkait.

Alokasi pembayaran tidak boleh menciptakan penerimaan uang kedua.

Pengembalian uang juga tidak menghapus pembayaran awal. Pengembalian menghasilkan transaksi baru yang dapat ditelusuri ke sumbernya.

### 5.5. Loyalitas pelanggan dan program mitra parfum

```mermaid

erDiagram
    CUSTOMERS ||--o{ CUSTOMER_MEMBERSHIPS : memiliki
    MEMBERSHIP_PROGRAMS ||--o{ MEMBERSHIP_TIERS : memiliki
    CUSTOMER_MEMBERSHIPS ||--o{ MEMBERSHIP_TIER_HISTORY : memiliki_histori_tier
    MEMBERSHIP_TIERS o|--o{ MEMBERSHIP_TIER_HISTORY : tier_sebelumnya
    MEMBERSHIP_TIERS ||--o{ MEMBERSHIP_TIER_HISTORY : tier_baru
    CUSTOMERS ||--o{ CUSTOMER_POINT_LOTS : menerima
    CUSTOMER_LOYALTY_PROGRAMS ||--o{ CUSTOMER_POINT_LOTS : program_poin
    CUSTOMER_POINT_LOTS ||--o{ CUSTOMER_POINT_TRANSACTIONS : dicatat
    CUSTOMER_REWARDS ||--o{ CUSTOMER_REWARD_REDEMPTIONS : ditukar
    CUSTOMER_REWARD_REDEMPTIONS ||--o{ CUSTOMER_POINT_REDEMPTION_ALLOCATIONS : menggunakan
    CUSTOMER_POINT_LOTS ||--o{ CUSTOMER_POINT_REDEMPTION_ALLOCATIONS : lot_poin
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_CREDIT_LOTS : menerima
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_TRANSACTIONS : dicatat
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : digunakan
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_POINT_LOTS : menerima
    PARTNER_POINT_LOTS ||--o{ PARTNER_POINT_TRANSACTIONS : dicatat
    PARTNER_REWARDS ||--o{ PARTNER_REWARD_REDEMPTIONS : ditukar
    PARTNER_REWARD_REDEMPTIONS ||--o{ PARTNER_POINT_REDEMPTION_ALLOCATIONS : menggunakan
    PARTNER_CREDIT_EXCHANGE_REQUESTS ||--o{ PARTNER_CREDIT_EXCHANGE_ALLOCATIONS : menggunakan
    PROMOTIONS ||--o{ PROMOTION_AUDIENCES : menargetkan
    CUSTOMER_SEGMENTS o|--o{ PROMOTION_AUDIENCES : segmen_opsional
    CUSTOMERS o|--o{ PROMOTION_AUDIENCES : pelanggan_terpilih
    PROMOTIONS ||--o{ PROMOTION_COMMUNICATIONS : menjalankan
    CUSTOMERS ||--o{ PROMOTION_COMMUNICATIONS : menerima_promosi
```

Ada dua sistem yang tidak boleh dicampur:

* Loyalitas pelanggan laundry: diberikan kepada pelanggan laundry berdasarkan transaksi yang memenuhi syarat.

* Loyalitas mitra parfum: diberikan kepada usaha laundry mitra berdasarkan aturan program parfum.

Keduanya memiliki ledger dan aturan penukaran sendiri.

Relasi antara pesanan dan ledger poin harus menggunakan referensi pesanan yang unik. Satu pesanan tidak boleh menghasilkan poin dua kali meskipun proses sinkronisasi diulang.

### 5.6. Persediaan dan aset usaha

```mermaid

erDiagram
    INVENTORY_CATEGORIES ||--o{ INVENTORY_ITEMS : mengelompokkan
    INVENTORY_ITEMS ||--o{ INVENTORY_MOVEMENTS : bergerak
    USERS ||--o{ INVENTORY_MOVEMENTS : created_by
    INVENTORY_ITEMS ||--o{ INVENTORY_STOCK_BATCHES : memiliki
    INVENTORY_PURCHASES ||--o{ INVENTORY_PURCHASE_ITEMS : berisi
    INVENTORY_ITEMS ||--o{ INVENTORY_PURCHASE_ITEMS : item_dibeli
    INVENTORY_PURCHASES ||--o{ INVENTORY_PURCHASE_RECEIPTS : menerima
    INVENTORY_PURCHASE_RECEIPTS ||--|{ INVENTORY_PURCHASE_RECEIPT_ITEMS : berisi
    INVENTORY_ITEMS ||--o{ INVENTORY_PURCHASE_RECEIPT_ITEMS : diterima
    INVENTORY_USAGES ||--|{ INVENTORY_USAGE_ITEMS : berisi
    INVENTORY_ITEMS ||--o{ INVENTORY_USAGE_ITEMS : digunakan
    STOCKTAKES ||--|{ STOCKTAKE_ITEMS : menghitung
    INVENTORY_ITEMS ||--o{ STOCKTAKE_ITEMS : item_dihitung
    INVENTORY_ADJUSTMENTS ||--|{ INVENTORY_ADJUSTMENT_ITEMS : menyesuaikan
    INVENTORY_ITEMS ||--o{ INVENTORY_ADJUSTMENT_ITEMS : item_disetel
    ASSET_CATEGORIES ||--o{ BUSINESS_ASSETS : mengelompokkan
    BUSINESS_ASSETS ||--o{ ASSET_INCIDENTS : mengalami
    BUSINESS_ASSETS ||--o{ ASSET_MAINTENANCE_SCHEDULES : dijadwalkan
    ASSET_MAINTENANCE_SCHEDULES o|--o{ ASSET_MAINTENANCE_RECORDS : jadwal_opsional
    BUSINESS_ASSETS ||--o{ ASSET_MAINTENANCE_RECORDS : dirawat
    ASSET_INCIDENTS o|--o{ ASSET_MAINTENANCE_RECORDS : incident_optional
    SUPPLIERS ||--o{ INVENTORY_PURCHASES : memasok
    ASSET_MAINTENANCE_RECORDS ||--o{ ASSET_MAINTENANCE_COSTS : menimbulkan
    EXPENSES o|--o{ ASSET_MAINTENANCE_COSTS : expense_optional
```

Aturan relasi:

* Pergerakan stok harus memiliki sumber transaksi yang jelas.

* Penerimaan pembelian bertahap tidak boleh melebihi kuantitas yang dipesan.

* Pemakaian stok mengurangi stok melalui transaksi atomik.

* Batch dan tanggal kedaluwarsa menjadi dasar FEFO apabila fitur batch diaktifkan.

* Biaya perawatan aset dapat terhubung dengan pengeluaran tanpa mencatat pengeluaran uang dua kali.

### 5.7. Dokumen, lampiran, backup, dan ekspor

```mermaid

erDiagram
    RECEIPT_TEMPLATES ||--o{ RECEIPT_TEMPLATE_VERSIONS : memiliki
    RECEIPT_TEMPLATE_VERSIONS ||--o{ RECEIPT_DOCUMENTS : digunakan
    ORDERS ||--o{ RECEIPT_DOCUMENTS : menghasilkan
    USERS o|--o{ RECEIPT_DOCUMENTS : pembuat_opsional
    ATTACHMENTS ||--o{ ORDER_ATTACHMENTS : ditautkan
    ORDERS ||--o{ ORDER_ATTACHMENTS : memiliki
    ATTACHMENTS ||--o{ INCIDENT_ATTACHMENTS : ditautkan
    INCIDENTS ||--o{ INCIDENT_ATTACHMENTS : memiliki
    ATTACHMENTS ||--o{ ATTACHMENT_REVISIONS : memiliki_riwayat
    BACKUP_JOBS ||--|{ BACKUP_FILES : menghasilkan
    BACKUP_JOBS o|--o{ RESTORE_JOBS : source_backup_optional
    EXPORT_JOBS ||--o{ DATA_EXPORT_FILES : menghasilkan
    REMINDER_RULES ||--o{ REMINDER_INSTANCES : menghasilkan
    REMINDER_INSTANCES ||--o{ REMINDER_DELIVERY_ATTEMPTS : memiliki
    USERS o|--o{ NOTIFICATIONS : penerima_opsional
    NOTIFICATIONS ||--o{ NOTIFICATION_DELIVERY_LOGS : percobaan_kirim
    CUSTOMERS o|--o{ COMMUNICATION_LOGS : pelanggan_opsional
    MESSAGE_TEMPLATES o|--o{ COMMUNICATION_LOGS : template_opsional
    PROMOTION_COMMUNICATIONS o|--o{ COMMUNICATION_LOGS : log_promosi_opsional
```

Aturan penting:

* Nota lama harus mempertahankan snapshot template dan isi transaksinya.

* Berkas disimpan di penyimpanan file, bukan sebagai BLOB besar dalam database.

* Backup harus mencakup database dan berkas yang dirujuk.

* Restore harus memvalidasi integritas sebelum mengganti database aktif.

* Ekspor data harus tetap tersedia sesuai hak pemilik usaha, termasuk setelah langganan berakhir.

### 5.8. Integrasi Android dan server pusat

```mermaid

erDiagram
    CENTRAL_ADMIN_USERS ||--o{ CENTRAL_ADMIN_SESSIONS : memiliki_sesi
    CENTRAL_ADMIN_USERS o|--o{ CENTRAL_ADMIN_AUDIT_LOGS : aktor_opsional
    CENTRAL_ADMIN_USERS o|--o{ BUSINESS_REGISTRATIONS : meninjau_opsional
    CENTRAL_ADMIN_USERS o|--o{ SUBSCRIPTION_HISTORY : mengubah_opsional
    PACKAGE_ADDONS ||--o{ BUSINESS_ADDON_SUBSCRIPTIONS : dilanggan
    CENTRAL_BUSINESSES ||--o{ BUSINESS_ADDON_SUBSCRIPTIONS : memiliki_langganan
```



#### Relasi FK tambahan hasil audit Langkah 4

Relasi pelengkap dipisahkan tegas antara database lokal dan server. Identitas dengan nama tabel sama pada database berbeda diberi alias berbeda pada diagram.

```mermaid
erDiagram
    ACCOUNT_ADJUSTMENTS o|--o| FINANCIAL_TRANSACTIONS : source_adjustment_optional_unique
    ACCOUNT_TRANSFERS o|--o| FINANCIAL_TRANSACTIONS : source_account_transfer_optional_unique
    ASSET_MAINTENANCE_RECORDS o|--o{ INVENTORY_USAGES : maintenance_usage_optional
    ASSET_MAINTENANCE_RECORDS ||--o{ MAINTENANCE_ATTACHMENTS : maintenance_files
    ATTACHMENTS o|--o{ RECEIPT_DOCUMENTS : receipt_file_optional
    ATTACHMENTS ||--o{ ASSET_ATTACHMENTS : asset_file
    ATTACHMENTS ||--o{ MAINTENANCE_ATTACHMENTS : maintenance_file
    ATTACHMENTS ||--o{ PAYMENT_ATTACHMENTS : payment_file
    BUSINESSES ||--o{ ACCOUNT_TRANSFERS : transfer_tenant
    BUSINESSES ||--o{ LICENSE_CACHE : verified_license_cache
    BUSINESSES ||--o{ CENTRAL_APPROVAL_REQUEST_QUEUE : approval_outbox
    BUSINESSES ||--o{ SYNC_OPERATIONS : local_operations
    BUSINESSES ||--o{ SYNC_CURSORS : sync_positions
    BUSINESSES ||--o{ SYNC_CONFLICTS : sync_conflicts
    BUSINESSES ||--o{ BUSINESS_REGISTRATION_REQUESTS : local_registration_requests
    BUSINESSES ||--o{ DOCUMENT_NUMBER_SEQUENCES : sequence_nomor
    BUSINESSES ||--o{ LOCAL_PARTNER_PROGRAM_RULES : local_rule_cache
    BUSINESSES ||--o{ PARTNER_REWARDS : local_reward_cache
    BUSINESSES ||--o{ PERFUME_PARTNER_PROFILES : partner_profile
    BUSINESSES ||--o| BUSINESS_SECURITY_SETTINGS : pengaturan_keamanan_opsional
    BUSINESS_ASSETS ||--o{ ASSET_ATTACHMENTS : asset_files
    ACCOUNT_ADJUSTMENTS o|--o| CASH_COUNTS : linked_count_optional_unique
    CUSTOMERS o|--o{ PAYMENTS : payer_customer_optional
    CUSTOMERS ||--o{ CUSTOMER_CREDITS : credit_accounts
    CUSTOMERS ||--o{ CUSTOMER_DEPOSITS : deposit_accounts
    CUSTOMERS ||--o{ CUSTOMER_POINT_TRANSACTIONS : point_ledger
    CUSTOMERS ||--o{ CUSTOMER_REWARD_REDEMPTIONS : reward_redemptions
    CUSTOMERS ||--o{ RECEIVABLES : customer_balance
    CUSTOMER_CREDITS ||--o{ CUSTOMER_CREDIT_TRANSFERS : destination_credit
    CUSTOMER_CREDITS ||--o{ CUSTOMER_CREDIT_TRANSFERS : source_credit
    CUSTOMER_CREDIT_TRANSACTIONS o|--o{ CUSTOMER_CREDIT_TRANSACTIONS : reversal_source_optional
    CUSTOMER_CREDIT_TRANSFERS ||--|{ CUSTOMER_CREDIT_TRANSACTIONS : transfer_ledger_pair
    CUSTOMER_DEPOSITS ||--o{ CUSTOMER_DEPOSIT_TRANSFERS : destination_deposit
    CUSTOMER_DEPOSITS ||--o{ CUSTOMER_DEPOSIT_TRANSFERS : source_deposit
    CUSTOMER_DEPOSIT_TRANSACTIONS o|--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : reversal_source_optional
    CUSTOMER_DEPOSIT_TRANSFERS ||--|{ CUSTOMER_DEPOSIT_TRANSACTIONS : transfer_ledger_pair
    CUSTOMER_POINT_TRANSACTIONS o|--o{ CUSTOMER_POINT_TRANSACTIONS : reversal_source_optional
    FINANCIAL_ACCOUNTS ||--o{ ACCOUNT_ADJUSTMENTS : akun_adjustment
    FINANCIAL_ACCOUNTS ||--o{ ACCOUNT_TRANSFERS : from_account
    FINANCIAL_ACCOUNTS ||--o{ ACCOUNT_TRANSFERS : to_account
    FINANCIAL_ACCOUNTS ||--o{ CASH_COUNTS : cash_count
    FINANCIAL_ACCOUNTS ||--o{ OWNER_FUNDING_TRANSACTIONS : funding_account
    FINANCIAL_ACCOUNTS ||--o{ PAYMENTS : receiving_account
    FINANCIAL_ACCOUNTS ||--o{ REFUNDS : refund_account
    FINANCIAL_ACCOUNTS ||--o{ SUPPLIER_PAYMENTS : paid_from_account
    INVENTORY_ADJUSTMENT_ITEMS o|--o{ INVENTORY_MOVEMENTS : source_adjustment_item_optional
    INVENTORY_MOVEMENTS ||--o{ INVENTORY_BATCH_ALLOCATIONS : batch_usage
    INVENTORY_PURCHASES ||--o{ INVENTORY_PURCHASE_PAYMENTS : payment_allocations
    INVENTORY_PURCHASE_RECEIPT_ITEMS o|--o{ INVENTORY_MOVEMENTS : source_receipt_item_optional
    INVENTORY_STOCK_BATCHES ||--o{ INVENTORY_BATCH_ALLOCATIONS : allocated_batch
    INVENTORY_USAGE_ITEMS o|--o{ INVENTORY_MOVEMENTS : source_usage_item_optional
    MEMBERSHIP_PROGRAMS ||--o{ CUSTOMER_MEMBERSHIPS : membership_program
    MEMBERSHIP_TIERS o|--o{ CUSTOMER_MEMBERSHIPS : current_tier_optional
    ORDERS o|--o{ CUSTOMER_CREDIT_TRANSACTIONS : source_order_optional
    ORDERS o|--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : source_order_optional
    ORDERS o|--o{ CUSTOMER_POINT_TRANSACTIONS : source_order_optional
    ORDERS o|--o{ INVENTORY_USAGES : order_usage_optional
    ORDERS o|--o{ PARTNER_CREDIT_TRANSACTIONS : source_order_optional
    ORDERS o|--o{ PARTNER_POINT_TRANSACTIONS : source_order_optional
    ORDERS o|--o{ RECEIVABLES : source_order_optional
    ORDERS o|--o{ REFUNDS : refund_order_optional
    ORDERS o|--o{ REMINDER_INSTANCES : order_reminders_optional
    ORDERS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : order_usage
    OWNER_FUNDING_TRANSACTIONS o|--o| FINANCIAL_TRANSACTIONS : source_owner_funding_optional_unique
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_EXCHANGE_ALLOCATIONS : lot_usage
    PARTNER_CREDIT_TRANSACTIONS o|--o{ PARTNER_CREDIT_TRANSACTIONS : reversal_source_optional
    PARTNER_CREDIT_TRANSACTIONS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : allocated_credit
    PARTNER_POINT_LOTS ||--o{ PARTNER_POINT_REDEMPTION_ALLOCATIONS : lot_usage
    PARTNER_POINT_TRANSACTIONS o|--o{ PARTNER_POINT_TRANSACTIONS : reversal_source_optional
    PAYMENTS o|--o{ CUSTOMER_CREDIT_TRANSACTIONS : source_payment_optional
    PAYMENTS o|--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : source_payment_optional
    PAYMENTS o|--o{ RECEIPT_DOCUMENTS : payment_receipt_optional
    PAYMENTS o|--o{ REMINDER_INSTANCES : payment_reminders_optional
    PAYMENTS ||--o{ PAYMENT_ATTACHMENTS : proof_files
    PAYMENTS ||--o{ REFUNDS : refunded_payment
    PAYMENT_METHODS ||--o{ PAYMENTS : payment_method
    PAYMENT_METHODS ||--o{ REFUNDS : refund_method
    PAYMENT_METHODS ||--o{ SUPPLIER_PAYMENTS : paid_by_method
    PAYMENT_SETTLEMENTS o|--o{ CUSTOMER_CREDIT_TRANSACTIONS : settlement_use
    PAYMENT_SETTLEMENTS o|--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : settlement_use
    PAYMENT_SETTLEMENTS ||--o{ PAYMENTS : komponen_settlement
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_CREDIT_EXCHANGE_REQUESTS : requests
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_CREDIT_TRANSACTIONS : credit_ledger
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_POINT_TRANSACTIONS : point_ledger
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_REWARD_REDEMPTIONS : requests
    STOCKTAKE_ITEMS o|--o{ INVENTORY_MOVEMENTS : source_stocktake_item_optional
    SUPPLIERS ||--o{ SUPPLIER_PAYMENTS : supplier_bill
    SUPPLIER_PAYMENTS o|--o| FINANCIAL_TRANSACTIONS : source_supplier_payment_optional_unique
    SUPPLIER_PAYMENTS ||--o{ INVENTORY_PURCHASE_PAYMENTS : allocated_payment
    SYNC_OPERATIONS o|--o{ ANNOUNCEMENT_ACKNOWLEDGEMENT_QUEUE : ack_sync_operation
    SYNC_OPERATIONS ||--o{ SYNC_CONFLICTS : conflict_records
    USERS o|--o{ ACCOUNT_ADJUSTMENTS : approved_by
    USERS o|--o{ BUSINESS_SETTINGS : updated_by
    USERS o|--o{ BUSINESS_SETTING_VERSIONS : changed_by
    USERS o|--o{ CASH_COUNTS : approved_by
    USERS o|--o{ CUSTOMER_CREDIT_TRANSACTIONS : created_by_optional
    USERS o|--o{ CUSTOMER_CREDIT_TRANSFERS : approved_by
    USERS o|--o{ CUSTOMER_DEPOSIT_TRANSACTIONS : created_by_optional
    USERS o|--o{ CUSTOMER_REWARD_REDEMPTIONS : approved_by_optional
    USERS o|--o{ CUSTOMER_REWARD_REDEMPTIONS : requested_by_optional
    USERS o|--o{ OWNER_FUNDING_TRANSACTIONS : approved_by
    USERS o|--o{ PAYMENT_SETTLEMENTS : completed_by
    USERS o|--o{ PROMOTION_COMMUNICATIONS : created_by
    USERS ||--o{ ACCOUNT_ADJUSTMENTS : requested_by
    USERS ||--o{ ACCOUNT_TRANSFERS : transferred_by
    USERS ||--o{ ANNOUNCEMENT_ACKNOWLEDGEMENT_QUEUE : ack_user
    USERS ||--o{ ASSET_INCIDENTS : reported_by
    USERS ||--o{ ASSET_MAINTENANCE_RECORDS : created_by
    USERS ||--o{ CASH_COUNTS : counted_by
    USERS ||--o{ CENTRAL_APPROVAL_REQUEST_QUEUE : requested_by
    USERS ||--o{ CUSTOMER_CREDIT_TRANSFERS : requested_by
    USERS ||--o{ CUSTOMER_DEPOSIT_TRANSFERS : approved_by
    USERS ||--o{ INVENTORY_USAGES : created_by
    USERS ||--o{ OWNER_FUNDING_TRANSACTIONS : owner
    USERS ||--o{ OWNER_FUNDING_TRANSACTIONS : requested_by
    USERS ||--o{ PAYMENT_SETTLEMENTS : created_by
    USERS ||--o{ SUPPLIER_PAYMENTS : paid_by
    CENTRAL_ANNOUNCEMENT_CACHE {
        string id PK
    }
```

```mermaid
erDiagram
    BUSINESS_ADDON_SUBSCRIPTIONS o|--o{ BUSINESS_FEATURE_ENTITLEMENTS : source_addon
    BUSINESS_LICENSES ||--o{ DEVICE_LICENSE_BINDINGS : device_bindings
    BUSINESS_LICENSES ||--o{ LICENSE_CLAIMS : claims
    BUSINESS_REGISTRATIONS ||--o{ BUSINESS_REGISTRATION_SERVICES : registered_services
    BUSINESS_SUBSCRIPTIONS o|--o{ BUSINESS_FEATURE_ENTITLEMENTS : source_subscription
    BUSINESS_SUBSCRIPTIONS ||--o{ SUBSCRIPTION_HISTORY : history
    BUSINESS_TRIALS o|--o{ BUSINESS_FEATURE_ENTITLEMENTS : source_trial
    CENTRAL_ADMIN_USERS ||--o{ CENTRAL_ANNOUNCEMENTS : created_by
    CENTRAL_ADMIN_USERS ||--o{ CENTRAL_APPROVAL_DECISIONS : decided_by
    CENTRAL_ADMIN_USERS ||--o{ MANUAL_FEATURE_GRANTS : granted_by
    CENTRAL_ADMIN_USERS ||--o{ SERVER_PARTNER_PROGRAM_RULES : rule_author
    CENTRAL_ANNOUNCEMENTS ||--o{ ANNOUNCEMENT_ACKNOWLEDGEMENTS : acknowledgements
    CENTRAL_ANNOUNCEMENTS ||--o{ ANNOUNCEMENT_TARGETS : targets
    CENTRAL_APPROVAL_REQUESTS ||--o{ CENTRAL_APPROVAL_DECISIONS : decisions
    CENTRAL_BUSINESSES ||--o{ ANNOUNCEMENT_ACKNOWLEDGEMENTS : acknowledged_by_business
    CENTRAL_BUSINESSES ||--o{ BUSINESS_FEATURE_ENTITLEMENTS : entitlements
    CENTRAL_BUSINESSES ||--o{ BUSINESS_LICENSES : licenses
    CENTRAL_BUSINESSES ||--o{ BUSINESS_REGISTRATIONS : registrations
    CENTRAL_BUSINESSES ||--o{ BUSINESS_SUBSCRIPTIONS : subscriptions
    CENTRAL_BUSINESSES ||--o{ BUSINESS_TRIALS : trials
    CENTRAL_BUSINESSES ||--o{ CENTRAL_APPROVAL_REQUESTS : approval_requests
    CENTRAL_BUSINESSES ||--o{ MANUAL_FEATURE_GRANTS : manual_grants
    CENTRAL_BUSINESSES ||--o{ SUBSCRIPTION_INVOICES : invoices
    CENTRAL_BUSINESSES ||--o{ SYNC_EVENTS : sync_events
    CENTRAL_DEVICES ||--o{ DEVICE_LICENSE_BINDINGS : bound_device
    CENTRAL_DEVICES ||--o{ LICENSE_CLAIMS : claimed_device
    MANUAL_FEATURE_GRANTS o|--o{ BUSINESS_FEATURE_ENTITLEMENTS : source_manual_grant
    PACKAGE_FEATURES ||--o{ BUSINESS_FEATURE_ENTITLEMENTS : entitlement_feature
    PACKAGE_FEATURES ||--o{ MANUAL_FEATURE_GRANTS : granted_feature
    PACKAGE_FEATURES ||--o{ PACKAGE_FEATURE_ASSIGNMENTS : assigned_feature
    SUBSCRIPTION_INVOICES ||--o{ SUBSCRIPTION_INVOICE_ITEMS : invoice_items
    SUBSCRIPTION_INVOICES ||--o{ SUBSCRIPTION_PAYMENTS : invoice_payments
    SUBSCRIPTION_PACKAGES o|--o{ SUBSCRIPTION_HISTORY : new_package
    SUBSCRIPTION_PACKAGES o|--o{ SUBSCRIPTION_HISTORY : previous_package
    SUBSCRIPTION_PACKAGES ||--o{ BUSINESS_SUBSCRIPTIONS : selected_package
    SUBSCRIPTION_PACKAGES ||--o{ PACKAGE_FEATURE_ASSIGNMENTS : feature_assignments
    TRIAL_POLICIES ||--o{ BUSINESS_TRIALS : trial_policy
    CENTRAL_PARTNER_REWARDS {
        string id PK
    }
```

**Alias identitas fisik:** LOCAL_PARTNER_PROGRAM_RULES adalah E12 partner_program_rules pada database LOCAL; SERVER_PARTNER_PROGRAM_RULES adalah E27 partner_program_rules pada database SERVER. Keduanya dua identitas fisik berbeda dan tidak memiliki FK lintas database.

**Batas database:** E27 `partner_program_rules` dan H28+ adalah relasi server; E12 LOCAL `partner_program_rules`, E20 LOCAL `partner_rewards`, H-L07 announcement cache, dan H-L08 acknowledgement queue tidak boleh memiliki FK lintas database ke katalog/announcement server. ID pusat pada cache tetap referensi eksternal yang divalidasi melalui sync/API.

**Kardinalitas posting keuangan:** setiap baris D7 `financial_transactions` harus memiliki tepat satu dari tujuh FK sumber. Setiap sumber hanya boleh menghasilkan 0..1 posting, bukan 1:N. Relasi sumber pada ERD menggunakan kardinalitas 0..1 pada sisi posting dan harus dijaga oleh UNIQUE source key/constraint pada audit fisik.

```mermaid
flowchart TB
    subgraph ANDROID["Database Lokal Android"]
        B["businesses"]
        BR["business_registration_requests"]
        LC["license_cache"]
        SO["sync_operations"]
        SC["sync_cursors"]
        SF["sync_conflicts"]
        AQ["central_approval_request_queue"]
        AC["central_announcement_cache"]
        AA["announcement_acknowledgement_queue"]
    end

    API["API dan Validasi Server"]

    subgraph SERVER["Database Server Pusat"]
        CB["central_businesses"]
        REG["business_registrations"]
        LIC["business_licenses"]
        DEV["central_devices"]
        ENT["business_feature_entitlements"]
        APPROVAL["central_approval_requests / decisions"]
        SYNC["sync_events"]
        RULE["partner_program_rules"]
        ANN["central_announcements"]
    end

    B --> BR
    BR --> API
    SO --> API
    AQ --> API
    AA --> API
    API --> CB
    API --> REG
    API --> LIC
    API --> DEV
    API --> ENT
    API --> APPROVAL
    API --> SYNC
    API --> RULE
    API --> ANN
    LIC --> LC
    ANN --> AC
```

Prinsip arsitektur:

* Android tetap dapat menjalankan operasi lokal yang memang diizinkan.

* Operasi yang membutuhkan persetujuan pusat masuk antrean ketika offline.

* Server memvalidasi operasi yang memiliki dampak ekonomi.

* Sinkronisasi harus idempotent.

* Konflik tidak boleh diselesaikan dengan aturan sederhana last write wins untuk transaksi ekonomi.

### 5.9. Relasi inti yang menjadi tulang punggung aplikasi

Berikut urutan proses bisnis yang harus tetap konsisten:

* Identitas usaha dan pengguna

    Usaha dibuat, pemilik mengatur pengguna, hak akses, layanan, dan konfigurasi.

* Pembuatan pesanan

    Pelanggan dipilih, layanan dimasukkan, harga dihitung, snapshot disimpan, dan kredit mitra dikonsumsi jika program mitra berlaku.

* Produksi dan pemeriksaan

    Tahap kerja, QC, insiden, dan pengerjaan ulang dicatat tanpa menghilangkan histori.

* Pembayaran dan penyerahan

    Pembayaran dicatat terpisah dari status produksi. Penyerahan dapat bertahap sesuai kebijakan.

* Pemberian poin

    Pada milestone loyalty Domain E mendatang, setelah pesanan seluruhnya diserahkan, sistem dapat memproses pemberian poin yang memenuhi syarat. Fitur earning dan redemption tidak aktif pada rilis MVP awal sesuai DEC-147/148.

* Persediaan dan keuangan

    Pemakaian bahan, pengeluaran, pembayaran pemasok, dan pergerakan stok dapat ditelusuri.

* Sinkronisasi dan backup

    Operasi lokal, persetujuan pusat, ledger, dan berkas dilindungi dengan mekanisme pemulihan.

### Hasil Bagian 5

Peta relasi tingkat domain sudah tersusun. Namun diagram di atas masih merupakan peta konseptual, belum ERD fisik final yang menampilkan seluruh kolom, kardinalitas opsional secara lengkap, composite foreign key, indeks, dan constraint.

Tahap berikutnya adalah Bagian 6 — Audit Relasi Kritis dan Kardinalitas, terutama:

* Memastikan setiap foreign key mempunyai tabel induk dan pasangan kolom yang benar.

* Memastikan relasi satu-ke-banyak, satu-ke-satu, dan opsional tidak salah.

* Memastikan tidak ada relasi yang menciptakan siklus transaksi atau penghitungan ganda.

* Memastikan seluruh aturan ekonomi dapat diterapkan secara atomik.

Kita perlu menyelesaikan audit tersebut sebelum membekukan ERD dan membuat dokumen desain resmi di GitHub.
### Tahap 7 — ERD Induk Final

### Bagian 6: Audit Relasi Kritis dan Kardinalitas

Pada tahap ini kita memeriksa apakah hubungan antarentitas benar secara struktur database, bukan sekadar terlihat benar pada diagram.

Ada satu prinsip yang perlu kita pegang: relasi ERD harus mencerminkan aturan bisnis, bukan hanya kebutuhan tampilan aplikasi.

Saya membaginya menjadi delapan pemeriksaan.

### 6.1. Identitas usaha dan isolasi data

Aturan dikunci

Relasi dasarnya:

```text
BUSINESSES (1)
    │
    ├── USERS (N)
    ├── CUSTOMERS (N)
    ├── ORDERS (N)
    ├── FINANCIAL_ACCOUNTS (N)
    ├── INVENTORY_ITEMS (N)
    ├── AUDIT_LOGS (N)
    └── BUSINESS_SETTINGS (N)
```

Aturan database:

* Satu usaha memiliki banyak data operasional.

* Setiap data operasional hanya dimiliki satu usaha.

* Semua relasi antardata usaha harus memastikan `business_id` sama.

* ID pelanggan atau pesanan dari usaha lain tidak boleh digunakan.

Contoh struktur foreign key:

```sql
FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

Tabel induk wajib memiliki:

```sql
UNIQUE (business_id, id)
```

Keputusan: composite foreign key menjadi standar wajib seluruh tabel lokal yang memiliki relasi ke entitas milik usaha.

### 6.2. Pelanggan dan pesanan

Aturan dikunci

| Relasi                    | Kardinalitas | Ketentuan                                          |
| ------------------------- | ------------ | -------------------------------------------------- |
| Pelanggan → Pesanan       | 1:N          | Satu pelanggan dapat mempunyai banyak pesanan      |
| Pesanan → Rincian         | 1:N          | Pesanan memiliki minimal satu rincian              |
| Layanan → Rincian pesanan | 1:N          | Satu layanan dapat dipakai banyak pesanan          |
| Pesanan → Revisi          | 1:N          | Revisi disimpan sebagai histori                    |
| Pesanan → Penyesuaian     | 1:N          | Diskon dan biaya tambahan dapat dicatat terpisah   |
| Pesanan → Work Group      | 1:N          | Pembagian pekerjaan tidak menciptakan pesanan baru |

Ada beberapa constraint penting:

* `orders.order_number` unik per usaha.

* `order_items` tidak boleh berdiri tanpa pesanan induk.

* `order_revisions.revision_number` unik per pesanan.

* `order_revisions` harus menyimpan snapshot sebelum dan sesudah perubahan.

* Total kuantitas pada work group tidak boleh melebihi kuantitas rincian pesanan.

* Harga dan formula yang digunakan harus tersimpan sebagai snapshot.

Temuan tambahan: `service_variants` perlu menyimpan formula harga yang lengkap. `FIXED_PRICE` harus memiliki harga tetap, sedangkan `PRICE_ADJUSTMENT` harus mempunyai jenis dan nilai penyesuaian. Jangan membiarkan satu jenis formula memakai kolom yang tidak relevan.

### 6.3. Produksi, QC, dan penyerahan

Aturan dasar dikunci

| Relasi                                    | Kardinalitas |
| ----------------------------------------- | ------------ |
| Workflow → Tahap produksi                 | 1:N          |
| Rincian pesanan → Snapshot tahap produksi | 1:N          |
| Snapshot tahap → Event tahap              | 1:N          |
| Rincian pesanan → Pemeriksaan QC          | 1:N          |
| Pemeriksaan QC → Temuan QC                | 1:N          |
| Pesanan → Penyerahan                      | 1:N          |
| Penyerahan → Rincian penyerahan           | 1:N          |
| Rincian pesanan → Rincian penyerahan      | 1:N          |
| Insiden → Event insiden                   | 1:N          |

### Constraint penyerahan

Misalnya pelanggan memesan 5 kg pakaian.

* Penyerahan pertama: 2 kg.

* Penyerahan kedua: 1 kg.

* Penyerahan ketiga: 2 kg.

Total penyerahan tidak boleh lebih dari 5 kg.

Validasi wajib dilakukan dalam transaksi database atomik agar dua proses penyerahan bersamaan tidak menyebabkan kuantitas berlebih.

### Relasi target tugas operasional

Tabel `tasks` menggunakan target eksplisit, bukan pasangan kolom polimorfik.

* `task_scope=GENERAL`: tugas umum usaha, tanpa target pesanan/insiden.
* `task_scope=ORDER`: target melalui FK `order_id`.
* `task_scope=ORDER_ITEM`: target melalui FK `order_item_id`.
* `task_scope=PRODUCTION_STAGE`: target melalui FK `order_item_production_stage_id`, yaitu snapshot tahap produksi milik satu rincian layanan. Relasi snapshot menyediakan jejak ke order dan order item.
* `task_scope=INCIDENT`: target melalui FK `incident_id`; tabel insiden menyediakan jejak ke order dan order item bila relevan.

Pada setiap task, tepat satu target terisi sesuai `task_scope`; task umum tidak memiliki target. Setiap FK target memakai pasangan `(business_id, kolom_FK_target_yang_terisi)` sesuai tabel referensinya. Tabel target menyediakan candidate key UNIQUE `(business_id, id)`; Data Dictionary menambahkan key ini pada `order_items` dan `incidents` yang sebelumnya belum mencantumkannya. CHECK constraint menolak kombinasi scope dan kolom target yang tidak sesuai.

`task_type` tetap menyatakan kategori pekerjaan (PRODUCTION, QC, HANDOVER, FOLLOW_UP, OTHER), sedangkan `task_scope` menyatakan objek yang menjadi target. Keduanya tidak boleh dicampur.

Tabel `task_assignees` tetap memiliki relasi many-to-many historis antara task dan user melalui composite FK tenant-aware. Otorisasi penugasan tetap divalidasi domain service.

### 6.4. Pembayaran dan pencatatan keuangan

Aturan integritas dikunci

Ini salah satu bagian yang paling berisiko jika relasinya keliru.

```mermaid

flowchart TD
    S["payment_settlements"] --> P["payments"]
    S --> D16["customer_deposit_transactions"]
    S --> D19["customer_credit_transactions"]
    P --> A["payment_order_allocations"]
    P --> FT["financial_transactions"]
    FT --> AT["account_transactions"]
    FA["financial_accounts"] --> AT
    R["refunds"] --> FT
    E["expense_payment_allocations"] --> FT
    SP["supplier_payments"] --> FT
    TR["account_transfers"] --> FT
    AA["account_adjustments"] --> FT
    DT["customer_deposit_transfers"] --> D16
    CT["customer_credit_transfers"] --> D19
```

### Relasi dan constraint

| Hubungan                         | Aturan                          |
| -------------------------------- | ------------------------------- |
| Settlement → Komponen payments  | 1:N; komponen mencatat penerimaan per metode |
| Settlement → Mutasi deposit/kredit | 1:N; penggunaan saldo tanpa penerimaan kas baru |
| Pembayaran → Alokasi pesanan     | 1:N                             |
| Pembayaran → Posting keuangan    | Maksimal satu event penerimaan  |
| Event keuangan → Posting akun    | 1:N                             |
| Akun keuangan → Posting akun     | 1:N                             |
| Pengeluaran → Alokasi pembayaran | 1:N                             |
| Refund → Posting keuangan        | Maksimal satu event pengeluaran |

### Aturan khusus `financial_transactions`

Satu baris transaksi keuangan harus mempunyai tepat satu dari tujuh sumber:

* `payment_id`;

* `expense_payment_allocation_id`;

* `refund_id`;

* `supplier_payment_id`;

* `account_transfer_id`;

* `account_adjustment_id`;
* `owner_funding_transaction_id`.

Gunakan CHECK constraint untuk memastikan hanya satu sumber yang terisi, ditambah unique partial index untuk mencegah sumber yang sama diposting dua kali.

Ada satu detail penting: transfer antarakun menghasilkan dua posting akun, yaitu OUT dari akun asal dan IN ke akun tujuan. Keduanya harus berasal dari satu transaksi transfer yang sama.

Jangan membuat dua penerimaan atau dua pengeluaran independen untuk satu transfer.

### Relasi dan aturan integritas tambahan Domain D — keputusan 2026-12-10

- `payment_settlements` 1:N `payments`; setiap baris `payments` wajib menunjuk satu settlement melalui `settlement_id`. Satu settlement dapat mengelompokkan beberapa metode penerimaan. `payer_customer_id` pada `payments` nullable dan tidak menggantikan snapshot `payer_name`/`payer_type`.
- `payment_settlements` 1:N `customer_deposit_transactions` dan 1:N `customer_credit_transactions` melalui `settlement_id` nullable. Mutasi ini mencatat penggunaan saldo yang telah ada; bukan penerimaan uang baru dan tidak membuat `financial_transactions`.
- `customer_deposit_transfers` 1:N `customer_deposit_transactions` secara konseptual dengan tepat dua baris ledger per transfer COMPLETED: OUT dan IN. Keduanya memakai `deposit_transfer_id` yang sama, nominal identik, dan dibuat atomik bersama header.
- `customer_credit_transfers` 1:N `customer_credit_transactions` secara konseptual dengan tepat dua baris ledger per transfer COMPLETED: OUT dan IN. Keduanya memakai `credit_transfer_id` yang sama, nominal identik, dan dibuat atomik bersama header.
- `account_adjustments` 1:0..1 `financial_transactions` melalui `account_adjustment_id`; transaksi keuangan tersebut menghasilkan satu posting `account_transactions` pada rekening yang dikoreksi. Adjustment memerlukan alasan dan persetujuan pemilik sebelum posting.
- `owner_funding_transactions` 1:0..1 `financial_transactions` melalui `owner_funding_transaction_id`; setiap transaksi POSTED menghasilkan satu posting `account_transactions` pada akun usaha.
- `financial_transactions` wajib memiliki tepat satu dari tujuh FK sumber: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, `account_adjustment_id`, atau `owner_funding_transaction_id`. CHECK dan unique partial index wajib menegakkan aturan tersebut.
- Seluruh relasi di atas wajib tenant-aware dengan composite FK. Settlement selesai, transfer, adjustment, alokasi, dan posting terkait harus atomik serta idempotent; koreksi histori menggunakan reversal, bukan edit/hapus ledger.

### 6.5. Kredit dan poin

Aturan ledger dikunci

Kredit transaksi dan poin tidak boleh hanya mengandalkan angka saldo.

Contoh hubungan:

```text
PARTNER_CREDIT_LOTS
       │
       └── PARTNER_CREDIT_TRANSACTIONS

ORDERS
       │
       └── PARTNER_CREDIT_USAGE_ALLOCATIONS
                    │
                    └── PARTNER_CREDIT_LOTS
```

Aturan:

* Satu pesanan yang berhasil disimpan mengonsumsi satu kredit.

* Penggunaan kredit dapat mengambil dari beberapa lot jika diperlukan.

* Lot yang lebih dahulu kedaluwarsa digunakan lebih dahulu (FEFO).

* Satu pesanan tidak boleh mengonsumsi kredit dua kali.

* Pemulihan kredit harus melalui transaksi koreksi yang disetujui pusat.

* Poin mitra hanya diberikan setelah seluruh pesanan diserahkan.

* Satu pesanan hanya boleh menghasilkan satu pemberian poin.

### Constraint yang wajib ada

| Tabel                                 | Constraint                                                   |
| ------------------------------------- | ------------------------------------------------------------ |
| partner_credit_usage_allocations      | Satu alokasi tidak boleh melebihi saldo lot                  |
| partner_credit_transactions           | Setiap transaksi memiliki referensi sumber                   |
| partner_point_transactions            | Pemberian poin untuk pesanan unik                            |
| partner_credit_exchange_allocations   | Total alokasi tidak melebihi kredit yang ditukarkan          |
| customer_point_redemption_allocations | Total poin yang digunakan tidak melebihi kebutuhan penukaran |

Validasi saldo harus menggunakan transaksi atomik, bukan membaca saldo kemudian memperbaruinya secara terpisah.

### 6.6. Persediaan dan pergerakan stok

Ada satu kekurangan struktur

Struktur saat ini sudah memiliki:

* `inventory_items`;

* `inventory_movements`;

* `inventory_stock_batches`;

* `inventory_usages`;

* `inventory_usage_items`;

* tabel pembelian, penerimaan, dan stock opname.

Namun, ada satu masalah:

Tabel batch saja belum cukup untuk membuktikan batch mana yang digunakan ketika stok dikeluarkan.

Contohnya:

* Batch A: 10 liter, kedaluwarsa Januari.

* Batch B: 20 liter, kedaluwarsa Juni.

* Laundry menggunakan 12 liter.

Sistem perlu mencatat 10 liter dari Batch A dan 2 liter dari Batch B.

Untuk itu saya menetapkan satu entitas tambahan:

Tambahan diperlukan

`inventory_batch_allocations`

Fungsi:

* menghubungkan pemakaian stok dengan batch yang dikonsumsi;

* menyimpan kuantitas per batch;

* mendukung FEFO;

* memastikan jumlah alokasi sesuai total pemakaian;

* menjadi bukti histori batch yang digunakan.

Relasi:

```text
INVENTORY_USAGE_ITEMS
        │
        └── INVENTORY_BATCH_ALLOCATIONS
                    │
                    └── INVENTORY_STOCK_BATCHES
```

Tabel ini masuk MVP Lanjutan, sebelum fitur batch dan FEFO diaktifkan. Tidak perlu diimplementasikan jika MVP Inti belum menggunakan pengelolaan batch.

### 6.7. Lampiran, backup, dan pemulihan

Perlu penyempurnaan relasi

### A. Lampiran

Struktur yang disepakati:

```text
ATTACHMENTS
    ├── ORDER_ATTACHMENTS
    ├── INCIDENT_ATTACHMENTS
    ├── PAYMENT_ATTACHMENTS
    ├── ASSET_ATTACHMENTS
    └── MAINTENANCE_ATTACHMENTS
```

Setiap tabel penghubung harus mempunyai:

* `business_id`;

* `attachment_id`;

* ID entitas pemilik;

* metadata waktu dan aktor jika diperlukan.

Satu lampiran dapat mempunyai beberapa relasi jika memang diperlukan, tetapi penghapusan satu relasi tidak boleh otomatis menghapus file yang masih dipakai relasi lain.

### B. Backup

Relasi yang tepat:

```text
BACKUP_JOBS
      │
      └── BACKUP_FILES

RESTORE_JOBS
      │
      └── BACKUP_JOBS
```

`restore_jobs` harus menunjuk ke paket backup yang digunakan, bukan hanya satu file sembarang.

Satu paket backup dapat berisi:

* database;

* file lampiran;

* manifest;

* metadata sinkronisasi.

Restore harus memvalidasi keseluruhan paket sebelum mengganti database aktif.

Keputusan: pertahankan model backup sebagai satu pekerjaan dengan banyak file. Restore merujuk ke pekerjaan backup sumber yang telah divalidasi.

### 6.8. Audit tabel penghubung dan constraint unik

Berikut constraint yang harus masuk spesifikasi final:

| Tabel                                | Constraint utama                                                       |
| ------------------------------------ | ---------------------------------------------------------------------- |
| order_work_group_items               | Satu rincian tidak dialokasikan melebihi kuantitas pesanan             |
| payment_order_allocations            | Tidak mengalokasikan pembayaran melebihi jumlah yang tersedia          |
| order_handover_items                 | Total serah terima tidak melebihi kuantitas pesanan                    |
| inventory_purchase_receipt_items     | Kombinasi penerimaan dan item pembelian tidak boleh ganda              |
| inventory_batch_allocations          | Total konsumsi per batch tidak melebihi saldo batch                    |
| partner_credit_usage_allocations     | Total konsumsi kredit tidak melebihi kredit tersedia                   |
| partner_point_redemption_allocations | Total penggunaan poin tidak melebihi poin yang dimiliki                |
| document_number_sequences            | Kombinasi usaha, jenis dokumen, dan periode harus unik                 |

**Invariant fisik G3 (DEC-135/136):** `next_number` adalah kandidat berikutnya mulai 1; Long.MAX_VALUE hanya sentinel exhausted dan tidak pernah dialokasikan (maksimum nomor terbit Long.MAX_VALUE-1). Hanya `next_number` memiliki SQL DEFAULT 1; padding/reset ORDER adalah semantic defaults dan wajib dikirim eksplisit allocator. Konfigurasi prefix/padding/reset dibekukan lintas seluruh periode setelah alokasi pertama committed; saat alokasi pertama, seluruh row periode lain termasuk yang unused harus memiliki konfigurasi konsisten. ORDER NULL prefix ekuivalen dengan ORD. Identity sequence immutable, next_number tidak boleh turun, dan row tidak boleh dihapus/reset. Periode ditentukan oleh `businesses.business_timezone`. Migration v7→v8 hanya G3; lihat kontrak M1-08.
| sync_operations                      | Operasi yang sama tidak boleh diterapkan dua kali                      |
| central_approval_decisions           | Satu permintaan tidak boleh menerima keputusan ganda yang bertentangan |

Perlu dibedakan: tidak semua aturan dapat dijamin dengan UNIQUE atau CHECK biasa. Batas kuantitas lintas beberapa baris, saldo, dan total alokasi harus divalidasi dalam transaksi database atomik.

### 6.9. Hasil audit Bagian 6

Identitas dan isolasi data

Dikunci

Pelanggan dan pesanan

Dikunci

Produksi dan penyerahan

Aturan dikunci

Pembayaran dan keuangan

Dikunci

Kredit dan poin

Dikunci

Persediaan dan batch

Tambah 1 tabel

Lampiran dan backup

Relasi diperjelas

Constraint tabel penghubung

Aturan ditetapkan

> **Snapshot historis — bukan baseline aktif:** perhitungan 171 tabel (140 LOCAL+31 SERVER), first-pass 173 identitas (141 LOCAL+32 SERVER), dan baseline 172 identitas fisik (140 LOCAL+32 SERVER; 171 nama berbeda) telah digantikan oleh baseline aktif 177 identitas fisik (145 LOCAL+32 SERVER; 176 nama berbeda) setelah lima entitas Domain D disetujui pada 2026-12-10. `app_update_records` tetap dikeluarkan sebagai kandidat yang belum disetujui. Pertahankan paragraf berikut sebagai histori proses, jangan gunakan angka lama untuk implementasi.

### Tahap berikutnya — Bagian 7: Finalisasi Constraint, Indeks, dan Aturan Penghapusan

Berikutnya kita menetapkan:

* UNIQUE dan indeks parsial;

* aturan ON DELETE dan ON UPDATE;

* strategi arsip dan soft delete;

* idempotensi seluruh operasi penting;

* batas validasi database versus domain service;

* urutan transaksi atomik untuk pesanan, pembayaran, kredit, poin, dan stok.

Setelah bagian itu selesai, barulah struktur ERD dapat dibekukan sebagai dasar Kamus Data Final.
### Tahap 7 — ERD Induk Final

### Bagian 7: Finalisasi Constraint, Indeks, dan Aturan Penghapusan

Bagian ini menentukan bagaimana database mencegah data ganda, transaksi tidak konsisten, saldo negatif, dan kerusakan histori.

Ada satu prinsip penting: database harus menjadi lapisan pertahanan terakhir, bukan hanya tempat menyimpan data yang sudah divalidasi UI.

### 7.1. Standar UNIQUE constraint

Berikut aturan unik yang wajib diterapkan.

| Tabel                            | Kolom unik                                                            | Tujuan                              |
| -------------------------------- | --------------------------------------------------------------------- | ----------------------------------- |
| users                            | (business_id, id)                                                     | Identitas pengguna dalam usaha      |
| customers                        | (business_id, customer_number)                                        | Nomor member manual Owner-only; nullable; tidak berulang per business |
| orders                           | (business_id, order_number)                                           | Nomor pesanan tidak berulang        |
| orders                           | (business_id, idempotency_key)                                        | Mencegah pesanan ganda              |
| order_revisions                  | (business_id, order_id, revision_number)                              | Urutan revisi konsisten             |
| document_number_sequences        | (business_id, document_type, period_key)                              | Nomor dokumen terkontrol            |
| partner_credit_usage_allocations | (business_id, order_id, credit_lot_id)                                | Satu alokasi per lot per pesanan    |
| partner_point_transactions       | (business_id, source_order_id, transaction_type) untuk pemberian poin | Satu pemberian poin per pesanan     |
| sync_operations                  | (business_id, operation_type, idempotency_key)                        | Operasi sinkronisasi tidak ganda    |
| central_approval_decisions       | request_id                                                            | Satu keputusan final per permintaan |

Catatan:

* Constraint unik harus disesuaikan dengan jenis transaksi. Misalnya, pesanan yang dibatalkan tetap memiliki nomor yang tidak boleh digunakan ulang.

* `idempotency_key` tidak boleh hanya unik secara global tanpa mempertimbangkan usaha dan jenis operasi.

* Jika satu transaksi boleh memiliki beberapa baris dengan jenis yang sama, constraint perlu memakai identitas sumber atau nomor urutan yang tepat.

### 7.2. Standar indeks pencarian

Indeks dibuat berdasarkan pola pencarian nyata, bukan semua kolom.

| Tabel                   | Indeks yang diperlukan                                                                                   |
| ----------------------- | -------------------------------------------------------------------------------------------------------- |
| orders                  | (business_id, status, created_at)                                                                        |
| orders                  | (business_id, customer_id, created_at)                                                                   |
| orders                  | (business_id, due_at)                                                                                    |
| customers               | (business_id, normalized_phone)                                                                          |
| customers               | (business_id, normalized_name)                                                                           |
| order_items             | (business_id, order_id)                                                                                  |
| production_stage_events | (business_id, order_item_id, created_at)                                                                 |
| payments                | (business_id, order_id, created_at) jika relasi langsung tersedia; jika tidak, indeks pada tabel alokasi |
| audit_logs              | (business_id, entity_type, entity_id, created_at)                                                        |
| inventory_movements     | (business_id, inventory_item_id, created_at)                                                             |
| partner_credit_lots     | (business_id, expires_at, credits_remaining)                                                             |
| partner_point_lots      | (business_id, expires_at, points_remaining)                                                              |

Koreksi teknis: jika `payments` tidak memiliki `order_id` karena mendukung alokasi lintas pesanan, indeks pencarian pesanan harus berada di `payment_order_allocations`, bukan membuat kolom `order_id` hanya demi indeks.

Untuk tablet RAM 4 GB, indeks harus secukupnya. Terlalu banyak indeks meningkatkan ukuran database dan biaya penulisan.

### 7.3. Aturan ON DELETE dan ON UPDATE

Saya menetapkan kebijakan berikut untuk seluruh database lokal.

| Jenis data                      | ON DELETE                          | ON UPDATE                                                                   |
| ------------------------------- | ---------------------------------- | --------------------------------------------------------------------------- |
| Pesanan dan rincian pesanan     | RESTRICT                           | CASCADE hanya untuk perubahan PK yang terkontrol; idealnya ID tidak berubah |
| Pembayaran dan ledger           | RESTRICT                           | ID tidak boleh berubah                                                      |
| Kredit dan poin                 | RESTRICT                           | ID tidak boleh berubah                                                      |
| Pergerakan stok                 | RESTRICT                           | ID tidak boleh berubah                                                      |
| Audit log                       | RESTRICT                           | ID tidak boleh berubah                                                      |
| Pelanggan yang memiliki pesanan | RESTRICT atau arsip                | ID tidak boleh berubah                                                      |
| Layanan yang pernah digunakan   | RESTRICT atau nonaktif             | ID tidak boleh berubah                                                      |
| Lampiran                        | RESTRICT saat masih direferensikan | ID tidak boleh berubah                                                      |
| Cache yang dapat dibangun ulang | CASCADE sesuai pemilik             | ID tidak boleh berubah                                                      |

Untuk data operasional, jangan mengandalkan penghapusan berantai untuk menghapus histori transaksi.

### Soft delete dan arsip

Gunakan status seperti:

* `ACTIVE`;

* `INACTIVE`;

* `ARCHIVED`.

Tidak semua tabel perlu memiliki `deleted_at`.

Contoh:

* Layanan yang tidak digunakan lagi: `INACTIVE`.

* Pelanggan yang tidak aktif: `ARCHIVED`.

* Pengguna yang keluar: `INACTIVE`.

* Pesanan batal: status `CANCELLED`, bukan dihapus.

### 7.4. Idempotensi untuk seluruh operasi penting

Idempotensi diperlukan karena aplikasi offline dapat mengulang operasi ketika:

* pengguna menekan tombol beberapa kali;

* aplikasi berhenti mendadak;

* perangkat restart;

* jaringan terputus setelah server menerima operasi;

* sinkronisasi mengirim ulang data.

Struktur standar operasi:

| Kolom           | Fungsi                   |
| --------------- | ------------------------ |
| id              | UUID operasi             |
| business_id     | Identitas usaha          |
| operation_type  | Jenis operasi            |
| idempotency_key | Kunci unik               |
| payload_hash    | Pemeriksaan kesamaan isi |
| status          | Status operasi           |
| created_at      | Waktu dibuat             |
| processed_at    | Waktu diproses           |

Aturan pemrosesan:

* Kunci belum pernah digunakan: proses operasi.

* Kunci sama dan payload sama: kembalikan hasil operasi sebelumnya.

* Kunci sama tetapi payload berbeda: tolak sebagai konflik.

* Operasi gagal sebelum commit: boleh dicoba ulang.

* Operasi berhasil commit: tidak boleh diterapkan ulang.

Jangan membuat idempotency key baru setiap kali tombol dicoba ulang. Kunci harus tetap sama untuk satu niat transaksi yang sama.

### 7.5. Pembagian validasi database dan domain service

Tidak semua aturan bisnis dapat dimasukkan ke constraint SQL.

| Validasi                                | Database                            | Domain service       |
| --------------------------------------- | ----------------------------------- | -------------------- |
| ID unik                                 | Ya                                  | Pemeriksaan tambahan |
| Foreign key                             | Ya                                  | Ya                   |
| Nilai tidak negatif                     | CHECK                               | Ya                   |
| Status enum valid                       | CHECK atau validasi aplikasi        | Ya                   |
| Total penyerahan tidak melebihi pesanan | Transaksi atomik dan query validasi | Ya                   |
| Kredit tidak boleh minus                | Transaksi atomik dan kondisi update | Ya                   |
| Poin tidak boleh digunakan dua kali     | UNIQUE dan transaksi atomik         | Ya                   |
| Persetujuan pusat valid                 | Referensi dan identitas permintaan  | Validasi server      |
| Aturan harga dan diskon                 | Constraint dasar                    | Ya                   |
| Hak akses pengguna                      | Tidak cukup di database             | Wajib                |

Peringatan: menyembunyikan tombol pada UI bukan pengamanan. Pemeriksaan izin harus dilakukan pada domain service sebelum operasi disimpan.

### 7.6. Urutan transaksi atomik

Berikut urutan minimum yang harus diterapkan pada operasi penting.

### A. Menyimpan pesanan mitra

```mermaid

flowchart TD
    A["Mulai transaksi"] --> B["Validasi pengguna dan usaha"]
    B --> C["Periksa idempotency key"]
    C --> D["Validasi kredit tersedia"]
    D --> E["Simpan pelanggan jika baru"]
    E --> F["Simpan pesanan dan rincian"]
    F --> G["Simpan snapshot harga dan produksi"]
    G --> H["Alokasikan kredit dari lot FEFO"]
    H --> I["Simpan ledger kredit"]
    I --> J["Simpan audit dan sync operation"]
    J --> K["Commit"]
    K --> L["Pesanan berhasil"]
```

Jika salah satu langkah penting gagal sebelum commit, seluruh transaksi dibatalkan.

Berkas foto tidak disimpan sebagai BLOB dalam transaksi database. File disimpan melalui proses staging, lalu metadata dan relasinya dicatat dengan penanganan kegagalan file yang jelas.

### B. Penerimaan pembayaran

* Validasi pembayaran dan metode.

* Periksa idempotency key.

* Simpan pembayaran.

* Simpan alokasi ke pesanan.

* Buat satu event keuangan.

* Posting ke akun penerima.

* Perbarui status pembayaran pesanan.

* Simpan audit log.

* Commit.

### C. Penyerahan pesanan

* Validasi kuantitas tersisa.

* Validasi QC dan status produksi.

* Validasi kewenangan pembayaran atau pengecualian pemilik.

* Simpan dokumen penyerahan dan rinciannya.

* Periksa apakah seluruh pesanan sudah diserahkan.

* Jika seluruhnya selesai, proses pemberian poin dengan idempotensi.

* Simpan audit log.

* Commit.

### D. Pemakaian persediaan

* Validasi item dan jumlah.

* Validasi stok tersedia.

* Pilih batch FEFO jika pengelolaan batch aktif.

* Simpan pemakaian.

* Simpan alokasi batch.

* Simpan pergerakan stok.

* Simpan audit log.

* Commit.

### 7.7. Aturan khusus untuk data historis

Beberapa data tidak boleh diubah meskipun konfigurasi usaha berubah.

| Data                               | Perilaku      |
| ---------------------------------- | ------------- |
| Harga layanan pesanan lama         | Tetap         |
| Varian layanan pesanan lama        | Tetap         |
| Diskon dan biaya tambahan lama     | Tetap         |
| Workflow pesanan lama              | Tetap         |
| Template nota lama                 | Tetap         |
| Aturan kredit saat grant           | Snapshot      |
| Aturan poin saat pemberian         | Snapshot      |
| Biaya penyimpanan pesanan          | Snapshot      |
| Persetujuan pusat                  | Tidak ditimpa |
| Pembayaran yang sudah dikonfirmasi | Tidak dihapus |

Koreksi dilakukan melalui revisi, reversal, atau transaksi kompensasi yang memiliki referensi ke transaksi awal.

### 7.8. Hasil Bagian 7

UNIQUE dan indeks

Aturan ditetapkan

Penghapusan dan arsip

Aturan ditetapkan

Idempotensi

Aturan ditetapkan

Validasi domain

Aturan ditetapkan

Transaksi atomik

Alur ditetapkan

Histori dan snapshot

Aturan ditetapkan

### Berikutnya: Bagian 8 — Pembekuan ERD Induk

Kita akan menggabungkan hasil audit menjadi satu spesifikasi final yang memuat:

* Inventaris tabel lokal dan server yang sudah dikoreksi.

* Relasi induk-anak dan kardinalitas.

* Seluruh foreign key dan composite foreign key.

* UNIQUE, CHECK, dan indeks.

* Aturan penghapusan, arsip, dan snapshot.

* Klasifikasi MVP Inti, MVP Lanjutan, dan Roadmap.

* Daftar temuan yang masih harus diselesaikan sebelum implementasi.

Setelah pembekuan, kita tidak langsung meminta AI Studio membuat seluruh aplikasi. Kita lebih dahulu membuat paket dokumen desain resmi di GitHub agar keputusan arsitektur ini memiliki sumber kebenaran yang bisa diperiksa dan dipulihkan.

### Tahap 7 — ERD Induk Final

### Bagian 8: Konsolidasi dan Pembekuan ERD Induk

Kita sudah menyelesaikan audit domain, relasi, kardinalitas, constraint, indeks, dan transaksi atomik. Sekarang seluruh hasil tersebut disatukan menjadi satu rancangan induk.

Saya akan membedakan dua hal:

* ERD Induk: rancangan keseluruhan produk, termasuk fitur masa depan.

* ERD Implementasi MVP: bagian dari ERD Induk yang benar-benar dibuat pada tahap awal.

Dengan begitu, kita tidak perlu membangun 178 tabel sekaligus.

### 8.1. Inventaris tabel terkonsolidasi

### 146

Database Android

Operasional lokal dan antrean integrasi

### 32

Database server

Identitas pusat, lisensi, program, dan sinkronisasi

### 178 identitas fisik

Total rancangan aktif setelah pengesahan A11 dan penambahan D22/D23 (146 LOCAL + 32 SERVER; 177 nama berbeda).

Rincian inventaris lokal:

| Domain                         | Jumlah |
| ------------------------------ | ------ |
| A. Identitas dan akses         | 8      |
| B. Pelanggan, layanan, pesanan | 15     |
| C. Produksi dan penyerahan     | 15     |
| D. Keuangan                    | 26     |
| E. Loyalitas dan mitra         | 26     |
| F. Persediaan dan aset         | 23     |
| G. Pengaturan, dokumen, backup | 25     |
| H. Integrasi lokal             | 8      |
| Total lokal                    | 146    |

Rincian server:

| Domain                   | Jumlah |
| ------------------------ | ------ |
| Identitas dan registrasi | 3      |
| Paket dan hak fitur      | 9      |
| Trial                    | 2      |
| Tagihan dan pembayaran   | 3      |
| Lisensi dan perangkat    | 4      |
| Administrasi pusat       | 3      |
| Persetujuan              | 2      |
| Sinkronisasi             | 1      |
| Kebijakan program mitra  | 1      |
| Pengumuman               | 3      |
| Katalog hadiah mitra     | 1      |
| Total server             | 32     |

Koreksi tambahan: `partner_rewards` pada Android diperlakukan sebagai cache katalog dan snapshot lokal. Server memerlukan `central_partner_rewards` sebagai sumber katalog resmi. Perubahan katalog di server tidak boleh mengubah histori penukaran yang sudah terjadi.

### 8.2. Peta hubungan keseluruhan

Berikut gambaran hubungan antardomain utama. Diagram ini sengaja tidak menampilkan semua tabel agar tetap terbaca.

```mermaid

flowchart TB
    BUSINESS["Identitas Usaha"]
    USER["Pengguna dan Hak Akses"]
    CUSTOMER["Pelanggan"]
    SERVICE["Layanan dan Tarif"]
    ORDER["Pesanan"]
    PRODUCTION["Produksi dan QC"]
    PAYMENT["Pembayaran dan Keuangan"]
    HANDOVER["Penyerahan"]
    LOYALTY["Loyalitas Pelanggan"]
    PARTNER["Program Mitra Parfum"]
    INVENTORY["Persediaan dan Aset"]
    DOCUMENT["Dokumen dan Lampiran"]
    BACKUP["Backup dan Ekspor"]
    SERVER["Server Pusat"]

    BUSINESS --> USER
    BUSINESS --> CUSTOMER
    BUSINESS --> SERVICE
    CUSTOMER --> ORDER
    SERVICE --> ORDER
    ORDER --> PRODUCTION
    ORDER --> PAYMENT
    PRODUCTION --> HANDOVER
    PAYMENT --> HANDOVER
    HANDOVER --> LOYALTY
    ORDER --> PARTNER
    ORDER --> INVENTORY
    ORDER --> DOCUMENT
    PAYMENT --> DOCUMENT
    BUSINESS --> BACKUP
    BUSINESS <--> SERVER
    PARTNER <--> SERVER
```

Alur ini mempertahankan batas kewenangan:

* Database lokal mengelola operasi laundry.

* Server mengelola identitas pusat, lisensi, langganan, kebijakan mitra, dan persetujuan pusat.

* Data yang disinkronkan harus mempunyai identitas operasi yang dapat ditelusuri.

* Server tidak menjadi salinan seluruh database operasional laundry.

### 8.3. Standar struktur final database

Seluruh tabel akan mengikuti standar berikut.

| Aspek                 | Ketentuan                    |
| --------------------- | ---------------------------- |
| Primary key           | UUID v4 dalam TEXT           |
| Uang                  | INTEGER dalam rupiah         |
| Berat                 | INTEGER dalam gram           |
| Kuantitas             | INTEGER dalam satuan dasar   |
| Poin dan kredit       | INTEGER                      |
| Persentase            | Basis point                  |
| Timestamp             | UTC Unix milliseconds        |
| Zona waktu usaha      | Asia/Jakarta sebagai default |
| Enum                  | TEXT dengan validasi         |
| Boolean               | INTEGER 0/1                  |
| Isolasi usaha         | business_id dan composite FK |
| Histori ekonomi       | Append-only ledger           |
| Penghapusan transaksi | RESTRICT                     |
| Master tidak aktif    | Arsip/nonaktif               |
| Operasi penting       | Idempotency key              |
| Lampiran              | File terpisah dari database  |
| Migrasi Room          | Eksplisit dan teruji         |

ID tidak boleh berubah setelah dibuat. Untuk tabel lokal yang dimiliki usaha, pasangan `(business_id, id)` harus dapat direferensikan secara konsisten.

### 8.4. Matriks prioritas implementasi

Berikut batas implementasi agar rancangan besar ini tidak berubah menjadi proyek yang terlalu berat.

| Domain                | MVP Inti                                   | MVP Lanjutan                               | Roadmap                   |
| --------------------- | ------------------------------------------ | ------------------------------------------ | ------------------------- |
| Identitas dan akses   | Usaha, pemilik, pengguna dasar             | Izin lanjutan                              | Multi-perangkat           |
| Pelanggan dan pesanan | Pelanggan, layanan, pesanan                | Work group dan CRM lanjutan                | Integrasi eksternal       |
| Produksi              | Tahap, QC, penyerahan                      | Rework dan penyimpanan                     | Otomasi produksi          |
| Keuangan              | Pembayaran dasar pesanan                   | Deposit, alokasi kompleks, refund lanjutan | Gateway pembayaran        |
| Loyalitas             | Kredit dan poin mitra dasar sesuai program | Penukaran dan membership lanjutan          | Program lintas bisnis     |
| Persediaan            | Item, stok, pemakaian                      | Pembelian, batch, FEFO, stock opname       | Multi-gudang              |
| Dokumen               | Nota, lampiran, backup, ekspor             | Fitur dokumen lanjutan                     | Integrasi cloud           |
| Server                | Registrasi dan validasi hak dasar          | Paket, trial, panel admin lebih lengkap    | Infrastruktur skala besar |

Catatan: fitur yang sudah disetujui sebagai kebutuhan bisnis tidak otomatis harus dibangun seluruhnya dalam satu milestone. Contohnya, mekanisme pembayaran lanjutan tetap masuk rancangan produk, tetapi implementasinya bertahap.

### 8.5. Daftar penyelesaian sebelum ERD dibekukan sepenuhnya

Saya tidak akan menyatakan ERD sudah final secara fisik sebelum beberapa detail berikut ditutup.

| No. | Hal yang harus difinalisasi   | Keputusan desain yang digunakan                     |
| --- | ----------------------------- | --------------------------------------------------- |
| 1   | Katalog hadiah mitra          | Server sebagai sumber resmi, Android sebagai cache  |
| 2   | Target tugas operasional      | Relasi eksplisit ke pesanan/tahap atau tugas umum   |
| 3   | Formula varian layanan        | Harga tetap atau penyesuaian harga yang jelas       |
| 4   | Lingkup biaya tambahan        | Berlaku per item, per layanan, atau per pesanan     |
| 5   | Snapshot aturan program mitra | Versi kebijakan dan tanggal efektif                 |
| 6   | Alokasi batch stok            | inventory_batch_allocations                         |
| 7   | Alokasi pembayaran            | Validasi jumlah dan sumber uang                     |
| 8   | Pemulihan kredit              | Persetujuan pusat, referensi grant, dan anti-replay |

Semua ini merupakan penyelesaian spesifikasi, bukan alasan untuk mengulang keputusan bisnis yang sudah disepakati.

### 8.6. Aturan perubahan ERD setelah dibekukan

Setelah ERD Induk disahkan, perubahan tidak boleh dilakukan secara diam-diam.

Setiap perubahan wajib mencatat:

* Alasan perubahan.

* Domain yang terdampak.

* Tabel dan relasi yang berubah.

* Dampak terhadap data lama.

* Dampak terhadap migrasi Room.

* Dampak terhadap sinkronisasi server.

* Dampak terhadap fitur MVP.

* Pengujian yang wajib dilakukan.

Dokumen perubahan masuk ke `Log Keputusan dan Perubahan`.

### 8.7. Status Tahap 7

Inventaris tabel

Terkonsolidasi

Pemisahan lokal–server

Ditetapkan

Relasi dan kardinalitas

Aturan ditetapkan

Constraint dan indeks

Aturan ditetapkan

Klasifikasi MVP dan roadmap

Ditetapkan

Kamus Data per kolom

Belum seluruhnya final

ERD fisik lengkap

Belum dibekukan

Kesimpulan: rancangan konseptual ERD sudah terkonsolidasi, tetapi belum boleh disebut skema database final yang siap langsung dibuat. Kita masih perlu menutup detail kolom, FK, constraint, dan indeks pada seluruh tabel.

### Tahap berikutnya: Tahap 8 — Kamus Data Final

Saya akan melanjutkan dengan spesifikasi kolom secara sistematis, bukan mengulang pembahasan bisnis.

Urutannya:

* Identitas usaha, pengguna, sesi, perangkat, dan audit.

* Pelanggan, layanan, tarif, pesanan, dan revisi.

* Produksi, QC, insiden, dan penyerahan.

* Pembayaran, akun, pengeluaran, dan ledger.

* Kredit, poin, hadiah, dan program mitra.

* Persediaan, pembelian, batch, dan aset.

* Pengaturan, nota, lampiran, backup, dan ekspor.

* Registrasi pusat, lisensi, persetujuan, dan sinkronisasi.

Setiap kelompok akan menghasilkan spesifikasi kolom, tipe data, PK, FK, UNIQUE, CHECK, indeks, nullable, default, dan klasifikasi MVP.

Setelah Kamus Data selesai, barulah kita menghasilkan paket dokumentasi resmi untuk GitHub sebagai sumber kebenaran desain proyek.

## Catatan keputusan ownership — 2026-12-10

A: identitas/pengguna/akses; E: loyalitas dan program mitra termasuk aturan cache+server dan katalog hadiah pusat; D: pembayaran pemasok; F: alokasi batch; G: tiga tabel pengaturan, dokumen, backup, ekspor; H: delapan tabel LOCAL termasuk approval queue, announcement cache, acknowledgement queue, serta 30 tabel SERVER. Nama server acknowledgement adalah `announcement_acknowledgements`.

**Daftar tabel bernomor pada bagian lama belum diperbarui.** Relokasi bagian/ID dan penghitungan ulang subtotal harus dilakukan sebelum dokumen ini menjadi ERD kanonis.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)
Kas kecil menggunakan akun PETTY_CASH; top-up melalui transfer internal; pengeluaran melalui expenses/expense_payment_allocations; setiap cash count tersimpan di D23 `cash_counts`; selisih nonnol yang disetujui owner menghasilkan satu `account_adjustments` tertaut. Kontribusi modal, return modal, prive, pinjaman pemilik, dan pembayaran kembali memakai D22 owner_funding_transactions serta FK sumber ketujuh financial_transactions. Klasifikasi ekuitas/kewajiban dipisahkan dari pendapatan/biaya. Status spesifikasi selesai; DDL, constraints, atomicity/idempotency, reversal, dan pengujian teknis tetap terbuka.


### D22 — owner_funding_transactions
`businesses` 1:N D22; `users` 1:N melalui owner/requester/approver; `financial_accounts` 1:N; D22 1:0..1 `financial_transactions` melalui `owner_funding_transaction_id` dengan `transaction_type=OWNER_FUNDING`; arah posting akun ditentukan subtype: CAPITAL_CONTRIBUTION/OWNER_LOAN_RECEIVED IN, CAPITAL_RETURN/OWNER_DRAWING/OWNER_LOAN_REPAYMENT OUT. Satu posting `account_transactions` saat POSTED. Lima tipe event: kontribusi modal, pengembalian modal, prive, pinjaman pemilik diterima, dan pembayaran kembali pinjaman. Kas kecil memakai akun PETTY_CASH, top-up melalui account_transfers, expense memakai expenses/expense_payment_allocations, cash count snapshot, selisih memakai account_adjustments.


### D23 — cash_counts
D23 menyimpan setiap pemeriksaan fisik akun PETTY_CASH, termasuk hitung tanpa selisih. `financial_accounts` 1:N `cash_counts`; `users` 1:N sebagai counted_by/approved_by; `cash_counts` 1:0..1 `account_adjustments`. Selisih dihitung sistem dari physical_amount dikurangi ledger_balance_snapshot; hanya selisih yang disetujui owner menghasilkan `account_adjustments` berkategori `CASH_VARIANCE`. Cash count bukan sumber `financial_transactions` langsung.


## Addendum audit fisik Domain B — DOC-028 / DEC-094–106 (10 Desember 2026)

Spesifikasi fisik kandidat Domain B dirinci pada docs/DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION.md. Interpretasi relasi konseptual yang mengikat:
- orders wajib memiliki minimal satu order_items; header dan detail disimpan atomik. Idempotency memakai (business_id,idempotency_key) serta payload_hash untuk membedakan retry identik dan payload konflik.
- order_adjustments dapat berada pada tingkat item atau order. Jika terkait B9, referensi template disimpan nullable dan formula/basis fee disnapshot; FK item mengikat (business_id,order_id,order_item_id).
- order_revisions adalah histori append-only; revisi tidak mengubah atau menghapus pembayaran/ledger domain lain.
- order_work_group_items wajib membawa order_id agar composite FK membuktikan work group dan order item berada pada order yang sama. B15 adalah MVP Lanjutan.
- Semua FK operasional bertenant menyertakan business_id; jangan memakai FK tunggal yang membuka cross-business reference.
- Status lifecycle B10 bersifat tingkat tinggi; tahap produksi rinci dan snapshot workflow tetap Domain C.

Status: spesifikasi konseptual dan relasi kandidat telah diselaraskan untuk review. DDL, migration, dan TECH-VERIFY tetap belum dilakukan.

## Addendum relasi fisik dan integritas — DOC-036 (11 Desember 2026)

- C4 wajib menunjuk C3 snapshot tahap dengan composite FK business+order+order_item+snapshot_id.
- C12 wajib menunjuk C11 handover dengan composite FK business+order+handover_id; handover dan item harus berada pada order sama.
- C15 wajib memiliki tepat satu sumber: C13 incident pada order yang sama atau C7 quality_check pada order/item yang sama. Candidate keys parent ditetapkan pada DOC-036/DEC-107.
- D17 mengikat tepat dua D16 ledger entries OUT/IN; D19A mengikat tepat dua D19 ledger entries OUT/IN. Transfer header dan dua entry dibuat atomik.
- E9/E21 debit lot points hanya ketika FULFILLED; approval tidak sama dengan debit.
- F3 movement ledger menggunakan per-item movement_sequence; F13 menyimpan snapshot_movement_sequence sebagai cutoff.
- H-L07 cache announcement hanya menerima signed/versioned H34 content; H-L08 ACK lokal bukan authoritative sampai server mengonfirmasi.
- H35 target announcement memakai typed FK ke package/business/partner, bukan polymorphic target_reference_id.
- Tidak ada relasi FK antara LOCAL dan SERVER. Stable ID dan API/signed payload adalah boundary integrasi.

Addendum ini menjelaskan constraint fisik; tidak mengubah kardinalitas konseptual selain yang secara eksplisit ditetapkan pada DEC-107–114.

## Addendum implementasi lokal A/B/C/D/G — DOC-037

- D21 account_transfers memiliki idempotency_key untuk mencegah duplicate transfer.
- D5/D6 mengikat D3 payment ke D16/D19 TOP_UP melalui deferred FK dan UNIQUE ledger reference.
- G22 backup_files mengikat file_category ATTACHMENT ke G14 attachments melalui attachment_id; ini bukan FK lintas-domain/server.
- D20→F6, G18→F19, G19→F22, dan G13→E26 tetap deferred; tidak ada placeholder parent atau FK lokal ke server.
- Candidate keys C3/C7/C11 dan source XOR C15 tetap mengikuti DEC-107.


## Addendum Domain B — status scope fisik (11 Desember 2026)

Identitas B1–B15 tetap dipertahankan pada ERD. Scope Room migration 6→7 hanya B1–B4 dan B6–B13. B5/B14/B15 adalah MVP Lanjutan dan tidak termasuk migration MVP. B10–B13 dibuat pada schema release yang sama dengan B1–B9 untuk mempertahankan urutan versi Room downstream; implementasi fitur M3 tetap bergantung pada M2 dan M1-08/G3 PASS. Detail constraint, relasi komposit, indeks, dan acceptance normatif berada di [kontrak fisik Domain B](./DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md).


---

## Addendum ERD operasional M3 — relasi B10–B13, G3, H2, E11–E15 (DEC-140–145)

Addendum ini melengkapi peta konseptual ERD dengan relasi minimum yang benar-benar dipakai saat pembuatan order M3. Ia tidak mengubah inventaris tabel global atau mengesahkan DDL yang belum TECH-VERIFIED.

### 1. ERD relasi lokal M3

```mermaid
erDiagram
    BUSINESSES ||--o{ ORDERS : owns
    CUSTOMERS ||--o{ ORDERS : places
    USERS ||--o{ ORDERS : creates
    ORDERS ||--|{ ORDER_ITEMS : contains
    ORDERS ||--o{ ORDER_ADJUSTMENTS : adjusts
    ORDERS ||--o{ ORDER_REVISIONS : revises

    BUSINESSES ||--o{ DOCUMENT_NUMBER_SEQUENCES : sequences
    BUSINESSES ||--o{ LICENSE_CACHE : caches_entitlement
    BUSINESSES ||--o{ PERFUME_PARTNER_PROFILES : has
    BUSINESSES ||--o{ PARTNER_PROGRAM_RULES : caches_rules

    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_CREDIT_LOTS : receives_grants
    PERFUME_PARTNER_PROFILES ||--o{ PARTNER_CREDIT_TRANSACTIONS : ledger
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_TRANSACTIONS : consumed_by
    ORDERS ||--o{ PARTNER_CREDIT_TRANSACTIONS : source_order
    PARTNER_CREDIT_TRANSACTIONS ||--o| PARTNER_CREDIT_USAGE_ALLOCATIONS : has_allocation
    PARTNER_CREDIT_LOTS ||--o{ PARTNER_CREDIT_USAGE_ALLOCATIONS : allocated_from
    ORDERS ||--o| PARTNER_CREDIT_USAGE_ALLOCATIONS : consumes_for
```

### 2. Makna relasi dan batas FK

- Seluruh relasi di atas berada dalam database lokal SQLite/Room dan harus memakai tenant-aware composite FK yang menyertakan business_id, kecuali hubungan yang secara eksplisit hanya merupakan prasyarat/pemetaan logis.
- G3 `document_number_sequences` berelasi dengan business untuk mengalokasikan nomor. G3 tidak memiliki FK ke B10; `order_number` adalah nilai hasil alokasi yang disalin ke B10. Increment sequence dan insert order harus satu transaksi.
- H2 `license_cache` adalah prasyarat entitlement untuk mengizinkan pembuatan order. H2 tidak mempunyai FK ke B10 dan tidak menyimpan relasi satu-banding-satu dengan order. H24/H17 tetap otoritas server; tidak ada FK lintas database.
- E12 `partner_program_rules` adalah cache aturan efektif per business. E12 memengaruhi keputusan apakah mode PARTNER_CREDIT dapat digunakan, tetapi tidak mempunyai FK langsung ke B10 atau E13. Pada saat order harus ditemukan tepat satu rule CREDIT yang tervalidasi dan efektif.
- Dalam mode UNLIMITED, pembuatan order tidak membuat baris E14/E15 dan tidak mendebit E13.
- Dalam mode PARTNER_CREDIT, satu B10 order mengonsumsi tepat satu kredit dari satu E13 lot melalui tepat satu E14 USE dan tepat satu E15 allocation. Partial UNIQUE pada E14 dan UNIQUE pada E15 membatasi satu pemakaian per order.
- E14.partner_profile_id harus sama dengan E13.partner_profile_id; E14.credit_lot_id, E14.source_order_id, E15.credit_lot_id, dan E15.order_id harus saling cocok serta berada dalam business yang sama.
- E13 grant dibuktikan oleh payload dan signature server; E14 GRANT tidak dibuat pada slice M3.
- E15 wajib berpasangan tepat satu dengan E14 USE sebelum transaksi commit. Trigger memvalidasi kecocokan pasangan ketika E15 dibuat; pemeriksaan akhir cardinality dilakukan oleh repository/use case di dalam transaksi Room yang sama. Ini bukan deferred FK atau deferred trigger.
- Relasi A6 audit ke aksi pembuatan order merupakan relasi audit/aktor yang dikendalikan transaksi; jangan membuat FK generik ke tabel audit tanpa mengikuti kontrak A6.

### 3. Batas cakupan dan status

- B10–B13 berasal dari schema Room v7 dan tetap digunakan pada baseline Room v8; tabel beserta kontraknya tidak dibuat ulang atau diubah oleh migration M3.
- G3 telah dibuat pada migration v7→v8 (sudah diimplementasikan). H2 dan E11–E15 menjadi cakupan migration v8→v9 sesuai DEC-127.
- E11–E15 hanya slice kredit mitra untuk M3. Poin, exchange, reward, dan reversal operasional tidak diaktifkan oleh addendum ini.
- Tidak ada FK lintas database, termasuk ke central_rule_id, central_license_id, grant_reference_id, grant_signing_key_id, atau central_approval_id.
- Diagram ini adalah kontrak relasi konseptual/tenant-aware untuk penyusunan implementasi; bukan bukti bahwa Room Entity, SQL triggers, migration, atau runtime telah dibuat atau lulus TECH-VERIFY.



## Addendum keputusan loyalty — DEC-147/148 (14 Desember 2026)

Semua uraian ERD yang menggambarkan customer/partner point earning setelah full handover atau point earning dari credit-to-perfume exchange harus dibaca sebagai kapabilitas jangka panjang. DEC-147 menunda earning pelanggan/mitra dan redemption ke milestone Domain E setelah MVP; DEC-148 menunda earning dari exchange kredit parfum. M4/Domain C tidak membuat atau mengubah ledger poin. C hanya menyimpan fakta full handover yang durable; Domain E mendatang bertanggung jawab atas policy, rekonsiliasi historis, idempotency, grant, dan reversal.

## Addendum relasi Domain C — C16 (DEC-155/156, 15 Desember 2026)

Tambahkan C16 order_handover_cancellations pada Domain C / LOCAL.
- A2 users (1) → (N) C16 melalui (business_id,cancelled_by_user_id).
- C11 order_handovers (1) → (0..1) C16 melalui (business_id,handover_id); UNIQUE pasangan tersebut menegakkan maksimum satu pembatalan berhasil per handover.
- Business tenant (1) → (N) C16; seluruh FK parent tenant-aware.
- C16 adalah immutable cancellation record, bukan pengganti C11/C12 dan bukan A6 audit log. C11/C12 tetap fakta handover; A6 tetap audit trail umum.
- C16 menyimpan idempotency key/hash pembatalan. Jangan menambah kolom pembatalan idempotensi pada C11 dan jangan mengandalkan correlation_id A6 sebagai unique idempotency store.

C16 telah ditambahkan pada Room v11 melalui migration v10→v11. Schema v10 tetap historis dan tidak diubah. Entity, FK tenant-aware, index, trigger append-only, dan migration tersedia pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; CI #710 SUCCESS. Uji migrasi fisik tetap pending.


**Baseline identitas setelah implementasi C16:** 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda). Angka ini adalah inventaris desain lintas database; bukan jumlah tabel yang seluruhnya sudah terpasang pada Room lokal.

## Addendum ERD M5 — alokasi dan seed minimum (DEC-159–162)

- D4 menyimpan allocation_status, approval_required, requested_by_user_id, approved_by_user_id, approved_at, dan approval_reason. PENDING mereservasi nominal tetapi tidak masuk B10.payment_status; CONFIRMED masuk formula DEC-149; REJECTED/REVERSED tidak dihitung.
- D17 customer_deposit_transfers mempunyai transfer_number yang menggunakan G3 DEPOSIT_TRANSFER. D19A menggunakan CREDIT_TRANSFER; D21 menggunakan ACCOUNT_TRANSFER; D8A menggunakan ACCOUNT_ADJUSTMENT; D22 menggunakan OWNER_FUNDING; D23 menggunakan CASH_COUNT; D13 menggunakan RECEIVABLE; D12 menggunakan REFUND; D10 menggunakan EXPENSE.
- D7.supplier_payment_id tetap reserved nullable tanpa FK sampai F6/D20 tersedia; DB guard menolak nilai non-NULL. Tidak ada placeholder D20.
- Migration v11→v12 menyiapkan CASH_MAIN dan metode CASH default per business; v13→v14 menyiapkan template G4/G5 version 1 untuk dua tipe nota.
