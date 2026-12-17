# M5-UI-03 — Audit Integrasi Finance, Pembayaran, Akses, dan Nota

**Tanggal:** 17 Desember 2026  
**Branch:** `main`  
**Commit acuan source:** `a406b3c033571e9cb695ffdafaee57dec28b8302`  
**Metode:** source inspection read-only; tidak menjalankan CI/test dan tidak mengubah source.  
**Batas otorisasi:** hanya dokumen yang boleh diedit.

## 1. Putusan

**M5-UI-03: NOT READY — UI Finance belum terintegrasi dengan payment data layer.**

Temuan penting: infrastruktur nota G4/G5/G6 tidak kosong. Receipt document/template DAO dan repository, snapshot historis, serta test repository sudah tersedia. Namun tidak ditemukan screen/ViewModel yang menghubungkan fitur nota ke alur Finance/payment. `FinanceScreen` masih menampilkan placeholder. Payment/Finance DAO dan repository/use case tetap belum ditemukan sebagaimana hasil audit M5-PAY-01.

Navigasi menampilkan semua `MainDestination.entries` untuk phone, tablet rail, dan tablet drawer. Tidak terlihat filter permission untuk menu KEUANGAN pada komponen navigasi tersebut. Karena itu akses Finance belum boleh dianggap aman hanya berdasarkan menu/UI. Setiap query dan mutasi keuangan harus diverifikasi melalui repository/use case dengan session, tenant, status user, dan permission yang sesuai.

## 2. Temuan source

### 2.1 Finance screen

File: `app/src/main/java/com/nizamkhadijah/laundrymanagement/ui/screens/FinanceScreen.kt`

- Hanya menampilkan judul/subjudul.
- Dua metric menggunakan placeholder dash dan teks bahwa data belum tersedia.
- Empty state statis.
- Tidak menerima ViewModel, UI state, data source, atau callback transaksi.
- Belum ada daftar pembayaran, billing status, settlement, metode pembayaran, maupun payment history.

**Status: GAP / BLOCKER.**

### 2.2 Navigasi

File:
- `ui/navigation/MainDestination.kt`
- `ui/navigation/LaundryAppShell.kt`

- `MainDestination.KEUANGAN` sudah terdaftar dengan test tag `nav_keuangan`.
- Phone bottom navigation, tablet navigation rail, dan extended tablet drawer melakukan iterasi atas seluruh `MainDestination.entries`.
- `DestinationContentHost` memetakan KEUANGAN langsung ke `FinanceScreen()`.
- Tidak tampak filter permission untuk menyembunyikan/menolak Finance di lapisan navigasi.

Ini adalah temuan UI/access integration, bukan bukti bahwa database dapat dibobol. Otorisasi wajib tetap ditegakkan pada repository/use case. Namun perilaku menu saat ini belum memenuhi prinsip UI spec bahwa menu mengikuti permission.

**Status: GAP / HIGH.**

### 2.3 Permission yang tersedia

File: `domain/model/UserPermissionModels.kt`

Kode yang relevan:
- `PAYMENT_RECEIVE`
- `PAYMENT_REFUND_REQUEST`
- `REPORT_VIEW`
- `SETTINGS_MANAGE`

Cashier preset mencakup `PAYMENT_RECEIVE`. Belum terlihat permission khusus untuk Finance read/history atau receipt/template management. Jangan menambah permission code baru secara otomatis sebelum kontrak permission dan keputusan bisnis yang ada direkonsiliasi.

**Status: PARTIALLY AVAILABLE; mapping akses Finance belum terverifikasi.**

### 2.4 Receipt document dan template

Source yang ditemukan:
- `ReceiptDocumentDao.kt`
- `ReceiptTemplateDao.kt`
- `ReceiptTemplateVersionDao.kt`
- `ReceiptDocumentRepository.kt`
- `ReceiptDocumentRepositoryImpl.kt`
- `ReceiptTemplateRepository.kt`
- `ReceiptTemplateRepositoryImpl.kt`
- `ReceiptDocumentEntity.kt`
- `ReceiptTemplateVersionEntity.kt`
- `ReceiptSnapshotJsonCodec.kt`
- `ReceiptTemplateConfigJsonCodec.kt`

Bukti dari `ReceiptDocumentRepositoryImpl.issuePaymentReceipt`:
- Payment harus ditemukan dalam business yang terautentikasi.
- Payment selain CONFIRMED ditolak dengan `PaymentNotConfirmed`.
- Template aktif dan versinya diselesaikan pada waktu penerbitan.
- Snapshot menyimpan identitas sumber/payment, business, payer, nominal diterima, kembalian, net diterima, metode, aktor, timestamp, dan konfigurasi template.
- Dokumen tersimpan dengan referensi payment dan template version.

Bukti test pada `AttachmentStorageAndReceiptRepositoryTest.kt`:
- Test G4/G5/G6 memverifikasi role/version window, confirmed-payment gating, dan immutable reprint snapshots.
- Penerbitan PAYMENT_RECEIPT untuk payment pending ditolak.
- Payment confirmed dapat diterbitkan.
- Reprint mempertahankan snapshot/template historis.
- Daftar nota pembayaran dan tenant mismatch juga diuji.

**Status: PASS — repository/domain receipt contract dan test source tersedia.**

Batas bukti:
- Ini belum membuktikan screen receipt preview/history/template settings tersedia.
- Belum membuktikan PDF rendering, WhatsApp share intent, Bluetooth print UI dan kompatibilitas printer berjalan end-to-end.
- `executeIssue` memvalidasi session dan active user. Dari jalur yang diperiksa, enforcement permission spesifik PAYMENT_RECEIVE/receipt belum terbukti. Perlu dipastikan sebelum UI menghubungkan tombol penerbitan nota ke repository; jangan mengandalkan menu visibility.

