# DOC-015 — Open Issues & Risk Register

**Status:** RECOVERED / INITIAL REGISTER. Prioritas merupakan triase awal; probabilitas belum dikuantifikasi.

## Skala
P1 blocker: menghambat milestone aktif/berisiko data atau security. P2 high: tutup sebelum domain dirilis. P3 medium: boleh ditunda dengan mitigasi. P4 low.

## Database dan DDL
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-DB-01 | DDL Domain A/B belum direkonsiliasi dengan Room aktual | P1 | Audit per tabel/kolom; arsip SQL jangan dieksekusi langsung |
| R-DB-02 | Konflik ERD/dictionary Domain B pada notes/preferences/follow-ups/consents/services/fees | P1 | Tetapkan kontrak tabel sebelum migration |
| R-DB-03 | Baseline aktif 178 identitas fisik (146 LOCAL+32 SERVER; 177 nama berbeda); `app_update_records` tetap kandidat dan tidak dihitung. Ownership/daftar identitas telah direkonsiliasi, tetapi detail fisik seluruh domain belum TECH-VERIFIED | P1 | Verifikasi per tabel: kolom, tipe, nullability/default, PK/FK termasuk composite tenant FK, UNIQUE/CHECK, index, referential action, serta migration. A8–A10 hanya legacy alias; G1–G3 kanonis. H-L07/H-L08 memiliki rancangan yang disetujui tetapi tetap perlu verifikasi teknis. |
| R-DB-11 | Konflik ownership cache/approval queue dan batas Domain E/H | P1 | CLOSED — owner dan daftar ERD/DD telah diselaraskan; audit field/constraints dilanjutkan pada R-DB-03 dan R-DB-09 |
| R-DB-04 | DDL services membutuhkan service_categories; dependency historis tidak lengkap | P2 | Dependency order + FK test |
| R-DB-05 | owner_name/phone berpotensi terduplikasi pada business dan user | P2 | Tetapkan source of truth |
| R-DB-06 | Timestamp ISO TEXT vs INTEGER epoch ms | P1 | Pertahankan Room Long/INTEGER sampai keputusan/migration |
| R-DB-07 | Composite tenant FK/index belum tervalidasi semua tabel | P1 | Audit relasi tenant |
| R-DB-08 | Migration destruktif berisiko hilangkan data | P1 | Migration eksplisit, backup/preflight, upgrade test |
| R-DB-09 | Rancangan kolom/PK/unique key H-L07/H-L08 telah disetujui secara konseptual; belum TECH-VERIFIED. Constraint fisik G1–G3 dan atomic sequence allocation juga belum diuji | P1 | Cocokkan definisi H-L07/H-L08 dengan sumber keputusan, lalu verifikasi seluruh tipe/nullability, PK/FK, CHECK, UNIQUE, index, tenant scope, dan perilaku runtime. Untuk G3 uji alokasi nomor atomik, period_key/reset_policy, serta larangan penggunaan ulang nomor terbit. `app_update_records` tetap kandidat deferred. |
| R-DB-12 | Domain D dan H belum diimplementasikan pada branch `main` yang diaudit: Room v4 memuat 0/26 tabel D dan 0/8 tabel H lokal; tidak ada schema/migration/backend server H. Blueprint historis D/H tidak lengkap dan sebagian telah usang terhadap keputusan final | P1 | Jangan melakukan technical verification seolah schema tersedia. Implementasikan bertahap dari kontrak final; D wajib memasukkan DEC-079–084 dan tujuh source FK. H wajib memisahkan 8 tabel lokal dan 30 tabel server tanpa FK lintas database. Setelah ada artefak, audit PK/FK/tenant, CHECK/UNIQUE/index, atomicity/idempotency, migration, dan test. |
| R-DB-13 | Rekonsiliasi identitas `business_security_settings` antara Room v4, Data Dictionary, ERD, dan Master Table Inventory | P1 | **CLOSED — DEC-085 disahkan.** Identitas A11 / Domain A / LOCAL / MVP Inti; baseline menjadi 178 (146 LOCAL + 32 SERVER; 177 nama berbeda). Detail schema fisik tetap tercakup R-DB-03 dan belum TECH-VERIFIED. |

