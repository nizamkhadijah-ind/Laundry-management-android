# DOC-012 — Test Strategy & Acceptance Matrix

**Status:** RECOVERED / TEST GOVERNANCE BASELINE. Test case rinci dibuat bersama implementasi milestone.

## Tujuan dan lapisan
Membuktikan requirement, business rules, integritas data, security dan UX pada Android nyata. AI Studio report bukan bukti kelulusan.

| Lapisan | Fokus | Bukti |
|---|---|---|
| Unit | kalkulasi, validator, status, permission | hasil unit test |
| DAO/Room | query, constraint, transaction, migration | DB/instrumented test, schema |
| Integration | repository/use case, atomic flows | integration test |
| UI | state, navigasi, validasi | UI test/evidence |
| Device manual | keyboard, insets, printer, file picker, offline, restart | checklist perangkat + APK |
| Security | unauthorized action, PIN, tenant isolation | negative test |
| Recovery | backup/restore, corruption, interrupted migration | test evidence |

## Matriks keterlacakan awal
| Requirement | Rule/domain | Test ID |
|---|---|---|
| Setup business+owner atomik | A | TC-ONB-001 |
| PIN bukan plaintext | Security | TC-SEC-001 |
| Member number unique per business | B | TC-CUS-001 |
| Telepon nullable/non-unique | B | TC-CUS-002 |
| Archive customer bertransaksi | B | TC-CUS-003 |
| Customer notes/preferences/follow-ups are linked to one customer and tenant | B | TC-CRM-001 |
| Preferences are suggestions and never auto-apply to a new order | B | TC-CRM-002 |
| Follow-up reminders can be scheduled/completed/cancelled without duplicate delivery | B | TC-CRM-003 |
| Harga master berubah, histori tetap | Snapshot | TC-SRV-001 |
| Multi-item order atomik | B | TC-ORD-001 |
| Retry/double tap idempotent | Idempotency | TC-ORD-002 |
| Revision menyimpan alasan/histori | B | TC-ORD-003 |
| Workflow transition valid | C | TC-PRD-001 |
| QC fail menghasilkan rework | C | TC-QC-001 |
| Handover tidak melebihi item qty | C | TC-HND-001 |
| Partial/multiple payment benar | D | TC-FIN-001 |
| Deposit/saldo titipan usage bukan cash receipt | D | TC-FIN-002 |
| Satu proses multi-metode memiliki satu settlement group dan tidak double post | D | TC-FIN-003 |
| Satu pembayaran dialokasikan lintas order dan customer; payer berbeda dari debtor | D | TC-FIN-004 |
| Kelebihan pembayaran dikembalikan atau masuk saldo titipan, bukan revenue | D | TC-FIN-005 |
| Deposit dan saldo titipan terpisah, transfer owner-approved atomik | D | TC-FIN-006 |
| Credit limit, due date, reminder, write-off dan repayment kembali benar | D | TC-FIN-007 |
| Multi-account, expense, account transfer, cash deposit/withdrawal seimbang | D | TC-FIN-008 |
| Account adjustment append-only dengan reason/actor/reference/audit | D | TC-FIN-009 |
| Refund penuh/sebagian tidak melebihi payment net yang refundable | D | TC-FIN-010 |
| Receipt snapshot immutable | G | TC-RCP-001 |
| Restore gagal tidak merusak DB aktif | Security/backup | TC-BKP-001 |
| Sync retry tidak menggandakan (milestone sync/H mendatang; bukan M6 lokal) | H / Sync lanjutan | TC-SYNC-001 |

ID di atas adalah penanda traceability awal, bukan klaim test telah dibuat atau dijalankan.

## Skenario negatif
Input kosong/format salah/negatif/batas; save failure; force close saat operasi; offline sebelum/saat/setelah save; timeout setelah server menerima; retry/double tap; user switch; permission revoked; storage penuh; lampiran hilang/korup; migration lama; restore invalid; timezone/day boundary; dataset besar; multi-customer allocation mismatch; payer/debtor mismatch; settlement partial failure; duplicate posting; transfer one-sided failure; adjustment without reason; refund exceeding refundable amount.

