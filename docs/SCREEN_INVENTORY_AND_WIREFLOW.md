# DOC-017 — Screen Inventory & Wireflow

**Status:** BASELINE TERSTRUKTUR — daftar layar dan alur target untuk diturunkan menjadi desain visual per milestone. Bukan klaim bahwa semua layar sudah diimplementasikan atau disetujui sebagai pixel-perfect design.

## 1. Tujuan dan aturan penggunaan

Dokumen ini menerjemahkan DOC-004 (alur fungsional A–H) dan DOC-011 (prinsip UI/UX) menjadi inventaris layar, navigasi, dan wireflow yang dapat diuji. DOC-004 tetap sumber perilaku bisnis; DOC-011 sumber prinsip interaksi/responsif; dokumen ini tidak mengubah keputusan bisnis, permission, atau kontrak database.

Label cakupan:
- **MVP M0–M6:** layar yang diperlukan oleh roadmap lokal MVP.
- **MVP bertahap:** hanya layar untuk sub-milestone yang sedang dibangun; jangan membuat seluruh modul sekaligus.
- **LANJUTAN:** layar Domain E/F/H atau fungsi yang roadmap letakkan setelah M0–M6.
- **KONDISIONAL:** hanya muncul bila fitur/izin/konfigurasi terkait aktif.

Aturan:
1. Jangan membuat layar untuk fitur yang belum masuk milestone aktif.
2. Satu tindakan bisnis memiliki satu jalur utama; jangan menggandakan fungsi lewat banyak menu.
3. Visibilitas menu bukan otorisasi. Use case/repository tetap memeriksa izin.
4. Jangan tampilkan angka dummy sebagai data dashboard atau saldo.
5. Setiap form memiliki validasi, state penyimpanan, dan perilaku Back/cancel yang terdefinisi.
6. Navigasi harus mempertahankan konteks saat kembali dari detail ke daftar (filter, pencarian, posisi scroll) bila aman.
7. Dialog hanya untuk keputusan singkat/konfirmasi; form panjang memakai halaman penuh atau bottom sheet yang sesuai.
8. Layar yang membutuhkan server harus membedakan status lokal, pending, approved, rejected, dan error; pending tidak boleh disamakan dengan berhasil.

## 2. Struktur navigasi aplikasi

### Navigasi utama

Lima tujuan utama sesuai DOC-011:
- **Beranda** — ringkasan operasional dan pintasan.
- **Pesanan** — daftar, pencarian, filter, detail, pembuatan pesanan.
- **Pelanggan** — daftar, pencarian, profil, histori.
- **Keuangan** — ringkasan dan daftar transaksi keuangan yang sudah masuk milestone.
- **Lainnya** — layanan/pengaturan, staf, backup, laporan, dan fitur tambahan sesuai izin serta tahap implementasi.

HP menggunakan bottom navigation; tablet menggunakan navigation rail atau panel navigasi. Jangan menampilkan menu yang belum tersedia seolah-olah aktif. Bila menu perlu ditampilkan sebagai roadmap, beri status belum tersedia dan jangan membuat jalur kosong yang membingungkan.

### Navigasi sekunder

- Daftar → Detail → Edit/aksi kontekstual.
- Pembuatan order menggunakan alur bertahap yang menjaga draft saat berpindah langkah.
- Detail transaksi menyediakan histori dan aksi yang diizinkan; koreksi finansial memakai alur reversal, bukan edit/hapus langsung.
- Pengaturan dikelompokkan per topik dan hanya dapat diakses aktor yang berwenang.
- Forced PIN change adalah gerbang penuh layar; tidak menyediakan jalan pintas ke fitur terlindungi.

## 3. Inventaris layar — M0 sampai M6