## Kesiapan pengujian dan dependency
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-TEST-01 | Otomatisasi CI dan bukti unit test/build untuk kode Room v5 sebelumnya belum tersedia. | CLOSED — PR #1 merged ke main (10 Des 2026) | Workflow kini otomatis pada push main/fix/**/feature/** dan pull_request ke main. PR run 48553670659 SUCCESS untuk unit test dan assembleDebug; run 48556510123 pada HEAD `1a11edd431ae10396f6b906468f9fe864e1753d0` SUCCESS. R-TEST-01 CLOSED; buka kembali hanya jika CI berikutnya gagal. |
| R-TEST-02 | Room schema export v5 dihasilkan dan diverifikasi CI; instrumentation/device evidence dan test operasional B–H belum tersedia. | PARTIAL — schema export CLOSED; device/domain tests OPEN | CI memverifikasi tepat satu Room schema export dengan database.version=5 dan mengunggah artifact. Catat uji fisik M0/M1 secara terpisah; tambahkan test DAO/constraint/migration dan acceptance test per slice ketika domain terkait diimplementasikan. Jangan menganggap test B–H harus ada sebelum domainnya dibangun. |
| R-ROADMAP-01 | Konflik scope EmployeeManagementScreen/ForcePinChangeScreen terhadap Roadmap M1-02. | CLOSED — 10 Des 2026, DEC-090 | Scope disahkan: UI pengelolaan pegawai dasar dan forced PIN change masuk M1-02; akun pegawai opsional; UI login umum tetap di luar M1-02. Roadmap, Decision Register, dan acceptance matrix diselaraskan. Penutupan isu scope tidak menyatakan implementasi/test lulus. |

