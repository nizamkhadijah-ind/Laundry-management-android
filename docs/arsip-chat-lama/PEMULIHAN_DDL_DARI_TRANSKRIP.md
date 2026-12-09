# Pemulihan Pembahasan DDL dari Chat Lama

**Status:** DDL pernah dibahas; belum dinyatakan final atau tervalidasi.  
**Sumber:** ekspor percakapan ChatGPT pengguna, terutama percakapan berjudul `Rancang Aplikasi Laundry`.  
**Tujuan:** menjadi peta pemulihan DDL, bukan skrip migrasi siap jalan.

## Temuan pemindaian transkrip

| Pola SQL | Jumlah kemunculan |
|---|---:|
| `CREATE TABLE` | 33 |
| `CREATE INDEX` / `CREATE UNIQUE INDEX` | 33 |
| `ALTER TABLE` | 1 |
| Blok kode berlabel `sql` dalam transkrip | 77 |
| Blok statement, constraint, atau fragmen SQL yang diarsipkan | 76 |
| Blok `PRAGMA` validasi SQLite yang tidak dihitung sebagai fragmen DDL | 1 |

Angka tersebut menghitung kemunculan dalam transkrip, bukan jumlah objek final. Beberapa tabel/indeks muncul berulang sebagai contoh, revisi, atau alternatif.

## Arsip ekstraksi lengkap\n\nSeluruh 76 blok kode SQL/fragmen SQL yang terdeteksi telah disimpan dalam tiga file: [indeks](sql/seluruh-fragmen-sql-literal-dari-transkrip.md), [blok 01–25](sql/fragmen-sql-transkrip-01.md), [blok 26–50](sql/fragmen-sql-transkrip-02.md), dan [blok 51–76](sql/fragmen-sql-transkrip-03.md). Pengulangan dan fragmen constraint sengaja dipertahankan.\n\n## Kelompok DDL yang ditemukan

### Contoh awal / draft domain pelanggan dan pesanan
- Sekitar baris 21.197: `customers`, `orders`.
- Sekitar baris 59.644: `customers`, `orders` (kemunculan ulang/revisi).
- Sekitar baris 71.624: `customers`, `customer_notes`.

### Blueprint Room / SQLite — domain fondasi
Sekitar baris 96.626 dan 130.593:
- `businesses`
- `users`
- `user_permissions`
- `registered_devices`
- `user_sessions`
- `audit_logs`
- `onboarding_progress`

Di sekitar baris 96.626–96.721 juga terdapat indeks audit dan catatan constraint. Salah satu rancangan menggunakan relasi owner yang perlu ditinjau karena potensi siklus relasi bisnis-pengguna.

### Blueprint PostgreSQL — pusat
Sekitar baris 96.736–96.791:
- `business_registrations`
- `central_businesses`
- `subscription_packages`
- `package_features`
- `package_feature_assignments`

### Domain operasional dan keuangan
Sekitar baris 96.903–98.608:
- `customers`
- `services`
- `orders`
- `order_items`
- `financial_accounts`
- `payments`

### Draft tambahan / pengulangan
Sekitar baris 121.131–121.238 terdapat contoh ulang `orders`, `order_items`, `customers`, dan `orders`. Harus dibandingkan dengan draft lebih awal, bukan langsung dianggap versi final.

## Potongan SQL yang memang ada di transkrip

### Room / SQLite — fondasi bisnis dan pengguna

```sql
CREATE TABLE businesses (
    id TEXT NOT NULL PRIMARY KEY,
    business_name TEXT NOT NULL,
    business_type TEXT NOT NULL,
    application_code TEXT NOT NULL,
    owner_user_id TEXT,
    business_status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE users (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    display_name TEXT NOT NULL,
    phone_number TEXT,
    user_status TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    UNIQUE (business_id, id),
    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE TABLE user_permissions (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    permission_code TEXT NOT NULL,
    granted_at INTEGER NOT NULL,
    granted_by TEXT,
    UNIQUE (business_id, user_id, permission_code),
    FOREIGN KEY (business_id, user_id)
        REFERENCES users(business_id, id)
        ON DELETE RESTRICT
);
```

### Room / SQLite — perangkat dan audit