## Release gate
**M0:** build aktual, install/launch, navigasi, secrets tidak masuk repo.
**M1:** fresh install, setup, PIN salah/mismatch, force close/reopen, DB error retry, keyboard/rotasi.
**M2:** member number, phone nullable, duplicate handling, CRM linkage, archive, catalog CRUD/snapshot.
**M3:** multi-item calculation, idempotency, revision/cancel history, offline/restart.
**M4:** state transition, QC/rework, partial/full handover cap, point timing.
**M5:** all configurable methods; mixed-method settlement grouping; partial/full; cross-order/cross-customer and third-party payer; receivable limit/due date/write-off; deposit/saldo titipan and transfers; refunds; multiple cash/bank/e-wallet accounts; expenses; inter-account transfers/deposit/withdrawal; audited adjustment; receipt snapshot, PDF/WhatsApp/printer.
**M6:** backup lokal DB+attachment, manifest/checksum, valid/invalid restore, staging restore, dan bukti bahwa restore gagal tidak merusak DB aktif. Sinkronisasi/anti-duplicate sync bukan acceptance M6; TC-SYNC-001 dipindahkan ke milestone sync/H setelah keputusan backend, auth, API, dan platform final.

## Pelaporan
Catat commit SHA, APK version, device/Android, langkah, expected/actual, PASS/FAIL/BLOCKED/NOT RUN, logs/artifacts, severity. Jangan menyebut PASS hanya karena test source ada; jangan klaim CI lulus tanpa workflow run aktual; uji fisik tidak digantikan unit test.

## Severity
Blocker: kehilangan/korupsi data, tenant leak, duplicate ledger, bypass security. Critical: alur utama atau kalkulasi finansial salah. Major: fungsi penting gagal. Minor: gangguan UI dengan workaround. Trivial: kosmetik. Blocker/critical terbuka menghentikan release.


## Audit dependensi dan kesiapan pengujian — Langkah 5 (10 Desember 2026)

**Snapshot repository:** branch `main`, HEAD `7d6ad78099bbe25f37d585b0619bd8d184c50c92`. Bagian ini membedakan test source, hasil CI aktual, dan uji perangkat; ketiganya tidak saling menggantikan.

### Bukti test yang benar-benar tersedia

- Terdapat 16 file test unit dengan 148 deklarasi `@Test` pada `app/src/test`. Cakupan aktual terkonsentrasi pada fondasi Domain A/security (business, user/PIN, permission, device, session, onboarding), migrasi Room, serta app shell/navigation/theme.
- Tidak ditemukan direktori `app/src/androidTest`; tidak ada bukti instrumentation/connected-device test pada repository yang diaudit.
- `AppDatabase.kt` saat ini mendeklarasikan Room schema version 5 dan migration 4→5. Test source memuat sembilan skenario migrasi, termasuk 4→5 dan fresh v5. Namun schema export yang tersimpan hanya `1.json`–`4.json`; `5.json` belum tersedia pada HEAD audit.
- Workflow terakhir yang berhasil adalah run `48506083820`, commit kode `5084adcf4e377a56b02f2c60fc44af610117f2e5`. Setelah run tersebut, commit `4af66c4d6702810d33427d9227027cb27357ccbf` (10 Des 2026 10:31 UTC) mengubah AppDatabase ke v5 dan menambah alur employee management/forced PIN change beserta test. Tidak ditemukan workflow run setelah commit kode tersebut. Karena itu, hasil sukses run lama tidak membuktikan kode v5 lulus.
- Workflow `.github/workflows/android-debug.yml` hanya dipicu `workflow_dispatch`; langkahnya menjalankan `:app:testDebugUnitTest` dan `:app:assembleDebug`. Tidak ada lint, instrumentation test, atau otomatisasi push/pull_request pada workflow saat ini.
- Tidak ada bukti uji fisik Android yang tercatat pada artefak repository untuk snapshot audit ini. Statusnya NOT VERIFIED, bukan PASS atau FAIL.

### Kesiapan per milestone

| Milestone | Dependency readiness | Test readiness | Putusan |
|---|---|---|---|
| M0 | Fondasi Gradle/app shell/Room tersedia | CI pernah lulus pada commit lama; tidak membuktikan HEAD terbaru; uji fisik belum tercatat | PARTIAL |
| M1 | Root business, users, permissions, devices/sessions, security settings telah memiliki implementasi sebagian | 148 test source terkonsentrasi di area ini; schema export v5 hilang; CI setelah perubahan v5 belum ada; A6/A7 belum diimplementasikan | PARTIAL / NOT PASS |
| M2 | Memerlukan M1 dan urutan customer/CRM serta service category→service→variant | TC B/CRM masih traceability awal; belum ada entity/DAO/schema/test operasional B pada source tree | NOT READY |
| M3 | Memerlukan customer + service/catalog, M1 document-number sequence, lalu orders→order_items | TC order masih rencana; belum ada implementasi B atau test operasional | NOT READY |
| M4 | Memerlukan orders/order_items; workflow→stages→item-stage snapshot→events; QC/rework dan handover mengikuti item/order | TC produksi/QC/handover masih rencana; default workflow dan default partial handover masih OPEN | NOT READY |
| M5-A | Memerlukan order/customer dari M3, kontrak settlement/payment, metode pembayaran, dan receipt snapshot/template | TC-FIN/RCP masih rencana; Domain D belum diimplementasikan | NOT READY |
| M5-B/C/D | M5-A dan M3 menjadi prasyarat; sub-slice memerlukan kontrak alokasi, ledger, transfer, refund, akun, expense, adjustment | TC-FIN-003–010 belum menjadi test source; Domain D 0/26 pada audit implementasi | NOT READY |
| M6 | Memerlukan database lokal dan penyimpanan lampiran; keputusan enkripsi/retensi perlu ditutup sebelum release aman | TC-BKP-001 baru traceability; belum ada test backup/restore pada source tree | NOT READY |
| H / Sync lanjutan | Memerlukan keputusan backend, auth, deployment, API, dan conflict policy | TC-SYNC-001 belum executable dan bukan prasyarat M6 lokal | DEFERRED |