## Produk dan transaksi
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-PROD-01 | Acceptance per fitur belum lengkap | P1 | Tutup sebelum fitur terkait |
| R-PROD-02 | Default workflow produksi belum dipilih | CLOSED | Ditutup melalui DEC-092: preset Medium, toggle tahap oleh Owner, tanpa editor bebas MVP; verifikasi implementasi tetap pada acceptance M4 |
| R-PROD-03 | Perubahan order/harga/diskon merusak histori | P1 | Revision append-only + reason + snapshot |
| R-PROD-04 | Retry/double tap menggandakan order/kredit | P1 | Idempotency + unique constraint |
| R-PROD-05 | Handover melebihi kuantitas | P1 | Atomic allocation + validation |
| R-PROD-06 | Order/payment status tercampur | P1 | State machine terpisah |
| R-PROD-07 | Deposit/credit usage salah dihitung sebagai cash-in | P1 | Pisahkan payment, allocation, ledger, posting akun |
| R-PROD-08 | Refund/adjustment membuat saldo tidak konsisten | P1 | Reversal + approval |
| R-PROD-09 | Template baru mengubah receipt historis | P2 | Immutable receipt snapshot |
| R-PROD-10 | WhatsApp dibuka tetapi pesan belum terkirim | P2 | Status komunikasi terpisah |
| R-PROD-11 | Kredit/poin mitra double count/abuse | P2 | FEFO, idempotency, approval, anti-double-count |
| R-FIN-01 | Kontrak konseptual settlement dan identitas payer telah ditetapkan (DEC-068/079); risiko tersisa adalah validasi fisik dan perilaku transaksi | P1 | TECH-VERIFY `payment_settlements`, `payments.settlement_id` wajib, nullable `payer_customer_id` + snapshot payer, tiga tabel alokasi terpisah, cross-customer approval, composite tenant FK, UNIQUE/CHECK/index, atomicity, idempotency, dan status settlement multi-komponen. |
| R-FIN-02 | Desain header transfer deposit dan customer credit beserta pasangan ledger OUT/IN telah ditetapkan (DEC-069/080); implementasi dan constraint belum TECH-VERIFIED | P1 | TECH-VERIFY `customer_deposit_transfers`/`customer_credit_transfers`, FK penghubung pada ledger, tepat dua baris OUT/IN dengan nominal identik, same-business dan customer berbeda, larangan saldo negatif, approval, atomicity, idempotency, serta reversal tanpa penghapusan histori. |
| R-FIN-03 | Sumber koreksi rekening `account_adjustments` dan hubungan postingnya telah ditetapkan (DEC-071/081); constraint dan alur runtime belum TECH-VERIFIED | P1 | TECH-VERIFY alasan/pemohon, approval owner sebelum POSTED, tepat satu `financial_transactions` melalui `account_adjustment_id` dan satu posting rekening, tujuh-source exclusivity, audit trail, composite FK, atomicity, idempotency, serta reversal. |
| R-FIN-05 | Definisi kolom `account_transfers` kehilangan nama beberapa kolom | CLOSED — 10 Des 2026 | Spesifikasi 13 kolom telah dipulihkan dari transkrip Rancang Aplikasi Laundry (29) dan diselaraskan di Data Dictionary, ERD, serta Master Table Inventory. DDL, composite FK, CHECK/UNIQUE, index, atomicity, dan idempotency tetap diaudit sebagai gap teknis Domain D; penutupan isu ini hanya untuk pemulihan definisi kolom. |
| R-FIN-06 | Field `customers.credit_limit_amount` dan semantik 0/positif/NULL telah ditetapkan (DEC-070/082); verifikasi schema dan enforcement belum TECH-VERIFIED | P1 | TECH-VERIFY INTEGER Rupiah, default 0, nilai positif sebagai limit, NULL tanpa batas, audit perubahan before/after/aktor/waktu/alasan, penolakan over-limit default, serta exception hanya dengan approval owner dan validasi atomik. |
| R-FIN-07 | Pemetaan konseptual kas kecil dan transaksi modal/pemilik selesai melalui DEC-083/084; D22, D23, dan FK sumber ketujuh telah ditetapkan. | SPECIFICATION-RESOLVED / NOT IMPLEMENTED IN AUDITED MAIN — TECHNICAL VERIFICATION PENDING IMPLEMENTATION | Setelah implementasi D22/D23 tersedia, verifikasi DDL/Room: D22 `owner_funding_transactions` dengan lima tipe dan arah IN/OUT; D23 cash count snapshot/variance dan `account_adjustments.adjustment_category=CASH_VARIANCE`; PETTY_CASH/top-up/expense; tujuh FK sumber eksklusif dan unique source posting; approval owner; tenant-aware FK; batas repayment/capital return; saldo nonnegatif; atomicity/idempotency; audit/reversal; rollback dan rekonstruksi saldo. D23 bukan source FK finansial. Pastikan tidak ada double posting atau pencampuran pendapatan/biaya. |
| R-FIN-04 | Klasifikasi tabel D5, D6, D13–D19 sebagai MVP Inti | CLOSED | Sudah diselaraskan pada Data Dictionary; tetap periksa konsistensi bila domain D direvisi |

