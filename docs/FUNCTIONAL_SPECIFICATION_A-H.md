# DOC-004 — Functional Specification A–H

**Status:** RECOVERED / CONSOLIDATED FUNCTIONAL BASELINE. Detail layar dan permission granular diturunkan per milestone.

## Konvensi lintas domain
Tenant/business isolation wajib. UUID adalah ID teknis; nomor dokumen adalah identifier manusia. Ledger uang/stok/kredit/poin append-only. Master yang berubah disnapshot ke transaksi. Otorisasi ditegakkan di use case/repository. Operasi lokal inti harus offline-capable. Status operasional, pembayaran, dan approval dipisahkan.

## A — Identitas, pengguna, akses, onboarding
Tujuan: menyiapkan satu usaha dan mengidentifikasi aktor. Alur: setup business → owner → PIN → onboarding complete → dashboard. Jika business ada tetapi owner aktif tidak ada, masuk jalur recovery; jangan membuat business baru otomatis. Setup business+owner atomik; PIN mentah tidak disimpan; DB error harus memiliki retry, bukan dianggap selesai. Kandidat tabel: businesses, users, user_permissions, registered_devices, user_sessions, audit_logs, onboarding_progress. Kandidat DDL historis belum otomatis menjadi Room final.

## B — Pelanggan, CRM, layanan, pesanan
Customer: nomor member opsional dan ditetapkan manual hanya oleh Owner aktif; staf boleh membuat pelanggan tanpa nomor dan hanya dapat melihat nomor. Owner dapat menetapkan/mengganti nomor, unik dalam business scope, dengan audit actor/waktu/nilai lama/nilai baru/alasan. Tidak ada alokasi atau generator otomatis (DEC-139); nama/telepon bukan unique; telepon nullable; notes/preferences/follow-ups melekat pada profil; preferensi tidak diterapkan tanpa konfirmasi; consent membership/marketing memiliki histori append-only; customer bertransaksi diarsipkan; no auto-merge.
Catalog: kategori → layanan → varian; unit KG/PCS/PAIR/ITEM; tarif kiloan/satuan/fixed; varian dapat mengatur harga, minimum, rounding berat tagihan, durasi, cutoff; biaya tambahan hanya memakai aturan eksplisit yang dapat diuji.
Order: satu order banyak item; item menyimpan snapshot nama/kode/unit/varian/harga/formula; actual weight berbeda dari billable weight; koreksi/diskon/fee punya alasan/aktor; perubahan tersimpan membuat revision; idempotency mencegah duplikasi. Work group hanya mengelompokkan pekerjaan, bukan membuat order/kredit baru.
Relasi dan cakupan identitas notes/preferences/follow-ups/consents/services/fees telah direkonsiliasi pada tingkat spesifikasi melalui CG-05 (Langkah 4 Consistency Gate). Status tersebut bukan TECH-VERIFIED: tipe/kolom fisik, PK/FK, constraint, index, referential action, DDL, dan migration tetap mengikuti CG-06–CG-09 dan harus diverifikasi per domain sebelum implementasi.

## C — Produksi, QC, rework, handover
Alur umum: order diterima → workflow snapshot → proses item/work group → QC → temuan/rework bila gagal → QC ulang → packing → siap diambil → handover. Preset Simple/Medium/Detailed dibahas, default belum dipilih. Workflow baru hanya memengaruhi order baru. QC dapat per item; kegagalan tidak menghapus catatan sebelumnya. Rework terhubung ke temuan/insiden. Partial handover dapat diaktifkan; jumlah kumulatif tidak boleh melampaui item. Order selesai setelah seluruh barang diserahkan. Default lunas sebelum handover, pengecualian memerlukan izin. Poin setelah full handover merupakan kapabilitas Domain E fase lanjutan dan tidak aktif pada rilis MVP awal (DEC-147).

## D — Pembayaran dan keuangan

**MVP:** metode pembayaran dapat dikonfigurasi pemilik; tunai/non-tunai; satu metode atau gabungan; DP, parsial, pelunasan; satu pembayaran untuk banyak pesanan dan banyak pelanggan; pembayar pihak ketiga; pembayaran piutang; kelebihan pembayaran; deposit dan saldo titipan; refund/pengembalian deposit; multi-akun kas/bank/e-wallet; pengeluaran; transfer antar-akun; setoran/penarikan; koreksi dengan alasan dan audit.

