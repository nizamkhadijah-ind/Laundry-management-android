# Product Specification — Laundry Management Android

**Status:** baseline produk hasil pembahasan 5–8 Desember 2026.  
**Kedudukan:** spesifikasi induk kebutuhan produk. Dokumen ini bukan perintah membangun seluruh fitur sekaligus. Implementasi mengikuti roadmap dan klasifikasi MVP.

## 1. Visi dan model produk

Aplikasi membantu usaha laundry mengelola pelanggan, pesanan, produksi, QC, serah-terima, keuangan, loyalitas, dan operasional secara offline-first.

Pemilik usaha juga menjalankan bisnis penjualan parfum laundry dan chemical kebersihan (antara lain sabun cuci piring dan pembersih lantai). Model mitra parfum dapat memberi akses aplikasi melalui program pembelian/kredit. Aplikasi juga dapat dijual sebagai software berlangganan kepada laundry umum.

Dua kelompok pelanggan bisnis:
1. **Subscriber umum:** membayar langganan software. Dapat memperoleh apresiasi penggunaan aplikasi, tetapi tidak otomatis memperoleh reward khusus mitra parfum.
2. **Mitra parfum:** mengikuti program pembelian dan kredit parfum. Kredit pemakaian aplikasi, poin, dan reward mitra dipisahkan dari lisensi/berlangganan.

Rencana kemungkinan aplikasi untuk kafe/restoran adalah visi jangka panjang, bukan ruang lingkup pembangunan sekarang.

## 2. Prinsip produk

- Offline-first untuk operasional utama; sinkronisasi pusat dilakukan ketika koneksi tersedia.
- Data transaksi dan histori harus dapat ditelusuri.
- Tidak menghapus histori transaksi ketika paket/langganan berakhir.
- Hak akses, paket, dan status mitra tidak boleh menghilangkan kemampuan backup/export data.
- Nilai ekonomi (uang, kredit, poin, stok) harus dicatat sebagai transaksi/ledger, bukan edit saldo.
- Perubahan master berlaku untuk transaksi baru; transaksi lama mempertahankan snapshot.
- Tidak ada auto-merge pelanggan.
- MVP dibangun bertahap, diuji pada perangkat Android fisik sebelum milestone berikutnya.
- Target perangkat awal RAM 4 GB; hindari proses berat dan pemuatan data sekaligus.

## 3. Pengguna dan peran

- Pemilik usaha: konfigurasi, persetujuan, keuangan, pengelolaan staf, dan kontrol operasional.
- Staf: akses sesuai izin yang diberikan pemilik.
- Admin pusat: mengelola registrasi, paket, lisensi, program mitra, persetujuan, pengumuman, dan audit melalui panel pusat terpisah.
- Pelanggan laundry: pihak yang memiliki pesanan dan dapat ikut membership/loyalty secara opsional.
- Mitra parfum: laundry yang ikut program pembelian dan reward parfum.

Satu identitas usaha memiliki satu lisensi utama; staf adalah anggota business. Satu perangkat utama per laundry adalah asumsi MVP awal.

## 4. Navigasi dan pengalaman pengguna

Navigasi utama lima menu:
1. Beranda
2. Pesanan
3. Pelanggan
4. Keuangan
5. Lainnya

Responsif:
- HP: bottom navigation.
- Tablet: navigation rail/panel.
- Quick Add Order dapat dijangkau dari konteks utama.
- Pencarian cepat.
- Menu dan aksi disesuaikan dengan peran serta paket.
- Material 3, ukuran target sentuh memadai, dukungan pembesaran font dan orientasi perangkat.
- Tema Light, Dark, System.
- Seluruh UI berbahasa Indonesia; mata uang IDR; waktu penyimpanan UTC dan tampilan mengikuti zona waktu usaha (default Asia/Jakarta).

Setiap layar wajib memiliki state loading, empty, error, offline, dan success yang relevan; tidak boleh ada halaman placeholder kosong tanpa penjelasan.

## 5. Dashboard