## Security, privacy, backup
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-SEC-01 | Parameter PBKDF2/backoff/auto-lock belum final | P2 | Threat review dan parameter test |
| R-SEC-02 | Permission hanya di UI dapat dilewati | P1 | Enforce repository/use case; negative tests |
| R-SEC-03 | Risiko kebocoran/korupsi arsip backup | P1 | SPECIFICATION-RESOLVED melalui DEC-164/166; IMPLEMENTATION/TEST OPEN: enkripsi authenticated, password lintas perangkat, manifest/checksum, FULL attachment coverage, staging/safe swap, failure preservation, dan negative tests. |
| R-SEC-04 | Log membocorkan PIN/token/PII | P2 | OPEN — redaction + audit log review; M6 wajib memastikan password backup, key material, dan isi sensitif arsip tidak pernah dicatat. |
| R-SEC-05 | Perangkat hilang/owner lupa PIN belum punya recovery final | P2 | PARTIALLY ADDRESSED — backup lintas perangkat dapat memulihkan data bila password arsip tersedia; recovery Owner PIN dan device revoke tetap OPEN dan bukan diselesaikan oleh password backup. |
| R-SEC-06 | Retensi/penghapusan PII belum final | P2 | PARTIALLY RESOLVED — retensi arsip backup ditetapkan DEC-165; retensi/penghapusan PII dan data operasional di luar backup tetap OPEN. |

## Sync dan pusat
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-SYNC-01 | Endpoint/payload/error schema belum final | P3 sampai sync | Bekukan kontrak sebelum implementasi |
| R-SYNC-02 | Last-write-wins global merusak ledger/approval | P2 | Conflict policy per entity |
| R-SYNC-03 | Pending approval dianggap approved | P1 fitur mitra | Status pending eksplisit |
| R-SYNC-04 | Timeout retry menggandakan operasi | P1 fitur sync | Stable operation ID |
| R-SYNC-05 | business_id payload dapat dimanipulasi | P1 | Tenant dari auth server |
| R-SYNC-06 | Backend/hosting/database pusat belum dipilih | P3 | Tunda hingga kebutuhan siap |

## UX/perangkat
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-UX-01 | Keyboard/insets menutupi tombol | P2 | Uji HP fisik |
| R-UX-02 | UI tablet/HP tidak adaptif | P2 | Uji ukuran dan orientasi |
| R-UX-03 | Performa buruk pada RAM 4 GB | P2 | Paging/lazy load/batasi gambar |
| R-UX-04 | Kompatibilitas printer Bluetooth | P3 | Daftar perangkat uji + fallback PDF |
| R-UX-05 | Offline/error state membingungkan | P2 | State eksplisit dan retry aman |

## Inventory dan ekspansi
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-INV-01 | FIFO vs weighted average belum dipilih | P3 | Putuskan sebelum valuation |
| R-INV-02 | Konversi satuan belum final | P3 | Unit dasar + rasio integer |
| R-INV-03 | Konsumsi chemical otomatis per kg tanpa data empiris | P3 | Jangan otomasi MVP |
| R-EXP-01 | Ekspansi kafe/resto memperlebar scope | P3 | Tetap visi jangka panjang |

## Urutan penutupan
Sebelum M2/M3: R-DB-01/02/06/07/08, R-PROD-01/03/04, R-SEC-02. Sebelum M4/M5: R-PROD-02/05/06/07/08/09/10. Sebelum implementasi/acceptance backup M6: tutup implementasi dan test R-SEC-03; pastikan kontrol redaction R-SEC-04 untuk password/key material; R-SEC-05 (recovery Owner PIN/device revoke) dan R-SEC-06 (retensi PII/data operasional) tetap menjadi risiko terpisah yang wajib ditutup sebelum rilis luas, bukan diasumsikan selesai oleh keputusan backup. Sebelum sync: seluruh R-SYNC. Sebelum inventory: R-INV. Owner/target date diisi saat isu masuk milestone; jangan mengarang penanggung jawab.


## Konfigurasi proyek
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-APP-01 | Perubahan applicationId yang sebelumnya ditandai konflik | CLOSED — pengguna mengonfirmasi nilai applicationId saat ini sudah sesuai; nilai repository dicatat di DEC-076. | Tidak ada tindakan terbuka kecuali pengguna memberi keputusan baru. |

 
## Database implementation audit — 2026-12-10
| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-DB-14 | Domain B, C, E, F, dan G belum memiliki implementasi tabel/entity pada branch main; Domain A memiliki enam entity yang terpetakan dari delapan identitas inventaris; `audit_logs` dan `onboarding_progress` belum diimplementasikan. | P1 | Pertahankan status NOT IMPLEMENTED/PARTIALLY IMPLEMENTED. Implementasi bertahap mengikuti kontrak final; audit constraint/migration setelah entity tersedia. Konflik identitas A5a telah ditutup melalui DEC-085; detail teknis A11 tetap mengikuti R-DB-03. |