Payments mencatat uang yang benar-benar diterima. Allocation menghubungkan pembayaran dengan satu atau banyak order; customer pemilik tagihan diperoleh dari order, sedangkan payer dicatat terpisah. Metode pembayaran berbeda dari rekening penerima. Transfer/QRIS/non-tunai perlu konfirmasi sebelum diposting. Tunai mencatat diterima/kembalian; non-tunai tanpa kembalian.

Deposit sukarela dan saldo titipan dari kelebihan pembayaran tetap terpisah, tidak kedaluwarsa otomatis, dapat dipakai ke satu atau beberapa pesanan, dan memiliki ledger sendiri. Pemindahan antar pelanggan memerlukan persetujuan owner dan debit/kredit atomik. Piutang mendukung limit per pelanggan (termasuk tanpa batas), peringatan mendekati limit, approval owner saat terlampaui, jatuh tempo 7/14/30 hari atau tanggal khusus, penanda overdue, reminder yang berhenti saat lunas, write-off owner dengan alasan, serta pembayaran kembali yang tertaut ke piutang asal.

Semua posting/alokasi harus atomik dan idempotent. Penggunaan saldo bukan penerimaan kas baru. Refund/reversal tidak menghapus transaksi asal. Integrasi otomatis penyedia pembayaran bukan syarat MVP; metode manual tetap tersedia.

**Gap schema yang harus ditutup sebelum DDL:** identitas payer yang terstruktur (opsional relasi ke customer terdaftar + snapshot nama), transfer saldo titipan/customer credit antar pelanggan, dan transaksi koreksi akun yang memiliki sumber ledger eksplisit. Jangan menganggap tiga hal ini sudah dipenuhi hanya karena ada `payments`, `payment_order_allocations`, atau `account_transfers`.

## E — Membership, loyalty, promosi, komunikasi
Membership pelanggan opsional; program pelanggan terpisah dari program mitra parfum. Level/benefit/poin/expiry/reward dikonfigurasi. Pada milestone loyalty Domain E mendatang, poin dapat diberikan setelah full handover, sekali per order, berdasar rule snapshot; earning ini ditunda dari rilis MVP awal oleh DEC-147. Reward memerlukan approval; potong poin setelah disetujui; reversal jika dibatalkan setelah pemotongan. Segmen dapat overlap; audience kampanye disnapshot; status Draft/Scheduled/Active/Ended/Cancelled. WhatsApp manual, pesan ditinjau; membuka aplikasi bukan bukti terkirim.

## F — Inventory, purchasing, supplier, assets
inventory_movements adalah sumber kebenaran stok; saldo proyeksi. Dokumen pembelian tidak menambah stok; penerimaan valid memposting movement; partial receipt didukung; barang rusak/adjustment/reversal tercatat. Batch allocation menjaga asal stok. Unit dasar dan unit beli/pakai dapat berbeda dengan rasio integer. Tidak ada konsumsi chemical otomatis per kg sebelum data empiris. Aset terpisah dari inventaris; maintenance lanjutan, depresiasi ditunda. FIFO vs weighted average dan konversi unit belum diputuskan.

## G — Pengaturan, dokumen, lisensi, konfigurasi
Pengaturan usaha, jam operasional, nomor dokumen, layanan, pembayaran, workflow, staf/izin, template nota dan preferensi. Nomor dokumen aman untuk offline dan tidak reuse. Receipt template versioned; receipt lama memakai snapshot. Nota: digital, WhatsApp manual, PDF, printer Bluetooth kompatibel. Subscriber umum dan mitra parfum memiliki hak berbeda. Lisensi, kredit transaksi, poin adalah konsep terpisah. Registrasi lokal, registrasi pusat, aktivasi lisensi adalah proses berbeda. Paket berakhir tidak menghapus histori dan tidak memblokir backup/export. Admin pusat terpisah.

