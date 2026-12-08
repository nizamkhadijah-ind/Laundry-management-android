# UI/UX Design Baseline — Laundry Management Android

Status: WORKING DRAFT. Dokumen ini mencatat keputusan yang sudah diketahui dan usulan yang belum disetujui. Jangan menganggap seluruh isi sebagai desain final.

## Tujuan desain
Membangun UI Android yang modern dan profesional, terasa seperti produk komersial matang; mudah dipakai dalam pekerjaan laundry sehari-hari; tidak tampak seperti admin template generik; dan tetap efisien pada perangkat sasaran RAM 4 GB.

## Prinsip desain yang sudah pernah disepakati
- Gunakan pendekatan Material Design 3.
- Tampilan modern, profesional, sederhana, dan intuitif; bukan minimalis sampai fungsi penting hilang.
- Hindari formulir yang dipenuhi dropdown dan langkah yang tidak perlu.
- Gunakan hierarki visual, tipografi, warna, kartu, status, dialog, dan bottom sheet secara konsisten.
- Animasi ringan dan fungsional.
- Sediakan Light, Dark, dan System.
- Dukung ukuran layar, orientasi, font scaling, dan aksesibilitas.
- Rancang state loading, empty, error, offline, dan success.
- HP menggunakan bottom navigation; tablet menggunakan navigation rail/panel adaptif.
- Benchmark aplikasi sejenis dilakukan sebelum desain visual final; jangan menyalin aplikasi lain mentah-mentah.

## Navigasi utama
Lima menu utama yang sudah ditetapkan:
1. Beranda
2. Pesanan
3. Pelanggan
4. Keuangan
5. Lainnya

Lima menu adalah navigasi tingkat atas, bukan batas jumlah modul/halaman. Struktur halaman lengkap masih perlu dirinci dan divalidasi. Struktur navigasi tidak harus sama dengan struktur database atau package kode.

## Cakupan modul yang perlu terakomodasi dalam hierarki
Daftar ini merupakan inventaris kerja dari pembahasan produk, bukan berarti semua masuk MVP atau harus ditampilkan sebagai menu tingkat atas:
- Beranda/dashboard dan pengingat.
- Pesanan, pemeriksaan kondisi, produksi, pembagian tugas, QC, pengemasan, penyerahan/pengantaran, komplain.
- Pelanggan, profil, riwayat, CRM sederhana, preferensi, catatan penanganan, tindak lanjut, loyalitas, promosi, segmentasi, komunikasi.
- Keuangan, penerimaan pembayaran, pembayaran parsial, piutang, deposit, kredit, kas/rekening, pengeluaran, refund, koreksi, laporan.
- Layanan dan harga.
- Persediaan, pembelian, pemasok, penerimaan barang, aset, perawatan peralatan.
- Karyawan, hak akses, tugas/checklist.
- Dokumen usaha, backup/pemulihan, pengaturan perangkat/usaha, paket/lisensi, sinkronisasi dan administrasi akun.
- Program mitra parfum: kredit dan poin mitra harus tetap terpisah dari loyalitas pelanggan laundry.

## Beranda — isi yang sudah tercatat
Kartu/indikator operasional:
- Pesanan baru.
- Sedang diproses.
- Menunggu QC.
- Siap diambil.
- Belum diambil.
- Pembayaran tertunda: jumlah dan nominal.
- Penerimaan uang aktual hari ini.

Kelompok informasi tambahan yang pernah dibahas:
- Keuangan.
- Pelanggan dan loyalitas.
- Persediaan.
- Mesin/peralatan.
- Karyawan/tugas.
- Pengingat.
- Program mitra parfum.
- Kondisi sistem: offline/sinkronisasi/backup.

Aturan dashboard:
- Kartu yang dapat ditindaklanjuti membuka daftar/detail yang relevan dengan filter sesuai konteks.
- Hak akses menentukan data dan tindakan yang dapat dilihat/dilakukan.
- Data offline harus ditandai jelas.
- Jangan tampilkan angka contoh/fiktif sebagai data nyata; empty state harus jelas.
- Jangan mencampur penerimaan uang aktual dengan penggunaan deposit/kredit atau saldo kewajiban.
- Dashboard merangkum dan mengarahkan; bukan menggantikan modul operasional.

## Usulan desain Beranda — BELUM DISETUJUI
Usulan: ringkasan operasional dan akses cepat tetap terlihat di bagian atas; kelompok informasi tambahan dapat dibuka-tutup agar layar HP tidak terlalu padat. Informasi kritis seperti pesanan terlambat atau kegagalan backup tetap perlu terlihat meskipun kelompok lain ditutup.
Status: menunggu keputusan pengguna. Jangan tandai sebagai final.

## Urutan desain layar — usulan kerja
1. Beranda.
2. Daftar Pesanan.
3. Detail Pesanan.
4. Form Tambah Pesanan.
5. Pelanggan dan Detail Pelanggan.
6. Keuangan.
7. Modul Lainnya dan halaman turunannya.
Urutan dapat disesuaikan berdasarkan hasil benchmark dan alur kerja.

## Benchmark
Aplikasi yang pernah diidentifikasi sebagai kandidat referensi:
- Binatu — pelajari dashboard/navigasi operasional.
- Indry — pelajari alur kasir, pembayaran, pelanggan.
- Kasir Laundry Offline (NusaLabs) — pelajari pengalaman offline.
- Saku Laundry — referensi tambahan untuk pemantauan operasional.
Catatan: temuan sebelumnya berasal dari informasi/screenshot publik, bukan pengujian langsung menyeluruh. Nama-nama ini adalah referensi studi, bukan pilihan desain final atau endorsement.

## Yang belum diputuskan
- Identitas visual final: palet warna, warna brand, tipografi, bentuk kartu, radius, elevasi, ikonografi.
- Pola dashboard final: semua bagian tampil, accordion/collapsible, atau kombinasi personalisasi.
- Rincian hierarki halaman dan navigasi sekunder untuk seluruh modul.
- Komposisi final layar HP dan tablet.
- Desain final Daftar Pesanan, Detail Pesanan, dan Form Tambah Pesanan.
- Benchmark visual yang lebih lengkap dan terverifikasi.
- Prioritas tampilan berdasarkan role dan izin.

## Aturan perubahan keputusan
Setiap keputusan baru harus diberi status: PROPOSED, APPROVED, DEFERRED, atau REJECTED, tanggal, alasan, dan dampak pada dokumen terkait. Jangan mengubah status usulan menjadi keputusan tanpa persetujuan pengguna.
