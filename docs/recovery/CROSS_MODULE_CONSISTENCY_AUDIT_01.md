# Audit Konsistensi Lintas Modul — Putaran 01

Tanggal: 2026-12-08
Status: AUDIT AWAL; bukan persetujuan desain fisik/DDL.
Sumber utama:
- docs/recovery/PRODUCT_SCOPE_MVP_SPEC_V1.md
- docs/recovery/PROJECT_MASTER_CONTEXT.md
- docs/recovery/DATABASE_DECISION_REGISTER.md
- kutipan chat pengguna yang diarsipkan pada 2026-12-08.

## 1. Aturan audit

1. Status cakupan produk (MVP Inti / MVP Lanjutan / MVP tahap ekosistem / Roadmap) tidak boleh berubah hanya karena urutan atau kompleksitas implementasi.
2. Aturan bisnis yang sudah disepakati dipertahankan; ketidakjelasan struktur teknis dicatat sebagai OPEN.
3. Tidak menetapkan nama tabel, kolom, atau DDL dalam putaran ini.
4. Sumber yang berbeda dicatat sebagai CONFLICT sampai ada keputusan eksplisit.
5. Local-first dan server authority harus dipisahkan: data operasional lokal tidak otomatis menjadi data yang dapat ditimpa server.

## 2. Batas sistem dan sinkronisasi

### Temuan
Spesifikasi MVP v1.0 menyatakan:
- Operasional utama offline-first.
- Sinkronisasi server untuk ekosistem parfum dan layanan pusat berada dalam MVP tahap ekosistem.
- Sinkronisasi cloud dan Google Drive berada di Roadmap.
- Multi-perangkat bersamaan berada di Roadmap.
- Panel administrator web pusat berada dalam MVP tahap ekosistem.
- Platform web operasional laundry berada di Roadmap.

### Audit
Pernyataan tersebut dapat konsisten bila batasnya didefinisikan sebagai berikut:
- Operasional laundry (pelanggan, pesanan, produksi, QC, penyerahan, penerimaan uang lokal) tetap berjalan dari database lokal.
- Server pusat hanya menjadi authority untuk lisensi/entitlement, program mitra, kredit/poin mitra, dan approval yang memang memerlukan pusat.
- Aplikasi menyimpan antrean operasi pusat yang belum terkirim/diakui; status pending tidak boleh ditampilkan sebagai approval sukses.
- Sinkronisasi server pusat bukan replikasi seluruh database operasional dan bukan dukungan multi-perangkat.
- Panel web pusat hanya mengelola administrasi ekosistem. Tidak termasuk dashboard/kasir/produksi laundry melalui web.

### Status
- Server synchronization untuk layanan pusat: APPROVED IN SCOPE berdasarkan klasifikasi MVP v1.0.
- Cloud sync seluruh data operasional / Google Drive: DEFERRED ke Roadmap berdasarkan sumber yang sama.
- Multi-device simultaneous: DEFERRED ke Roadmap.
- Web admin pusat: APPROVED IN SCOPE secara konsep; detail batas akses dan modul OPEN.
- Web operasional laundry: DEFERRED ke Roadmap.
- Detail protokol, payload, retry, konflik, dan retensi outbox: OPEN; kontrak transactional outbox sebelumnya tetap menjadi kebutuhan teknis, bukan izin memperluas cakupan sinkronisasi.

## 3. Pembayaran dasar dan keuangan lanjutan

### Temuan
Pembayaran dasar, DP, dan pelunasan berada pada MVP Inti. Pembayaran lengkap, alokasi lintas pesanan, piutang, deposit, saldo titipan, banyak akun, transfer antar-akun, dan tutup kas berada pada MVP Lanjutan.

### Audit
Ini dapat konsisten bila MVP Inti mendukung penerimaan uang untuk tagihan pesanan yang sedang dibuat/dilayani, termasuk DP dan pelunasan bertahap yang diperlukan. Pencatatan penerimaan harus tetap membedakan:
- nilai tagihan;
- uang aktual yang diterima;
- sisa tagihan;
- metode pembayaran;
- akun penerima bila sudah digunakan;
- alokasi penerimaan ke tagihan.