## H — Integrasi pusat, sync, admin, program mitra
Server authoritative untuk registrasi/lisensi, approval, partner credit/point ledger. UUID stabil; tidak ada FK lintas DB. Pending offline bukan approval final. Partner credit per lot berlaku 12 bulan, konsumsi FEFO; satu kredit per order baru yang berhasil disimpan; idempotent. Kredit habis mengunci order baru saja, bukan data/fungsi lain sesuai masa tenggang. Refund credit memerlukan alasan, approval pusat dan reversal. Admin pusat mengelola akun/paket/mitra/approval/audit; MFA direkomendasikan. Announcement acknowledgement tidak boleh mengunci backup/export.
Endpoint/payload, backend/hosting, conflict policy detail, ekonomi penukaran kredit menjadi produk belum final.

## Ketentuan implementasi
Migration lokal dan server terpisah, eksplisit, non-destruktif. Composite FK tenant-aware bila sesuai. CHECK SQL tidak cukup untuk agregat; gunakan transaksi/locking. Spesifikasi ini dibaca bersama ERD, Data Dictionary, Business Rules, MVP Scope, API/Sync, dan Open Issues.


## Spesifikasi alur fungsional terperinci — Tahap 2 (10 Desember 2026)

Bagian ini memperjelas alur lintas domain yang telah didukung oleh Business Rules, Decision Register, dan keputusan pengguna. Bagian ini tidak menetapkan nilai/opsi untuk keputusan berstatus OPEN/DEFERRED dan tidak menggantikan spesifikasi fisik database maupun spesifikasi layar.

### Kontrak umum seluruh domain

1. **Konteks usaha dan aktor:** setiap operasi lokal yang mengubah data usaha berjalan dalam business scope aktif dan memiliki actor yang dapat ditelusuri. Operasi tanpa sesi/aktor yang sah ditolak, kecuali proses onboarding awal atau recovery yang secara eksplisit didefinisikan.
2. **Validasi sebelum commit:** validasi format, relasi, status, izin, batas kuantitas/nominal, dan prasyarat dilakukan sebelum perubahan disimpan. UI tidak boleh menjadi satu-satunya lapisan validasi.
3. **Atomicity:** perubahan yang secara bisnis merupakan satu kejadian harus commit seluruhnya atau tidak sama sekali. Kegagalan di tengah transaksi tidak boleh meninggalkan saldo, status, nomor, atau relasi parsial.
4. **Idempotency:** retry dari operasi yang sama tidak boleh membuat order, posting ledger, poin, konsumsi kredit, transfer, atau event ganda. Kunci sama dengan payload berbeda harus ditolak sebagai konflik.
5. **Histori:** transaksi/ledger/event yang telah diposting tidak diedit atau dihapus untuk mengoreksi kesalahan. Gunakan reversal/koreksi baru yang merujuk kejadian asal dan mencatat aktor, waktu, serta alasan.
6. **Offline:** alur lokal yang dinyatakan MVP harus dapat digunakan tanpa jaringan. Fitur yang membutuhkan otorisasi server tidak boleh menampilkan status final sebelum server mengonfirmasi.
7. **Kegagalan:** setiap operasi harus mempertahankan data yang telah tersimpan, menampilkan hasil yang jelas, dan menyediakan retry yang aman. Pembatalan sebelum commit tidak boleh meninggalkan transaksi; pembatalan setelah commit menggunakan alur pembatalan/reversal yang sah.
8. **Akses:** prinsip default-deny berlaku untuk tindakan yang dilindungi. Detail matriks permission granular diturunkan pada spesifikasi akses/M1-03; jangan menyimpulkan hak akses dari visibilitas tombol.

### A — Identitas usaha, pengguna, akses, dan onboarding

**Alur utama**
1. Instalasi pertama memeriksa apakah business lokal sudah tersedia.
2. Jika belum ada, pengguna mengisi identitas usaha minimum, membuat OWNER, dan menetapkan PIN; pembuatan business dan OWNER harus satu transaksi atomik.
3. Sistem memvalidasi field wajib, format PIN, dan keunikan identitas teknis. PIN diproses menggunakan mekanisme derivasi yang disepakati; PIN mentah tidak disimpan.
4. Setelah transaksi berhasil, onboarding menyimpan progres dan membuka dashboard. Langkah konfigurasi yang belum selesai dapat dilanjutkan tanpa membuat business/owner duplikat.
5. OWNER dapat membuat/mengubah/menonaktifkan akun EMPLOYEE, mereset PIN sesuai kebijakan keamanan, dan memicu forced PIN change. Jika forced change aktif, pengguna hanya dapat mengakses alur penggantian PIN sampai selesai.
6. Saat aplikasi dilanjutkan, sesi yang masih valid dipulihkan sesuai aturan lock/resume. Pergantian pengguna harus mengakhiri atau mengunci konteks aktor sebelumnya sebelum sesi baru dibuka.

