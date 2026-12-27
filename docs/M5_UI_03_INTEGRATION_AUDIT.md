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

## 7. Batas audit awal

Audit awal hanya membaca source dan dokumen. Tidak ada perubahan Kotlin, DAO, repository, schema, migration, test, UI, permission code, atau konfigurasi pada putaran audit awal.

## 8. Pembaruan M5-UI-03A-FIX — Perbaikan Otorisasi Nota dan Navigasi Finance

**Status code-audit:** PARTIAL / PERLU VERIFIKASI CI (seluruh perbaikan otorisasi nota, navigasi Finance, dan strict session validation telah diterapkan serta lulus build dan 98/98 uji lokal terarah; eksekusi CI GitHub Actions tetap terpisah dan belum diverifikasi dari container ini).  
**Commit referensi sebelumnya (M5-UI-03A-FIX):** `824261d308e854f3ad24a12ef7825f1cca774b0e`  
**Status penerimaan perangkat fisik (M5-UI-04):** **PENDING** (belum diuji di perangkat/emulator fisik).

### 8.1 Rekonsiliasi status PaymentRepository

Berbeda dengan temuan awal M5-UI-03 (`UI-GAP-02`), source saat ini **sudah memiliki** `PaymentRepository`, `PaymentRepositoryImpl`, dan wiring pada `AppContainer.kt`. `PaymentRepositoryImpl` sudah menegakkan `PaymentAccessPolicy.OWNER_ONLY` untuk `listFinancialAccountsWithBalances`, `getSettlementDetail`, `getPaymentHistory`, `confirmNonCashPayment`, `rejectPendingPayment`, `cancelSettlement`, dan `approveOrRejectOrderAllocation`, serta menolak `REPORT_VIEW` pada operasi pembayaran.

### 8.2 Celah otorisasi yang ditemukan dan diperbaiki

| Area | Celah yang ditemukan | Perbaikan yang diterapkan |
|---|---|---|
| `ReceiptDocumentModels.kt` | Tidak ada varian hasil `PermissionDenied` pada `IssueReceiptResult`, `ReceiptDocumentReadResult`, dan `ReceiptDocumentListResult` | Menambahkan `data object PermissionDenied` pada ketiga sealed interface domain tanpa menyentuh schema/Entity/DAO |
| `ReceiptDocumentRepositoryImpl.kt` | `authorizeActiveUserSync` tidak memeriksa `UserRole` maupun `user_permissions`; `EMPLOYEE` tanpa permission dapat menerbitkan nota, menerbitkan ulang nota pembayaran, serta membaca/mencetak ulang riwayat nota | Mengganti pemeriksaan dengan `authorizeForPolicySync` + `UserPermissionDao.getPermissionSync`: `issueOrderReceipt` memerlukan `ORDER_CREATE` (`is_allowed == 1`) untuk `EMPLOYEE`; `issuePaymentReceipt` memerlukan `PAYMENT_RECEIVE` (`is_allowed == 1`), status sumber `CONFIRMED`, dan hanya mengizinkan penerbitan nota pembayaran pertama untuk `EMPLOYEE`; `getReceiptForReprint`, `listOrderReceipts`, dan `listPaymentReceipts` menjadi `OWNER`-only pada baseline (fail-closed sebelum query sumber) |
| `MainDestination.kt` | Tidak ada helper policy akses Finance dan filter destinasi | Menambahkan `canAccessFinance`, `visibleDestinationsFor`, dan `resolveGuardedDestination` (hanya `OWNER` aktif dengan session aktif yang cocok `userId` dan `businessId`) |
| `AppShellViewModel.kt` | Tidak menyimpan status izin Finance, `selectDestination(KEUANGAN)` selalu lolos, tidak ada `resetForSessionChange` / `syncSessionContext` | Default fail-closed (`isFinanceAccessAllowed = false`), menambahkan `syncSessionContext` dan `resetForSessionChange`, menolak perpindahan ke `KEUANGAN` bila tidak berwenang, serta mengembalikan ke `BERANDA` saat izin dicabut |
| `LaundryAppShell.kt` | Phone Bottom Bar, Tablet Rail, dan Extended Tablet Rail menampilkan seluruh `MainDestination.entries`; `DestinationContentHost` merender `FinanceScreen()` tanpa route guard | Menyaring ketiga komponen navigasi memakai `visibleDestinationsFor`, memblokir `handleSelectDestination` untuk `KEUANGAN` bila tidak berwenang, menambahkan `LaunchedEffect` pengalihan ke `BERANDA` saat role/session/tenant/status berubah, serta menampilkan `FinanceAccessDeniedScreen` (`finance_access_denied`) bila route dibuka langsung tanpa hak |
| `HomeScreen.kt` | Kartu ringkasan/perhatian menavigasi langsung ke `MainDestination.KEUANGAN` tanpa cek hak akses | Menambahkan parameter `isFinanceAccessEnabled: Boolean = false` dan membatasi seluruh callback menuju `KEUANGAN` |
| `MainActivity.kt` | `activeSessionUserKey` belum menyertakan `business.id`, `activeUser.status`, serta metadata session (`businessId`, `userId`, `status`) dan belum memanggil `resetForSessionChange`/`syncSessionContext` pada `AppShellViewModel` | Memperluas `activeSessionUserKey` serta memanggil `appShellViewModel.resetForSessionChange()` dan `syncSessionContext(ready?.activeUser, ready?.currentSession)` setiap terjadi perubahan |

