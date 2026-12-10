# Master Table Inventory — Zamira Wash

**Baseline aktif: 172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda.** Satu kandidat `app_update_records` dicatat terpisah dan tidak dihitung karena belum ada sumber persetujuan pengguna atau definisi DD.

**Status: OPEN — master kerja berdasarkan identitas fisik database, belum inventaris final yang disetujui.**  
**Kunci identitas:** `(database, table_name)`, bukan nama tabel saja. Nama yang sama pada database lokal dan server dapat mewakili dua tabel fisik berbeda jika fungsi dan database-nya berbeda.

**Status: PARTIALLY VERIFIED — register identitas, ownership, klasifikasi produk, SoT, PK sumber, dan pemetaan fase telah diperkaya. Audit teknis kolom/relasi/index/constraint serta rekonsiliasi beberapa dokumen masih OPEN.**  
**Catatan status:** “PARTIAL” bukan berarti seluruh struktur fisik lulus. Status hanya mengonfirmasi bahwa identitas tabel telah dicocokkan lintas ERD dan Data Dictionary.

## 1. Aturan pencatatan
- Satu baris mewakili satu identitas tabel fisik yang memenuhi pasangan `database + nama_tabel`.
- Nama yang sama pada LOCAL dan SERVER dicatat sebagai dua baris jika memang dua database dan dua fungsi berbeda. Contoh: `partner_program_rules` lokal adalah cache; `partner_program_rules` server adalah sumber aturan resmi.
- Nama yang sama pada database yang sama tidak otomatis menjadi dua tabel. Konflik ownership A/G, E/H, dan D/F telah diputuskan pada 2026-12-10; sisa pekerjaan adalah menyelaraskan daftar rinci dan definisi kolom.
- Domain kandidat dan ID DD ditampilkan sesuai sumber. Domain lebih dari satu pada database yang sama menandakan konflik ownership.
- Keberadaan definisi di Data Dictionary tidak berarti kolom, PK/FK, index, constraint, dan migration sudah lengkap.
- Persetujuan pengguna tidak disimpulkan dari pesan assistant atau jawaban singkat “Lanjut”.
- **Tahap produk** mengikuti DOC-003 dan keputusan pengguna. Perbedaan dengan label historis di ERD/DD dicatat di kolom Catatan.
- **Source of truth** membedakan data lokal otoritatif, cache, outbox, dan server authoritative. Tidak ada FK lintas database.
- **Primary key** yang tertulis adalah bukti kolom PK pada DD/transkrip, bukan bukti seluruh FK/UNIQUE/CHECK/index telah diverifikasi. H-L07 dan H-L08 belum memiliki definisi PK.
- **Fase implementasi** mengikuti roadmap yang sudah ada. “Belum dijadwalkan” berarti fase spesifik belum ditetapkan, bukan berarti tabel dihapus dari rancangan.
- **Fase migrasi** tidak menetapkan nomor versi Room atau urutan DDL server sebelum schema freeze.
- Dokumen ini bukan DDL dan tidak boleh langsung digunakan untuk membuat Room schema, SQL migration, atau database server.

## 2. Ringkasan hasil ekstraksi

| Ukuran | Hasil |
|---|---:|
| Identitas fisik pada ERD rinci setelah rekonsiliasi daftar | 172 (140 LOCAL +32 SERVER) |
| Identitas fisik Data Dictionary setelah duplikasi A8–A10 digabung | 172 (140 LOCAL +32 SERVER) |
| ID tabel/legacy unik pada Data Dictionary | 175 (termasuk A8–A10 legacy) |
| Identitas fisik yang ada pada kedua dokumen | 172 |
| Hanya ada pada ERD (database-qualified) | 0 |
| Hanya ada pada Data Dictionary (database-qualified) | 0 |
| **Baseline identitas fisik yang didukung kedua dokumen** | **172 (140 LOCAL +32 SERVER)** |
| Nama tabel berbeda tanpa membedakan database | 171 |
| Kandidat belum disahkan (tidak dihitung) | 1 (`app_update_records`) |

