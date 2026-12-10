# Database Constraint Audit A–H — Zamira Wash

Tanggal: 2026-12-10
Branch: `main`
Status: **BASELINE RECOVERED — NOT TECHNICALLY VERIFIED**

## 1. Tujuan dan batas

Dokumen ini menjadi register kanonis untuk audit integritas database Domain A–H. Dokumen menggabungkan temuan audit lintas dokumen yang sudah tersimpan dan constraint historis yang dipulihkan dari arsip proyek.

Status ini tidak menyatakan seluruh constraint sudah final atau diterapkan. Constraint yang tertulis pada spesifikasi/arsip adalah persyaratan desain sampai dibuktikan melalui DDL, schema Room/server, dan pengujian integritas.

Tidak ada DDL, migration, nama kolom baru, atau keputusan bisnis baru yang dibuat melalui audit ini.

## 2. Standar audit

Setiap tabel harus diperiksa terhadap:
1. Primary key, stabilitas identitas, dan keunikan.
2. Foreign key dan composite FK tenant-aware; parent-child harus berada pada tenant yang sama.
3. UNIQUE termasuk business-scoped key, idempotency key, dan source-posting key.
4. CHECK untuk status, nominal/kuantitas non-negatif, rentang, dan aturan nilai.
5. NOT NULL, default, serta konsistensi tipe dan satuan.
6. Index berdasarkan FK dan query operasional yang benar-benar digunakan.
7. ON DELETE/ON UPDATE yang eksplisit; RESTRICT/penanganan eksplisit sebagai default, bukan CASCADE global.
8. Aturan lintas baris/agregat melalui transaksi atomik, locking, atau mekanisme setara; CHECK saja tidak cukup.
9. Tenant isolation dan batas LOCAL/SERVER; tidak ada FK lintas database.
10. Idempotency, append-only ledger, snapshot, audit trail, dan retensi sesuai domain.

## 3. Status audit per domain

| Domain | Cakupan identitas aktif | Yang telah diperiksa | Status constraint |
|---|---:|---|---|
| A | 7 LOCAL | Identitas, ownership, DD ID, field/tipe DD Group A dan Final cocok 7/7. Relasi/constraint tertulis, tetapi DDL historis bukan DDL final. | OPEN — FK, UNIQUE, CHECK, index, referential action belum diuji |
| B | 15 LOCAL | Identitas/ID cocok 15/15; klasifikasi CRM dikoreksi. Varian field historis dan empat CREATE TABLE parsial telah dicatat. | OPEN — composite FK, UNIQUE/CHECK, index, delete/update, DDL SQLite belum diuji |
| C | 15 LOCAL | Identitas/ID cocok 15/15; aturan snapshot workflow, QC/rework, handover atomik, incident, dan poin dicatat. | OPEN — field/relasi/index/constraint dan DDL SQLite belum dibuktikan |
| D | 21 LOCAL | Identitas/ID cocok 21/21; alokasi pembayaran dipisah; D21 direkonsiliasi dari transkrip rinci. | OPEN/PARTIAL — settlement, payer, alokasi lintas pelanggan, ledger correction, composite FK, UNIQUE/CHECK, index, atomicity belum diuji |
| E | 28 fisik (26 LOCAL + 2 SERVER) | Ownership, cache vs server-authoritative, dan database boundary cocok. | OPEN — field/relasi/index/constraint DDL lokal dan server belum TECH-VERIFIED |
| F | 23 LOCAL | Ownership D/F, inventory purchase allocation, stock ledger, receipt, stocktake dan anti-double-posting dicatat. | OPEN — field/relasi/index/constraint dan DDL belum TECH-VERIFIED |
| G | 25 LOCAL | Ownership G1–G3, snapshot nota, file metadata, backup manifest dan restore preflight dicatat. | OPEN — FK/index/constraint/migration serta uji backup-restore belum TECH-VERIFIED |
| H | 38 fisik (8 LOCAL + 30 SERVER) | Ownership dan boundary LOCAL/SERVER cocok; arsip fisik Domain H memuat daftar constraint minimum dan acceptance criteria. H-L07/H-L08 kini specification-resolved. | SOURCE-RECOVERED / TECH OPEN — constraint belum dibuktikan pada DDL/schema aktual |

**Kesimpulan:** audit inventaris dan cross-document per domain tidak sama dengan audit constraint fisik. Belum ada domain A–H yang boleh dinyatakan TECH-VERIFIED secara menyeluruh.