| ID | Layar | Fungsi utama | Cakupan |
|---|---|---|---|
| SCR-001 | App Launch / Local State Check | Memeriksa status database, onboarding, dan sesi lokal; mengarahkan ke setup, recovery, atau aplikasi. | M0 |
| SCR-002 | Business Setup | Mengisi identitas usaha minimum dan membuat business lokal. | M0/M1 |
| SCR-003 | Owner Setup & PIN | Membuat OWNER dan PIN; proses business+OWNER atomik. | M0/M1 |
| SCR-004 | Onboarding Progress | Melanjutkan konfigurasi awal yang belum selesai. | M1-06 |
| SCR-005 | Dashboard | Menampilkan metrik nyata, status operasional, dan pintasan. | M0 |
| SCR-006 | Employee List | Daftar akun pegawai, status aktif, pencarian sederhana. | M1-02 |
| SCR-007 | Employee Create/Edit | Membuat/mengubah data pegawai dan menetapkan kredensial awal sesuai kontrak keamanan. | M1-02 |
| SCR-008 | Employee PIN Reset / Forced Change | OWNER memicu reset; pegawai menyelesaikan forced PIN change. | M1-02 |
| SCR-009 | General Login / User Switch | Memilih/mengautentikasi pengguna dan pergantian aktor. | M1-04, belum dirinci |
| SCR-010 | Session Lock / Resume | Mengunci dan melanjutkan sesi sesuai kebijakan. | M1-04 |
| SCR-011 | Customer List | Daftar, pencarian, filter, pagination. | M2 |
| SCR-012 | Customer Create/Edit | Membuat/mengubah profil; telepon boleh kosong; tidak auto-merge. | M2 |
| SCR-013 | Customer Detail | Ringkasan profil, status, histori dan pintasan yang diizinkan. | M2 |
| SCR-014 | Customer Notes / Preferences / Follow-ups | Catatan, preferensi, dan tindak lanjut pada profil. | M2 |
| SCR-015 | Customer Consent History | Histori persetujuan membership/komunikasi. | M2 |
| SCR-016 | Service Category List/Edit | Mengelola kategori layanan. | M2 |
| SCR-017 | Service List/Detail/Edit | Mengelola layanan, tarif, unit, status. | M2 |
| SCR-018 | Service Variant Edit | Mengatur varian, harga, minimum, rounding, durasi/cutoff. | M2 |
| SCR-019 | Additional Fee Rules | Mengatur biaya tambahan yang memiliki aturan eksplisit. | M2 |
| SCR-020 | Order List | Daftar pesanan, status, pencarian dan filter. | M3 |
| SCR-021 | Order Create — Customer | Memilih pelanggan atau jalur tanpa membership sesuai aturan. | M3 |
| SCR-022 | Order Create — Items | Menambah item layanan, kuantitas/berat, varian, instruksi. | M3 |
| SCR-023 | Order Create — Review | Meninjau snapshot harga, biaya, diskon, estimasi, total. | M3 |
| SCR-024 | Order Detail | Status, item, snapshot, histori/revision dan aksi yang diizinkan. | M3 |
| SCR-025 | Order Revision | Mengubah data yang boleh direvisi dengan alasan dan before/after. | M3 |
| SCR-026 | Production Queue | Antrean pekerjaan dan filter tahap. | M4 |
| SCR-027 | Production Item Detail | Tahap aktif, penanggung jawab, histori event. | M4 |
| SCR-028 | QC Result | Mencatat lulus/gagal dan temuan. | M4 |
| SCR-029 | Rework / Incident | Menetapkan tindakan rework dan insiden; lampiran opsional. | M4 |
| SCR-030 | Packing / Ready for Pickup | Mengonfirmasi item selesai diproses dan siap diambil. | M4 |
| SCR-031 | Handover | Mencatat item/kuantitas yang diserahkan dan penerima. | M4; partial kondisional |
| SCR-032 | Payment Entry | Memasukkan nominal, metode, dan komponen pembayaran. | M5-A |
| SCR-033 | Payment Verification | Konfirmasi pembayaran non-tunai sebelum posting final. | M5-A |
| SCR-034 | Settlement Detail / Payment History | Melihat settlement, komponen, alokasi, dan status. | M5-A/B |
| SCR-035 | Receipt Preview | Menampilkan nota dengan snapshot template historis. | M5-A |
| SCR-036 | Receipt Template Settings | Mengatur identitas, logo, susunan, catatan, elemen nota. | M5-A |
| SCR-037 | Receipt Export / Print | Berbagi manual, simpan PDF, cetak, atau Bluetooth printer kompatibel. | M5-A |
| SCR-038 | Receivable Detail / Collection | Melihat piutang, jatuh tempo, dan pembayaran. | M5-C |
| SCR-039 | Deposit / Customer Credit Ledger | Melihat saldo dan mutasi terpisah. | M5-C |
| SCR-040 | Refund / Balance Transfer | Refund atau transfer saldo dengan approval sesuai aturan. | M5-C |
| SCR-041 | Financial Account List/Detail | Kas, bank, e-wallet dan histori mutasi. | M5-D |
| SCR-042 | Expense Entry / Detail | Mencatat pengeluaran dan pembayaran pengeluaran. | M5-D |
| SCR-043 | Account Transfer / Adjustment | Transfer akun dan koreksi melalui transaksi baru. | M5-D |
| SCR-044 | Backup / Restore | Membuat, memvalidasi, dan memulihkan backup dengan staging aman. | M6 |
| SCR-045 | Reminder List / Settings | Mengelola pengingat operasional. | M6 |
| SCR-046 | Reports | Laporan operasional dan keuangan dengan definisi metrik yang jelas. | M6 |
| SCR-047 | Business Settings | Identitas usaha, jam operasional, preferensi. | M1/M6 bertahap |
| SCR-048 | User Permissions | Mengatur izin granular. | M1-03 |
| SCR-049 | Document Number Settings | Konfigurasi nomor dokumen bila tersedia. | M1-08 |
| SCR-050 | App Diagnostics / Recovery | Menampilkan error DB/recovery yang aman dan tindakan lanjut. | M0/M1 |