Kartu ringkasan:
- Pesanan baru.
- Sedang diproses.
- Menunggu QC.
- Siap diambil.
- Belum diambil.
- Pembayaran tertunda: jumlah dan nominal.
- Penerimaan uang aktual hari ini.

Kartu membuka daftar yang sudah difilter. Tampilan disesuaikan dengan hak pemilik/staf. Grafik laporan meliputi jumlah pesanan harian/bulanan, pembayaran aktual diterima, layanan teratas, dan tren pelanggan.

## 6. Pelanggan dan CRM

- Nomor member opsional dan ditetapkan manual hanya oleh Owner aktif; tidak ada generator otomatis. Staf dapat membuat pelanggan tanpa nomor dan hanya melihat nomor yang telah ditetapkan. Penetapan/perubahan harus unik per business dan diaudit (DEC-139).
- QR Code dan kartu/member digital ditunda ke roadmap.
- Nama dan nomor telepon bukan identitas unik; telepon boleh kosong.
- Pelanggan nonmember tetap dapat bertransaksi.
- CRM sederhana MVP terintegrasi pada profil pelanggan: preferensi, catatan hubungan/penanganan khusus, dan pengingat tindak lanjut.
- CRM tidak membuat duplikasi profil, riwayat pesanan, loyalitas, keluhan, promosi, segmentasi, atau analitik.
- Preferensi pelanggan tidak diterapkan otomatis ke pesanan tanpa konfirmasi staf.
- Penggabungan pelanggan duplikat hanya setelah konfirmasi pemilik; semua relasi histori harus dipertahankan.
- Pelanggan yang memiliki transaksi diarsipkan, bukan dihapus.

## 7. Katalog layanan dan harga

- Layanan awal: kiloan dan satuan.
- Satu pesanan dapat memiliki beberapa baris layanan.
- Katalog memiliki kategori, nama, unit, harga, estimasi selesai, instruksi, dan status aktif.
- Varian layanan dapat mencakup Regular, Express, Same Day dengan tarif, estimasi, minimum berat/biaya, aturan pembulatan, dan cutoff opsional.
- Biaya tambahan dapat berupa nominal tetap, per unit, atau persentase, dengan kondisi opsional.
- Berat aktual disimpan terpisah dari berat tagihan. Berat aktual tidak otomatis dibulatkan; berat tagihan mengikuti minimum dan aturan yang dikonfigurasi.
- Perubahan layanan/harga tidak mengubah item transaksi historis.
- Layanan yang sudah digunakan dinonaktifkan, bukan dihapus.

## 8. Pesanan dan pemeriksaan awal

Pembuatan pesanan meliputi pelanggan, satu atau lebih layanan, kuantitas/berat, harga, pemeriksaan opsional, total, diskon, DP, estimasi selesai, dan penyimpanan.

- Nomor pesanan human-readable, unik, immutable, tidak pernah digunakan ulang; UUID terpisah sebagai identitas teknis.
- Pesanan tersimpan harus idempotent; double tap/retry tidak boleh membuat pesanan/kredit ganda.
- Untuk mitra parfum, satu kredit dikonsumsi setelah pesanan baru berhasil disimpan.
- Pemeriksaan kondisi opsional: noda, sobek, risiko luntur, isi kantong, instruksi khusus; foto opsional.
- Perubahan berat, jumlah, layanan, pembatalan, dan pengecualian harus menyimpan alasan dan histori.
- Kelompok kerja/batch produksi dapat memecah pekerjaan tanpa menciptakan pesanan atau konsumsi kredit baru.

## 9. Produksi, QC, dan serah-terima