## 4. Domain H — constraint yang dipulihkan dari sumber lama

Sumber primer: `docs/arsip-chat-lama/domain-h-server-pusat-ddl-dan-spesifikasi.md`, bagian “Constraint minimum yang tercatat”, “Sinkronisasi offline”, “Relasi utama”, dan “Kriteria penerimaan”.

### 4.1 Database lokal Android — 8 tabel

| Tabel | Constraint/aturan historis yang tercatat | Status |
|---|---|---|
| `business_registration_requests` (H-L01) | Request/idempotency harus unik; retry registrasi offline tidak boleh membuat bisnis ganda. | SOURCE-RECOVERED; kolom dan DDL belum diuji |
| `license_cache` (H-L02) | Unik business + license; cache tidak menjadi sumber otoritas lisensi; signature harus dapat diverifikasi. | SOURCE-RECOVERED; implementasi signature/DDL belum diuji |
| `central_approval_request_queue` (H-L03) | Unik request; retry tidak membuat permintaan/keputusan ganda; antrean lokal bukan approval final. | SOURCE-RECOVERED; DDL belum diuji |
| `sync_operations` (H-L04) | `operation_id` unik dan stabil; idempotency key unik; retry exponential backoff + jitter; operasi dicatat dalam transaksi lokal bersama perubahan data. | SOURCE-RECOVERED; payload hash, status transition, dan DDL belum diuji |
| `sync_cursors` (H-L05) | Unik business + scope; cursor tidak maju jika sinkronisasi gagal. | SOURCE-RECOVERED; aturan atomik dan DDL belum diuji |
| `sync_conflicts` (H-L06) | Konflik lokal/server dicatat untuk resolusi; konflik ekonomi tidak memakai last-write-wins. | SOURCE-RECOVERED; uniqueness dan lifecycle resolusi belum dipastikan |
| `central_announcement_cache` (H-L07) | UNIQUE `(announcement_id, announcement_version)`; snapshot konten/target; versi lama tidak boleh menimpa identitas versi baru; soft withdrawal sesuai rancangan yang disetujui. | SPECIFICATION-RESOLVED; DDL/index/retensi/signature verification belum diuji |
| `announcement_acknowledgement_queue` (H-L08) | UNIQUE `(announcement_id, announcement_version, user_id)`; UNIQUE `idempotency_key`; ACK resmi hanya setelah konfirmasi server; retry dikelola H-L04. | SPECIFICATION-RESOLVED; DDL/index/user mapping/retensi belum diuji |

### 4.2 Server pusat — 30 tabel

Constraint dan indeks minimum historis:
- Registrasi: registration number dan request ID unik; layanan registrasi unik per registration + service.
- Identitas usaha dan katalog: business code, package code, feature code unik.
- Paket: package-feature assignment unik per package + feature + effective date.
- Subscription: history diindeks berdasarkan subscription + effective date; add-on, entitlement, manual grant, dan trial diindeks menurut business/status/feature.
- Invoice/payment: invoice number dan payment reference unik; invoice item menyimpan snapshot harga; pembayaran invoice tidak boleh dikonfirmasi dua kali.
- License/device: license code, device code, dan claim reference unik; aktivasi hanya setelah verifikasi pusat; perangkat dicabut tidak dapat mengaktifkan ulang tanpa otorisasi.
- Super Admin: username/email unik; session token hash unik; audit log diindeks admin + waktu.
- Approval: approval request ID unik; retry tidak membuat keputusan ganda.
- Sync: `sync_events.operation_id` unik; operation ID sama dengan payload sama dideduplikasi; operation ID sama dengan payload berbeda ditolak.
- Announcement: announcement code unik; target terikat pada announcement; acknowledgement unik per announcement + version + user.

Catatan: daftar tersebut adalah constraint/index minimum dari arsip sumber, bukan definisi final setiap FK, tipe kolom, nullable/default, atau ON DELETE.

### 4.3 Invarian sinkronisasi H

