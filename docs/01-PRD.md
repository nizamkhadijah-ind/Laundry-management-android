# 01 — Product Requirements Document (PRD)

**Produk:** ZAMIRA WASH — Laundry Management Android  
**Status:** Baseline produk kanonis; keputusan bisnis yang belum disepakati ditandai OPEN.  
**Platform MVP:** Android, offline-first.  
**Application ID:** `com.sumberbarokah.zamira`  
**Namespace:** `com.nizamkhadijah.laundrymanagement`  
**Larangan:** Jangan mengubah applicationId atau namespace tanpa keputusan eksplisit pemilik proyek.

## 1. Ringkasan Produk
ZAMIRA WASH adalah aplikasi operasional dan manajemen laundry untuk membantu pemilik dan staf mengelola pelanggan, layanan, order, produksi, pembayaran, keuangan dasar, stok, laporan, dan backup. Produk dirancang offline-first untuk satu lokasi usaha dan satu perangkat utama pada MVP. Sistem harus tetap dapat dikembangkan ke multi-perangkat, multi-cabang, serta kanal web/desktop tanpa mengunci data pada satu platform.

## 2. Masalah yang Diselesaikan
- Pencatatan order, status pengerjaan, dan pembayaran yang tersebar atau manual.
- Sulit melacak order yang sedang diproduksi, kendala QC, dan serah-terima.
- Riwayat pelanggan, piutang, pembayaran parsial, dan arus kas tidak terpusat.
- Risiko kehilangan data dan kesulitan memindahkan data saat perangkat diganti.

## 3. Pengguna dan Peran
- **Owner:** akses penuh, konfigurasi, persetujuan tindakan sensitif, laporan, backup/restore.
- **Cashier:** pekerjaan kasir sesuai izin yang diberikan.
- **Production:** melihat dan memperbarui pekerjaan produksi sesuai izin.
- Owner boleh menjalankan usaha sendiri tanpa akun staf. Izin ditetapkan per pengguna; tindakan sensitif default-deny. Owner dapat mereset PIN staf. Pemulihan akun Owner melalui WhatsApp terdaftar hanya salah satu faktor, bukan satu-satunya kontrol keamanan.

## 4. Sasaran MVP
1. Fondasi Android stabil dan database lokal konsisten.
2. Identitas, role, izin, pelanggan, CRM dasar, dan katalog layanan.
3. Pembuatan serta pengelolaan order laundry.
4. Produksi, tahapan SOP, QC opsional, insiden, dan serah-terima.
5. Keuangan MVP M5-A sampai M5-D: pembayaran, settlement, piutang/deposit/kredit/refund, akun keuangan, pengeluaran, transfer, penyesuaian, modal/pinjaman Owner, dan petty cash.
6. Backup/restore terenkripsi, pengingat, dan laporan dasar.
7. Nota/struk digital, PDF, berbagi WhatsApp, dan cetak Bluetooth yang kompatibel.

## 5. Batas MVP
- Satu lokasi usaha dan satu perangkat utama.
- Tidak ada aplikasi pelanggan.
- Tidak ada multi-cabang atau sinkronisasi multi-perangkat sebagai prasyarat transaksi lokal.
- Tidak ada shift/absensi.
- Tidak ada hutang supplier pada MVP; pembayaran supplier yang memerlukan Domain D20 ditunda ke F6.
- QR pelanggan, fitur lanjutan CRM, dan otomasi kompleks bukan prasyarat MVP.
- OCR, AI generatif, dan fitur yang tidak terkait alur operasional inti tidak termasuk.

## 6. Model Bisnis, Pendaftaran Tenant, dan Lisensi (DEC-167)

Zamira Wash memiliki dua model komersial yang tidak boleh dicampur:

