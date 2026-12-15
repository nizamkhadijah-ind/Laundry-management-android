# 02 — Business Rules & Domain Policies

**Status:** Kanonis untuk aturan bisnis; rincian dan keputusan bernomor tetap tercatat pada `BUSINESS_RULES.md` dan `DECISION_REGISTER.md`.

## 1. Prinsip
1. Satu lokasi usaha dan satu perangkat utama untuk MVP.
2. Offline-first: transaksi inti tidak boleh mensyaratkan server.
3. Data uang dan saldo tidak boleh diubah langsung untuk menutup selisih.
4. Semua tindakan sensitif harus memiliki otorisasi, alasan, dan jejak audit.
5. Riwayat transaksi dan dokumen historis harus tetap dapat ditelusuri.

## 2. Identitas dan Akses
- Peran sistem: Owner, Cashier, Production.
- Owner dapat bekerja tanpa membuat akun staf.
- Hak akses diberikan per pengguna; izin sensitif default-deny.
- Reset PIN staf dilakukan Owner.
- Pemulihan Owner melalui WhatsApp terdaftar hanya satu faktor dan tidak boleh menjadi satu-satunya mekanisme autentikasi.
- Catatan persetujuan menyimpan pelaku peminta dan pemberi persetujuan. Pada usaha dengan satu Owner, Owner dapat menjadi requester sekaligus approver; kedua identitas peran tetap dicatat.

## 3. Pelanggan dan Order
- Nomor telepon pelanggan opsional.
- Nomor anggota pelanggan bersifat opsional dan tidak pernah dibuat/diisi otomatis. Hanya Owner aktif pada business terkait yang boleh menetapkan, mengganti, atau mengosongkan nomor secara manual; staf hanya boleh melihat. Nomor unik dalam satu business, nullable (NULL berarti belum ditetapkan), dan validasi duplikasi serta penyimpanan harus atomik dan tenant-scoped. Setiap penetapan/perubahan wajib mencatat actor, waktu, nilai lama/baru, dan alasan. Tidak boleh ada allocator, counter, prefix, fallback, atau auto-fill (DEC-139).
- Berat dicatat secara presisi dan ditampilkan dengan format lokal Indonesia.
- Harga katalog menjadi nilai awal; override harga wajib menyimpan alasan dan audit.
- Perubahan status order mengikuti alur yang diizinkan; status pembayaran bukan sumber kebenaran dari modul order.
- Domain D memiliki otoritas atas `B10.payment_status`; Domain C hanya membaca status tersebut (DEC-149).

## 4. Produksi dan QC
- M4/initial MVP hanya menyediakan preset Medium. Simple dan Detailed ditunda ke milestone workflow lanjutan dan tidak boleh di-seed, dipilih, atau ditampilkan pada UI M4. Owner dapat mengaktifkan/menonaktifkan stage pre-handover yang tersedia pada Medium untuk order baru; tidak ada stage bebas, reorder, atau preset parsial yang belum didefinisikan (DEC-153).
- QC bersifat opsional.
- Hasil QC: Lulus atau Tidak Lulus; kegagalan dapat menyimpan catatan masalah.
- Insiden dan serah-terima harus dapat ditelusuri sesuai alur produksi.
- Tidak boleh memaksa tahapan kompleks bagi usaha yang menggunakan SOP sederhana.

## 5. Pembayaran
- Mendukung DP, pembayaran parsial, cicilan, dan pelunasan.
- Satu settlement M5-A hanya untuk satu order dan satu debitur; satu settlement dapat terdiri dari beberapa komponen pembayaran/metode.
- Pembayaran tunai mencatat uang diterima, nilai bersih pembayaran, dan kembalian.
- Pembayaran non-tunai berstatus PENDING sampai diverifikasi manual.
- PENDING atau REJECTED tidak boleh menghasilkan posting ledger, alokasi pembayaran, atau bukti pembayaran final.
- Pembayaran yang telah dikonfirmasi menghasilkan posting yang konsisten dan alokasi secara atomik.
- Status pembayaran order: UNPAID, PARTIAL, PAID.
- Pembayaran aktual berbeda dari pemakaian deposit/kredit pelanggan.
- Gate serah-terima mengikuti aturan pembayaran yang disepakati dan tidak boleh menganggap order receipt sebagai bukti pembayaran.