Tidak boleh membuat saldo deposit/kredit fiktif hanya untuk menyederhanakan pembayaran dasar. Pembayaran dasar tetap menggunakan ledger dan transaksi atomik. Fitur keuangan lanjutan memperluas kasus penggunaan, bukan mengubah makna payment.

### Status
- Pembayaran aktual dan DP/pelunasan pesanan: APPROVED MVP Inti.
- Alokasi lintas pesanan, deposit, kredit, transfer saldo, multi-account: APPROVED MVP Lanjutan.
- Struktur settlement campuran serta identity operasi bersama: OPEN, mengikuti audit Domain D dan SCH-02.
- Tidak ada keputusan tabel baru pada putaran ini.

## 4. Perubahan nilai pesanan setelah DP

### Risiko
Jika harga, berat tagihan, diskon, atau biaya tambahan berubah setelah DP, sistem dapat salah menghitung sisa tagihan, mengubah sejarah transaksi, atau mengembalikan uang lebih besar daripada penerimaan aktual.

### Aturan konsistensi yang sudah didukung sumber
- Snapshot harga dan aturan pada saat transaksi.
- Perubahan/koreksi historis menambah catatan; tidak menghapus riwayat.
- Refund kas tidak melebihi uang aktual yang diterima.
- DP/pembayaran aktual tetap tercatat sebagai penerimaan, tidak diubah menjadi deposit hanya karena nilai tagihan berubah.

### Belum diputuskan
- Apakah perubahan nilai order setelah pembayaran diizinkan untuk semua status atau hanya status tertentu.
- Model revisi tagihan (revision/version) dan siapa yang berwenang menyetujui.
- Jika nilai turun: urutan pilihan pengembalian tunai, saldo deposit, atau pengurangan sisa tagihan.
- Jika nilai naik: apakah tambahan tagihan harus disetujui pelanggan sebelum produksi/penyerahan.
- Dampak koreksi terhadap pajak/biaya lain bila kelak relevan.

## 5. Pembatalan setelah produksi dimulai

### Risiko
Pembatalan dapat menghapus jejak pekerjaan, menyebabkan stok/bahan yang telah dipakai tidak tercatat, atau menghasilkan refund yang tidak sesuai.

### Aturan konsistensi yang sudah didukung sumber
- Riwayat transaksi dan audit tidak dihapus.
- Insiden/temuan dan tahapan produksi memiliki jejak.
- Refund dibatasi penerimaan aktual.
- Stok harus bergerak melalui ledger; pemakaian dan beban bukan hal yang sama.
- Koreksi menggunakan catatan/reversal, bukan penghapusan sejarah.

### Belum diputuskan
- Matriks biaya pembatalan berdasarkan tahap produksi.
- Apakah biaya proses dapat ditahan dari refund dan siapa yang menyetujui.
- Prosedur pembatalan item tertentu pada order multi-item.
- Pemulihan bahan yang belum digunakan dan pencatatan bahan terpakai.
- State machine pembatalan dan larangan transisi setelah serah terima.

## 6. Penyerahan sebagian, pembayaran, dan poin

### Aturan yang sudah tercatat
- Penyerahan parsial dimungkinkan sesuai konfigurasi.
- Order berstatus selesai setelah semua item diserahterimakan.
- Default penyerahan mensyaratkan lunas; pengecualian memerlukan pengguna berwenang.
- Poin pelanggan diberikan setelah seluruh order diserahterimakan, satu kali per order.

### Risiko
Menghitung poin atau menutup order saat baru sebagian item diserahkan; menganggap nilai pembayaran sama dengan jumlah item yang telah diserahkan.

### Belum diputuskan
- Apakah pelunasan harus berdasarkan seluruh order atau dapat dialokasikan per item.
- Bagaimana status item dan status order digabungkan pada beberapa kali serah terima.
- Apakah pengecualian serah-terima belum lunas berlaku per order atau per serah-terima.
- Bagaimana menangani item hilang/rusak/kompensasi sebelum serah terima penuh.
- Perhitungan poin tetap setelah seluruh order diserahterimakan; pembatalan/reversal poin perlu idempotent.