- Preset kompleksitas produksi: Simple, Medium, Detailed. Preset default belum diputuskan.
- Perubahan workflow berlaku untuk pesanan baru; pesanan lama memakai snapshot.
- Tahap produksi dan event perubahan tahap dicatat.
- QC memiliki pemeriksaan dan temuan; kegagalan QC mengembalikan pekerjaan ke tahap relevan.
- QC dapat berlaku per item/baris layanan.
- Pengemasan sederhana termasuk operasional; lokasi simpan opsional. Barcode/rak bukan MVP.
- Pengambilan sebagian dapat diaktifkan per konfigurasi. Setiap serah-terima mencatat item/kuantitas/waktu/staf. Pesanan belum dianggap selesai sampai seluruh barang diserahkan.
- Default pembayaran lunas sebelum serah-terima; pemilik/staf berizin dapat mengizinkan serah-terima belum lunas.
- Pada milestone loyalty Domain E mendatang, poin pelanggan dan mitra dapat diberikan setelah full handover, paling banyak sekali per pesanan. Earning ini tidak aktif pada rilis MVP awal sesuai DEC-147.
- Pesanan terbengkalai: pengingat dan biaya penyimpanan opsional; tidak ada pembuangan otomatis.

## 10. Nota dan komunikasi

Nota mendukung:
- Tampilan digital.
- Berbagi melalui WhatsApp.
- Simpan/cetak PDF.
- Printer Bluetooth yang kompatibel.

Pemilik dapat mengatur identitas usaha, logo, susunan informasi, catatan, dan elemen yang tampil. Nota transaksi lama harus mempertahankan snapshot template yang digunakan.

WhatsApp:
- Pesan disiapkan untuk ditinjau staf dan dibuka/dikirim manual.
- Membuka WhatsApp bukan bukti pesan terkirim.
- Catat status dibuka/terkonfirmasi terkirim secara terpisah.
- Tidak ada WhatsApp API otomatis pada MVP.

## 11. Keuangan

**MVP — cakupan keuangan operasional lengkap dan dapat dikonfigurasi:**

- Pemilik dapat membuat dan mengelola metode pembayaran sendiri; metode bawaan dapat mencakup tunai, transfer bank, QRIS, e-wallet, kartu debit/kredit, dan metode lain yang relevan. Integrasi API otomatis dengan penyedia pembayaran bukan syarat MVP; metode manual tetap didukung.
- Metode pembayaran, akun penerimaan/sumber dana, transaksi pembayaran, dan alokasi pembayaran adalah entitas berbeda.
- Pembayaran DP, sebagian, pelunasan, sekaligus, satu metode, maupun gabungan beberapa metode.
- Satu pembayaran dapat dialokasikan ke beberapa pesanan dan beberapa pelanggan. Pembayar dapat berbeda dari pemilik tagihan; keduanya harus tercatat terpisah.
- Pembayaran piutang, kelebihan pembayaran, refund penuh/sebagian, dan pengembalian deposit.
- Deposit sukarela dan saldo titipan dari kelebihan pembayaran dikelola sebagai dua jenis saldo terpisah; keduanya dapat dipakai untuk satu atau beberapa pesanan dan tidak kedaluwarsa otomatis.
- Pemindahan deposit maupun saldo titipan antar pelanggan memerlukan persetujuan pemilik, alasan, identitas asal/penerima, serta debit-kredit atomik.
- Pengelolaan piutang: daftar per pelanggan/pesanan, pembayaran sebagian/lunas, batas kredit per pelanggan (termasuk tanpa batas), peringatan mendekati batas dan approval owner saat terlampaui, jatuh tempo 7/14/30 hari atau tanggal khusus, penanda keterlambatan, pengingat yang berhenti saat lunas, write-off owner dengan alasan, dan pencatatan penerimaan kembali setelah write-off.
- Pengelolaan beberapa akun kas, rekening bank, e-wallet, dan akun penerimaan lain; saldo awal, riwayat mutasi, serta status aktif/nonaktif.
- Kas kecil masuk MVP sebagai akun kas tersendiri: dana awal/pengisian ulang dari kas utama atau rekening, pencatatan setiap pengeluaran, saldo dari ledger, pemeriksaan fisik, dan selisih yang wajib memiliki alasan serta audit. Pengisian ulang adalah transfer internal, bukan pendapatan.
- Pengeluaran operasional, pembayaran pengeluaran, transfer antar-akun, setoran tunai ke bank, penarikan tunai dari bank, refund, dan koreksi transaksi/saldo dengan alasan serta audit.
- Transaksi modal/pemilik masuk MVP: setoran modal awal/tambahan, penarikan pribadi (prive), pengembalian modal, pinjaman pemilik kepada usaha, dan pembayaran kembali pinjaman. Modal bukan pendapatan, prive bukan biaya operasional, pinjaman merupakan kewajiban usaha, dan pembayaran kembali mengurangi kewajiban; semuanya memiliki bukti dan audit.
- Semua transaksi/alokasi/posting yang saling bergantung harus atomik, idempotent, dan dapat direkonstruksi dari ledger.