**Validasi dan penolakan**
- Business tidak boleh dibuat kedua kali hanya karena proses onboarding diulang.
- Minimal satu OWNER aktif harus dipertahankan; penonaktifan OWNER terakhir ditolak.
- Akun nonaktif, PIN salah, sesi kedaluwarsa, dan izin tidak cukup tidak boleh membuka alur terlindungi.
- Jika business tersedia tetapi tidak memiliki OWNER aktif, masuk ke jalur recovery; jangan membuat business baru otomatis.

**Kegagalan/pemulihan**
- Kegagalan penyimpanan business+OWNER membatalkan keduanya.
- Kegagalan derivasi/verifikasi PIN tidak boleh menurunkan keamanan dengan menyimpan PIN mentah atau memakai hash cepat.
- Detail lockout, recovery PIN, enkripsi, dan key recovery tetap mengikuti keputusan keamanan yang masih OPEN; jangan mengarang ambang retry atau metode pemulihan.

**Batas desain:** UI login umum dan pergantian pengguna wajib dispesifikasikan sebelum M1-04. DEC-090 hanya menetapkan pengelolaan pegawai dasar dan forced PIN change dalam M1-02; bukan persetujuan desain login umum.

### B — Pelanggan, CRM, katalog layanan, dan pesanan

**Alur pelanggan dan katalog**
1. Staf mencari pelanggan berdasarkan nomor member, nama, atau telepon; nama/telepon bukan kunci unik.
2. Jika pelanggan belum ada, staf dapat membuat profil dengan data wajib minimum tanpa nomor member. Nomor hanya dapat ditetapkan atau diubah oleh Owner; staf tidak memiliki hak tulis untuk nomor member.
3. Profil dapat diperbarui atau diarsipkan. Pelanggan yang memiliki transaksi tidak dihapus; histori transaksi dan relasi tetap tersedia.
4. Pemilik mengelola kategori, layanan, varian, unit, harga, minimum, pembulatan berat tagihan, durasi/cutoff, dan aturan biaya tambahan. Perubahan master berlaku untuk transaksi baru; transaksi tersimpan menggunakan snapshot.

**Alur pembuatan order**
1. Staf memilih pelanggan atau transaksi tanpa membership sesuai aturan usaha.
2. Staf menambahkan satu atau beberapa item layanan, kuantitas/berat aktual, varian, instruksi, dan pemeriksaan opsional.
3. Sistem menghitung billable quantity dan harga dari snapshot aturan yang berlaku; actual weight tidak ditimpa oleh berat tagihan.
4. Staf meninjau ringkasan item, biaya tambahan, diskon, dan total. Diskon/perubahan yang dilindungi memerlukan izin dan approval sesuai kebijakan.
5. Saat disimpan, sistem memvalidasi minimal satu item, customer/business scope, snapshot harga, alasan perubahan, operation key, dan ketersediaan kredit mitra bila mekanisme tersebut aktif.
6. Penyimpanan order, item, nomor dokumen, revision awal, dan konsumsi kredit mitra yang relevan dilakukan atomik. Order baru dianggap berhasil hanya setelah commit.

**Perubahan dan pembatalan**
- Perubahan setelah simpan menghasilkan revision dengan actor, waktu, alasan, serta before/after.
- Penghapusan fisik order tidak digunakan. Pembatalan mencatat status/event dan memicu transaksi koreksi terpisah untuk dampak keuangan, kredit, atau poin.
- Retry dengan operation key dan payload sama mengembalikan hasil order yang sama; payload berbeda ditolak sebagai konflik.
- Work group hanya mengelompokkan pekerjaan dan tidak membuat order, piutang, atau konsumsi kredit baru.