| R-DB-15 | (Dibatalkan pada rekonsiliasi 2026-12-10) FK satu kolom `users.business_id` dan `registered_devices.business_id` ke root tenant `businesses(id)` sebelumnya keliru ditandai sebagai gap composite FK | CLOSED — false positive | `businesses` adalah root tenant dengan PK `id`; FK satu kolom mengikat tenant dengan benar. Relasi antarentitas anak tetap memakai composite FK. Tidak ada perubahan kode/migration diperlukan untuk temuan ini. |


## M1-02 — status setelah keputusan Tahap 4 (DOC-022 / DEC-091)

| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-M1-02-01 | Reset PIN atau perubahan akun tidak atomik dengan pencabutan sesi dan audit event | P1 | TECH-VERIFY transaksi lintas `users`, `user_sessions`, dan `audit_logs`; wajib rollback bila salah satu langkah gagal. |
| R-M1-02-02 | PIN sementara bocor melalui UI/log/crash/analytics | P1 | Implementasikan reveal satu kali, clear state, redaction, dan negative tests; tidak boleh ada plaintext/secret pada log. |
| R-M1-02-03 | CHECK role/status/boolean tidak kompatibel dengan Room/migration | P1 | Uji strategi constraint terhadap schema Room aktual, table rebuild/migration, dan jalankan negative tests sebelum implementasi. |
| R-M1-02-04 | Snapshot Room schema v5 tidak tersedia pada tree repository | P2 | Ambil artifact CI yang tepat atau generate ulang dari source, bandingkan, lalu commit snapshot yang terverifikasi. |
| R-M1-02-05 | Audit event akun tidak tersedia jika dependency `audit_logs` ditunda | P1 | Masukkan kontrak audit minimum ke slice M1-02; audit wajib atomik dengan mutasi. Seluruh platform audit tetap M1-05. |

Status di atas adalah daftar pekerjaan teknis Tahap 5, bukan klaim implementasi atau test lulus.


## M1-02 — gap setelah TECH-VERIFY Tahap 5 (DOC-023)

| ID | Gap | Prioritas | Exit evidence |
|---|---|---|---|
| R-M1-02-06 | `audit_logs` belum Room Entity/DAO; mutasi akun tidak tercatat atomik | P1 | Entity/DAO, append-only enforcement, audit transaction tests, secret-redaction tests |
| R-M1-02-07 | `users.role/status/must_change_pin` belum DB-enforced | P1 | Trigger/constraint terpasang fresh+upgrade dan negative tests lulus |
| R-M1-02-08 | Edit employee dan OWNER PIN reset belum tersedia | P1 | Repository/use case/UI + authorization/tenant/transaction tests |
| R-M1-02-09 | Schema export v5 ada di artifact CI, belum tracked pada Git | P2 | `5.json` diverifikasi dan commit ke `app/schemas` |
| R-M1-02-10 | Existing triggers (primary device/active session) belum dibuktikan pada seluruh jalur fresh/upgrade | P2 | Trigger tests fresh DB dan upgrade DB lulus |


### Penutupan keputusan bisnis MVP — Tahap 3

| ID | Isu | Status keputusan | Tindak lanjut |
|---|---|---|---|
| DEC-OPEN-01 / R-PROD-02 | Default preset workflow produksi | CLOSED — DEC-092 | Implementasi preset Medium dan snapshot workflow diverifikasi pada M4. |
| DEC-OPEN-11 | Default partial handover | CLOSED — DEC-093 | Default OFF; Owner dapat mengaktifkan. Uji otorisasi, alokasi kuantitas, idempotency, dan status pada M4. |