**Batas integrasi:** konfirmasi transfer/QRIS/non-tunai dapat dilakukan manual pada MVP. Integrasi otomatis dengan bank/QRIS/e-wallet memerlukan API/kerja sama penyedia dan dibahas terpisah. Tunai mencatat uang diterima dan kembalian; non-tunai tidak memiliki kembalian.

**Pemisahan sumber saldo:** pembayaran aktual, piutang, deposit, saldo titipan, refund, kredit transaksi mitra, dan poin loyalitas tidak boleh dicampur. Penggunaan deposit/saldo titipan untuk melunasi tagihan bukan penerimaan kas baru. Pembayaran pihak ketiga tidak otomatis memindahkan kewajiban dari pelanggan pemilik tagihan.

### Keputusan spesifikasi Domain D yang mengikat

- Settlement memakai header `payment_settlements`; catatan `payments` hanya untuk uang aktual diterima dan wajib memiliki `settlement_id`. Payer dicatat terpisah dari pelanggan pemilik tagihan; `payer_customer_id` nullable dan snapshot nama/jenis payer tetap disimpan.
- Alokasi pembayaran, penggunaan deposit, dan penggunaan saldo kredit tetap tiga tabel terpisah: `payment_order_allocations`, `payment_deposit_allocations`, dan `payment_credit_allocations`. Pemakaian saldo yang telah ada tidak menciptakan penerimaan kas atau financial transaction baru.
- Transfer deposit dan transfer saldo kredit memakai header transfer masing-masing dan pasangan ledger OUT/IN dengan nominal sama; penyelesaian transfer harus atomik, tidak boleh membuat saldo negatif, dan koreksi dilakukan melalui reversal.
- Penyesuaian akun memakai `account_adjustments`; `financial_transactions` harus memiliki tepat satu sumber dari enam FK yang ditetapkan DEC-081: `payment_id`, `expense_payment_allocation_id`, `refund_id`, `supplier_payment_id`, `account_transfer_id`, atau `account_adjustment_id`.
- `customers.credit_limit_amount` menggunakan integer Rupiah: 0 = fasilitas kredit tidak diberikan, nilai positif = batas kredit, NULL = tanpa batas. Perubahan batas harus diaudit; pengecualian/kelebihan batas memerlukan approval owner sesuai kebijakan.
- Keputusan ini specification-resolved (DEC-079–DEC-082), tetapi belum berarti TECH-VERIFIED. Composite FK, ownership, batas alokasi, approval, atomicity, idempotency, constraint, DDL, dan migration tetap harus diuji.
- R-FIN-07 SPECIFICATION-RESOLVED melalui DEC-083/084: kas kecil memakai akun PETTY_CASH, transfer top-up, expense payment, cash count D23 snapshot dan adjustment selisih berkategori CASH_VARIANCE; transaksi pemilik memakai D22 dan FK sumber ketujuh. Verifikasi teknis tetap OPEN.

## 12. Membership dan loyalitas pelanggan