## 6. Settlement, Alokasi, dan Persetujuan
- M5-B mengaktifkan pembayaran lintas order, lintas pelanggan, dan pihak ketiga sebagai pembayar.
- Identitas pembayar dipisahkan dari identitas debitur pada invoice.
- Alokasi lintas pelanggan memerlukan persetujuan yang tersimpan dan audit.
- Alokasi PENDING dapat mereservasi jumlah tetapi tidak dihitung sebagai pembayaran terkonfirmasi pada status order.
- Perubahan settlement, alokasi, ledger, dan status order yang terkait harus atomik.
- Kunci idempotensi yang sama dengan payload sama dianggap replay; kunci sama dengan payload berbeda harus ditolak sebagai konflik.

## 7. Piutang, Deposit, Kredit, Refund
- Piutang, deposit, dan kredit pelanggan merupakan konsep terpisah.
- Penggunaan deposit/kredit tidak boleh dicatat sebagai penerimaan uang baru.
- Refund baru mengurangi nilai pembayaran efektif setelah refund berstatus PAID.
- Void administratif bukan refund uang.
- Pembalikan transaksi menggunakan reversal/adjustment dengan alasan dan audit; jangan menghapus transaksi asal.
- Write-off dan tindakan sensitif mengikuti persetujuan Owner.
- Detail fitur M5-C mengikuti spesifikasi Domain D.

## 8. Akun Keuangan dan Kas
- M5-A menyediakan fondasi satu akun kas utama untuk transaksi.
- Pengelolaan banyak akun, pengeluaran, transfer akun, penyesuaian, modal/pinjaman Owner, dan petty cash diaktifkan bertahap pada M5-D.
- Saldo akun direkonstruksi dari saldo awal dan posting ledger efektif; kolom saldo setelah transaksi hanya cache historis, bukan sumber kebenaran.
- Saldo awal merupakan seed immutable; koreksi saldo memakai transaksi penyesuaian.
- Tidak boleh membuat posting saldo awal ganda.

## 9. Kredit Aplikasi dan Poin Loyalti
- Satu order masuk mengonsumsi satu kredit aplikasi.
- Kredit berlaku 12 bulan sejak tanggal diterima.
- Kredit habis mengunci transaksi order baru, bukan akses data, backup, atau migrasi.
- Saldo kredit/poin hanya berubah melalui transaksi ledger; koreksi membutuhkan alasan, persetujuan sesuai kebijakan, reversal, dan audit.
- Poin dari order laundry dan penukaran kredit untuk parfum tetap mengikuti aturan reward yang berlaku; parameter dapat dikonfigurasi kemudian.

## 10. Nota dan Dokumen
- Nota order dan bukti pembayaran adalah dokumen berbeda.
- Order receipt tidak membuktikan pembayaran.
- Template nota memiliki versi; perubahan template hanya berlaku untuk dokumen baru.
- Dokumen historis mempertahankan snapshot dan versi template saat dibuat.
- Cetak/berbagi yang gagal tidak boleh membuat transaksi keuangan baru atau duplikat.
- WhatsApp intent bukan bukti bahwa pesan terkirim.
- Payment receipt hanya dibuat untuk pembayaran yang telah dikonfirmasi.

## 11. Persediaan
- MVP mendukung stok masuk, keluar, batas minimum, dan penyesuaian dengan alasan.
- Hutang supplier dan alur pembayaran supplier penuh tidak termasuk MVP; D20 ditunda sampai F6.

## 12. Ekspor dan Data
- Impor pelanggan mendukung XLSX/CSV.
- Ekspor mendukung XLSX/CSV dan laporan PDF.
- Backup wajib terenkripsi; proses restore harus memvalidasi integritas dan kompatibilitas sebelum mengganti data aktif.

## 13. Rujukan
Aturan rinci, pengecualian, dan keputusan bernomor: `BUSINESS_RULES.md`, `DECISION_REGISTER.md`, `TECHNICAL_FINALIZATION_DECISIONS_A-H.md`, dan spesifikasi domain terkait.