## 4. Inventaris layar lanjutan (bukan target implementasi awal)

| ID | Layar | Fungsi utama | Cakupan |
|---|---|---|---|
| SCR-101 | Customer Membership / Program | Status membership, level dan benefit pelanggan. | LANJUTAN E |
| SCR-102 | Loyalty Ledger / Reward Redemption | Poin, reward, approval dan reversal. | LANJUTAN E |
| SCR-103 | Campaign Builder / Audience Preview | Menyusun kampanye dan snapshot audience. | LANJUTAN E |
| SCR-104 | Communication Log | Melihat upaya komunikasi dan status yang benar-benar diketahui. | LANJUTAN E |
| SCR-105 | Purchase / Receiving | Dokumen pembelian dan penerimaan barang. | LANJUTAN F |
| SCR-106 | Inventory List / Movement | Stok proyeksi, movement, batch dan adjustment. | LANJUTAN F |
| SCR-107 | Supplier List / Detail | Profil dan histori pemasok. | LANJUTAN F |
| SCR-108 | Asset List / Maintenance | Aset usaha dan catatan perawatan. | LANJUTAN F |
| SCR-109 | License / Subscription Status | Status registrasi, paket, lisensi dan entitlement. | LANJUTAN G/H |
| SCR-110 | Sync Status / Pending Queue | Status antrean sinkronisasi dan konflik. | LANJUTAN H |
| SCR-111 | Central Approval Inbox | Permintaan yang menunggu keputusan pusat. | LANJUTAN H |
| SCR-112 | Partner Credit / Point Ledger | Lot kredit, FEFO, konsumsi dan reversal. | LANJUTAN E/H |
| SCR-113 | Central Admin Console | Administrasi akun, paket, mitra, approval dan audit. | LANJUTAN H; aplikasi/portal terpisah |

## 5. Wireflow utama