## 3. Gap dan severity

| ID | Severity | Temuan | Dampak |
|---|---|---|---|
| UI-GAP-01 | BLOCKER | FinanceScreen masih placeholder tanpa ViewModel/state/data | Tidak ada dashboard keuangan operasional |
| UI-GAP-02 | BLOCKER | Payment/Finance DAO dan repository/use case belum tersedia | UI tidak punya jalur aman untuk transaksi dan status tagihan |
| UI-GAP-03 | HIGH | Semua destination ditampilkan tanpa filter permission pada navigasi | UI belum konsisten dengan prinsip least privilege dan permission-driven navigation |
| UI-GAP-04 | HIGH | Mapping permission untuk Finance read/history dan receipt belum didefinisikan/terverifikasi | Risiko salah memberi atau menolak akses pegawai |
| UI-GAP-05 | HIGH | Receipt repository belum dibuktikan memiliki permission gate spesifik sesuai aksi | Harus diaudit pada kontrak use case sebelum dipakai UI |
| UI-GAP-06 | HIGH | Belum ditemukan UI/ViewModel untuk receipt preview, history, template settings dan output | Fitur nota belum dapat digunakan melalui aplikasi |
| UI-GAP-07 | HIGH | Belum ada bukti integrasi PDF/WhatsApp/Bluetooth print dari G6 snapshot | Output dapat berbeda dari dokumen historis jika tidak memakai snapshot yang sama |
| UI-GAP-08 | MEDIUM | Finance navigation entry sudah ada meski isi screen belum operasional | Pengguna dapat melihat menu yang belum siap; perlu state/availability yang jujur |

## 4. Kontrak integrasi yang wajib dipertahankan

1. Payment UI tidak boleh menulis langsung ke Entity/DAO; semua mutasi melalui repository/use case yang memvalidasi session, tenant, permission, dan status sumber.
2. Cash payment dapat diposting sesuai aturan M5-A; non-cash PENDING tidak boleh mengubah saldo/order paid amount atau menerbitkan PAYMENT_RECEIPT.
3. Status billing order harus berasal dari sumber pembayaran/alokasi yang otoritatif, bukan dihitung terpisah oleh UI dengan rumus kedua.
4. History menampilkan settlement dan payment component dengan status masing-masing; jangan menggabungkan nilai cash receipt, deposit/credit usage, dan refund menjadi satu angka penerimaan.
5. Receipt PAYMENT_RECEIPT hanya untuk payment CONFIRMED; ORDER_RECEIPT bukan bukti penerimaan uang.
6. Receipt preview, PDF, WhatsApp share, dan Bluetooth print harus menggunakan snapshot G6 yang sama. Perubahan template tidak mengubah nota historis.
7. Kegagalan PDF/WhatsApp/printer setelah transaksi commit tidak boleh mengulang atau membatalkan payment/document.
8. Aksi yang memerlukan permission harus ditolak pada repository/use case, walaupun tombol/menu disembunyikan.
9. Unknown permission code, inactive user, tenant mismatch, invalid session, database error, offline, dan cancellation harus menghasilkan state eksplisit dan tidak membuka fallback yang melewati otorisasi.
10. Jangan membuat permission baru atau schema baru sebelum kontrak yang sudah ada direkonsiliasi dan kebutuhan dibuktikan.

## 5. Rekomendasi urutan implementasi (belum dilaksanakan)

1. Selesaikan desain permission matrix Finance: lihat ringkasan/history, menerima pembayaran, verifikasi non-tunai, mengelola template, menerbitkan/reprint nota, refund request/approval. Bedakan view vs mutation dan owner-only jika sesuai keputusan yang sudah disahkan.
2. Selesaikan Payment DAO/repository/use case dan application-level tests terlebih dahulu; ini dependency M5-PAY-01.
3. Buat Finance UI read model: loading/content/empty/error/offline/permission denied; summary dan billing status harus memakai query yang konsisten dengan ledger/order balance.
4. Buat flow pembayaran dan history dengan state settlement/payment yang eksplisit.
5. Hubungkan receipt repository yang sudah ada ke preview/history; implementasikan output adapter PDF/share/print terpisah tanpa memasukkan output failure ke transaksi pembayaran.
6. Jalankan automated tests dan baru lanjut ke M5-UI-04 physical acceptance.

## 6. Uji wajib M5-UI-04 setelah implementasi

- Owner melihat Finance dan dapat menjalankan aksi yang diizinkan.
- Pegawai tanpa PAYMENT_RECEIVE tidak dapat menerima pembayaran meskipun mencoba membuka route/aksi secara langsung.
- Cashier dengan PAYMENT_RECEIVE dapat menerima pembayaran; permission dicabut saat sesi aktif dan aksi berikutnya ditolak.
- Non-cash PENDING tidak muncul sebagai penerimaan final dan tidak menghasilkan PAYMENT_RECEIPT.
- CONFIRMED payment dapat menerbitkan PAYMENT_RECEIPT; reprint tidak berubah setelah template diperbarui.
- Offline, database error, force close/reopen, double tap/retry tidak menghasilkan posting atau dokumen ganda.
- WhatsApp hanya membuka share intent; aplikasi tidak mengklaim pesan telah terkirim.
- Printer Bluetooth tidak tersedia/permission ditolak tidak merusak payment atau snapshot.
- Tampilan phone/tablet, portrait/landscape, font scaling, dan daftar besar tetap dapat digunakan.

## 7. Batas audit

Audit ini hanya membaca source dan dokumen. Tidak ada perubahan Kotlin, DAO, repository, schema, migration, test, UI, permission code, atau konfigurasi. Tidak ada CI/test run dan tidak ada klaim uji fisik baru.