### 8.3 Status gap M5-UI-03 setelah M5-UI-03A-FIX dan M5-UI-03A-FIX-02

- **UI-GAP-01 (OPEN — di luar scope fix ini):** `FinanceScreen` masih berupa placeholder untuk `OWNER` berwenang.
- **UI-GAP-02 (CLOSED pada layer repository):** `PaymentRepository` dan `PaymentRepositoryImpl` sudah tersedia dan lulus `PaymentRepositoryTest` (22/22).
- **UI-GAP-03 (CLOSED pada level kode/policy):** Navigasi phone/tablet dan route guard Finance telah memfilter serta menolak akses `KEUANGAN` untuk role/session yang tidak sah.
- **UI-GAP-04 & UI-GAP-05 (CLOSED pada baseline):** Enforcement permission nota mengikuti `M5_FINANCE_PERMISSION_CONTRACT.md` tanpa menambah permission code baru.
- **UI-GAP-06 & UI-GAP-07 (OPEN — di luar scope fix ini):** UI preview/history/template nota dan output adapter PDF/share/printer Bluetooth belum diimplementasikan.
- **UI-GAP-08 (MITIGATED):** Menu `KEUANGAN` tidak lagi ditampilkan kepada `EMPLOYEE`, pengguna nonaktif, atau session tidak valid.

### 8.4 Temuan keamanan M5-UI-03A-FIX-02 — Strict Session Validation (berdasarkan commit `824261d308e854f3ad24a12ef7825f1cca774b0e`)

| ID | Temuan keamanan | Status & perbaikan |
|---|---|---|
| SEC-FIX-02-A | `canAccessFinance()` dan `visibleDestinationsFor()` di `MainDestination.kt` memiliki default parameter `activeSession: UserSession? = null` dan tetap mengizinkan `OWNER` aktif ketika `activeSession == null`; `AppShellViewModel.syncSessionContext` juga memiliki default `= null`. | **FIXED** — Default `= null` dihapus dari `canAccessFinance`, `visibleDestinationsFor`, dan `AppShellViewModel.syncSessionContext`. Kini `activeUser` dan `activeSession` sama-sama wajib non-null, seluruh ID tidak kosong/blank, `activeUser` wajib `OWNER` + `ACTIVE`, `activeSession` wajib `ACTIVE`, serta `activeSession.userId == activeUser.id` dan `activeSession.businessId == activeUser.businessId`. Kondisi lain seluruhnya **DENY**. |
| SEC-FIX-02-B | `ReceiptDocumentRepositoryImpl.authorizeForPolicySync()` sebelumnya melewatkan query tabel `user_sessions` ketika `session.userSessionId == null`. | **FIXED** — Validasi `user_sessions` kini wajib tanpa pengecualian pada seluruh operasi (`issueOrderReceipt`, `issuePaymentReceipt`, `getReceiptForReprint`, `listOrderReceipts`, `listPaymentReceipts`). `userSessionId` null/blank, tidak ditemukan di DB, status `LOCKED`/`ENDED`/tidak dikenal, atau mismatch `businessId`/`userId` seluruhnya ditolak dengan `InvalidSession`. |