- Program membership laundry terpisah dari program mitra parfum.
- Level, kriteria naik level, diskon, poin, hadiah, masa berlaku, dan penukaran dapat dikonfigurasi.
- Keikutsertaan opsional; persetujuan marketing terpisah.
- Pada milestone loyalty Domain E mendatang, poin dapat diberikan setelah full handover, sekali per pesanan, berdasarkan nilai eligible dan aturan snapshot. Earning dan redemption ditunda dari rilis MVP awal sesuai DEC-147.
- Pesanan batal/tidak diserahterimakan tidak memperoleh poin.
- Reward melalui persetujuan; poin dipotong setelah disetujui. Penolakan tidak memotong poin; pembatalan setelah potong harus reversal tercatat.

## 13. Program mitra parfum

- Kredit berdasarkan volume pembelian parfum sesuai aturan pusat.
- Lot kredit memiliki masa berlaku 12 bulan; konsumsi menggunakan FEFO.
- Kredit habis mengunci pembuatan pesanan baru saja. Fitur lain dan data tetap tersedia selama masa tenggang yang dapat dikonfigurasi (rancangan awal 30 hari).
- Setelah masa tenggang, fungsi mitra dapat dinonaktifkan; data tetap dapat diekspor.
- Pengembalian kredit berdasarkan alasan dan persetujuan pusat; tidak boleh edit saldo langsung.
- Permintaan saat offline masuk antrean dan tetap pending sampai persetujuan pusat.
- Pada milestone loyalty Domain E mendatang, poin mitra dapat diberikan setelah full handover, sekali per pesanan; tidak aktif pada rilis MVP awal sesuai DEC-147.
- Penukaran kelebihan kredit menjadi parfum direncanakan dapat memperoleh poin seperti pembelian parfum. Sesuai DEC-148, earning ini ditunda ke milestone loyalty Domain E setelah MVP; basis ekonomi, batas, eligibility, anti-double-counting, fulfillment, reversal, dan approval pusat harus ditetapkan sebelum aktivasi.

## 14. Promosi dan segmentasi

- Segmen: baru, aktif, tidak aktif, member, frekuensi tinggi; overlap diperbolehkan.
- Perubahan aturan segmen tidak mengubah histori audience yang sudah dibuat.
- Status kampanye: Draft, Scheduled, Active, Ended, Cancelled.
- Audience disnapshot.
- Pesan WhatsApp ditinjau dan dikirim manual.
- Lacak audience, konfirmasi pengiriman, penggunaan, konversi, biaya diskon/reward.
- Analitik: frekuensi, nilai, inaktivitas, reaktivasi, pertumbuhan, retensi; rekomendasi berbasis aturan, keputusan tetap di tangan pemilik.

## 15. Persediaan, pembelian, pemasok, dan aset

Baseline database proyek terdiri dari 178 identitas fisik (146 LOCAL + 32 SERVER) dengan 177 nama tabel berbeda; Domain A berjumlah 8 LOCAL dan Domain D berjumlah 26 LOCAL. Modul persediaan dan aset tetap dibangun bertahap sesuai Roadmap; inventaris global ini tidak berarti seluruh tabel atau seluruh fitur persediaan harus diimplementasikan pada tahap awal MVP.
- Inventory movement adalah sumber kebenaran stok.
- Purchase order/dokumen pembelian tidak menambah stok; penerimaan barang yang valid menambah stok.
- Penerimaan parsial didukung.
- Barang rusak ditelusuri.
- Penyesuaian dan reversal tercatat.
- Satuan dasar item dan satuan beli/pakai dapat berbeda dengan rasio integer dan snapshot; tabel konversi belum disetujui.
- Valuasi FIFO versus weighted average belum diputuskan.
- Tidak ada konsumsi chemical otomatis per kg sampai data nyata mendukung.
- Aset dipisahkan dari inventaris; pemeliharaan dapat menjadi fitur tahap lanjut; depresiasi ditunda.

## 16. Paket, langganan, lisensi, dan admin pusat