Wireflow berikut bersifat navigasi/aksi, bukan desain visual final. Setiap panah mewakili perpindahan setelah aksi atau hasil validasi.

### WF-01 — Instalasi pertama dan setup usaha

`SCR-001 → SCR-002 → SCR-003 → SCR-004 (jika ada langkah tersisa) → SCR-005`

- Jika business sudah ada dan onboarding selesai: lanjut ke pemeriksaan sesi/lock sesuai M1-04, lalu dashboard.
- Jika business ada tetapi OWNER aktif tidak ada: masuk jalur recovery SCR-050; jangan membuat business baru.
- Jika commit setup gagal: tampilkan error dan retry; jangan menampilkan dashboard seolah setup berhasil.
- Pembuatan business dan OWNER harus atomik.

### WF-02 — Pengelolaan pegawai dan forced PIN change

`SCR-005 → SCR-006 → SCR-007 → SCR-006`

Reset PIN: `SCR-006 → SCR-008 (aksi OWNER) → pengguna masuk ke SCR-008 (forced change) → kembali ke gerbang sesi`.

- M1-02 mencakup daftar, buat/edit/nonaktifkan/reset dan forced change.
- General login/user switch dan session lock/resume berada di M1-04; jangan memasukkannya diam-diam ke acceptance M1-02.
- Forced change tidak boleh dapat dilewati dengan Back/deep link/restart.

### WF-03 — Pelanggan dan katalog layanan

Pelanggan: `SCR-011 → SCR-012 → SCR-013 → SCR-014 / SCR-015`.

Katalog: `SCR-016 → SCR-017 → SCR-018`; biaya tambahan melalui SCR-019.

- Kembali dari detail mempertahankan filter/pencarian daftar.
- Duplicate warning memberi pilihan memeriksa profil; tidak melakukan auto-merge.
- Perubahan master hanya memengaruhi transaksi baru; snapshot lama tetap.

### WF-04 — Pembuatan pesanan

`SCR-020 → SCR-021 → SCR-022 → SCR-023 → [Simpan] → SCR-024`.

- Draft tidak hilang saat pengguna berpindah langkah atau membuka pemilih pelanggan/layanan.
- Validasi gagal menahan pengguna di langkah yang relevan dan menyorot field yang perlu diperbaiki.
- Selama commit, tombol simpan dinonaktifkan dan indikator proses terlihat.
- Jika hasil commit tidak diketahui akibat force close/gangguan, retry memakai operation key yang sama; jangan membuat order kedua.
- Setelah berhasil, nomor order dan ringkasan yang tersimpan tampil dari data persisten, bukan nilai draft.

### WF-05 — Produksi, QC, rework, dan handover

`SCR-026 → SCR-027 → SCR-028 → (lulus → SCR-030; gagal → SCR-029 → SCR-028 ulang) → SCR-031`.

- Tahap dan tindakan yang tersedia mengikuti workflow snapshot dan permission. Stage HANDED_OVER bersifat read-only/system-managed; tidak ada tombol manual untuk menyelesaikan, skip, atau menonaktifkannya.
- Gate siap diambil hanya memeriksa pre-handover stages; HANDED_OVER tidak boleh menghalangi handover.
- QC ulang menambah histori; tidak menimpa hasil QC sebelumnya.
- Handover menampilkan sisa kuantitas yang belum diserahkan. Partial handover mengubah stage HANDED_OVER menjadi IN_PROGRESS; stage menjadi COMPLETED hanya saat agregat aktual mencapai seluruh kuantitas item.
- Partial handover hanya tampil jika kebijakan sudah disahkan dan diaktifkan.
- Order dinyatakan selesai setelah seluruh kuantitas wajib diserahkan. Pembatalan handover yang mengurangi kuantitas aktif dari penuh harus memperbarui status stage dan B10 sesuai DEC-150.

### WF-06 — Pembayaran dan nota

