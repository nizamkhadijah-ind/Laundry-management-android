# 04 — System Architecture

**Status:** Baseline arsitektur; detail teknis mengacu pada `SYSTEM_ARCHITECTURE.md`, `API_SYNC_CONTRACT.md`, dan spesifikasi domain.

## 1. Target Arsitektur
Android native, offline-first, modular berdasarkan domain, dengan pemisahan UI, domain/business logic, dan data persistence. Desain lokal tidak boleh menghalangi ekspansi web/desktop atau sinkronisasi di masa depan.

## 2. Prinsip
- Domain/use case tidak bergantung langsung pada komponen UI.
- Database lokal adalah sumber operasional utama selama offline.
- Server tidak menjadi prasyarat untuk menyimpan transaksi inti pada MVP.
- Setiap transaksi penting harus atomik, idempotent, dan dapat diaudit.
- Pemisahan domain tidak berarti membuat database terpisah untuk setiap domain.
- Hindari FK lintas database atau lintas sistem penyimpanan.
- Gunakan repository/use case boundary yang eksplisit dan testable.

## 3. Lapisan
1. **Presentation:** layar, navigasi, state UI, validasi presentasi.
2. **Domain:** aturan bisnis, use case, permission checks, transaksi lintas repository.
3. **Data:** repository, DAO, entity, mapper, local persistence, backup/export.
4. **Platform:** Android services, file access, Bluetooth/print, WhatsApp intents, WorkManager.
5. **Remote (future):** API dan server PostgreSQL untuk kebutuhan pusat/sinkronisasi.

## 4. Penyimpanan dan Domain
- Baseline inventaris fisik pasca-C16: 179 physical identities = 147 LOCAL + 32 SERVER; 178 distinct names. Identitas fisik yang berbeda tidak boleh dihitung ganda sebagai nama unik.
- Tidak ada FK lintas database.
- UUID sebagai primary key lintas domain.
- Isolasi business/tenant diterapkan pada seluruh query dan constraint yang relevan.
- Domain D memiliki otoritas pembayaran; Domain C hanya membaca status pembayaran order.
- Detail tabel, relasi, constraint, indeks, dan migrasi berada pada dokumen database khusus.

## 5. Offline dan Sinkronisasi
- Transaksi lokal dapat dilakukan tanpa jaringan.
- Outbox/idempotency disiapkan untuk sinkronisasi di masa depan.
- Sinkronisasi menggunakan retry yang aman, konflik eksplisit, dan tidak boleh menimpa data lokal secara diam-diam.
- WorkManager digunakan untuk pekerjaan latar belakang yang sesuai; kegagalan jaringan tidak boleh menghapus transaksi lokal.
- API contract bukan alasan untuk memaksakan server sebagai sumber transaksi MVP.

## 6. Transaksi dan Konsistensi
- Operasi multi-tabel yang membentuk satu kejadian bisnis dijalankan dalam satu transaksi database.
- Kegagalan di tengah proses harus rollback seluruh bagian yang wajib atomik.
- Gunakan idempotency key dan payload hash untuk operasi yang dapat diulang.
- Ledger/audit bersifat append-only; koreksi melalui reversal atau adjustment.
- Hindari saldo mutable sebagai satu-satunya sumber kebenaran.

## 7. Identitas Aplikasi
- applicationId tetap `com.sumberbarokah.zamira`.
- namespace tetap `com.nizamkhadijah.laundrymanagement`.
- Jangan mengubah keduanya dalam refactor, build config, atau migrasi.

## 8. Batas Performa
Target perangkat utama memiliki RAM 4 GB. Gunakan pagination, query terindeks, pemrosesan file bertahap, dan hindari pekerjaan berat di main thread. Uji cold start, navigasi, daftar besar, backup, dan pemulihan pada perangkat fisik.

## 9. Rujukan
`SYSTEM_ARCHITECTURE.md`, `API_SYNC_CONTRACT.md`, `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`, dan dokumen spesifikasi Domain A–H.