**Pengecualian**
- CRM notes/preferences/follow-ups dan consent memiliki relasi/histori sesuai spesifikasi; preferensi tidak otomatis mengubah item order.
- Insiden noda, sobek, luntur, barang tertukar, atau kerusakan tidak otomatis membuat refund maupun mengubah status keuangan.
- Foto dan pemeriksaan opsional tidak boleh menghalangi order jika SOP tidak mewajibkannya.

### C — Produksi, QC, rework, packing, dan handover

**Alur utama**
1. Order yang tersimpan memperoleh snapshot workflow yang berlaku pada saat order dibuat.
2. Pekerjaan ditampilkan/dikelompokkan menurut item atau work group. Pemindahan tahap mencatat event, aktor, waktu, dan referensi order/item.
3. QC dilakukan sesuai cakupan yang ditetapkan. Hasil lulus mengizinkan tahap berikutnya; hasil gagal mencatat temuan dan tindakan rework.
4. Rework mengembalikan pekerjaan ke tahap relevan tanpa membuat order atau konsumsi kredit baru. QC ulang membuat event baru; hasil QC lama tetap menjadi histori.
5. Setelah seluruh pekerjaan yang diwajibkan selesai, item dapat dipacking dan ditandai siap diambil.
6. Handover mencatat item/kuantitas, waktu, staf, serta penerima bila diketahui. Partial handover hanya dapat dilakukan jika konfigurasi usaha mengizinkan.
7. Status order menjadi selesai/full handed-over setelah seluruh kuantitas wajib diserahkan. Pada milestone loyalty Domain E mendatang, poin baru dapat diproses setelah kondisi full handover terpenuhi; tidak ada point grant pada rilis MVP awal (DEC-147).

**Validasi**
- Transisi tahap harus sesuai workflow snapshot; transisi yang tidak diizinkan ditolak.
- Kuantitas handover kumulatif tidak boleh melampaui kuantitas order.
- Default pembayaran lunas sebelum handover. Pengecualian memerlukan izin khusus, alasan, dan aktor.
- Event handover/QC yang dikirim ulang tidak boleh menggandakan progres, poin, atau event bisnis.

**Keputusan yang masih terbuka**
- Default preset produksi dan transisi workflow (DEC-OPEN-01).
- Default partial handover (DEC-OPEN-11).
- Karena dua keputusan tersebut OPEN, implementasi tidak boleh memilih preset/default secara diam-diam. Kontrak umum di atas tetap berlaku, tetapi nilai default dan matriks transisi harus disahkan sebelum slice terkait dibangun.

### D — Pembayaran, piutang, deposit, saldo titipan, akun, dan keuangan

**Alur pembayaran**
1. Staf memilih satu atau beberapa order yang akan dibayar dan memasukkan nominal serta metode pembayaran.
2. Sistem membentuk satu settlement sebagai header; uang yang benar-benar diterima dicatat sebagai satu atau beberapa komponen payment. Pembayaran campuran menggunakan komponen terpisah per metode.
3. Payer dicatat terpisah dari customer pemilik tagihan. Alokasi menghubungkan komponen pembayaran dengan order yang dituju; lintas pelanggan mengikuti aturan approval yang berlaku.
4. Pembayaran tunai mencatat uang diterima dan kembalian. Pembayaran non-tunai yang belum diverifikasi tetap berstatus menunggu dan bukan penerimaan final.
5. Setelah validasi, settlement, payment, allocation, financial transaction, dan posting akun yang terkait diproses atomik. Saldo dan status piutang merupakan proyeksi ledger.

**Saldo deposit dan kredit pelanggan**
- Deposit sukarela dan saldo titipan dari kelebihan pembayaran merupakan jenis saldo berbeda dengan ledger masing-masing.
- Pemakaian saldo lama mengurangi ledger terkait dan bukan penerimaan kas baru; tidak membuat payment/financial transaction penerimaan baru.
- Transfer saldo antar pelanggan memerlukan approval OWNER, alasan, asal/penerima, dan dua mutasi ledger berpasangan dalam satu transaksi atomik. Saldo tidak boleh negatif; retry tidak boleh menggandakan mutasi.
- Saldo sengketa/terblokir tidak dapat dipindahkan.

