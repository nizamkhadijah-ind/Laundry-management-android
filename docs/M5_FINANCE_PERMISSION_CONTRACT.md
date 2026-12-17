# M5 — Kontrak Akses Finance dan Pembayaran

**Status:** Kontrak teknis normatif untuk implementasi berikutnya  
**Tanggal:** 17 Desember 2026  
**Branch:** `main`  
**Basis source:** Room v14; permission model pada `UserPermissionModels.kt`, `UserModels.kt`, `UserPermissionRepositoryImpl.kt`; audit M5-PAY-01 dan M5-UI-03.

## 1. Tujuan dan batas

Dokumen ini menetapkan batas akses minimum untuk Finance, pembayaran, konfirmasi non-tunai, nota, dan refund pada M5. Ini adalah kontrak implementasi, bukan bukti bahwa seluruh kontrol sudah diterapkan.

Tidak ada perubahan role, permission code, schema, atau aturan bisnis yang dilakukan oleh dokumen ini. Implementasi tetap harus melalui repository/use case; menu yang disembunyikan bukan kontrol keamanan.

## 2. Model identitas dan otorisasi yang berlaku

1. Role aplikasi saat ini hanya `OWNER` dan `EMPLOYEE`. Jangan membuat atau menyimpan role `CASHIER` atau `PRODUCTION` sebagai role baru.
2. “Kasir” dan “Produksi” adalah preset kumpulan permission untuk akun EMPLOYEE, bukan role.
3. OWNER aktif pada business yang cocok memperoleh akses melalui jalur owner yang sudah ada. OWNER tidak boleh dibatasi oleh preset employee.
4. EMPLOYEE hanya memperoleh permission yang diberikan secara eksplisit. Tidak adanya row permission berarti **DENY**.
5. Nilai permission eksplisit `isAllowed=0` berarti **DENY**, termasuk bila sebelumnya pernah diberikan. Jangan fallback ke preset ketika ada override eksplisit.
6. Permission tidak boleh melintasi business/tenant. User harus aktif, session valid, dan businessId cocok pada setiap operasi.
7. Mutasi permission employee hanya dapat dilakukan oleh OWNER aktif melalui mekanisme yang sudah ada. Self-grant dilarang; target harus employee dalam business yang sama. Perubahan wajib tetap tercatat di audit log.
8. Permission code tidak dikenal, status storage tidak dikenal, session invalid, tenant mismatch, dan kegagalan database harus gagal tertutup (fail closed).

## 3. Permission yang tersedia — jangan mengarang kode

Permission code yang telah ditemukan pada source:

- `ORDER_CREATE`, `ORDER_EDIT`, `ORDER_CANCEL`
- `PAYMENT_RECEIVE`, `PAYMENT_REFUND_REQUEST`
- `CUSTOMER_VIEW`, `INVENTORY_ADJUST`, `REPORT_VIEW`, `SETTINGS_MANAGE`
- Permission produksi/handover: `PRODUCTION_*` dan `HANDOVER_*` sebagaimana enum source.

Owner-only yang secara eksplisit ditandai oleh `PermissionCode.isOwnerOnly()` saat audit:

- `SETTINGS_MANAGE`
- `PRODUCTION_WORKFLOW_CONFIGURE`
- `PRODUCTION_QC_ACCEPT_FINDING`
- `PRODUCTION_HANDOVER_PAYMENT_OVERRIDE`

Jangan menambahkan string permission baru ke source hanya karena dokumen ini menyebut kebutuhan akses. Kebutuhan yang belum memiliki kode ditangani dengan batas owner-only sementara dan dicatat sebagai kandidat perubahan kontrak terpisah.

## 4. Matriks akses Finance M5