`SCR-024 → SCR-032 → SCR-033 (bila perlu verifikasi) → SCR-034 → SCR-035 → SCR-037`.

- Tunai menampilkan diterima dan kembalian; non-tunai menunggu verifikasi sebelum posting final.
- Pembayaran gabungan menampilkan setiap komponen metode dan total settlement.
- Nota memakai snapshot template transaksi. Perubahan template di SCR-036 tidak mengubah nota lama.
- Gagal membuka printer/WhatsApp/PDF tidak membatalkan transaksi pembayaran yang sudah commit.
- Status “dibuka di WhatsApp” tidak boleh ditampilkan sebagai “terkirim”.

### WF-07 — Piutang, saldo, akun, dan pengeluaran

Piutang: `SCR-038 → SCR-032 → SCR-034`.

Saldo: `SCR-039 → SCR-040 → konfirmasi/approval → ledger detail`.

Akun/pengeluaran: `SCR-041 → SCR-042 / SCR-043 → SCR-041`.

- Deposit dan saldo titipan memiliki tampilan/ledger terpisah.
- Transfer saldo antar pelanggan menampilkan asal, penerima, nominal, alasan, dan approver sebelum konfirmasi.
- Koreksi akun membuat transaksi baru yang merujuk sumber; tidak ada edit saldo langsung.
- Aksi yang memerlukan approval menampilkan status menunggu/ditolak/disetujui secara eksplisit.

### WF-08 — Backup, restore, reminder, dan laporan

Backup: `SCR-047 / SCR-005 → SCR-044 → validasi manifest/checksum → hasil`.

Restore: `SCR-044 → pilih backup → validasi → staging → konfirmasi → restore → verifikasi`.

- Restore tidak langsung menimpa database aktif sebelum backup dan validasi selesai.
- Kegagalan restore mempertahankan database aktif.
- Laporan SCR-046 membedakan nilai order, pembayaran aktual, penggunaan saldo, dan refund.
- Pengingat SCR-045 berhenti/berubah status ketika kondisi pemicunya selesai.

## 6. Kontrak komponen dan state layar

Setiap layar harus menentukan state yang relevan berikut. Tidak semua state harus tampil bersamaan.

| State | Perilaku UI minimum |
|---|---|
| Initial/loading | Indikator proses; cegah submit berulang; hindari layout melompat. |
| Content | Data persisten; aksi sesuai status dan permission. |
| Empty | Jelaskan mengapa kosong dan satu tindakan berikutnya yang valid; jangan tampilkan data contoh. |
| Validation error | Pesan dekat field/aksi; jelaskan cara memperbaiki; pertahankan input yang valid. |
| Operation error | Pesan ringkas, data draft tetap, retry aman bila operasi idempotent. |
| Offline | Tampilkan hanya fungsi lokal yang tetap tersedia; jelaskan tindakan yang menunggu jaringan. |
| Pending approval/sync | Status pending yang berbeda jelas dari success; tampilkan waktu/aksi lanjutan bila relevan. |
| Permission denied | Jelaskan akses tidak tersedia; jangan bocorkan data sensitif atau membuka jalur alternatif. |
| Conflict | Tampilkan data yang bertentangan dan tindakan yang aman; jangan memilih last-write-wins tanpa kebijakan. |
| Success | Konfirmasi hanya setelah commit/hasil otoritatif; sediakan navigasi ke detail. |
| Unsaved changes | Back meminta konfirmasi; pilihan lanjut mengedit atau buang draft harus jelas. |

### Form

- Label tetap terlihat; placeholder bukan pengganti label.
- Field numerik menggunakan keyboard yang sesuai, validasi batas, dan satuan yang eksplisit.
- Nominal rupiah ditampilkan terformat tetapi disimpan/dikirim sebagai integer sesuai kontrak domain.
- Error tidak menghapus nilai input yang sudah valid.
- Tombol utama memiliki state idle/submitting/success/error; cegah double tap.
- Konfirmasi diwajibkan untuk tindakan irreversible atau berdampak finansial, tetapi tidak untuk setiap navigasi biasa.
- PIN dimask secara default; tidak dimasukkan ke log, analytics, clipboard, atau pesan error.

