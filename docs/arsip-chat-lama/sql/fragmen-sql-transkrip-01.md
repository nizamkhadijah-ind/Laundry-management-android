# Arsip SQL literal dari transkrip

Blok 1–10 dari 76 blok SQL/fragmen SQL yang terdeteksi pada 36 percakapan. Urutan sumber dipertahankan. Beberapa blok diberi label sql dalam transkrip tetapi berisi penjelasan atau tabel; isinya tetap disimpan apa adanya sebagai arsip, bukan executable SQL.

## Blok 1 — Rancang Aplikasi Laundry (10)
- Sumber: assistant; 2026-12-07 09:09 UTC; blok 1.

```sql
CREATE TABLE customers (
    id TEXT NOT NULL,
    business_id TEXT NOT NULL,
    customer_name TEXT NOT NULL,

    PRIMARY KEY (id),
    UNIQUE (business_id, id),

    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
);

CREATE TABLE orders (
    id TEXT NOT NULL,
    business_id TEXT NOT NULL,
    customer_id TEXT NOT NULL,

    PRIMARY KEY (id),

    FOREIGN KEY (business_id, customer_id)
        REFERENCES customers(business_id, id)
);
```

## Blok 2 — Rancang Aplikasi Laundry (12)
- Sumber: assistant; 2026-12-07 10:43 UTC; blok 1.

```sql
CHECK (
  (payment_id IS NOT NULL) +
  (expense_id IS NOT NULL) +
  (refund_id IS NOT NULL) +
  (supplier_payment_id IS NOT NULL) +
  (transfer_id IS NOT NULL) = 1
)
```

## Blok 3 — Rancang Aplikasi Laundry (12)
- Sumber: assistant; 2026-12-07 10:54 UTC; blok 1.

```sql
UNIQUE (business_id, id)

FOREIGN KEY (business_id, customer_id)
REFERENCES customers (business_id, id)
```

## Blok 4 — Rancang Aplikasi Laundry (13)
- Sumber: assistant; 2026-12-07 11:43 UTC; blok 1. Fragmen ini merupakan isi blok kode berlabel SQL pada sumber dan disimpan apa adanya.

```sql
Indeks tambahan:
- `(business_id, user_id)`
- `(business_id, permission_code)`

`permission_code` harus berasal dari daftar izin resmi aplikasi. Jangan menerima kode izin bebas yang tidak dikenal.

Perubahan izin wajib mencatat pelaku dan waktu perubahan. Pemilik tidak dapat menggunakan izin lokal untuk melewati persetujuan pusat atas transaksi ekonomi yang memang memerlukan otorisasi pusat.

### 4. `registered_devices`

**Relasi:**
- Satu usaha memiliki satu atau lebih riwayat perangkat.
- Satu perangkat dapat memiliki banyak sesi pengguna.
- Perangkat tidak boleh digunakan sebagai identitas bisnis.

**Constraint:**

| Aturan | Implementasi |
|---|---|
| PK | `id` |
| FK | `(business_id)` ke `businesses` |
| Unique | `(business_id, id)` |
| ID instalasi | Unik sesuai ruang lingkup yang ditentukan |
| Status | `ACTIVE` atau `REVOKED` |
| Perangkat utama | Maksimal satu perangkat utama aktif per usaha |

Tambahkan kolom `is_primary` bertipe INTEGER dengan validasi 0/1.

Gunakan unique partial index untuk memastikan hanya ada satu perangkat utama aktif pada setiap usaha. Perubahan perangkat utama harus menjadi proses terkontrol, bukan sekadar mengubah flag tanpa pemeriksaan.

### 5. `user_sessions`

**Relasi:**
- Satu pengguna dapat memiliki banyak sesi historis.
- Satu perangkat dapat memiliki banyak sesi historis.
- Setiap sesi harus merujuk pengguna dan perangkat dari usaha yang sama.

Constraint FK:
```
```

## Blok 5 — Rancang Aplikasi Laundry (14)
- Sumber: assistant; 2026-12-07 11:43 UTC; blok 1. Blok berulang pada percakapan berikutnya, dipertahankan untuk jejak sumber.

```sql
Indeks tambahan:
- `(business_id, user_id)`
- `(business_id, permission_code)`

`permission_code` harus berasal dari daftar izin resmi aplikasi. Jangan menerima kode izin bebas yang tidak dikenal.

Perubahan izin wajib mencatat pelaku dan waktu perubahan. Pemilik tidak dapat menggunakan izin lokal untuk melewati persetujuan pusat atas transaksi ekonomi yang memang memerlukan otorisasi pusat.

### 4. `registered_devices`

**Relasi:**
- Satu usaha memiliki satu atau lebih riwayat perangkat.
- Satu perangkat dapat memiliki banyak sesi pengguna.
- Perangkat tidak boleh digunakan sebagai identitas bisnis.

**Constraint:**

| Aturan | Implementasi |
|---|---|
| PK | `id` |
| FK | `(business_id)` ke `businesses` |
| Unique | `(business_id, id)` |
| ID instalasi | Unik sesuai ruang lingkup yang ditentukan |
| Status | `ACTIVE` atau `REVOKED` |
| Perangkat utama | Maksimal satu perangkat utama aktif per usaha |