1. Perubahan lokal dan pencatatan outbox dilakukan atomik.
2. Server memvalidasi autentikasi, tenant, payload, dan idempotency.
3. Retry tidak menggandakan registrasi, approval, atau transaksi.
4. Payload berbeda dengan operation ID sama harus ditolak sebagai konflik.
5. Cursor hanya maju setelah sinkronisasi berhasil.
6. Data ekonomi, kredit, poin, lisensi, dan approval tidak memakai last-write-wins.
7. Tidak ada FK lintas database; relasi lokal-server melalui ID stabil dan API.
8. ACK pengumuman versi lama tidak memenuhi kewajiban versi baru; pengumuman kedaluwarsa tidak ditampilkan aktif.

## 5. Aturan integritas lintas domain yang wajib diturunkan ke constraint/test

- Tenant-aware composite FK untuk relasi parent-child dalam usaha yang sama.
- Unique business-scoped nomor dokumen/pesanan.
- FK dan composite FK diindeks sesuai query.
- Nilai uang/kuantitas tidak negatif; status dan rentang divalidasi.
- Alokasi pembayaran/deposit/kredit tidak melebihi sumbernya.
- Refund kumulatif tidak melebihi penerimaan aktual.
- Total handover kumulatif tidak melebihi kuantitas order.
- Setiap transaksi source-discriminator memiliki tepat satu sumber valid.
- Satu kejadian uang tidak menghasilkan posting akun ganda.
- Ledger dan movement append-only; koreksi melalui reversal/adjustment.
- Rework harus memiliki pemicu incident atau QC.
- Purchase document tidak menambah stok; accepted receipt yang mem-post inventory movement.
- Snapshot transaksi menjaga histori meskipun master berubah.

Aturan lintas baris/agregat harus diuji dengan transaksi atomik, locking, unique key, atau mekanisme server setara; tidak boleh dianggap terlindungi hanya oleh CHECK.

## 6. Temuan dan gap yang masih terbuka

1. Belum ada paket DDL final yang membuktikan constraint lokal Room/SQLite dan server.
2. FK/composite FK serta pasangan kolom parent UNIQUE belum diperiksa satu per satu.
3. ON DELETE/ON UPDATE belum dipetakan per relasi.
4. Index belum direkonsiliasi dengan seluruh FK dan query aktual.
5. NOT NULL/default/CHECK belum diperiksa terhadap setiap kolom.
6. Constraint lintas baris dan atomic posting memerlukan test konkurensi/idempotency.
7. Domain D masih memiliki desain fisik terbuka untuk settlement multi-metode, payer terstruktur, alokasi lintas pelanggan, dan sumber koreksi ledger.
8. Domain H masih memerlukan pembuktian signature, pemetaan identitas pengguna/perangkat ke identitas server, lifecycle retry/status, dan kebijakan retensi.
9. Domain E/H memerlukan pengujian boundary cache/outbox vs server-authoritative.
10. Migration Room dan server belum dibangun/dijalankan; nomor versi tidak boleh ditebak.

## 7. Rencana audit teknis berikutnya

Urutan:
1. Bekukan daftar identitas dan ownership dari Master Table Inventory.
2. Buat matriks per tabel: kolom → PK → FK/composite FK → UNIQUE → CHECK → index → nullability/default → ON DELETE/UPDATE → tenant → source of truth.
3. Cocokkan setiap relasi dengan ERD dan Data Dictionary; jangan mengubah relasi konseptual menjadi FK tanpa bukti pasangan kolom dan keputusan.
4. Periksa arsip SQL sebagai bahan sumber saja; bukan DDL final.
5. Catat setiap temuan sebagai PASS, FAIL, atau OPEN beserta bukti file/baris/DDL.
6. Setelah spesifikasi seluruh tabel MVP konsisten, baru turunkan DDL dan migration; uji fresh install, upgrade, rollback/recovery bila didukung, integritas data, concurrency, dan idempotency.

### Gerbang kelulusan

- **SOURCE-RECOVERED:** aturan ditemukan di transkrip/arsip.
- **SPECIFICATION-RESOLVED:** kolom/aturan telah diputuskan dan diselaraskan antar dokumen.
- **CROSS-VERIFIED:** ERD, Data Dictionary, Inventory, Business Rules dan Architecture konsisten.
- **TECH-VERIFIED:** DDL/schema aktual dan test integritas membuktikan aturan bekerja.
- **FINAL:** semua gerbang yang relevan lulus; tidak ada OPEN blocker untuk cakupan yang dinyatakan final.

Dokumen ini tidak mengubah status domain menjadi TECH-VERIFIED. Setiap perubahan keputusan harus dicatat pada Decision Register dan Change Log.