## 7. Persediaan, pembelian, pengeluaran, dan supplier

### Aturan yang sudah tercatat
- Inventory movement ledger adalah sumber kebenaran kuantitas.
- Dokumen pembelian tidak menambah stok; penerimaan yang disetujui menambah stok.
- Penerimaan parsial, barang rusak, adjustment, dan reversal perlu ditangani.
- Supplier cash out dan alokasi pembelian tidak boleh menghasilkan mutasi akun ganda.
- Pemakaian stok dan pengakuan beban adalah dua konsep berbeda.

### Konflik ruang lingkup
Spesifikasi MVP v1.0 memasukkan inventory/stok opname/penggunaan bahan ke MVP Lanjutan, tetapi sistem pemasok dan utang pembelian ditempatkan di Roadmap. Catatan lama juga menyebut alur dokumen pembelian dan penerimaan barang.

### Audit
Inventory dapat tetap menjadi MVP tanpa membangun sistem supplier/payables lengkap. Namun, sumber barang masuk harus ditentukan: misalnya penerimaan manual/penyesuaian yang memiliki referensi dan bukti, tanpa mengasumsikan modul utang supplier tersedia.

### Belum diputuskan
- Apakah MVP inventory mencakup purchase order sederhana atau hanya penerimaan stok manual.
- Field minimum untuk sumber barang, harga perolehan, dan bukti.
- Apakah penerimaan tanpa supplier master diperbolehkan.
- Kebijakan valuation FIFO vs weighted average.
- Pemisahan expense recognition dari cash disbursement dan inventory receipt.
- Rekonsiliasi konflik ini terhadap desain pembelian terdahulu sebelum mengubah inventory.

## 8. Kredit transaksi dan poin mitra parfum

### Aturan yang sudah tercatat
- Kredit transaksi mitra dan poin mitra adalah ledger berbeda.
- Kredit dibuat dari transaksi pembelian parfum yang memenuhi syarat; expiry per lot 12 bulan; konsumsi FEFO.
- Poin mitra memiliki aturan dan authority tersendiri.
- Server pusat menjadi authority kredit/poin mitra dan approval terkait.
- Operasi offline yang menunggu approval tidak boleh dianggap sukses.
- Reversal harus mengacu transaksi asal dan idempotent.

### Belum diputuskan
- Perilaku ketika perangkat offline dan kredit lokal yang terlihat berbeda dari authority server.
- Apakah order lokal boleh dibuat ketika verifikasi konsumsi kredit pending, dan kapan order dianggap sah/terkonfirmasi.
- Urutan reservasi, konsumsi, expiry, reversal, dan retry untuk mencegah double spend.
- Batas dan anti-double-counting untuk exchange kredit menjadi parfum/poin.
- Kebijakan transaksi yang melewati masa tenggang saat perangkat lama offline.

## 9. Backup dan pemulihan lintas perangkat

### Aturan yang sudah tercatat
- Backup mencakup database dan file/attachment terkait, manifest, checksum/hash, versi skema/aplikasi, serta informasi pemulihan.
- Backup terenkripsi; recovery password khusus.
- Perangkat baru memiliki Android Keystore key baru; jangan mengasumsikan key perangkat lama dapat dipindahkan.
- Restore perlu preflight, staging, validasi, dan atomic swap.
- Kehilangan recovery password berarti backup tidak dapat dipulihkan menurut keputusan sebelumnya.

### Batas ruang lingkup
Backup otomatis/manual dan restore tetap MVP Lanjutan. Menyimpan backup ke Google Drive atau sinkronisasi cloud tetap Roadmap menurut spesifikasi MVP v1.0. Tujuan penyimpanan backup MVP (mis. file lokal/ekspor pengguna) perlu dikonfirmasi pada desain backup.

### Belum diputuskan
- Tujuan/lokasi backup MVP dan alur pemindahan file antarperangkat.
- Format recovery envelope dan KDF/parameter.
- Strategi migrasi backup dari versi skema lama.
- Retensi dan kebijakan penghapusan.
- Verifikasi attachment lengkap dan penanganan file hilang/korup.