Penutupan keputusan bisnis tidak menutup risiko implementasi: validasi kuantitas, concurrency, idempotency, authorization, dan histori tetap wajib diuji.

## M3-B3 — Audit Remediation & Contract Gaps (2026-12-13)

| ID | Temuan / Gap | Status | Catatan & Bukti Observasi |
|---|---|---|---|
| R-M3-B3-01 | E12 trust boundary: pemanggil lokal tidak boleh memasok `synced_at` atau menulis cache tersinkron | FIXED (fail-closed) | `stageUnverifiedRule` memaksa `synced_at = NULL`; `syncCentralRule` mensyaratkan token `VerifiedPartnerProgramRuleSync` (`private` impl) dari `PartnerProgramRuleSyncAuthenticator`. Default `AppContainer` memakai `UnprovisionedPartnerProgramRuleSyncAuthenticator` (`UntrustedSyncChannel`). Protokol sync pusat E12 tetap menunggu kontrak server. |
| R-M3-B3-02 | E11 replay `sync_id` setelah `ACTIVE -> SUSPENDED`/`TERMINATED` dan `issued_at` stale | FIXED locally / CONTRACT GAP OPEN | Konsumsi `sync_id` + `issued_at` + `claims_sha256` dicatat dan diperiksa atomik pada `audit_logs` (`E11_PARTNER_ACTIVATION_SYNC`). Replay pasca-`SUSPENDED`/`TERMINATED`, reuse lintas profil/payload, dan `issued_at` non-monotonik ditolak. **Contract gap:** TTL freshness `issued_at`, `sync_sequence` monotonik pusat, dan proteksi clock-rollback perangkat belum ditetapkan di kontrak server. |
| R-M3-B3-03 | E12 P2: validasi sintaks JSON `rule_config` vs validasi field bisnis `CREDIT` | FIXED (fail-closed) / CONTRACT GAP OPEN | `PartnerProgramRuleConfigValidator` hanya memvalidasi objek JSON ketat (`SYNTAX_ONLY_UNVALIDATED`). `selectOperationalCreditRule` melewati `PartnerCreditRuleBusinessValidator`; default `AppContainer` fail-closed (`UncontractedCreditRuleBusinessValidator` -> `CreditBusinessSchemaUncontracted`). **Contract gap:** skema field bisnis `CREDIT` belum dibekukan. |
| R-M3-B3-04 | Audit akses tulis DAO E11/E12 (penghapusan bypass bridge & repository-only enforcement) | FIXED / CLOSED | Primitif `@Insert`/`@Update`/`UPDATE` serta `@Transaction execute*RawSync` di `PerfumePartnerProfileDao` dan `PartnerProgramRuleDao` berstatus `protected`, dengan guard `AND synced_at IS NULL` pada promosi E12 dan signature entity-free pada `persistNonActiveTransitionSync`. Seluruh bridge B1 (`insertSync`, `updateSync`, `updateEffectiveUntilSync`) dihapus total dari `app/src/main`. Metode tulis DAO berstatus `internal` (`final`), bertanda `@RepositoryOnlyPartnerDaoWrite` (`RequiresOptIn.Level.ERROR`), serta mensyaratkan witness `sealed interface` (`E11PartnerProfileDaoWriteAccess` / `E12PartnerRuleDaoWriteAccess`) milik privat `RoomPerfumePartnerProfileRepository` / `RoomPartnerProgramRuleRepository` (`===`). Pemisahan submodul Gradle tidak dilakukan karena `AppDatabase` + `app/schemas/.../9.json` dikunci di `:app`; sebagai gantinya `E11E12DaoWriteAccessEnforcementTest` mengaudit constant-pool, anotasi, `isSealed`, penolakan `Proxy`, dan string SQL seluruh `.class` produksi `src/main`. Test M3-B1 memakai fixture test-only `E11E12TestSqlFixture` di `app/src/test`. |
| R-M3-B3-05 | Bukti verifikasi lokal pasca-perbaikan | VERIFIED LOCALLY (no git push / CI in sandbox) | `./gradlew :app:testDebugUnitTest` lulus: 44 suite, 360 tests, 0 skipped, 0 failures, 0 errors (termasuk `E11E12DaoWriteAccessEnforcementTest`=2, `E11E12MigrationAndApiCompatTest`=25, `E11PerfumePartnerProfileRepositoryTest`=23, `E12PartnerProgramRuleRepositoryTest`=24, `PartnerProgramRuleConfigValidatorTest`=10, `M3B1MigrationAndSchemaContractTest`=5, `E12SqliteCompatibilityApiLevelsTest`=4, `domain.license.*`=41). Debug build diverifikasi via `compile_applet`. Push ke `main` / GitHub Actions tidak dijalankan dari lingkungan ini karena direktori `.git` tidak tersedia. |