**Piutang, refund, dan koreksi**
- Piutang dapat dibayar sebagian atau lunas; jatuh tempo dan credit limit mengikuti aturan customer.
- Pelampauan credit limit ditolak secara default; pengecualian harus disetujui OWNER dan divalidasi atomik.
- Refund uang tidak boleh melebihi penerimaan aktual. Refund tunai/non-tunai dicatat sebagai cash outflow; konversi ke deposit/saldo titipan dicatat sebagai perubahan liabilitas, bukan refund kas.
- Write-off piutang adalah kerugian, bukan pembayaran; hanya OWNER yang dapat menyetujui dengan alasan. Pembayaran setelah write-off tetap ditautkan ke piutang asal.
- Koreksi akun menggunakan adjustment/reversal baru yang merujuk transaksi asal; posting lama tidak diedit.

**Validasi dan kegagalan**
- Nominal rupiah menggunakan INTEGER; perhitungan persentase menggunakan basis points/integer dan aturan pembulatan yang telah ditetapkan.
- Setiap financial transaction harus memiliki tepat satu sumber yang sah dari tujuh jenis sumber yang ditetapkan.
- Pasangan transfer OUT/IN harus seimbang dan atomik.
- Kegagalan pada alokasi/posting membatalkan seluruh kejadian; retry idempotent.
- Metode pembayaran, rekening penerima, dan payment record bukan konsep yang dapat saling menggantikan.

**Batas:** keputusan konseptual finance telah disepakati, tetapi kolom fisik, composite FK, CHECK/unique partial index, dan perilaku transaksi harus TECH-VERIFY sebelum DDL. Tidak boleh menyederhanakan alur dengan menggabungkan deposit, customer credit, payment, atau financial transaction.

### E — Membership, loyalty, reward, promosi, dan komunikasi

**Membership dan poin pelanggan**
1. Membership bersifat opsional dan terpisah dari program mitra parfum.
2. Program, level, benefit, rule poin, masa berlaku, dan reward dikonfigurasi sesuai entitlement.
3. Pada full handover, sistem menghitung poin berdasarkan nilai eligible dan rule snapshot order.
4. Pemberian poin dicatat satu kali per order melalui ledger idempotent.
5. Penukaran reward memerlukan approval sesuai aturan; pemotongan poin dilakukan setelah approval. Pembatalan reward setelah pemotongan menggunakan reversal.

**Promosi dan komunikasi**
1. Pemilik membuat kampanye, menentukan segmen/audience, dan meninjau isi pesan.
2. Audience kampanye disnapshot saat kampanye disiapkan/dijalankan agar perubahan segmen berikutnya tidak mengubah histori target.
3. Status kampanye mengikuti Draft/Scheduled/Active/Ended/Cancelled.
4. WhatsApp pada MVP bersifat manual: aplikasi menyiapkan pesan dan membuka aplikasi tujuan. Membuka aplikasi atau berpindah ke WhatsApp bukan bukti pesan terkirim.
5. Communication log mencatat upaya/status yang benar-benar diketahui; status delivery tidak boleh direkayasa.

**Validasi**
- Segmen dapat overlap; deduplikasi penerima harus mengikuti identitas customer yang stabil.
- Poin pelanggan dan kredit/poin mitra tidak boleh dicampur.
- Event full handover yang berulang tidak boleh menggandakan poin.
- Pembatalan/retur yang memengaruhi poin dilakukan melalui reversal, bukan penghapusan ledger.

**Batas:** rasio ekonomi kredit/penukaran mitra, paket/entitlement, dan batas program yang masih OPEN tidak boleh diasumsikan. Integrasi pesan otomatis tidak menjadi bukti pengiriman pada MVP.

### F — Persediaan, pembelian, pemasok, batch, dan aset

**Alur pembelian dan penerimaan**
1. Pengguna membuat dokumen pembelian untuk pemasok dan daftar item/kuantitas.
2. Dokumen pembelian sendiri tidak menambah stok.
3. Saat barang diterima, pengguna mencatat kuantitas aktual yang diterima, termasuk penerimaan parsial, kondisi barang, dan batch bila relevan.
4. Penerimaan yang valid membuat inventory movement; stok tersedia dihitung dari ledger movement, bukan diedit langsung.
5. Barang rusak, retur, koreksi, dan reversal dicatat sebagai movement yang dapat ditelusuri.
6. Alokasi batch menjaga hubungan pemakaian/asal stok bila mekanisme batch digunakan.