Tambahkan kolom `is_primary` bertipe INTEGER dengan validasi 0/1.

Gunakan unique partial index untuk memastikan hanya ada satu perangkat utama aktif pada setiap usaha. Perubahan perangkat utama harus menjadi proses terkontrol, bukan sekadar mengubah flag tanpa pemeriksaan.

### 5. `user_sessions`

**Relasi:**
- Satu pengguna dapat memiliki banyak sesi historis.
- Satu perangkat dapat memiliki banyak sesi historis.
- Setiap sesi harus merujuk pengguna dan perangkat dari usaha yang sama.

Constraint FK:
```
```

## Blok 6 — Rancang Aplikasi Laundry (17)
- Sumber: assistant; 2026-12-07 13:23 UTC; blok 1.

```sql
CREATE UNIQUE INDEX idx_receipt_default_active
ON receipt_templates(business_id, template_type)
WHERE is_default = 1 AND is_active = 1;
```

## Blok 7 — Rancang Aplikasi Laundry (17)
- Sumber: assistant; 2026-12-07 13:23 UTC; blok 2.

```sql
CREATE UNIQUE INDEX idx_active_subscription
ON business_subscriptions(business_id)
WHERE subscription_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE');
```

## Blok 8 — Rancang Aplikasi Laundry (17)
- Sumber: assistant; 2026-12-07 13:23 UTC; blok 3.

```sql
CHECK (amount > 0)
CHECK (quantity > 0)
CHECK (file_size_bytes >= 0)
CHECK (expires_at IS NULL OR expires_at >= issued_at)
CHECK (points_remaining >= 0)
CHECK (credits_remaining >= 0)
```

## Blok 9 — Rancang Aplikasi Laundry (17)
- Sumber: assistant; 2026-12-07 13:23 UTC; blok 4.

```sql
CHECK (
    (payment_id IS NOT NULL) +
    (expense_payment_allocation_id IS NOT NULL) +
    (refund_id IS NOT NULL) +
    (supplier_payment_id IS NOT NULL) +
    (account_transfer_id IS NOT NULL) = 1
)
```

## Blok 10 — Rancang Aplikasi Laundry (18)
- Sumber: assistant; 2026-12-07 13:37 UTC; blok 1. Konten kode berlabel SQL pada sumber dipertahankan utuh.

```sql
Keuntungannya:
- aman dibuat ketika offline;
- mengurangi ketergantungan pada server;
- mendukung sinkronisasi;
- menghindari benturan ID saat pemulihan perangkat.

ID tidak boleh berubah ketika data disinkronkan atau dipulihkan dari backup.

### B. Uang

Semua nilai uang menggunakan INTEGER rupiah.

Contoh:

| Nilai uang | Penyimpanan |
|---|---:|
| Rp5.000 | 5000 |
| Rp12.500 | 12500 |
| Rp125.000 | 125000 |

Jangan menggunakan FLOAT atau DOUBLE untuk perhitungan uang.

Pembulatan dilakukan pada setiap detail perhitungan sesuai aturan yang sudah ditetapkan, kemudian nilai detail dijumlahkan.

### C. Berat dan kuantitas

Berat kiloan disimpan dalam gram.

| Berat | Penyimpanan |
|---|---:|
| 0,5 kg | 500 |
| 2,5 kg | 2500 |
| 4,75 kg | 4750 |

Pemisahan berat:
- `actual_weight_grams`: berat aktual.
- `billable_weight_grams`: berat yang dikenakan biaya.

Keduanya tidak boleh disatukan karena aturan pembulatan atau minimum berat dapat berubah.

### D. Persentase

Persentase disimpan dalam basis points.

| Persentase | Nilai |
|---|---:|
| 1% | 100 |
| 5% | 500 |
| 10% | 1000 |
| 100% | 10000 |

Ini menghindari penggunaan angka desimal yang tidak konsisten.

### E. Waktu

Semua timestamp transaksi disimpan dalam UTC Unix milliseconds.

Zona waktu usaha disimpan terpisah, dengan default Indonesia:

`Asia/Jakarta`

Tampilan tanggal dan jam mengikuti zona waktu usaha, bukan zona waktu perangkat secara otomatis.

---

## 7.2. Konvensi struktur tabel

Setiap tabel lokal yang menyimpan data usaha wajib mengikuti pola berikut:

| Kolom | Fungsi |
|---|---|
| `id` | Primary key |
| `business_id` | Identitas pemilik data |
| `created_at` | Waktu pembuatan |
| `updated_at` | Waktu perubahan, jika tabel dapat berubah |

Tidak semua tabel harus memiliki `updated_at`.

Untuk tabel ledger dan audit yang bersifat append-only, perubahan data tidak diperbolehkan setelah posting. Karena itu, `updated_at` tidak diperlukan kecuali ada alasan teknis khusus.

### Composite foreign key

Setiap tabel induk yang menjadi referensi tabel lain wajib menyediakan:
```
```
