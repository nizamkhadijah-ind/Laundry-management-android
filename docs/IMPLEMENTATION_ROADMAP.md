# Roadmap Implementasi

**Status:** roadmap kerja untuk membangun bertahap. Belum ada milestone yang dinyatakan selesai.  
**Prinsip:** satu milestone kecil, build dan uji perangkat fisik, audit hasil, baru lanjut.

## Gerbang umum setiap milestone

Milestone hanya dapat dinyatakan lulus jika:
1. Ruang lingkup dan kriteria penerimaan terpenuhi.
2. Diff GitHub tidak mengandung perubahan di luar tujuan tanpa alasan.
3. Build dan test yang relevan benar-benar dijalankan dan hasilnya tersedia.
4. Migration aman serta tidak menghilangkan data.
5. Alur utama diuji pada perangkat Android fisik.
6. Tidak ada bug blocker atau risiko keamanan kritis yang belum diselesaikan.

Laporan AI Studio bukan bukti tunggal. Verifikasi dilakukan dari kode, hasil CI, dan pengujian perangkat.

## M0 — Fondasi proyek Android

**Tujuan:** membuat aplikasi Android minimal yang dapat dibangun dan dijalankan.

Ruang lingkup:
- Konfigurasi Android Gradle project dan application ID yang disepakati saat pembuatan proyek.
- Kotlin, Jetpack Compose, Material 3.
- Tema Light/Dark/System.
- Navigasi dasar dan struktur package awal.
- Penanganan state loading, empty, dan error sederhana.
- Konfigurasi GitHub Actions untuk build debug.
- README petunjuk build dan instalasi.

Tidak termasuk:
- Database bisnis lengkap.
- Login server.
- Sinkronisasi.
- Fitur pesanan atau keuangan.

Kriteria penerimaan:
- Debug APK berhasil dibangun oleh CI.
- Aplikasi dapat dipasang dan dibuka pada perangkat fisik.
- Navigasi dasar tidak crash.
- Tema dan orientasi/responsivitas dasar berfungsi.
- Tidak ada rahasia atau signing key dalam repository.

Uji fisik:
- Install bersih.
- Buka/tutup aplikasi.
- Restart perangkat.
- Navigasi dasar.
- Rotasi/perubahan ukuran jika perangkat mendukung.

## M1 — Database lokal dan identitas

**Tujuan:** membangun fondasi data dan konteks usaha/pengguna.

Tabel dalam batas awal:
- businesses
- users
- user_permissions
- user_sessions
- registered_devices
- audit_logs
- onboarding_progress

Ruang lingkup:
- Room Entity, DAO, database, repository.
- Migration eksplisit.
- Identitas usaha dan akun pemilik.
- Pengguna/karyawan serta pemeriksaan izin di lapisan bisnis.
- Sesi lokal dengan kedaluwarsa/pencabutan.
- Registrasi perangkat lokal.
- Audit perubahan penting.
- Penyimpanan progres onboarding.

Kriteria penerimaan:
- Relasi dan isolasi business_id teruji.
- Tidak ada password/PIN/token mentah.
- Pengguna nonaktif atau tanpa izin tidak dapat menjalankan operasi terlindungi.
- Perubahan yang wajib diaudit dan audit-nya konsisten dalam transaksi.
- Onboarding bertahan setelah aplikasi ditutup/restart.
- Migration mempertahankan data.
- Tidak ada destructive migration.

Uji fisik:
- Buat usaha dan akun pemilik.
- Buat akun staf dan uji perbedaan izin.
- Tutup paksa dan buka kembali.
- Restart perangkat.
- Lanjutkan onboarding.
- Upgrade aplikasi tanpa kehilangan data.

## M2 — Pelanggan, CRM dasar, dan katalog layanan

Ruang lingkup:
- Profil pelanggan dan nomor member otomatis.
- Nama/nomor telepon tidak diperlakukan sebagai unique key.
- Catatan, preferensi, tindak lanjut, dan persetujuan komunikasi.
- Kategori layanan, layanan, varian, biaya tambahan.
- Arsip/nonaktif untuk master yang sudah dipakai transaksi.
- Pencarian dan pagination.

Kriteria penerimaan:
- Pelanggan tanpa nomor telepon dapat dibuat.
- Duplikasi nama/telepon tidak menyebabkan penggabungan otomatis.
- Perubahan katalog tidak mengubah histori transaksi.
- Data CRM terhubung ke profil pelanggan yang sama.
- Pencarian dan daftar tetap responsif pada dataset uji.

Uji fisik:
- Tambah/edit/arsip pelanggan.
- Pelanggan tanpa nomor telepon.
- Nama dan nomor telepon duplikat.
- Tambah/edit/nonaktifkan layanan.
- Tutup paksa dan restart.

## M3 — Pesanan dan aturan transaksi

Ruang lingkup:
- Buat pesanan dengan beberapa baris layanan.
- Kiloan dan satuan.
- Berat aktual presisi; berat tagih terpisah bila ada pembulatan kebijakan.
- Harga/kuantitas/biaya/discount dan snapshot.
- Nomor pesanan yang unik dan tidak digunakan ulang.
- Revisi pesanan dengan alasan dan histori.
- Idempotensi untuk mencegah pesanan ganda.