### Aturan pemakaian test ID

- TC-* pada matriks adalah ID keterlacakan requirement, bukan bukti test source tersedia atau sudah dieksekusi.
- M2–M6 tidak boleh disebut test-ready hanya karena ID TC telah dicantumkan.
- TC-SYNC-001 tetap dipertahankan untuk milestone H/sync mendatang; dikeluarkan dari acceptance M6 lokal agar tidak menjadikan sync sebagai dependensi tersembunyi.
- Setiap test implementasi harus menyimpan commit, expected/actual, hasil, log/artifact, dan status. Uji perangkat wajib dicatat terpisah dari CI.

### Acceptance khusus M1-02 — pengelolaan pegawai dan forced PIN change (DEC-090)

| ID | Skenario | Expected result |
|---|---|---|
| TC-M1-EMP-001 | OWNER membuat akun EMPLOYEE dengan data valid | Akun terikat pada `business_id` aktif, tersimpan satu kali, dan tidak dapat masuk ke tenant lain. |
| TC-M1-EMP-002 | OWNER mengubah data pegawai yang diizinkan | Perubahan tersimpan; field identitas/keamanan yang tidak boleh diubah melalui form tetap terlindungi. |
| TC-M1-EMP-003 | OWNER menonaktifkan akun pegawai | Akun tidak dapat memulai sesi baru; histori dan relasi bisnis tidak dihapus. |
| TC-M1-EMP-004 | OWNER mengatur ulang PIN pegawai | PIN baru diproses menggunakan mekanisme KDF/salt yang berlaku; PIN teks biasa tidak disimpan atau dicatat. |
| TC-M1-EMP-005 | Akun dengan flag forced PIN change mencoba melanjutkan | Aplikasi mewajibkan perubahan PIN sebelum akses ke alur terlindungi; tidak ada bypass melalui navigasi/back/restart. |
| TC-M1-EMP-006 | Perubahan PIN valid/tidak valid dan aplikasi ditutup di tengah alur | PIN baru hanya berlaku setelah operasi berhasil secara atomik; kegagalan tidak meninggalkan status setengah berubah atau membuka akses. |
| TC-M1-EMP-007 | Pengguna EMPLOYEE mencoba membuka fungsi pengelolaan pegawai | Akses ditolak pada lapisan use case/repository, bukan hanya dengan menyembunyikan UI. |
| TC-M1-EMP-008 | Aplikasi offline/restart setelah akun dibuat atau dinonaktifkan | Operasi lokal tetap konsisten; status akun bertahan setelah restart tanpa memerlukan server. |

**Batas acceptance:** akun pegawai opsional; UI login umum tidak termasuk M1-02; permission granular tetap mengikuti M1-03. TC di atas adalah kriteria yang harus diwujudkan/dieksekusi, bukan bukti bahwa implementasi atau pengujian telah lulus.

### Status temuan scope

Konflik scope telah ditutup melalui DEC-090 (APPROVED-USER, 10 Des 2026). Roadmap M1-02 memasukkan UI pengelolaan pegawai dasar dan forced PIN change; UI login umum tetap di luar cakupan. Kode yang tersedia tetap memerlukan CI dan pengujian aktual sebelum M1 dinyatakan lulus.


**Putusan Langkah 5:** audit dependency dan test-readiness COMPLETE sebagai pekerjaan pemeriksaan; hasil readiness tetap NOT PASS / NOT READY untuk implementasi luas. Fondasi M0/M1 memiliki test source, tetapi belum ada bukti CI untuk kode terbaru, schema export v5 belum tersimpan, uji fisik belum tercatat, dan M2–M6 belum memiliki implementasi/test operasional. Status test source tidak boleh diperlakukan sebagai test execution.