```sql
CREATE TABLE registered_devices (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    device_name TEXT NOT NULL,
    installation_id TEXT NOT NULL,
    device_status TEXT NOT NULL,
    registered_at INTEGER NOT NULL,
    last_seen_at INTEGER,
    UNIQUE (business_id, id),
    UNIQUE (business_id, installation_id),
    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE TABLE audit_logs (
    id TEXT NOT NULL PRIMARY KEY,
    business_id TEXT NOT NULL,
    actor_user_id TEXT,
    action_code TEXT NOT NULL,
    entity_type TEXT NOT NULL,
    entity_id TEXT NOT NULL,
    before_snapshot TEXT,
    after_snapshot TEXT,
    reason TEXT,
    created_at INTEGER NOT NULL,
    FOREIGN KEY (business_id)
        REFERENCES businesses(id)
        ON DELETE RESTRICT
);

CREATE INDEX idx_audit_business_time
ON audit_logs(business_id, created_at);
```

### PostgreSQL — registrasi dan bisnis pusat

```sql
CREATE TABLE business_registrations (
    id UUID PRIMARY KEY,
    registration_status VARCHAR(30) NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    reviewed_at TIMESTAMPTZ,
    rejection_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE central_businesses (
    id UUID PRIMARY KEY,
    business_registration_id UUID UNIQUE,
    business_name VARCHAR(200) NOT NULL,
    business_type VARCHAR(50) NOT NULL,
    application_code VARCHAR(50) NOT NULL,
    business_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    FOREIGN KEY (business_registration_id)
        REFERENCES business_registrations(id)
        ON DELETE RESTRICT
);
```

### PostgreSQL — paket dan fitur

```sql
CREATE TABLE subscription_packages (
    id UUID PRIMARY KEY,
    package_code VARCHAR(50) NOT NULL UNIQUE,
    package_name VARCHAR(120) NOT NULL,
    package_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE package_features (
    id UUID PRIMARY KEY,
    feature_code VARCHAR(80) NOT NULL UNIQUE,
    feature_name VARCHAR(150) NOT NULL,
    feature_status VARCHAR(30) NOT NULL
);

CREATE TABLE package_feature_assignments (
    id UUID PRIMARY KEY,
    package_id UUID NOT NULL,
    feature_id UUID NOT NULL,
    feature_enabled BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (package_id, feature_id),
    FOREIGN KEY (package_id)
        REFERENCES subscription_packages(id)
        ON DELETE RESTRICT,
    FOREIGN KEY (feature_id)
        REFERENCES package_features(id)
        ON DELETE RESTRICT
);
```

## Hal yang harus diverifikasi sebelum DDL disahkan

1. Pastikan setiap tabel memiliki satu definisi final yang cocok dengan ERD dan Data Dictionary.
2. Pisahkan skema lokal Room/SQLite dari skema server PostgreSQL; jangan berbagi asumsi tipe data atau mekanisme migrasi.
3. Audit seluruh PK, FK, unique constraint, CHECK constraint, NOT NULL, default, dan index.
4. Periksa urutan pembuatan tabel dan potensi relasi melingkar, khususnya relasi owner bisnis dengan user.
5. Tentukan strategi UUID, timestamp, soft delete/retensi, append-only ledger, dan idempotency secara konsisten.
6. Buat migration berurutan untuk database lokal; jangan mengubah skema lama tanpa migration.
7. Jalankan validasi DDL pada mesin database yang sesuai dan uji skenario insert/update/delete serta rollback.
8. Pastikan DDL server tidak membuat foreign key lintas database ke SQLite lokal.

## Keputusan kerja

DDL yang ditemukan **dipulihkan sebagai bahan rancangan**. Statusnya belum boleh dinaikkan menjadi `LULUS VALIDASI` sebelum rekonsiliasi dan pengujian di atas selesai. Implementasi milestone tetap dapat berjalan untuk bagian yang dependensinya sudah jelas dan tidak bertentangan dengan rancangan ini.


## Pembatasan status backup

Backup dokumen hasil pemulihan sudah disimpan di GitHub. ZIP ekspor mentah tidak disalin ke repository. Peta sumber hanya indeks 36 percakapan; arsip C–H merupakan rekonstruksi/konsolidasi, bukan transkripsi verbatim. DDL di dokumen ini dan file SQL historis bukan migration final.