Kriteria penerimaan:
- Perhitungan nominal deterministik dan tidak memakai floating point.
- Harga lama tidak berubah setelah master diubah.
- Simpan ulang/retry tidak menggandakan pesanan.
- Koreksi menyimpan before/after, aktor, waktu, dan alasan.
- Tidak ada nilai transaksi negatif yang tidak sah.

Uji fisik:
- Pesanan kiloan desimal dan satuan.
- Multi-item.
- Harga override dan diskon sesuai izin.
- Gangguan aplikasi saat penyimpanan.
- Tekan simpan berulang dan pastikan tidak ada duplikasi.

## M4 — Produksi, QC, insiden, dan serah terima

Ruang lingkup:
- Workflow dan snapshot tahapan.
- Event perubahan tahap dan penanggung jawab.
- QC lulus/gagal dan temuan.
- Insiden dan lampiran opsional.
- Penyimpanan barang siap ambil.
- Serah terima penuh; pengambilan sebagian jika kebijakan diaktifkan.
- Riwayat item yang sudah diserahkan.

Kriteria penerimaan:
- Perubahan tahap terlacak.
- Workflow lama tidak berubah karena pengaturan baru.
- QC gagal dapat mengembalikan pekerjaan ke tahap yang sesuai.
- Pengambilan sebagian tidak melebihi kuantitas.
- Pesanan dianggap selesai diserahkan hanya saat seluruh item terpenuhi.
- Insiden tidak otomatis mengubah keuangan.

Uji fisik:
- Alur proses normal.
- QC gagal dan pengerjaan ulang.
- Insiden dengan foto.
- Pengambilan sebagian dan pelunasan/serah terima penuh.
- Restart di tengah proses.

## M5 — Pembayaran dasar dan nota

Ruang lingkup:
- Metode pembayaran yang dapat dikonfigurasi.
- Pembayaran awal/DP dan pelunasan.
- Beberapa pembayaran dan metode untuk satu pesanan.
- Konfirmasi pembayaran manual.
- Status belum bayar/sebagian/lunas.
- Histori pembayaran dan nota.
- Izin khusus untuk serah terima ketika belum lunas.

Kriteria penerimaan:
- Pembayaran aktual tidak tercampur dengan deposit/kredit pelanggan.
- Penerimaan tunai mencatat uang diterima dan kembalian.
- Transfer/QRIS manual baru dianggap diterima setelah diverifikasi.
- Alokasi pembayaran tidak melebihi jumlah bersih diterima.
- Tidak ada duplikasi penerimaan saat retry.
- Nota historis mempertahankan snapshot template.

Uji fisik:
- Tunai dengan kembalian.
- Transfer/QRIS manual.
- DP dan beberapa pelunasan.
- Gabungan metode pembayaran.
- Pembayaran gagal/terputus dan retry.
- Bagikan/simpan/cetak nota sesuai perangkat yang tersedia.

## M6 — Backup, pengingat, dan laporan dasar

Ruang lingkup:
- Backup manual dan otomatis lokal.
- Backup menyertakan DB, metadata, file lampiran, dan manifest.
- Validasi integritas dan versi.
- Restore staging dan pemulihan aman.
- Pengingat operasional dan komunikasi WhatsApp manual.
- Dashboard/laporan operasional dasar.

Kriteria penerimaan:
- Backup gagal tidak menimpa backup valid.
- File lampiran dan metadata cocok.
- Restore gagal tidak merusak database aktif.
- Restore mempertahankan ID dan histori.
- Pengingat tidak terus berjalan setelah kondisi selesai.
- Membuka WhatsApp tidak dianggap pesan terkirim.
- Laporan membedakan nilai transaksi dari kas yang benar-benar diterima.

Uji fisik:
- Backup dan restore pada perangkat yang sama.
- Simulasi ruang penyimpanan rendah.
- Uji file lampiran hilang/tidak dapat diakses.
- Uji restore setelah reinstall/perangkat pengganti sesuai skema kunci pemulihan.
- Uji pengingat saat offline.
- Periksa performa dan penggunaan memori.

## Tahap lanjutan — setelah M0–M6 stabil

Tidak termasuk target awal:
- Membership dan loyalitas pelanggan lengkap.
- Program mitra parfum, kredit transaksi, poin, dan reward.
- Inventaris/pembelian/aset lengkap.
- Deposit dan kredit pelanggan serta alokasi lintas pesanan.
- Registrasi pusat, paket, langganan, trial, lisensi, dan admin pusat.
- Sinkronisasi server dan multi-perangkat.
- Promosi lanjutan dan analitik pelanggan.
- Platform desktop.

Fitur tahap lanjutan hanya dimulai setelah kebutuhan, aturan ekonomi, kontrak data/API, dan dependensinya siap.

## Status milestone

| Milestone | Status |
|---|---|
| M0 | Belum dimulai |
| M1 | Belum dimulai |
| M2 | Belum dimulai |
| M3 | Belum dimulai |
| M4 | Belum dimulai |
| M5 | Belum dimulai |
| M6 | Belum dimulai |

Status hanya boleh diperbarui berdasarkan commit, hasil CI, dan bukti uji perangkat yang benar-benar tersedia.