### Daftar dan detail

- Daftar mendukung loading, empty, error/retry, pencarian/filter, serta pagination/lazy loading jika dataset bertambah.
- Detail menunjukkan status, identitas dokumen, waktu, aktor, dan histori yang relevan.
- Aksi berisiko ditempatkan terpisah dari aksi rutin dan memerlukan konfirmasi/approval yang sesuai.
- Tidak ada tombol delete untuk ledger atau transaksi yang sudah diposting.

## 7. Aturan responsif dan perangkat

### HP
- Form utama satu kolom.
- Aksi utama berada di area yang mudah dijangkau dan tidak tertutup keyboard/system bars.
- Daftar membuka detail sebagai halaman; jangan memaksakan dua panel sempit.
- Bottom navigation maksimal lima tujuan utama.

### Tablet
- Navigation rail atau panel navigasi.
- List-detail dua panel bila ruang efektif cukup; jika tidak, gunakan navigasi halaman biasa.
- Form panjang boleh menggunakan dua kolom hanya jika urutan baca dan validasi tetap jelas.
- Hindari memperbesar layout HP secara mentah; manfaatkan ruang untuk ringkasan/detail tanpa membuat density terlalu renggang.

### Semua perangkat
- Hormati safe insets/system bars, portrait/landscape, font scaling, dan keyboard.
- Target sentuh memadai; informasi tidak dibedakan hanya dengan warna.
- Dialog tidak boleh terpotong pada layar kecil.
- Foto/lampiran dimuat seperlunya; gunakan thumbnail dan lazy loading.
- Uji perangkat printer hanya pada perangkat/driver yang memang tersedia dan kompatibel.

## 8. Aksesibilitas, privasi, dan keamanan UI

- Kontras teks/ikon dan ukuran target sentuh harus memadai; semua kontrol punya label aksesibilitas.
- Urutan fokus keyboard dan TalkBack mengikuti urutan visual/logis.
- Jangan menampilkan PIN, secret, token, atau data autentikasi di layar histori/log.
- Data finansial sensitif dan identitas pelanggan hanya ditampilkan sesuai izin.
- Sembunyikan nilai sensitif saat aplikasi masuk background bila diperlukan oleh kebijakan keamanan yang disahkan.
- Tombol/menu tersembunyi bukan pengganti pemeriksaan izin pada use case.
- Jangan mengandalkan biometrik atau mekanisme keamanan perangkat sebagai satu-satunya faktor tanpa keputusan produk/ancaman yang disahkan.

## 9. Keputusan dan detail yang belum boleh diasumsikan

| Topik | Status | Aturan UI sementara |
|---|---|---|
| General login/user switch/session lock | Belum dirinci untuk M1-04 | Inventaris SCR-009/010 adalah kebutuhan target, bukan desain final; wireflow dan acceptance wajib disahkan sebelum M1-04. |
| Permission granular | Diturunkan M1-03 | Jangan hardcode role-based visibility sebagai pengganti permission matrix. |
| Default workflow dan transisi | DEC-OPEN-01 | Jangan finalisasi tombol/transisi produksi sampai keputusan ditutup. |
| Default partial handover | DEC-OPEN-11 | Sembunyikan/nonaktifkan alur parsial sampai keputusan dan konfigurasi tersedia. |
| Paket/entitlement | DEC-OPEN-02 | Jangan tampilkan harga/batas paket sebagai nilai final. |
| Rasio kredit/poin mitra | DEC-OPEN-03 | Jangan menampilkan kalkulator/konversi final. |
| FIFO/weighted average dan konversi unit | DEC-OPEN-04/05 | Layar inventory lanjutan belum dirancang rinci. |
| Enkripsi/retensi arsip backup | DEC-164/165/166 | Password arsip lintas perangkat dan retensi 7 backup harian sudah ditetapkan; jangan menjanjikan pemulihan bila password hilang. Retensi PII dan recovery Owner PIN tetap OPEN. |
| Backend/API/conflict | DEC-OPEN-06/07 | Layar sync/approval hanya konsep target; bukan persetujuan implementasi server. |