- **Laundry umum — subscription:** tenant menggunakan paket berlangganan. Setelah masa demo berakhir, entitlement operasional memerlukan langganan aktif.
- **Laundry parfum — partner credit:** satu order baru yang berhasil disimpan mengonsumsi satu kredit mitra sesuai lot yang eligible dan aturan FEFO. Kredit ini bukan uang, deposit pelanggan, customer credit Domain D, atau saldo pembayaran.
- **Demo:** kedua jenis tenant memperoleh masa demo 14 hari dengan akses fitur Premium. Demo dimulai setelah aktivasi lisensi demo yang sah.
- **Grace period:** masa tenggang 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Model laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible, sedangkan data dan backup tetap tersedia. Selama pembatasan, data historis, backup, dan export tidak boleh dihapus atau dikunci.
- **Parameter yang masih OPEN:** harga/nama paket, durasi dan harga langganan berbayar, rasio/top-up kredit, serta unit economics. Implementasi tidak boleh mengarang nilai tersebut.

### 6.1 Pendaftaran dan aktivasi tenant

1. Pemilik mendaftarkan usaha langsung di Zamira Wash dengan mengisi identitas pemilik dan usaha.
2. Saat membuat record usaha lokal, Zamira menghasilkan UUID tenant_id yang stabil; nilai ini disimpan sebagai businesses.id dan tidak berubah selama identitas tenant tersebut masih berlaku.
3. Aplikasi membuat QR Request yang memuat sekurang-kurangnya product_id, tenant_id (nilai businesses.id yang sama), device_id, request_id unik, challenge acak, versi protokol, dan waktu kedaluwarsa.
4. Platform Administrator App mempertahankan tenant_id dari QR Request dan membuat centralBusinessId internal untuk record registry pusat. Setelah QR Response sah diterima, Zamira menyimpan centralBusinessId ke businesses.central_business_id; businesses.id tidak ditimpa.
5. Pemilik menunjukkan QR Request kepada administrator untuk dipindai melalui Platform Administrator App.
6. Platform Administrator App memvalidasi product, tenant, device, expiry, challenge, dan replay; administrator menyetujui/mendaftarkan tenant serta memilih model komersial dan entitlement.
7. Platform Administrator App menerbitkan QR Response/lisensi bertanda tangan ECDSA P-256/SHA-256. Untuk integrasi Laundry, response harus mengembalikan tenant_id produk tanpa perubahan dan membawa central_business_id sebagai claim bertanda tangan. Private key hanya berada di Android Keystore aplikasi administrator.
8. Pemilik memindai QR Response di Zamira Wash. Aplikasi memverifikasi signature, key ID, product/tenant/device binding, request/challenge, entitlement, dan masa berlaku menggunakan public key tepercaya.
9. Tenant baru aktif setelah seluruh pemeriksaan berhasil. QR Request yang belum memperoleh respons sah tetap berstatus pending dan tidak boleh memperoleh entitlement berbayar secara lokal.

**Kontrak wire QR Request Laundry (M7-03):** envelope `SBQR-REQ|v1|<base64url-payload-tanpa-padding>`. Payload UTF-8 menggunakan ordered length-prefixed fields dengan format `<keyByteLength>:<key>=<valueByteLength>:<value>\n` (panjang dalam byte UTF-8), mengikuti urutan POS yang telah diaudit: `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`. `request_id` UUID; challenge 32 byte SecureRandom yang dienkode Base64URL tanpa padding; TTL maksimal 600.000 ms. Request tidak ditandatangani dan wajib diperlakukan sebagai input tidak tepercaya. QR Response wajib ditandatangani ECDSA P-256/SHA-256 dan diverifikasi sebelum perubahan status/central_business_id.

QR adalah transportasi permintaan/respons, bukan bukti persetujuan dengan sendirinya. Implementasi wajib idempotent, menolak replay/expired/cross-tenant/cross-device response, dan tidak menaruh private key pada aplikasi produk. Alur QR dirancang dapat berlangsung offline; pengelolaan persetujuan dan penerbitan lisensi tetap berada pada Platform Administrator App.

### 6.2 Pemisahan entitlement