| Area / aksi | OWNER aktif | EMPLOYEE dengan permission terkait | EMPLOYEE tanpa permission |
|---|---|---|---|
| Menu Finance dan dashboard keuangan menyeluruh | Izinkan | Tolak pada baseline saat ini; belum ada permission Finance-view khusus | Tolak |
| Ringkasan laporan agregat | Izinkan | Hanya jika `REPORT_VIEW` diberikan; data harus read-only dan tidak membuka aksi mutasi | Tolak |
| Membuka konteks pembayaran pada order yang sedang ditangani | Izinkan | Hanya dalam alur order yang memang boleh diakses; tidak otomatis membuka seluruh Finance/history | Tolak |
| Menerima pembayaran tunai | Izinkan | Izinkan dengan `PAYMENT_RECEIVE` | Tolak |
| Mencatat pembayaran non-tunai sebagai menunggu konfirmasi | Izinkan | Izinkan dengan `PAYMENT_RECEIVE`; status wajib tetap PENDING | Tolak |
| Mengonfirmasi/mengesahkan pembayaran non-tunai | Izinkan | **Tolak** pada baseline; khusus OWNER sampai ada permission terpisah yang disetujui | Tolak |
| Melihat seluruh payment history, settlement, saldo akun, dan rincian ledger | Izinkan | Tolak pada baseline; `REPORT_VIEW` bukan izin membaca ledger/payment detail | Tolak |
| Mengajukan refund | Izinkan | Izinkan dengan `PAYMENT_REFUND_REQUEST` | Tolak |
| Menyetujui, menolak, atau mengeksekusi refund/reversal | Izinkan | **Tolak** pada baseline; khusus OWNER | Tolak |
| Mengelola template nota dan konfigurasi identitas usaha | Izinkan | **Tolak** pada baseline; khusus OWNER | Tolak |
| Menerbitkan nota pembayaran pertama setelah pembayaran CONFIRMED | Izinkan | Izinkan hanya sebagai bagian dari alur pembayaran yang dilakukan dengan `PAYMENT_RECEIVE`; repository/use case harus memeriksa otorisasi dan status sumber | Tolak |
| Melihat atau mencetak ulang nota historis | Izinkan | Tolak pada baseline sampai akses receipt-history/reprint ditetapkan secara eksplisit; jangan menganggap `PAYMENT_RECEIVE` otomatis memberi akses ke semua nota | Tolak |

**Catatan penting tentang `REPORT_VIEW`:** permission ini hanya membuka laporan read-only sesuai cakupan laporan yang memang diberikan. Ia tidak boleh dipakai sebagai jalan pintas untuk membuka payment detail, ledger, settlement, akun keuangan, atau tombol mutasi.

**Catatan penting tentang non-tunai:** `PAYMENT_RECEIVE` mengizinkan pegawai mencatat/mengajukan pembayaran non-tunai, bukan menyatakan uang telah diterima. Pegawai tidak boleh mengubah PENDING menjadi CONFIRMED. Konfirmasi OWNER harus berdasarkan bukti verifikasi di luar status input kasir dan tercatat sebagai aktor yang mengonfirmasi.

## 5. Preset employee

### Kasir

Pertahankan preset source `CASHIER_PRESET_CODES` yang saat ini berisi:

- `ORDER_CREATE`
- `PAYMENT_RECEIVE`
- `CUSTOMER_VIEW`
- `PRODUCTION_QUEUE_VIEW`
- `HANDOVER_EXECUTE`
- `HANDOVER_CANCEL`

Konsekuensi: preset kasir tidak otomatis memberi akses Finance dashboard, laporan, payment history, settlement, ledger, konfirmasi non-tunai, refund approval, atau pengaturan nota. `PAYMENT_RECEIVE` hanya memberi hak menerima/mencatat pembayaran sesuai batas pada matriks.

### Produksi

Pertahankan preset source `PRODUCTION_PRESET_CODES`. Preset ini tidak memberi akses pembayaran atau Finance. Jangan menambahkan `PAYMENT_RECEIVE`, `REPORT_VIEW`, atau permission Finance ke preset Produksi secara otomatis.

### Employee kustom

OWNER dapat mengatur permission employee satu per satu melalui mekanisme yang ada. Prinsip default-deny tetap berlaku; jangan memberi hak tambahan hanya karena nama pegawai atau label preset.

## 6. Aturan enforcement wajib

1. **UI/navigation:** Finance dashboard dan menu sensitif hanya ditampilkan jika user memenuhi policy aksesnya. Menyembunyikan menu semata tidak cukup.
2. **Route/deep link:** membuka route langsung, memakai back stack lama, atau memanggil callback tanpa menu harus tetap ditolak jika tidak berwenang.
3. **Repository/use case:** semua read dan mutation keuangan memeriksa session aktif, user aktif, tenant, permission yang tepat, dan status sumber. Jangan mengandalkan ViewModel/UI.
4. **Re-check saat mutasi:** permission dan session diperiksa kembali tepat sebelum commit, bukan hanya ketika screen dibuka. Pencabutan permission harus berlaku untuk operasi berikutnya dalam session yang sama.
5. **Owner-only sementara:** operasi yang tidak memiliki permission employee yang sesuai pada matriks harus menolak EMPLOYEE, meskipun ada row permission tak terkait atau preset.
6. **Tenant isolation:** query harus dibatasi businessId; jangan menerima businessId dari UI sebagai otoritas. Ambil/validasi tenant dari session.
7. **Fail closed:** database error, permission unknown, user inactive, session expired/invalid, dan status pembayaran tidak valid tidak boleh membuka akses atau mengubah status sebagai fallback.
8. **Audit:** catat aktor, business, objek, aksi, waktu, alasan bila relevan, dan perubahan sebelum/sesudah untuk konfirmasi non-tunai, refund/reversal, perubahan permission, dan perubahan template. Jangan menyimpan PIN, token, atau data rahasia pada payload audit.
9. **Idempotency:** double tap/retry tidak boleh membuat payment, konfirmasi, refund, atau receipt ganda. Permission check tidak menggantikan idempotency.
10. **Receipt:** PAYMENT_RECEIPT hanya dapat diterbitkan untuk payment CONFIRMED. ORDER_RECEIPT bukan bukti uang diterima. Reprint memakai snapshot historis yang sama dan tidak mengubah payment.
11. **Output nota:** kegagalan PDF/share/printer setelah transaksi commit tidak boleh mengulang atau membatalkan payment. Output tidak boleh mengubah status pembayaran.
12. **Offline:** operasi yang tidak dapat diverifikasi secara aman tidak boleh diberi status CONFIRMED secara lokal. Pertahankan status PENDING sampai otorisasi/verifikasi sah dilakukan.