**Alur aset**
- Aset usaha dicatat terpisah dari stok barang habis pakai.
- Jadwal/perawatan dan catatan maintenance tidak mengubah stok inventory.
- Depresiasi dan maintenance lanjutan bukan bagian MVP sampai disetujui.

**Validasi dan batas**
- Stok tidak boleh berubah hanya karena purchase order dibuat.
- Movement harus memiliki sumber, kuantitas, unit, aktor, dan referensi yang dapat ditelusuri.
- Saldo stok tidak diedit langsung; koreksi menggunakan adjustment/reversal.
- Konsumsi chemical otomatis per kilogram laundry tidak dilakukan sebelum ada data empiris dan aturan yang disetujui.
- FIFO vs weighted average (DEC-OPEN-04) dan konversi unit (DEC-OPEN-05) tetap OPEN. Jangan memilih metode valuasi atau rasio konversi secara implisit.

### G — Pengaturan usaha, nomor dokumen, template nota, lisensi, dan konfigurasi

**Alur pengaturan**
1. OWNER mengelola identitas usaha, jam operasional, layanan, metode pembayaran, workflow, staf/izin, preferensi, dan konfigurasi lain yang tersedia pada tahap aplikasi.
2. Perubahan konfigurasi berversi; data transaksi yang telah dibuat mempertahankan snapshot konfigurasi yang digunakan.
3. Penomoran dokumen dialokasikan atomik dalam cakupan usaha/jenis/periode. Nomor yang sudah diterbitkan tidak boleh digunakan ulang.
4. Template nota memiliki versi. Saat transaksi/nota dibuat, representasi historis template dan data transaksi disimpan sehingga perubahan template tidak mengubah nota lama.
5. Nota mendukung tampilan digital, berbagi manual melalui WhatsApp, simpan/cetak PDF, dan printer Bluetooth yang kompatibel. Kegagalan printer tidak boleh membatalkan transaksi yang sudah tersimpan.
6. Pemilik dapat mengatur identitas/logo, urutan informasi, catatan, dan elemen nota yang ditampilkan; perubahan hanya memengaruhi nota berikutnya.

**Lisensi dan konfigurasi**
- Registrasi lokal, registrasi pusat, dan aktivasi lisensi adalah status/proses terpisah.
- Berakhirnya paket tidak menghapus histori dan tidak memblokir backup/export.
- Hak subscriber umum dan mitra parfum harus dibedakan; kredit transaksi, poin, dan lisensi bukan satu saldo.
- Admin pusat tidak menggunakan akun staf lokal.

**Batas:** nama/harga paket, entitlement final, batas perangkat/staf, dan aturan penyimpanan barang terbengkalai yang masih OPEN tidak boleh di-hardcode sebagai keputusan produk.

### H — Integrasi pusat, sinkronisasi, admin pusat, dan program mitra

**Alur umum**
1. Aplikasi lokal menghasilkan UUID stabil dan menyimpan operasi lokal yang diizinkan secara offline.
2. Perubahan yang perlu dikirim ke pusat masuk antrean sync lokal dengan status yang dapat dilanjutkan setelah jaringan tersedia.
3. Server menjadi sumber kebenaran untuk registrasi/lisensi, approval pusat, serta ledger kredit/poin mitra.
4. Operasi yang menunggu server ditampilkan sebagai pending; pending bukan approval final dan tidak boleh membuka fitur yang mensyaratkan persetujuan pusat.
5. Setelah respons server diterima, aplikasi menerapkan hasil secara idempotent dan mencatat status/versi sinkronisasi. Konflik tidak boleh diselesaikan dengan last-write-wins tanpa kebijakan yang disahkan.
6. Admin pusat mengelola akun, paket, mitra, approval, dan audit melalui otorisasi terpisah; MFA direkomendasikan.