## M3 — Implementation completion and remaining gates (2026-12-14)

| ID | Temuan / Gap | Status | Catatan & Tindakan |
|---|---|---|---|
| R-M3-ACCEPT-01 | M3-B8 physical acceptance on target tablet | OPEN — PENDING USER TEST | Automated CI #489 passed on commit `e0c3cd44d297fabc234befcabfb044b82cae3585`, but Lenovo Idea Tab TB336FU testing has not yet been performed. Record device/Android/build details, test IDs, expected vs actual, and evidence. Do not mark physical acceptance PASS from CI. |
| R-M3-SERVER-01 | Production license provisioning and signing-key lifecycle | OPEN — SERVER CONTRACT/IMPLEMENTATION DEPENDENCY | Android client must not fabricate production signing or provisioning. Define trusted key lifecycle and server authority before activation. |
| R-M3-SERVER-02 | Production signed credit-grant issuance and revocation | OPEN — SERVER CONTRACT/IMPLEMENTATION DEPENDENCY | Test fixtures are not production grants. Define grant issuance, verification lifecycle, revocation and synchronization. |
| R-M3-SERVER-03 | Credit restore/reversal and authoritative partner profile/rule synchronization | OPEN — SERVER CONTRACT/IMPLEMENTATION DEPENDENCY | Preserve append-only ledger and fail-closed behavior; define central approval and authenticated sync before production activation. |

**Closed implementation gate:** M3-B0–B7 automated implementation gates are complete; commit `e0c3cd44d297fabc234befcabfb044b82cae3585` passed CI run #489 ([evidence](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788)). This closes the implementation work recorded for M3-B7 only. It does not close R-M3-ACCEPT-01 or the server dependencies above.

## Addendum risiko C16 / migration v11 — 15 Desember 2026

| ID | Risiko/isu | Prioritas | Tindakan |
|---|---|---|---|
| R-M4-C16-01 | Persistent cancellation idempotency store untuk retry setelah process death. | IMPLEMENTED / CI #710 PASS; physical acceptance pending | C16 order_handover_cancellations tersedia pada Room v11 dan dipakai repository; uji upgrade database v10 nyata serta uji fisik tetap wajib. |
| R-M4-C16-02 | Composite FK tenant-aware C16 ke C11 dan A2. | CLOSED — parent candidate keys tersedia; automated migration/constraint tests included in CI #710 | Pertahankan negative tests lintas tenant dan cek foreign_key_check saat physical acceptance. |
| R-M4-C16-03 | Alokasi versi migration Domain D/G setelah C16. | CLOSED — DEC-155 applied | C16 v10→v11; Domain D v11→v12; Domain G1/G2 v12→v13. Migration v1→v10 tetap immutable. |

Disposition: DEC-155/156 implemented in Room v11; CI #710 SUCCESS. Implementation risks R-M4-C16-01/02/03 are closed or implementation-complete as noted; physical migration/device acceptance remains OPEN.