- SUBSCRIPTION berlaku untuk laundry umum dan divalidasi berdasarkan masa paket/langganan.
- PARTNER_CREDIT berlaku untuk laundry parfum dan divalidasi berdasarkan lisensi/program mitra serta ketersediaan lot kredit.
- Kedua model dapat menggunakan demo 14 hari Premium, tetapi setelah demo aturan komersialnya berbeda.
- Status langganan tidak boleh dihitung dari saldo kredit; saldo kredit tidak boleh dihitung dari masa langganan.
- Pemakaian satu kredit per order hanya berlaku untuk model PARTNER_CREDIT. Model SUBSCRIPTION tidak mengurangi kredit mitra per order.

## 7. Cakupan Operasional
- Berat kilo dicatat presisi; input lokal memakai format Indonesia (contoh 2,5 kg).
- Harga katalog menjadi default, tetapi perubahan harga manual dimungkinkan dengan alasan dan audit.
- Nomor telepon pelanggan opsional. Nomor anggota tidak dibuat otomatis: pelanggan boleh tanpa nomor anggota, dan hanya Owner aktif yang boleh menetapkan atau mengganti nomor secara manual. Nomor anggota unik per business; perubahan wajib menyimpan audit aktor, waktu, nilai lama/baru, dan alasan (DEC-139).
- Pembayaran mendukung DP, parsial, cicilan, pelunasan, dan kombinasi metode dalam satu settlement.
- Metode non-tunai harus dikonfirmasi manual sebelum dianggap diterima.
- M4/initial MVP hanya menyediakan preset SOP Medium. Owner dapat mengaktifkan/menonaktifkan stage pre-handover yang tersedia untuk order baru; preset Simple dan Detailed tidak ditampilkan, tidak dapat dipilih, dan ditunda ke milestone workflow lanjutan (DEC-153). QC opsional: Lulus/Tidak Lulus dengan catatan masalah.
- Stok mendukung masuk, keluar, minimum, dan penyesuaian dengan alasan.
- CRM dasar; impor pelanggan XLSX/CSV; ekspor XLSX/CSV dan laporan PDF.

## 8. Laporan
Laporan MVP mencakup operasional, keuangan, dan pelanggan. Angka keuangan harus bersumber dari transaksi/ledger yang sah, bukan hasil edit saldo manual.

## 9. Lokalisasi dan UX
Bahasa Indonesia, Rupiah (IDR), format angka lokal, tampilan modern-profesional, responsif untuk tablet, dan tidak membebani perangkat Android RAM 4 GB.

## 10. Kriteria Keberhasilan Produk
- Alur order sampai serah-terima dapat diselesaikan tanpa koneksi internet.
- Pembayaran dan status order tetap konsisten setelah restart/force close.
- Tidak ada duplikasi transaksi akibat retry/double tap.
- Data historis, nota, dan audit tidak berubah karena perubahan konfigurasi baru.
- Backup dapat diverifikasi dan dipulihkan pada perangkat pengujian.
- Alur utama dapat digunakan pada perangkat fisik sasaran.

## 11. Dokumen Acuan Terperinci
Dokumen ini adalah ringkasan kebutuhan produk. Detail yang lebih presisi berada pada:
- `MVP_SCOPE_AND_ACCEPTANCE.md`, `PRODUCT_SPECIFICATION.md`, `BUSINESS_RULES.md`
- `SCREEN_INVENTORY_AND_WIREFLOW.md`, `UI_UX_SPECIFICATION.md`
- `IMPLEMENTATION_ROADMAP.md`, `DECISION_REGISTER.md`
- `MASTER_TABLE_INVENTORY.md`, `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_PHYSICAL_SPECIFICATION.md`
- `TEST_STRATEGY_ACCEPTANCE_MATRIX.md`, `VERIFICATION_MATRIX_AND_PLAN.md`

## 12. Status dan Batas Klaim
Kebutuhan bisnis yang tercantum sebagai keputusan eksplisit dianggap baseline. Spesifikasi teknis yang telah ditulis belum otomatis terbukti berjalan. Status runtime, migrasi, keamanan, performa, dan backup tetap **NOT VERIFIED** sampai pengujian menghasilkan bukti.