- Paket dan add-on bersifat tetap; Basic/Business/Professional masih konsep, nama/harga/fitur belum final.
- Trial gratis; admin mengatur durasi, fitur, batas perangkat/staf, perpanjangan, dan konversi.
- Masa paket berakhir dapat membatasi pembuatan pesanan/operasi berbayar, tetapi tidak menghapus data dan tidak boleh memblokir backup/export/histori.
- Satu business memiliki identitas/lisensi utama; staf berada di bawah business.
- Registrasi mandiri memerlukan persetujuan; pemilik dan detail usaha, paket/trial dipilih saat registrasi.
- Registrasi lokal, registrasi pusat, dan aktivasi lisensi adalah proses berbeda.
- Perubahan nomor telepon pemilik harus diverifikasi.
- Registrasi offline diantrikan; hak belum aktif sebelum validasi pusat.
- Panel admin pusat terpisah; satu Super Admin untuk tahap awal; MFA direkomendasikan.
- Pusat mengelola akun, paket, lisensi, mitra, kredit/poin, persetujuan, kebijakan, promosi, dan audit.
- Pengumuman dapat mewajibkan acknowledgement, tetapi tidak boleh mengunci seluruh aplikasi; pembatasan kritis tidak boleh memblokir backup/export.
- Update aplikasi menggunakan versi/changelog dan migrasi aman; tidak memaksa interupsi operasional.

## 17. Pengaturan, laporan, dan pengingat

Pengaturan meliputi profil usaha, layanan/harga, operasional, keuangan, pelanggan, staf/izin, inventaris/aset, nota/dokumen, pengingat, keamanan, dan tampilan. Perubahan konfigurasi perlu versioning/audit.

Pengingat MVP:
- Pesanan melewati estimasi selesai.
- Pesanan selesai belum diambil.
- Pembayaran tertunda.
- Jadwal pengambilan/pengantaran.
Aturan dan frekuensi harus dapat dikonfigurasi agar tidak berlebihan.

Laporan MVP:
- Operasional pesanan.
- Keuangan/penerimaan aktual.
- Pelanggan.
Filter rentang tanggal dan kategori sesuai rancangan laporan.

## 18. Onboarding

Onboarding bertahap dan dapat disimpan sebagai draft/diteruskan:
- Profil usaha.
- Layanan dan harga.
- Varian/biaya tambahan.
- Alur produksi.
- Format nota dan nomor pesanan.
- Akun keuangan.
- Inventaris (opsional sesuai fase).
- Staf dan izin.
- Pengingat.
Boleh melewati langkah opsional; jangan mengunci aplikasi secara tidak perlu.

## 19. Keamanan, privasi, backup, dan restore

- Satu perangkat utama per laundry untuk MVP.
- Room lokal; enkripsi SQLCipher atau alternatif setara masih perlu diputuskan; Android Keystore.
- Ledger append-only dan idempotency.
- Perangkat rooted/patched memiliki risiko yang tidak dapat dihilangkan sepenuhnya.
- Backup default harian; pemilik memilih harian/mingguan.
- SAF folder; simpan versi, ukuran, status, checksum, manifest, DB dan file terkait.
- Backup terenkripsi.
- Recovery password khusus; tidak disimpan plaintext.
- Perangkat baru memiliki Keystore key baru; backup tidak dapat dipulihkan bila recovery password hilang.
- Kandidat KDF Argon2id atau PBKDF2-HMAC-SHA256; parameter harus diuji pada tablet RAM 4 GB.
- Restore melalui preflight/staging/atomic swap; pertahankan operation IDs dan jangan replay operasi yang sudah diterima server.
- Kebijakan retensi belum final.

## 20. Batas ruang lingkup

Dokumen ini mencatat seluruh rancangan produk, bukan instruksi membangun semuanya dalam MVP. Klasifikasi MVP/later per modul dan per tabel harus ditetapkan pada roadmap dan spesifikasi database. Jangan menghilangkan kebutuhan hanya karena implementasinya ditunda.