**Koreksi hitungan:** `partner_program_rules` memiliki dua identitas fisik karena cache E12 berada di LOCAL dan sumber E27 berada di SERVER. Setelah menggabungkan A8–A10 sebagai legacy alias, ERD dan Data Dictionary sama-sama memuat 172 identitas fisik. `app_update_records` dikeluarkan karena hanya muncul pada rancangan assistant dan belum mendapat persetujuan pengguna.

## 3. Master inventory — 172 identitas fisik +1 kandidat

**Ownership disahkan 2026-12-10:** tiga tabel pengaturan→G; approval queue, announcement cache dan acknowledgement queue→H LOCAL; `supplier_payments`→D; `inventory_batch_allocations`→F; `partner_program_rules` (cache LOCAL dan sumber SERVER) serta `central_partner_rewards` SERVER→E. Baseline H=8 LOCAL+30 SERVER; E=26 LOCAL+2 SERVER. Total baseline 140 LOCAL+32 SERVER. Ownership/ID ERD dan Data Dictionary sudah diselaraskan; audit field/relasi masih terbuka.

| No. | Nama tabel | Domain pemilik | Database | ERD rinci | Data Dictionary ID | Tahap produk | Source of truth | Primary key | Fase implementasi | Fase migrasi | Definisi kolom | Relasi/constraint | Sumber transkrip/dokumen | Persetujuan pengguna | Status verifikasi | Catatan |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |

## Ringkasan kelengkapan metadata inventaris — 2026-12-10

| Ukuran | Hasil |
|---|---:|
| Identitas fisik | 0 |
| LOCAL / SERVER | 0 / 0 |
| Nama tabel berbeda | 171 |
| MVP Inti menurut cakupan produk dan keputusan pengguna | 0 |
| MVP Lanjutan | 0 |
| PK tercatat di DD/transkrip | 0 |
| PK belum ditetapkan | 0 |
| Kandidat di luar baseline | 0 |

Klasifikasi produk mengikuti DOC-003 dan keputusan pengguna; ERD/Data Dictionary yang berbeda dicatat sebagai ketidaksinkronan, bukan diikuti secara membuta. Fase implementasi adalah pemetaan roadmap yang sudah ada; fase migrasi tidak menetapkan nomor schema karena belum ada DDL/schema freeze.

## 4. Selisih dan konflik yang wajib ditutup

### 4.1 Status kecocokan ERD dan Data Dictionary

Setelah rekonsiliasi daftar, seluruh 172 identitas fisik pada ERD aktif memiliki pasangan definisi atau placeholder teridentifikasi pada Data Dictionary. Jumlah ini menghitung pasangan `database + table_name`, bukan sekadar nama.

### 4.2 Kandidat yang tidak dihitung

- `app_update_records` muncul pada output assistant di Rancang Aplikasi Laundry (11), tetapi tidak ditemukan persetujuan eksplisit pengguna atau definisi DD. Dikeluarkan dari ERD aktif dan tidak dihitung sebagai tabel fisik.
- Kandidat dapat diajukan kembali hanya jika kebutuhan bisnis dan pemilik datanya jelas.

### 4.3 Ownership yang sudah disahkan

- Tiga tabel pengaturan A8–A10 dimiliki G melalui G1–G3; A8–A10 hanya legacy alias.
- `central_approval_request_queue` dimiliki H LOCAL.
- `supplier_payments` hanya dimiliki D LOCAL.
- `inventory_batch_allocations` dimiliki F LOCAL.
- `central_announcement_cache` dan `announcement_acknowledgement_queue` dimiliki H LOCAL.
- `partner_program_rules` LOCAL cache dan SERVER authoritative serta `central_partner_rewards` SERVER dimiliki E.

### 4.4 Nama sama pada dua database — dua identitas fisik

- `partner_program_rules` LOCAL (E12): cache aturan pusat untuk penggunaan offline.
- `partner_program_rules` SERVER (E27): sumber resmi kebijakan program mitra.
- Keduanya tetap dihitung sebagai dua identitas fisik berbeda. Tidak ada FK lintas database.

### 4.5 Baseline Domain E dan H