## 10. Kriteria penerimaan UI/UX per milestone

### M0–M1
- Setup business+OWNER dapat diselesaikan dan tidak membuat duplikat setelah retry.
- Dashboard hanya menampilkan data nyata atau empty state yang benar.
- Keyboard, Back, restart, DB error, dan ukuran layar tidak merusak setup.
- Pengelolaan pegawai dan forced PIN change mengikuti DEC-090.
- Login umum/session switch tidak dianggap selesai sebelum M1-04 dirancang dan diuji.

### M2
- Pencarian, duplicate warning, tambah/edit/arsip, histori dan relasi CRM berfungsi.
- Profil tanpa telepon didukung.
- Kembali dari detail mempertahankan konteks daftar.
- Perubahan master tidak mengubah transaksi historis.

### M3
- Draft multi-item bertahan saat navigasi antar langkah.
- Validasi menunjukkan field penyebab; submit berulang tidak menggandakan order.
- Ringkasan dan detail setelah commit cocok dengan nilai tersimpan.
- Rotasi/force close/offline/retry diuji untuk operasi simpan.

### M4
- Aksi tahap mengikuti workflow snapshot dan permission.
- QC gagal/rework/QC ulang menjaga histori.
- Handover tidak melebihi sisa kuantitas; partial mengikuti keputusan.
- Restart tidak menghilangkan status/event yang sudah commit.

### M5
- Tunai/kembalian, non-tunai pending/verifikasi, settlement gabungan dan histori jelas.
- Nota lama tidak berubah setelah template baru.
- Printer/WhatsApp/PDF gagal tanpa membatalkan transaksi yang telah tersimpan.
- Piutang/saldo/akun dibedakan dan tidak dicampur pada dashboard/laporan.

### M6
- Backup FULL memuat DB, metadata, manifest, dan seluruh attachment ACTIVE; attachment MISSING menyebabkan backup gagal.
- Arsip dienkripsi dengan password pengguna dan dapat dipulihkan pada perangkat pengganti; password salah/arsip korup/schema tak didukung ditolak.
- Backup otomatis maksimal 7 harian; backup manual SAF tidak dihapus oleh retensi otomatis.
- Restore staging gagal tidak merusak database aktif; UUID dan histori dipertahankan.
- Reminder berhenti/berubah saat kondisi pemicu selesai; perilaku offline jelas.
- WhatsApp manual: membuka aplikasi tidak berarti pesan terkirim.
- Laporan menampilkan definisi angka yang benar, memisahkan nilai order dari kas diterima, dan bukan data dummy.

## 11. Prosedur desain sebelum implementasi layar

Untuk setiap layar pada milestone aktif, lengkapi sebelum coding:
1. Tujuan dan aktor/permission.
2. Entry point dan exit/back destination.
3. Field, sumber data, wajib/opsional, validasi, batas dan keyboard.
4. State loading/content/empty/error/offline/pending/permission/conflict yang relevan.
5. Aksi utama/sekunder, konfirmasi, dan dampak bisnis.
6. Layout HP dan tablet, portrait/landscape, font scaling.
7. Acceptance test positif, negatif, retry/offline, dan uji fisik.
8. Keterkaitan dengan DOC-004, Business Rules, Decision Register, dan test ID.

**Tidak perlu menggambar seluruh layar A–H sekaligus.** Mulai dari layar milestone yang akan dibangun berikutnya; desain visual hi-fi hanya dibuat setelah wireflow dan aturan layar disepakati.
