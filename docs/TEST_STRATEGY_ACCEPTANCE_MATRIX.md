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


## Audit dependensi dan kesiapan pengujian — Langkah 5 (pembaruan 10 Desember 2026)

**Snapshot terbaru:** branch `main`, HEAD `3a38b0a28259faa99c400d377b4981a1b4eeda4c` (10 Desember 2026). Workflow push run `48559088303` pada commit tersebut berstatus `completed / success`. Snapshot ini menggantikan status run pasca-merge yang sebelumnya masih tercatat `IN PROGRESS`; histori audit sebelumnya tetap dapat ditelusuri melalui commit Git.

### Bukti test yang benar-benar tersedia

- Terdapat 16 file test unit dengan 148 deklarasi `@Test` pada `app/src/test`. Cakupan aktual terkonsentrasi pada fondasi Domain A/security, migrasi Room, serta app shell/navigation/theme.
- `AppDatabase.kt` mendeklarasikan Room schema version 5 dan migration 4→5; test source memuat sembilan skenario migrasi termasuk 4→5 dan fresh v5.
- PR #1 (`aac17304c737da49c5c19b3e668be31521489df3`) menjalankan `:app:testDebugUnitTest` dan `:app:assembleDebug` dengan hasil SUCCESS. Langkah validasi schema juga SUCCESS: tepat satu file Room export memiliki `database.version=5`. APK debug dan Room schema export diunggah sebagai artifact.
- Workflow otomatis telah digabung ke `main` pada merge commit `f5fd69c52138cf5fe1b6ee33b350111a75f69757`; trigger mencakup push ke main/fix/**/feature/**, pull request ke main, dan workflow_dispatch. Run push terbaru yang diverifikasi untuk HEAD `3a38b0a28259faa99c400d377b4981a1b4eeda4c` adalah `48559088303` dengan kesimpulan `SUCCESS`.
- Tidak ditemukan direktori `app/src/androidTest`; tidak ada bukti instrumentation/connected-device test atau checklist/log uji perangkat fisik yang dapat dinyatakan PASS.
- Test operasional B–H belum tersedia pada source tree. TC domain B–H adalah traceability/acceptance plan, bukan bukti implementasi maupun hasil pengujian.

### Kesiapan per milestone

| Milestone | Dependency readiness | Test readiness | Putusan |
|---|---|---|---|
| M0 | Fondasi Gradle/app shell/Room tersedia | Unit test dan debug build CI lulus pada tree PR; uji fisik belum tercatat | PARTIAL — device evidence pending |
| M1 | Fondasi bisnis/user/security; A6 `audit_logs` (M1-05) dan A7 `onboarding_progress` (M1-06) selesai | M1-05 dan M1-06 dinyatakan PASS; M1-06 commit `e72e069`, GitHub Actions #214 PASS, dan persistensi/resume setelah app ditutup-dibuka dikonfirmasi pengguna | PASS |
| M2 | Memerlukan M1 dan customer/CRM serta service category→service→variant | Test operasional B/CRM belum tersedia; dibuat saat slice B diimplementasikan | NOT READY |
| M3 | Memerlukan customer + service/catalog, M1 document-number sequence, lalu orders→order_items | Test order belum tersedia; dibuat saat slice order diimplementasikan | NOT READY |
| M4 | Memerlukan orders/order_items; workflow→stages→item-stage snapshot→events; QC/rework dan handover | DEC-092/093 sudah disahkan. Test wajib: preset Medium awal; toggle tahap oleh Owner; snapshot order lama tidak berubah setelah konfigurasi diubah; partial handover default OFF; ON hanya oleh Owner; alokasi parsial berulang/idempotent; kuantitas kumulatif tidak melebihi order; status konsisten. Test source/run belum tersedia. | NOT READY |
| M5-A | Memerlukan order/customer M3, settlement/payment, metode pembayaran, receipt snapshot/template | Test operasional finance belum tersedia; Domain D belum diimplementasikan | NOT READY |
| M5-B/C/D | M5-A dan M3; alokasi, ledger, transfer, refund, akun, expense, adjustment | TC-FIN-003–010 belum menjadi test source; Domain D belum diimplementasikan | NOT READY |
| M6 | Memerlukan DB lokal dan attachment; enkripsi/retensi perlu final sebelum release aman | Test backup/restore belum tersedia | NOT READY |
| H / Sync lanjutan | Backend, auth, deployment, API, conflict policy | TC-SYNC-001 belum executable dan bukan prasyarat M6 lokal | DEFERRED |

### Aturan pemakaian test ID

- TC-* pada matriks adalah ID keterlacakan requirement, bukan bukti test source tersedia atau sudah dijalankan.
- Test operasional B–H dibuat bertahap bersama implementasi domain masing-masing; jangan menganggapnya blocker untuk menyelesaikan audit dependency, tetapi jangan menyatakan domain test-ready sebelum test-nya ada.
- TC-SYNC-001 tetap untuk milestone H/sync mendatang; bukan acceptance M6 lokal.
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

**Batas acceptance:** akun pegawai opsional; UI login umum tidak termasuk M1-02; permission granular tetap mengikuti M1-03. TC di atas adalah kriteria yang harus diwujudkan/dieksekusi, bukan bukti implementasi atau pengujian telah lulus.

### Putusan Langkah 5

**LANGKAH 5 AUDIT: COMPLETE — PASS.** Deliverable audit dependency dan kesiapan pengujian telah lengkap; CI unit test/debug build dan schema export v5 lulus pada PR run, dan workflow otomatis sudah merged ke main. Ini bukan release PASS. Acceptance execution M0/M1 masih memerlukan uji perangkat fisik; M2–M6 tetap NOT READY sampai slice dan test operasional masing-masing diimplementasikan.

Sisa bukti readiness adalah uji perangkat fisik M0/M1, instrumentation/connected-device bila diperlukan oleh acceptance, dan test operasional tiap domain saat milestone B–H dibangun. Pada snapshot historis ini, run pasca-merge main masih berjalan. Status terkini dicatat terpisah pada Tahap 6 dan tidak mengubah hasil run historis yang telah selesai. Status acceptance milestone tetap terpisah: M0/M1 menunggu uji fisik; B–H menunggu implementasi dan test per domain. Hal ini tidak membatalkan PASS untuk deliverable audit Langkah 5.


### Addendum CI terbaru — 10 Desember 2026

Run push `48569488772` pada merge commit PR #6 `56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13` telah selesai dengan status `completed / success`. Ini adalah bukti CI untuk commit tersebut; bukan bukti uji perangkat fisik M0/M1 atau acceptance operasional B–H.


### Addendum acceptance M1-02 — keputusan Tahap 4 (DEC-091)

Tambahkan skenario berikut ke eksekusi acceptance M1-02:

| ID | Skenario | Expected result |
|---|---|---|
| TC-M1-EMP-009 | OWNER mengedit nama tampilan/telepon pegawai | Hanya `display_name` dan `phone` berubah; field ID, business_id, role, PIN/hash/salt, status, dan timestamp tidak dapat dimutasi melalui fitur ini. |
| TC-M1-EMP-010 | OWNER reset PIN pegawai aktif | PIN sementara acak; hanya hash+salt tersimpan; forced PIN change aktif; PIN hanya tampil sekali; tidak ada secret pada log/audit. |
| TC-M1-EMP-011 | Pegawai memiliki sesi aktif saat OWNER reset PIN | Seluruh sesi aktif pegawai dicabut atomik bersama update PIN; sesi lama tidak dapat melanjutkan akses terlindungi. |
| TC-M1-EMP-012 | Audit log gagal saat create/edit/deactivate/reset PIN | Seluruh mutasi akun terkait rollback; tidak ada perubahan akun tanpa audit event yang diwajibkan. |
| TC-M1-EMP-013 | Database menerima role/status/flag di luar enum/boolean | Insert/update ditolak oleh constraint database, termasuk jalur yang tidak melewati repository. |
| TC-M1-EMP-014 | Pegawai mencoba edit/reset atau akses fungsi OWNER | Ditolak di use case/repository meskipun UI dipanggil langsung. |

TC di atas adalah acceptance yang harus dibuat/dijalankan pada milestone implementasi, bukan bukti bahwa test source atau test run sudah ada/lulus. Schema export v5 dan migration test harus direkonsiliasi pada Tahap 5.


### Addendum DB-M102 — test teknis wajib Tahap 5 (DOC-023)

Tambahkan/selaraskan test DB-M102-01 s.d. DB-M102-13 pada DOC-023: invalid role/status/must_change_pin ditolak DB; composite FK session menolak business mismatch untuk user/device; deactivation/reset atomik dengan session revocation dan audit; audit failure rollback; audit event tidak mengandung PIN/hash/salt/token; update/delete audit ditolak; fresh DB dan upgrade v4→v5 memastikan trigger terpasang dan data terjaga; Room schema export cocok dengan Entity/migration dan disimpan di Git. Ini acceptance yang harus dijalankan, bukan klaim test telah lulus.


### Addendum M4 — acceptance setelah DEC-092/DEC-093

- Verifikasi preset Medium dan urutan default yang disahkan.
- Verifikasi hanya Owner dapat mengubah konfigurasi tahap dan partial handover.
- Verifikasi perubahan preset tidak mengubah snapshot workflow order yang sudah ada.
- Verifikasi partial handover OFF menolak penyerahan parsial; ON mengizinkan penyerahan bertahap dengan alokasi eksplisit.
- Verifikasi penyerahan berulang/idempotent, batas kuantitas kumulatif, retry/double tap, dan kalkulasi status order.
- Seluruh poin adalah kriteria yang harus diuji pada implementasi M4, bukan bukti test telah tersedia atau lulus.


### Acceptance khusus M1-07 — G1/G2 (DOC-044 / DEC-125)

Gunakan matriks lengkap M107-01–M107-20 pada `docs/M1_07_SETTINGS_CONTRACT_AND_ACCEPTANCE.md`. Cakupan wajib meliputi:
- G1 current + G2 version + A6 audit atomik; rollback jika salah satu write gagal.
- Append-only G2, versi lama ditutup secara derived, no-op untuk nilai canonical sama, retry/idempotency dan force close.
- Isolasi tenant pada query, FK dan actor; OWNER boleh mengubah, EMPLOYEE ditolak.
- Validasi JSON schema, default unconfigured, ukuran maksimum, tipe/waktu/hari invalid, unknown key.
- Fresh install/migration 9→10, seed seluruh tenant existing secara atomik, Room schema export, foreign_key_check, reopen/offline.
- Uji perangkat fisik: ubah jam sebagai OWNER, tolak EMPLOYEE, force-close saat simpan, restart, dan verifikasi histori.

Status semua skenario di atas: **REQUIRED — NOT YET EXECUTED**. DOC-044 adalah kontrak acceptance, bukan bukti test lulus.


## Domain B — acceptance migration v6→v7 (DOC-045 / DEC-126)

**Scope tabel yang diharapkan:** B1–B4 dan B6–B13. Tabel B5/B14/B15 wajib tidak ada pada schema hasil migration. Acceptance berikut belum dijalankan sampai ada bukti CI/instrumentation/perangkat:

- B-MIG-01 fresh v7 vs upgraded v6 schema parity (kolom, affinity, nullability, defaults, PK, UNIQUE, FK, index, trigger).
- B-MIG-02 preserve seluruh row v6; tidak ada seed pelanggan/order/service dummy.
- B-TENANT-01 cross-business FK ditolak untuk setiap parent-child B.
- B-REL-01 variant hanya dapat dipakai oleh service yang sama; B12 item adjustment hanya dapat menunjuk item dari order yang sama.
- B-CHECK-01 enum, boolean, nilai negatif, pasangan pricing mode/fee amount/basis points, follow-up status/timestamp, unit/weight rules ditolak jika invalid.
- B-CUSTOMER-01 normalisasi name/phone atomik; no auto-merge; phone nullable.
- B-ORDER-01 idempotency key + payload hash same retry dedupe; key sama dengan hash berbeda conflict; order tanpa item rollback.
- B-ATOMIC-01 header/item/adjustment/revision/A6 audit/G3 allocation transaction rollback utuh saat injected failure.
- B-REV-01 revision append-only; UPDATE/DELETE ditolak; pembayaran historis tidak berubah.
- B-INDEX-01 EXPLAIN QUERY PLAN untuk customer prefix search, customer order history, order status list, dan child FK lookup.
- B-RECOVERY-01 force-close pada batas transaksi lalu reopen menghasilkan seluruh transaksi committed atau seluruhnya rollback; tidak ada partial rows.
- B-SCOPE-01 sqlite_master allowlist membuktikan B5/B14/B15 tidak dibuat.

Semua test berstatus **NOT RUN** sampai hasil test runner dan bukti perangkat dicatat. APK build saja bukan bukti migration acceptance.


### Addendum — Domain B Room implementation handoff (DOC-046/DOC-047)

DOC-046 dan DOC-047 kini menyediakan mapping Room Entity, FK komposit, DDL referensi, trigger guard, index, dan batas transaksi untuk implementer. Ini hanya spesifikasi/handoff; seluruh test Domain B di atas tetap **NOT RUN**. M1-05 dan M1-06 sudah PASS; tidak perlu mengulang acceptance keduanya. Migration v6→v7 tetap harus menjalani acceptance Domain B tersendiri. Jangan menyatakan Domain B PASS berdasarkan dokumen atau APK build saja.


**Status koreksi:** M1-05 (A6) dan M1-06 (A7) PASS. Keduanya closed dan tidak boleh diperlakukan sebagai blocker atau diminta diuji ulang untuk memulai Domain B. Test Domain B tetap NOT RUN sampai implementasi aktual dijalankan.


## Addendum acceptance executable M5-A — 15 Desember 2026 (DEC-158)

**Status seluruh test di bawah: REQUIRED — NOT RUN sampai test source, runner result, dan bukti perangkat tersedia.** TC-FIN-001–010 tetap ID requirement tingkat tinggi; daftar berikut adalah skenario operasional yang wajib diwujudkan.

| Test ID | Skenario | Expected result |
|---|---|---|
| TC-FIN-A-001 | Fresh setup/migration membuat satu akun CASH ACTIVE default dan metode CASH aktif | Tepat satu akun default per business; tenant lain tidak terlihat |
| TC-FIN-A-002 | Owner membuat/mengubah/nonaktifkan metode pembayaran; pegawai tanpa permission mencoba | Owner berhasil; aksi tanpa permission ditolak pada use case/repository |
| TC-FIN-A-003 | Pembayaran tunai tepat nominal | D3 CONFIRMED; satu D7 PAYMENT IN; satu D8 IN; satu D4; B10 status sesuai net paid |
| TC-FIN-A-004 | Tunai dengan uang lebih dan kembalian | net_received=received-change; D7/D8/D4 hanya memakai net_received; kembalian tidak masuk saldo |
| TC-FIN-A-005 | Kembalian negatif, melebihi diterima, atau non-tunai memiliki change | Ditolak DB/domain; tidak ada posting |
| TC-FIN-A-006 | Transfer/QRIS dibuat PENDING | Tidak ada D7/D8/D4, B10 tidak berubah, PAYMENT_RECEIPT tidak dapat diterbitkan |
| TC-FIN-A-007 | Transfer/QRIS dikonfirmasi manual | D3, D7, D8, D4, settlement, A6 dan B10 konsisten dalam satu transaksi |
| TC-FIN-A-008 | Transfer/QRIS ditolak | D3 REJECTED; tidak ada posting/alokasi; retry tidak menggandakan |
| TC-FIN-A-009 | Satu metode dan multi-metode dalam satu settlement untuk satu order | Setiap D3 memiliki satu posting; jumlah D4 tidak melebihi net received/outstanding; tidak double-post |
| TC-FIN-A-010 | DP dan beberapa cicilan terpisah | Setiap pembayaran mempunyai identitas sendiri; status UNPAID/PARTIAL/PAID sesuai DEC-149 |
| TC-FIN-A-011 | Pelunasan setelah DP | B10 menjadi PAID atomik pada commit pembayaran terakhir |
| TC-FIN-A-012 | Settlement memiliki komponen PENDING dan CONFIRMED | Status OPEN; komponen CONFIRMED tetap tercatat, komponen PENDING belum posting |
| TC-FIN-A-013 | Settlement semua komponen terminal dan alokasi sah | COMPLETED; settlement tidak dapat diedit/dihapus |
| TC-FIN-A-014 | Retry key/hash sama dan key sama/hash berbeda | Replay mengembalikan hasil sebelumnya; hash berbeda menghasilkan IDEMPOTENCY_CONFLICT |
| TC-FIN-A-015 | Double tap dan concurrent confirm | Hanya satu transisi CONFIRMED, satu D7, satu D8, satu alokasi |
| TC-FIN-A-016 | Inject failure setelah insert D3, D7, D8, D4, atau update B10 | Seluruh transaksi konfirmasi rollback; tidak ada partial posting |
| TC-FIN-A-017 | Force close sebelum commit dan setelah commit | Sebelum commit rollback utuh; setelah commit seluruh hasil bertahan saat restart |
| TC-FIN-A-018 | Operasi pembayaran tanpa internet | Alur lokal tetap berfungsi; tidak memerlukan server |
| TC-FIN-A-019 | Tenant-negative untuk D1/D2/D3A/D3/D4/D7/D8 | Semua composite FK/query menolak relasi lintas business |
| TC-FIN-A-020 | Cross-customer allocation dicoba pada M5-A | Ditolak; fitur hanya aktif setelah M5-B dan approval persistennya tersedia |
| TC-FIN-A-021 | ORDER_RECEIPT dibuat untuk order unpaid/partial/paid | Source B10 tepat satu; snapshot menampilkan status pembayaran saat terbit dan bukan bukti cash receipt |
| TC-FIN-A-022 | PAYMENT_RECEIPT untuk D3 PENDING/REJECTED/CONFIRMED | PENDING/REJECTED ditolak; CONFIRMED boleh diterbitkan dan menunjuk tepat satu D3 |
| TC-FIN-A-023 | Template baru diterbitkan setelah nota lama | Nota lama tetap sama; nota baru memakai G5 version baru |
| TC-FIN-A-024 | G6 source/type mismatch atau OTHER | Ditolak CHECK/trigger; tidak ada dokumen orphan/polymorphic |
| TC-FIN-A-025 | PDF, WhatsApp intent, dan Bluetooth print | Semua menggunakan snapshot G6 yang sama; kegagalan output tidak mengulang pembayaran/dokumen |
| TC-FIN-A-026 | Printer tidak tersedia, permission Bluetooth ditolak, storage penuh | Error dapat dipulihkan; transaksi dan snapshot tetap utuh; retry memakai G6 sama |
| TC-FIN-A-027 | Migration v13→v14 dari fixture v13 dan fresh v14 | Data v13 utuh, G4/G5/G6/G14 lengkap, trigger G3 parity, foreign_key_check kosong |

**Acceptance perangkat fisik:** Lenovo Idea Tab TB336FU, RAM 4 GB. Uji cash, transfer/QRIS manual confirmation, force close/restart, offline, PDF/share intent, serta printer Bluetooth yang benar-benar digunakan. Catat model printer, Android version, APK/commit SHA, langkah, expected/actual, log, dan PASS/FAIL. Build/CI tidak menggantikan uji fisik.

**Batas cakupan:** TC-FIN-A-001–027 hanya meluluskan M5-A. M5-B harus menguji cross-order/customer/payer approval; M5-C harus menguji receivable/deposit/credit/refund; M5-D harus menguji multi-account/expense/transfer/adjustment/owner funding/cash count. Tidak ada klaim seluruh M5 lulus dari M5-A.


## Acceptance terpisah M5-B/C/D — REQUIRED, NOT RUN

ID berikut sengaja dipisahkan dari TC-FIN-A agar kelulusan M5-A tidak pernah dianggap meluluskan seluruh keuangan MVP.

### M5-B — Settlement lintas pesanan/pelanggan
| Test ID | Skenario | Expected result |
|---|---|---|
| TC-FIN-B-001 | Satu settlement mengalokasikan satu payment ke beberapa order dalam satu business | Semua alokasi sah, total tidak melebihi net received dan outstanding tiap order |
| TC-FIN-B-002 | Settlement mencakup beberapa pelanggan/debitur | Setiap D4 menunjuk order/customer yang benar; tidak ada campur tenant |
| TC-FIN-B-003 | Payer terdaftar berbeda dari pemilik order | D4 dibuat PENDING, requester tersimpan, belum masuk B10.payment_status |
| TC-FIN-B-004 | Owner menyetujui alokasi lintas pelanggan | D4 CONFIRMED, approver/time/reason/A6 tersimpan atomik, B10 dihitung ulang |
| TC-FIN-B-005 | Owner menolak alokasi lintas pelanggan | D4 REJECTED, reservasi dilepas, payment tetap tercatat dan tidak dialokasikan ke order tersebut |
| TC-FIN-B-006 | Owner adalah requester sekaligus approver | Diizinkan; requester dan approver tetap tercatat eksplisit |
| TC-FIN-B-007 | Dua approval/alokasi konkuren pada saldo payment sama | Tidak terjadi over-allocation; satu hasil konsisten |
| TC-FIN-B-008 | Retry settlement/allocation same key/hash dan different hash | Replay idempotent; hash berbeda conflict; tidak ada posting/alokasi ganda |
| TC-FIN-B-009 | Failure di tengah settlement multi-order | Seluruh state yang satu unit transaksi rollback; tidak ada partial allocation |
| TC-FIN-B-010 | Tenant-negative payer/order/debtor | FK/query menolak cross-business dan approval tidak dapat dipakai lintas tenant |

### M5-C — Piutang, deposit, kredit, dan refund
| Test ID | Skenario | Expected result |
|---|---|---|
| TC-FIN-C-001 | Credit limit 0, positif, dan NULL | Makna DEC-082 dipatuhi; over-limit ditolak kecuali Owner approval |
| TC-FIN-C-002 | Piutang dengan due date dan pembayaran sebagian | Outstanding/status dihitung dari ledger; jatuh tempo konsisten |
| TC-FIN-C-003 | Pelunasan piutang dan repayment setelah write-off | Tidak terjadi pengurangan ganda; batas outstanding dijaga |
| TC-FIN-C-004 | Write-off tanpa alasan/approval Owner | Ditolak; tidak mengubah outstanding |
| TC-FIN-C-005 | Deposit top-up dari payment CONFIRMED | D5↔D16 TOP_UP satu-ke-satu; tidak membuat D7/D8 kedua |
| TC-FIN-C-006 | Credit top-up dari payment CONFIRMED | D6↔D19 TOP_UP satu-ke-satu; tidak membuat D7/D8 kedua |
| TC-FIN-C-007 | Deposit dan customer credit digunakan untuk order | Ledger D16/D19 OUT atomik; tidak dicatat sebagai cash receipt |
| TC-FIN-C-008 | Transfer deposit/credit antar pelanggan | Owner approval, pasangan OUT/IN identik, atomik, idempotent, saldo tidak negatif |
| TC-FIN-C-009 | Refund penuh/sebagian | Hanya D12 PAID mengurangi net paid; D7/D8 OUT satu kali; tidak melebihi refundable net |
| TC-FIN-C-010 | Payment dialokasikan ke beberapa order lalu refund | Refund dipecah per payment/order; D12.order_id wajib; over-refund pasangan ditolak |
| TC-FIN-C-011 | Reversal D16/D19 | Full reversal sesuai DEC-108; satu reversal per source, amount sama, direction berlawanan |
| TC-FIN-C-012 | Force close/retry/offline saat top-up, transfer, refund | Commit penuh atau rollback penuh; saldo dapat direkonstruksi |

### M5-D — Akun, pengeluaran, modal, dan kas kecil
| Test ID | Skenario | Expected result |
|---|---|---|
| TC-FIN-D-001 | Multi-akun CASH/BANK/EWALLET/PETTY_CASH | Akun terisolasi; satu default aktif per business; saldo dari ledger |
| TC-FIN-D-002 | Saldo awal akun dan koreksi saldo awal | Opening balance tidak dihitung dua kali; koreksi melalui D8A dengan audit |
| TC-FIN-D-003 | Pengeluaran unpaid/partial/paid | D10 status berasal dari D11 CONFIRMED; unpaid tidak mengurangi saldo |
| TC-FIN-D-004 | Pembayaran pengeluaran per akun/metode | D11 CONFIRMED membuat satu D7 EXPENSE dan satu D8 OUT |
| TC-FIN-D-005 | Transfer antarakun | Satu D7 ACCOUNT_TRANSFER dan tepat dua D8 OUT/IN dengan nominal sama |
| TC-FIN-D-006 | Transfer fee | Fee tidak disamarkan sebagai transfer pokok; dicatat sebagai expense terpisah |
| TC-FIN-D-007 | Setoran/penarikan tunai dan adjustment | Source, direction, approval, reason, actor, dan audit konsisten |
| TC-FIN-D-008 | Adjustment tanpa alasan/approval atau double posting | Ditolak; hanya satu D7/D8 setelah approval |
| TC-FIN-D-009 | Modal, prive, pengembalian modal, pinjaman, repayment | Ekuitas/kewajiban tidak masuk pendapatan/biaya; repayment tidak melebihi outstanding |
| TC-FIN-D-010 | Kas kecil top-up, pengeluaran, cash count zero/surplus/shortage | Top-up sebagai transfer; variance melalui D8A CASH_VARIANCE dengan approval dan audit |
| TC-FIN-D-011 | Dua transaksi akun konkuren dan ledger reconstruction | Tidak ada lost update/negative balance; hasil sama dengan rekonstruksi ledger |
| TC-FIN-D-012 | D20 supplier payment sebelum F6 tersedia | DB guard menolak source; setelah F6 migration, FK tenant-aware dan posting diuji terpisah |

Semua test M5-B/C/D berstatus REQUIRED — NOT RUN. Tidak boleh mengubah statusnya menjadi PASS dari keberhasilan M5-A atau dari keberadaan skenario tertulis.