**Audit jalur autentikasi resmi & catatan observasi:**
- Jalur produksi di `MainActivity.kt` selalu memasang `deviceRepository` dan `userSessionRepository` pada `OnboardingViewModel.Factory`, sehingga autentikasi resmi selalu membuat/memvalidasi baris `user_sessions` melalui `UserSessionRepositoryImpl` dan mengisi `userSessionId`.
- Dua jalur fallback legacy di `OnboardingViewModel.kt` (baris `1146` `handleLegacyPinLoginResult` dan baris `1187` `handleSetupResult`) masih memanggil `sessionStore.markAuthenticated(businessId, ownerId)` tanpa `userSessionId`. Keduanya tidak dipakai pada wiring produksi normal, dan kini **ditolak fail-closed** oleh `canAccessFinance()` serta `ReceiptDocumentRepositoryImpl` (tidak ada pengecualian keamanan yang dibuka).
- **Observasi di luar scope fix ini:** `PaymentRepositorySupport.kt` (baris `272-295`) saat ini juga masih memiliki pola `if (boundSessionId != null)`. File tersebut tidak diubah pada tahap ini agar tetap sesuai batas scope; direkomendasikan ditinjau pada milestone/fix keamanan pembayaran berikutnya.

### 8.5 Koreksi catatan push git

Klaim sebelumnya bahwa push sama sekali "tidak tersedia" **dikoreksi**: repository GitHub `nizamkhadijah-ind/Laundry-management-android` aktif dan telah menerima commit `824261d308e854f3ad24a12ef7825f1cca774b0e`. Yang tidak tersedia adalah perintah `git push` langsung dari dalam shell container cloud karena workspace ini tidak menyertakan direktori `.git`; sinkronisasi perubahan ke branch `main` dilakukan melalui integrasi/export GitHub di luar shell container.

### 8.6 Hasil validasi aktual (terpisah Lokal vs CI)

#### Hasil lokal (dijalankan di container)
- **Debug APK / kompilasi (`compile_applet`):** **PASS** (`Build succeeded - the applet is compiled`).
- **Verifikasi Room schema v14 (Python dari workflow CI):** **PASS** (`AppDatabase.version=14, database.version=14`).
- **SQLite DDL validation (`python3 docs/sqlite/validate_reconstructed_schema.py`):** **PASS** (86 tabel, 0 pelanggaran FK, seluruh negative constraints lulus).
- **Targeted unit & Robolectric tests (98/98 PASS — 0 failures, 0 errors, 0 skipped):**
  - Batch A (39/39 PASS): `AttachmentStorageAndReceiptRepositoryTest` (4), `PaymentRepositoryTest` (22), `ReceiptAndFinanceAuthorizationTest` (1 terpadu mencakup skenario 1–10 dan seluruh skenario strict session), `NavigationLayoutModeTest` (7), `AppShellViewModelTest` (5).
  - Batch B (59/59 PASS): `UserPermissionRepositoryTest` (34), `UserSessionRepositoryTest` (8), `AutoLockAndSessionUiTest` (3), `HomeViewModelTest` (1), `OnboardingViewModelAndStartupUiTest` (7), `OwnerPinLoginColdStartTest` (6).
- **Full monolithic `:app:testDebugUnitTest`:** Tidak selesai dalam satu perintah tunggal di container ini karena batas waktu stream 6 menit (~80 file test Robolectric); perlu diverifikasi penuh pada runner CI.

#### Hasil CI (GitHub Actions)
- **Status CI untuk perubahan M5-UI-03A-FIX-02:** **BELUM DIJALANKAN / PENDING** — container lokal tidak memiliki akses langsung ke eksekusi GitHub Actions untuk memicu atau membaca hasil workflow setelah sinkronisasi ke `main`.

### 8.7 Catatan keterbatasan bukti