## R-FIN-07 — keputusan konseptual final (10 Desember 2026)
Kas kecil menggunakan akun PETTY_CASH; top-up melalui transfer internal; pengeluaran melalui expenses/expense_payment_allocations; cash count disimpan pada D23 cash_counts sebagai snapshot dan selisih yang disetujui owner memakai account_adjustments. Kontribusi modal, return modal, prive, pinjaman pemilik, dan pembayaran kembali memakai D22 owner_funding_transactions serta FK sumber ketujuh financial_transactions. Klasifikasi ekuitas/kewajiban dipisahkan dari pendapatan/biaya. Status spesifikasi selesai; DDL, constraints, atomicity/idempotency, reversal, dan pengujian teknis tetap terbuka.


### Addendum keputusan scope loyalty — DEC-147/148 (14 Desember 2026)

Loyalty pelanggan/mitra, point earning, dan redemption tetap merupakan kapabilitas produk fase lanjutan, bukan bagian rilis MVP awal. DEC-147 menunda earning pelanggan/mitra setelah full handover dan redemption ke milestone Domain E setelah MVP. DEC-148 menunda point earning dari credit-to-perfume exchange; sebelum aktivasi wajib diputuskan basis nilai ekonomi, rasio/batas, eligibility, anti-double-counting, fulfillment, cancellation/reversal, approval pusat, dan idempotency. Kredit transaksi dan poin tetap dua ledger berbeda. Jangan mengaktifkan UI, grant, atau redemption loyalty pada M4.


## Addendum Pendaftaran Tenant dan Model Komersial — DEC-167 (27 Desember 2026)

Zamira Wash mengikuti model pendaftaran Pos-Parfum-Refill. Pemilik mengisi data pemilik/usaha di aplikasi; Zamira membuat UUID tenant_id lokal yang stabil dan menyimpannya sebagai businesses.id. QR Request mengikat product_id, tenant_id (nilai businesses.id yang sama), device_id, request_id unik, challenge acak, protocol_version, dan expiry. Wire contract Laundry: `SBQR-REQ|v1|<base64url-payload-tanpa-padding>` dengan payload ordered length-prefixed UTF-8 (byte length), urutan field `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id`, `device_id`, `device_fingerprint`, `request_type`, `current_sequence`; UUID request_id, challenge acak 32 byte SecureRandom, TTL maksimal 600.000 ms. Request unsigned dan tidak tepercaya; Response ditandatangani ECDSA P-256/SHA-256. Admin App mempertahankan tenant_id produk dan membuat centralBusinessId internal terpisah; untuk Laundry, centralBusinessId wajib disertakan sebagai claim bertanda tangan pada QR Response. Setelah signature dan binding sah diverifikasi, Zamira menyimpan centralBusinessId pada businesses.central_business_id tanpa menimpa businesses.id. Platform Administrator App memindai dan memvalidasi request, mendaftarkan/menyetujui tenant, menetapkan entitlement, lalu menerbitkan QR Response/lisensi bertanda tangan ECDSA P-256/SHA-256. Zamira Wash memverifikasi signature, key ID, product/tenant/device binding, request/challenge, entitlement, expiry, dan replay sebelum tenant aktif. Private key tetap di Android Keystore Platform Administrator App; aplikasi produk hanya menyimpan public key tepercaya. Alur QR dapat offline; request yang belum mendapat response sah tetap pending.

Dua model komersial dipertahankan dan tidak boleh dicampur:
- Laundry umum: subscription setelah demo.
- Laundry parfum: partner credit per order, satu kredit untuk satu order yang berhasil disimpan, dengan lot/FEFO dan ledger yang sudah ditetapkan.
- Kedua model mendapat demo 14 hari dengan akses Premium.
- Grace period 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible, sedangkan data dan backup tetap tersedia; data, histori, backup, dan export tetap tersedia.
- Harga/nama paket, durasi/harga subscription berbayar, rasio/top-up kredit, dan unit economics tetap OPEN.

Addendum ini menetapkan requirement produk, bukan bukti bahwa alur sudah diimplementasikan atau terintegrasi. Implementasi dijadwalkan pada M7 pasca-MVP setelah audit current-state.