## 7. Kandidat permission baru — tidak termasuk baseline ini

Kebutuhan berikut belum memiliki permission code khusus. Jangan implementasikan sebelum ada keputusan/otorisasi perubahan enum, persistence, UI pengaturan permission, dan test kompatibilitas:

- `FINANCE_VIEW`: akses read-only ke dashboard Finance dan payment history dengan batas data yang ditentukan.
- `PAYMENT_NON_CASH_CONFIRM`: mengonfirmasi pembayaran non-tunai oleh pegawai tertentu, bila model operasional kelak membutuhkan verifikator selain OWNER.
- `PAYMENT_REFUND_APPROVE`: persetujuan refund/reversal oleh pegawai berwenang selain OWNER.
- `RECEIPT_HISTORY_VIEW` atau `RECEIPT_REPRINT`: akses baca dan cetak ulang nota historis.
- `RECEIPT_TEMPLATE_MANAGE`: pengelolaan template nota oleh pegawai yang ditunjuk.

Rekomendasi MVP: jangan menambah semua permission di atas sekarang. Gunakan OWNER-only untuk Finance menyeluruh, konfirmasi non-tunai, refund approval, receipt history/reprint, dan template management. Kasir tetap dapat menerima pembayaran dengan `PAYMENT_RECEIVE`, termasuk membuat transaksi non-tunai berstatus PENDING. Evaluasi kebutuhan delegasi setelah alur dasar terbukti pada perangkat.

## 8. Acceptance criteria implementasi

- [ ] OWNER aktif dapat membuka Finance dan semua fungsi owner yang disetujui.
- [ ] EMPLOYEE tanpa permission tidak dapat mengakses menu, route, ViewModel action, repository, atau use case Finance yang tidak diizinkan.
- [ ] EMPLOYEE dengan `PAYMENT_RECEIVE` dapat menerima pembayaran tunai.
- [ ] EMPLOYEE dengan `PAYMENT_RECEIVE` dapat mencatat pembayaran non-tunai sebagai PENDING, tetapi tidak dapat mengonfirmasikannya.
- [ ] Pencabutan `PAYMENT_RECEIVE` saat session masih aktif menyebabkan operasi pembayaran berikutnya ditolak.
- [ ] `REPORT_VIEW` tidak membuka payment detail, settlement, ledger, atau mutation.
- [ ] EMPLOYEE dengan `PAYMENT_REFUND_REQUEST` hanya dapat mengajukan refund; tidak dapat menyetujui atau mengeksekusi refund.
- [ ] Receipt PAYMENT_RECEIPT tidak dapat diterbitkan untuk payment PENDING/REJECTED/VOIDED.
- [ ] EMPLOYEE tidak dapat mengubah template atau membuka seluruh receipt history pada baseline.
- [ ] Tenant mismatch, user inactive, invalid session, unknown permission, dan database error semuanya ditolak tanpa side effect.
- [ ] Setiap mutation sensitif memiliki audit actor dan tidak menghasilkan duplikasi saat retry/double tap.
- [ ] Menu dan akses diuji pada phone/tablet, termasuk route langsung dan state setelah permission dicabut.

## 9. Batas status

Dokumen ini menyelesaikan rancangan permission contract M5. Dokumen ini **tidak** menyatakan source telah memenuhi kontrak, tidak mengubah permission enum/preset, tidak mengimplementasikan Finance, dan tidak membuktikan acceptance test. Audit source dan implementasi tetap merupakan pekerjaan terpisah yang memerlukan otorisasi perubahan kode.