- Karena dependency `androidx.compose.ui.test.junit4` tidak terpasang di `app/build.gradle.kts`, skenario navigasi/route guard diuji secara deterministik melalui `canAccessFinance`, `visibleDestinationsFor`, `resolveGuardedDestination`, dan `AppShellViewModelTest` tanpa memodifikasi Gradle dependencies.
- Validasi penerimaan UI end-to-end di phone/tablet (portrait/landscape), perilaku printer fisik/Bluetooth, dan share intent WhatsApp tetap menjadi bagian **M5-UI-04** dan belum diklaim lulus.

## 9. Pembaruan Integrasi UI & Output Nota M5 (26 Desember 2026)

- **`FinanceScreen` diperluas ke 6 tab:** Ringkasan (mempertahankan seluruh testTag M5-UI-03B dan tidak menampilkan `"Rp 0"` saat loading), Pembayaran (PENDING non-tunai, refund, riwayat + reversal), Piutang & Saldo (D13/D14, deposit D15–D17, kredit D18–D19A), Akun & Biaya (D1/D2/D9–D11 `OWNER_ONLY`), Kontrol Kas (rekonsiliasi, D21, D8A, D22, D23 `OWNER_ONLY`), dan Template Nota (G5).
- **`OrderDetailScreen` diperluas:** `OrderExtendedPaymentViewModel` + `OrderExtendedPaymentSection` ditambahkan tanpa menyentuh `OrderCreationViewModel.kt`, mendukung non-tunai PENDING, bayar deposit/kredit, riwayat pembayaran, pengajuan refund, dan reversal khusus Owner.
- **Output nota Android (`AndroidReceiptOutputHandler`):** PDF thermal 58mm/80mm (`PdfDocument` + `FileProvider`), WhatsApp/share intent, dan cetak thermal ESC/POS via Bluetooth SPP dengan `BLUETOOTH_CONNECT` runtime flow serta `ReceiptPrinterPickerDialog`.
- **Perbaikan audit final M5 (26 Desember 2026 — tanpa mengubah schema Room v17, `file_paths.xml`, D20/F6, maupun kontrak izin):**
  - **PDF dispatch (`exportAndSharePdf`):** Exception dari `launcher(chooser)` tidak lagi ditelan; kegagalan membuka dialog berbagi mengembalikan `ReceiptOutputResult.Failed` dengan pesan yang membedakan kegagalan membuat PDF vs gagal membuka dialog berbagi, file PDF yang sudah dibuat tetap dipertahankan untuk percobaan berbagi ulang, dan `CancellationException` tetap dipropagasikan.
  - **Nama file PDF (`renderPdfToFile` / `buildPdfFileName`):** Menggabungkan `documentNumber` (tetap terbaca) + `document.id` + hash SHA-256 pendek dari `(businessId, id)` dengan sanitasi penuh karakter non-`[A-Za-z0-9_-]` dan verifikasi `canonicalFile` tetap di dalam `cacheDir/receipts/` sehingga dua usaha berbeda dengan nomor nota sama tidak saling menimpa.
  - **Test seam internal:** `AndroidReceiptOutputHandler` menyediakan konstruktor `internal` opsional `pdfFileWriter` (konstruktor publik dan jalur produksi `PdfDocument` tidak berubah) agar alur dispatch, `FileProvider`, retensi file, dan propagasi `CancellationException` dapat diuji deterministik di Robolectric (karena stub `PdfDocument` Robolectric melempar `document is closed!`).
  - **Pengujian terarah lokal (lulus):** `AndroidReceiptOutputHandlerTest` (8/8 PASS — 0 failed, 0 errors, 0 skipped; dengan reset `FileProvider.sCache` khusus test antar-direktori temp Robolectric) dan `PaymentNonCashAndReversalTest` (7/7 PASS — 0 failed, 0 errors, 0 skipped; menambahkan skenario reversal top-up deposit/kredit saldo cukup, penolakan saldo tidak cukup untuk deposit/kredit, penolakan reversal saat ada refund `PAID`, serta asersi atomicity nol perubahan parsial pada ledger, alokasi, status pembayaran, dan status pesanan).
- **Verifikasi tersisa pada perangkat fisik (BELUM LULUS / PENDING):** Render native `PdfDocument`, intent berbagi PDF/WhatsApp aktual, koneksi RFCOMM ke printer thermal fisik 58mm/80mm, serta uji UI end-to-end di phone/tablet. Status **D20/F6 tetap ditunda**.