**Kredit mitra**
- Kredit per lot memiliki masa berlaku 12 bulan dan dikonsumsi FEFO.
- Konsumsi satu kali hanya setelah order baru berhasil disimpan; work group/rework tidak mengonsumsi kredit tambahan.
- Kredit habis membatasi order baru sesuai masa tenggang, bukan mengunci akses data atau fungsi lain.
- Refund kredit memerlukan alasan, approval pusat, dan reversal.
- Kredit dan poin program mitra tidak boleh dicampur dengan saldo pelanggan.

**Batas dan prasyarat**
- Backend/hosting/database pusat final (DEC-OPEN-06), endpoint/payload/version API (DEC-OPEN-07), dan conflict policy detail belum disahkan.
- Domain H, sync produksi, dan admin pusat tidak boleh dibangun dengan endpoint atau strategi konflik rekaan. Bagian ini adalah kontrak perilaku target, bukan otorisasi implementasi backend.

### Matriks keputusan terbuka yang memengaruhi spesifikasi fungsional

| Keputusan | Domain terdampak | Dampak sebelum implementasi |
|---|---|---|
| DEC-OPEN-01 — default preset workflow | C | Tetapkan preset dan transisi sebelum workflow produksi dipasang. |
| DEC-OPEN-02 — paket/harga/entitlement | G, H | Tetapkan paket dan hak fitur sebelum pembatasan lisensi diaktifkan. |
| DEC-OPEN-03 — rasio ekonomi kredit/poin mitra | E, H | Tetapkan rasio, batas, dan anti-double-counting sebelum redemption/konversi dibangun. |
| DEC-OPEN-04 — FIFO vs weighted average | F | Tetapkan metode valuasi sebelum costing/COGS. |
| DEC-OPEN-05 — konversi unit inventory | F | Tetapkan unit dasar dan rasio sebelum konversi pembelian/pemakaian. |
| DEC-OPEN-06/07 — backend dan API | H | Tetapkan platform, auth, kontrak endpoint/payload/version sebelum integrasi. |
| DEC-OPEN-08/09 — enkripsi dan retensi | A, G, H | Tutup keputusan sebelum backup/recovery dan kebijakan penghapusan dirilis. |
| DEC-OPEN-10 — biaya barang terbengkalai | C, D | Jangan mengenakan biaya otomatis sebelum aturan dan approval disahkan. |
| DEC-OPEN-11 — default partial handover | C | Tetapkan default sebelum acceptance handover. |

### Traceability dan batas Tahap 2

- DOC-004 adalah sumber alur fungsional tingkat domain. Business Rules tetap sumber invarian/aturan bisnis rinci; Decision Register sumber status keputusan.
- UI/UX dan screen inventory menetapkan komposisi layar, navigasi, komponen, serta state visual pada tahap berikutnya.
- Data Dictionary, ERD, Physical Specification, Constraint Audit, dan Technical Verification menetapkan struktur serta integritas fisik; teks alur ini tidak mengesahkan DDL.
- Setiap milestone implementasi harus menurunkan alur menjadi acceptance test dengan precondition, langkah, expected result, negative case, retry/offline case, dan bukti perangkat bila relevan.
- Status OPEN/DEFERRED di atas bukan bug dokumentasi yang boleh diisi oleh developer. Status tersebut hanya berubah melalui keputusan eksplisit dan pembaruan Decision Register serta dokumen terdampak.
- Perubahan Tahap 2 hanya memperinci perilaku yang sudah didukung sumber kanonis. Tidak ada keputusan produk baru, perubahan inventaris 178 identitas, DDL, Room Entity/DAO, migration, atau source aplikasi.


## Addendum keputusan scope loyalty — DEC-147/148 (14 Desember 2026)

Setiap uraian earning poin pelanggan/mitra dan redemption dalam dokumen ini adalah target kapabilitas fase lanjutan. DEC-147 menunda earning setelah full handover dan redemption ke milestone Domain E setelah MVP; DEC-148 menunda earning dari credit-to-perfume exchange. Rilis MVP awal tidak membuat grant, debit, atau redemption poin. Domain C hanya menyediakan fakta full handover yang durable. Detail formula, eligibility, expiry, approval, reversal, offline behavior, dan idempotency harus difinalkan sebelum milestone loyalty dimulai. Keputusan ini tidak menghapus kapabilitas jangka panjang dan tidak mengubah ownership Domain E.