## 10. Hak akses dan tindakan sensitif

### Aturan yang sudah tercatat
- Hak akses individual.
- Validasi otorisasi berada pada business logic, bukan hanya menyembunyikan tombol UI.
- Audit trail untuk tindakan sensitif.
- Tindakan owner-only atau approval pusat harus diperiksa di lapisan domain/service.

### Belum diputuskan
- Matriks role/permission final per aksi dan objek.
- Apakah pemilik dapat override semua pembatasan; pengecualian hukum/keamanan tidak boleh diasumsikan.
- Re-authentication/PIN untuk refund, write-off, koreksi, transfer deposit, restore, dan perubahan hak akses.
- Kebijakan sesi, lockout, rotasi PIN, dan audit percobaan gagal.

## 11. Snapshot konfigurasi dan dokumen historis

### Aturan yang sudah tercatat
- Harga dan aturan transaksi disnapshot.
- Workflow pesanan lama tidak berubah ketika konfigurasi workflow diperbarui.
- Receipt historis menyimpan snapshot dokumen.
- Template nota yang berubah tidak boleh mengubah nota transaksi lama.
- Snapshot harus berversi dan tervalidasi.

### Belum diputuskan
- Daftar lengkap konfigurasi yang harus disnapshot: tarif, formula, diskon, biaya tambahan, workflow, template nota, identitas/logo, pajak bila ada, dan aturan poin.
- Bentuk immutable snapshot dan schema version.
- Kebijakan render ulang nota historis bila font/logo/aset tidak lagi tersedia.
- Apakah nota lama ditampilkan dari snapshot final atau dapat diekspor ulang dari snapshot tersebut.

## 12. Dependency chain tingkat domain (bukan urutan DDL final)

1. Business identity + tenant boundary → user/session/permission → audit.
2. Customer + service catalog + tariff/config snapshots → order + order lines.
3. Order calculation/revision → payment receipt + allocation → outstanding balance.
4. Order items + workflow/task → production events + incidents → QC.
5. QC passed + handover records → order completion → customer points eligibility.
6. Inventory item/unit + movement ledger → receipt/adjustment/usage → expense/cost reporting.
7. Deposit/credit ledgers + settlement operation → mixed settlement/refund/reversal.
8. Partner purchase/credit lots + central authority → FEFO consumption/expiry/reversal.
9. Document template snapshot + order/payment/handover data → receipt/PDF/WhatsApp/print.
10. Backup manifest + database + attachment lifecycle → preflight/restore/migration.
11. Outbox/operation IDs + central API + idempotent server commands → sync status/approval.

## 13. Prioritas penutupan audit

P0 — perlu selesai sebelum physical schema/DDL domain terkait:
- Settlement Domain D: cash vs deposit vs credit; operation identity, atomicity, concurrency, reversal.
- Order revision after DP and cancellation after production.
- Partial handover state model and point eligibility.
- Inventory receiving boundary without supplier/payables module; supplier payment uniqueness.
- Central credit offline/pending semantics.
- Tenant isolation and permission enforcement.

P1 — perlu selesai sebelum implementasi fitur terkait:
- Backup target/storage and cross-device restore.
- Snapshot registry and historical receipt rendering.
- Role/permission matrix and sensitive-action re-authentication.
- Inventory valuation and unit conversion.
- Sync protocol, conflict handling, and server authority.

P2 — dapat ditetapkan pada detail implementasi setelah kontrak domain stabil:
- Dashboard indicators and drill-down.
- Notification delivery details.
- PDF/WhatsApp/print retry and attachment lifecycle.

## 14. Keputusan yang tidak dibuat oleh audit ini
Audit ini tidak menyetujui settlement_id, tabel alokasi baru, model revision table, cancellation fee formula, per-item payment, inventory purchase-order scope, backup cloud, atau perubahan jumlah 171 tabel. Semua tetap OPEN sampai dibahas dan disetujui secara eksplisit.