- Domain E: 26 LOCAL (E1–E26) +2 SERVER (E27–E28).
- Domain H: 8 LOCAL (H1–H6 dan H-L07/H-L08) +30 SERVER (H7–H36).
- Server acknowledgement menggunakan `announcement_acknowledgements` (H36).
- `central_announcement_acknowledgements` tidak dihitung sebagai tabel terpisah; tidak ada bukti struktur berbeda.
- Kolom H-L07/H-L08 belum terverifikasi dari transkrip. Nama/fungsi saja yang dapat dipastikan; jangan membuat DDL berdasarkan asumsi.

## 5. Kriteria penyelesaian setiap baris
Baris baru boleh menjadi VERIFIED setelah:
1. Nama dan domain pemilik cocok dengan sumber pembahasan yang relevan.
2. Database LOCAL/SERVER jelas; tidak ada FK langsung lintas database.
3. Definisi kolom lengkap: tipe, nullability, default, PK, FK, composite FK, UNIQUE, CHECK, indeks, dan aturan delete/update.
4. Indeks sesuai pola query dan constraint.
5. Hubungan induk-anak dan aturan integritas sudah diperiksa.
6. Persetujuan eksplisit pengguna atas perubahan rancangan telah ditemukan atau diperoleh.

Status `APPROVED-USER` hanya untuk keputusan yang benar-benar disetujui pengguna. Status `VERIFIED` berarti pemeriksaan sumber/teknis selesai; keduanya tidak saling menggantikan.

## 6. Urutan penyelesaian dokumen
1. Verifikasi constraints dan transaksi atomik untuk definisi kanonis G1–G3, terutama generator nomor G3.
2. Audit E12 cache LOCAL versus E27 authoritative SERVER; pastikan sinkronisasi tidak membuat FK lintas database.
3. Audit H-L07/H-L08, terutama idempotency acknowledgement, retensi cache, dan status konfirmasi server.
4. Pertahankan `app_update_records` di luar baseline sampai ada kebutuhan dan persetujuan eksplisit.
5. Audit seluruh PK/FK/composite FK/UNIQUE/CHECK/default/nullability/index/delete policy dan relasi lintas domain.
6. Sinkronkan ringkasan, README, status, Decision Register, dan Change Log.
7. Bekukan spesifikasi sebelum membuat DDL/migration.

## 7. Batas dan catatan
- Sumber transkrip spesifik per tabel belum ditautkan sampai tingkat pesan; kolom sumber masih menunjukkan arsip domain.
- Definisi kolom dan relasi belum diaudit penuh untuk 172 identitas fisik.
- Keputusan ownership tidak menambah atau menghapus identitas fisik; perpindahan pemilik domain sudah dicatat dan daftar ERD/DD mulai diselaraskan.
- Tidak ada DDL, migration, build, test, atau workflow yang dijalankan.

## 8. Keputusan ownership yang telah disahkan

| Keputusan | Pemilik | Database | Tindakan dokumentasi |
|---|---|---|---|
| Tiga tabel pengaturan | G | LOCAL | Satu tabel per nama; A8–A10 duplikasi historis dari G1–G3, perlu diff lalu pensiunkan. |
| `central_approval_request_queue` | H | LOCAL | Bukan tabel Domain E. |
| `supplier_payments` | D | LOCAL | `inventory_purchase_payments` tetap penghubung pembayaran ke pembelian. |
| `inventory_batch_allocations` | F | LOCAL | Sudah tercantum di ERD F; audit kolom/relasi masih terbuka. |
| Cache pengumuman dan acknowledgement queue | H | LOCAL | Nama/fungsi dipulihkan; definisi kolom H-L07/H-L08 belum terverifikasi dan bukan DDL. |
| `partner_program_rules` LOCAL+SERVER dan `central_partner_rewards` SERVER | E | LOCAL/SERVER | E terdiri dari 26 LOCAL+2 SERVER; ID server E27/E28. |
| Domain H | H | 8 LOCAL+30 SERVER | Server acknowledgement memakai `announcement_acknowledgements`. |

Ownership telah disahkan; kolom, PK/FK, index, constraint, dan relasi belum otomatis VERIFIED. Jangan membuat DDL/migration dari keputusan ownership saja.
