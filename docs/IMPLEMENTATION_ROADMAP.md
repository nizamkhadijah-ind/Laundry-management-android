# Roadmap Implementasi

**Status:** roadmap kerja bertahap; status tiap milestone mengikuti bukti implementasi, CI, dan uji perangkat pada tabel status masing-masing. M3-B0–B7 telah selesai pada sisi implementasi/automated CI; M3-B8 physical acceptance masih PENDING.  
**Prinsip:** satu milestone kecil, build dan uji perangkat fisik, audit hasil, baru lanjut.

## Gerbang umum setiap milestone

Milestone hanya dapat dinyatakan lulus jika:
1. Ruang lingkup dan kriteria penerimaan terpenuhi.
2. Diff GitHub tidak mengandung perubahan di luar tujuan tanpa alasan.
3. Build dan test yang relevan benar-benar dijalankan dan hasilnya tersedia.
4. Migration aman serta tidak menghilangkan data.
5. Alur utama diuji pada perangkat Android fisik.
6. Tidak ada bug blocker atau risiko keamanan kritis yang belum diselesaikan.

Laporan AI Studio bukan bukti tunggal. Verifikasi dilakukan dari kode, hasil CI, dan pengujian perangkat.

## M0 — Fondasi proyek Android

**Tujuan:** membuat aplikasi Android minimal yang dapat dibangun dan dijalankan.

Ruang lingkup:
- Konfigurasi Android Gradle project dan application ID yang disepakati saat pembuatan proyek.
- Kotlin, Jetpack Compose, Material 3.
- Tema terang (baseline UI/UX saat ini). Dark/System tidak menjadi kriteria M0 sampai ada keputusan produk eksplisit.
- Navigasi dasar dan struktur package awal.
- Penanganan state loading, empty, dan error sederhana.
- Konfigurasi GitHub Actions untuk build debug.
- README petunjuk build dan instalasi.

Tidak termasuk:
- Database bisnis lengkap.
- Login server.
- Sinkronisasi.
- Fitur pesanan atau keuangan.

Kriteria penerimaan:
- Debug APK berhasil dibangun oleh CI.
- Aplikasi dapat dipasang dan dibuka pada perangkat fisik.
- Navigasi dasar tidak crash.
- Tema dan orientasi/responsivitas dasar berfungsi.
- Tidak ada rahasia atau signing key dalam repository.

Uji fisik:
- Install bersih.
- Buka/tutup aplikasi.
- Restart perangkat.
- Navigasi dasar.
- Rotasi/perubahan ukuran jika perangkat mendukung.

## M1 — Database lokal dan identitas

**Tujuan:** mengimplementasikan Domain A ERD secara bertahap, tanpa membuat seluruh 10 tabel sekaligus.

**Acuan desain:** [ERD Induk Final](./ERD_INDUK_FINAL.md) dan [Kamus Data Kelompok A](./DATA_DICTIONARY_GROUP_A.md). ERD Induk adalah rancangan konseptual keseluruhan; implementasi hanya mengambil tabel sesuai milestone dan tidak boleh menebak detail fisik yang belum ditetapkan.

### Hasil audit M7-01 — 27 Desember 2026

**Status: AUDIT CURRENT-STATE SELESAI; IMPLEMENTASI INTEGRASI BELUM SIAP.** Pemeriksaan dilakukan terhadap source code default branch Zamira Wash dan repository Platform Administrator App. Tidak ada kode aplikasi yang diubah dalam audit ini.

#### Fondasi yang dapat digunakan kembali di Zamira Wash
- BusinessEntity / tabel businesses: sudah menyimpan central_business_id, business_status, registration_status, dan identity_verified_at.
- BusinessRepositoryImpl dan OnboardingRepositoryImpl: pembuatan bisnis/pemilik lokal sudah tersedia.
- RegisteredDeviceEntity / DeviceRepositoryImpl: registrasi perangkat lokal dan device status sudah tersedia.
- LicenseCacheEntity, H2LicenseVerificationService, H2ClaimsValidator, H2JcsCanonicalizer, H2SignatureVerifier, dan RoomH2LicenseProvisioningService: trust boundary verifikasi lisensi ECDSA/JCS, penyimpanan cache, binding bisnis, dan pemeriksaan offline sudah tersedia.
- E11–E15: profil mitra, lot kredit, ledger transaksi, alokasi penggunaan, validasi grant, expiry, dan FEFO sudah tersedia; jangan dibuat ulang.
- OnboardingProgress* adalah checklist onboarding operasional, bukan registrasi tenant platform.

#### Gap/blocker yang terbukti
1. OnboardingRepositoryImpl membuat bisnis baru dengan centralBusinessId = null, businessStatus = ACTIVE, dan registrationStatus = LOCAL_ONLY. Dengan demikian, setup awal saat ini mengaktifkan bisnis lokal tanpa persetujuan platform.
2. RegistrationStatus baru mencakup LOCAL_ONLY, PENDING, VERIFIED, dan REJECTED; belum ada alur status registrasi lengkap yang terikat request/response platform.
3. OnboardingViewModel/SetupScreen menangani setup bisnis dan owner lokal; belum ada form pendaftaran platform, QR Request, QR Response scanner, atau state aktivasi pending.
4. Manifest Zamira Wash tidak mendeklarasikan permission kamera dan Gradle tidak menunjukkan dependency scanner QR; belum ada bukti implementasi pemindaian QR pada aplikasi produk.
5. H2 remote license source masih UnprovisionedH2LicenseRemoteSource; dokumentasi dan implementasi menyatakan endpoint/kontrak sinkronisasi lisensi pusat belum tersedia. LicenseStatusViewModel hanya read-only.
6. license_cache adalah cache/verifikasi lisensi, bukan bukti bahwa QR activation workflow sudah tersedia.
7. E11–E15 adalah partner-credit ledger; bukan subscription SaaS dan bukan registrasi tenant platform.

#### Ketergantungan lintas repository: Platform Administrator App
- Dokumen Admin App mencatat LAUNDRY_MANAGEMENT sebagai DISABLED_PENDING_CONTRACT; adapter Laundry tidak boleh menerbitkan QR sebelum kontrak produk diverifikasi.
- docs/05-API-CONTRACT.md Admin App menyebut model Laundry STANDARD_SUBSCRIPTION dan PERFUME_PARTNER_CREDIT, serta memisahkan subscription dari credit management.
- Source path core/qr, feature/qrissuer, dan feature/tenants pada default branch saat audit masih berupa placeholder .gitkeep; belum ada implementasi QR issuer/tenant UI yang dapat dipakai untuk Laundry.
- Karena itu, integrasi produksi tidak dapat dianggap selesai hanya dengan menambah scanner di Zamira Wash. Kontrak QR Laundry harus dipastikan kompatibel dengan adapter dan license issuer Admin App.
- Keputusan identitas tenant telah ditetapkan mengikuti POS: Zamira membuat UUID tenant_id lokal yang stabil dan menyimpannya sebagai businesses.id; nilai yang sama dikirim pada QR Request. Admin App mempertahankan tenant_id tersebut dan membuat centralBusinessId internal terpisah (tenants.id pada database Admin App). Setelah QR Response sah diterima, Zamira menyimpan centralBusinessId pada businesses.central_business_id. businesses.id tidak boleh ditimpa. Kontrak Admin App telah diperbarui untuk menerima tenant_id produk hanya melalui QR Request yang tervalidasi; UI Admin App tidak boleh membuat atau mengetik tenant_id bebas.

#### Koreksi aturan komersial yang mengikat
- Demo Premium 14 hari berlaku untuk kedua model setelah lisensi demo yang sah diterima.
- Grace period 30 hari hanya berlaku bagi laundry umum setelah langganan berbayar berakhir. Berakhirnya demo bukan pemicu grace period.
- Laundry parfum tidak memiliki grace period saldo kredit. Saat tidak ada lot kredit eligible, order baru dikunci; data, histori, backup, dan export tetap tersedia.
- Kredit mitra diberikan per lot, mengikuti expiry 12 bulan dan FEFO sesuai aturan E11–E15/Admin App. Tidak ada konsumsi kredit untuk model subscription.

#### Matriks requirement → fondasi/gap
| Area | Fondasi yang ada | Gap M7 |
|---|---|---|
| Tenant/business | businesses, owner setup, stable local UUID | QR registration approval, centralBusinessId mapping, status transition |
| Device | registered_devices, local app-installation ID | Device ID dan binding yang cocok dengan kontrak QR Admin |
| QR request | Belum ditemukan | Payload canonical, challenge, request ID, expiry, replay/idempotency |
| QR response | H2 signature verifier untuk signed claims | Adapter QR Laundry, response binding dan scanner |
| License | H2 cache, ECDSA/JCS, offline evaluator | Issuer Admin, trial/subscription lifecycle, activation handoff |
| Subscription | Tidak ditemukan lifecycle SaaS produk lengkap di source | Entitlement umum, trial 14 hari, paid lifecycle, grace 30 hari |
| Partner credit | E11–E15 lengkap sebagai fondasi lokal | Admin credit grant/reconciliation dan signed proof kontrak lintas app |
| Recovery/security | Database backup dan trust boundaries eksisting | Reissue, device replacement, revoked/expired/replay acceptance |

**Exit gate M7-01:** PASS untuk pemetaan current-state dan reuse/gap. M7-02 boleh dimulai: pola identitas tenant telah dikonfirmasi mengikuti POS dan kontrak Tenant Registry Admin App telah diperbarui. Final byte-level QR payload/signature tetap menjadi prasyarat M7-03/M7-04, bukan penghalang M7-02. Tidak ada perubahan schema yang dibenarkan sebelum kebutuhan dibuktikan.
### Urutan sub-milestone

| Sub-milestone | Tabel | Ruang lingkup |
|---|---|---|
| M1-01 | `businesses` | Fondasi Room, identitas usaha lokal, repository, validasi satu usaha utama, transaksi update atomik, dan migration awal. |
| M1-02 | `users` | Akun OWNER/EMPLOYEE, relasi tenant ke `businesses`, pembuatan akun OWNER melalui repository, validasi enam digit PIN, KDF dengan salt acak per pengguna, verifikasi PIN, UI pengelolaan pegawai dasar, dan alur forced PIN change. UI login umum tetap di luar cakupan M1-02. |
| M1-03 | `user_permissions` | Izin individual, default-deny untuk tindakan yang dilindungi, unique per business/user/permission, dan pemeriksaan izin di domain/repository. |
| M1-04 | `registered_devices`, `user_sessions` | Identitas instalasi perangkat lokal, satu perangkat utama pada MVP, sesi multi-pengguna, lock/resume, auto-lock, dan pergantian pengguna. Sebelum implementasi, spesifikasi harus menetapkan alur masuk/login umum dan pergantian pengguna yang menggunakan sesi; UI login umum tidak termasuk M1-02 dan tidak boleh diasumsikan sudah dirancang hanya dari keputusan DEC-090. |
| M1-05 | `audit_logs` | Audit append-only untuk tindakan penting; actor, approver, alasan, dan correlation ditelusuri sesuai keputusan autentikasi/approval. Rahasia autentikasi tidak boleh masuk log. |
| M1-06 | `onboarding_progress` | Progres pengaturan awal yang dapat dilanjutkan dan disimpan lokal. |
| M1-07 | `business_settings`, `business_setting_versions` | Pengaturan terstruktur per key dan versi historis immutable; perubahan konfigurasi tidak menimpa histori. |
| M1-08 | `document_number_sequences` | Alokasi nomor dokumen yang atomik, unik per usaha/jenis/periode, dan tidak menggunakan ulang nomor yang sudah diterbitkan. |

### Kontrak rinci M1-07 dan M1-08 (DOC-044 / DEC-127)

**M1-07 — G1/G2, Room 12→13 (urutan aktif pasca-DEC-157/158/162; mapping Room 11→12 di catatan historis telah superseded)**
- Setting key aktif hanya `business.operating_hours` (JSON). Default `{"schema_version":1,"configured":false,"days":{}}` berarti belum dikonfigurasi.
- Nama/alamat/telepon/timezone usaha tetap milik A1; timezone memakai `businesses.business_timezone`. Security/session tetap A11/A4; workflow produksi C1/C2; template nota G4/G5; nomor dokumen G3 bukan M1-07.
- Hanya OWNER aktif tenant dapat mengubah. Employee tidak dapat menulis setting.
- Setiap perubahan nilai efektif menambah G2; nilai canonical yang sama adalah no-op.
- G2 immutable/append-only. Penutupan versi lama dihitung dari `effective_from` versi berikutnya, bukan UPDATE row lama.
- G1 current + G2 history + A6 audit event (bila A6 tersedia) commit atomik.
- Jam operasional pada M1-07 hanya informasi; tidak memblokir order dan tidak memicu reminder otomatis.

**M1-08 — G3, Room 7→8 (DEC-127/128/135/136)**
- Component A hanya G3: `document_number_sequences`, Room Entity/DAO, shared trigger installer, allocator primitive dalam caller-owned transaction, migration v7→v8, schema export v8, dan automated G3 tests.
- G3 trigger menegakkan prefix/padding/period/type, config freeze lintas periode, identity immutable, monotonic counter, larangan delete/reset, dan overflow sentinel. Long.MAX_VALUE adalah sentinel exhausted; nomor maksimum yang diterbitkan Long.MAX_VALUE-1.
- Migration v7→v8 G3-only; tidak membuat H2/E11–E15. Fresh-v8 dan upgraded-v7 wajib parity. Riwayat migration v1–v7 tidak boleh diubah.
- Component B (idempotency, entitlement, partner credit, order inserts, audit) berada pada transaksi order M3 yang terpisah. Untuk retry, cek idempotency setelah otorisasi actor/session/tenant/permission tetapi sebelum entitlement/credit checks.
- Alokasi G3 dan insert source document wajib satu transaksi; detail schema, trigger, allocator, overflow, rollback, concurrency dan 18 acceptance cases ada di [M1-08 Document Number Sequence Contract](./M1_08_DOCUMENT_NUMBER_SEQUENCE_CONTRACT.md).
- G4/G5 dan G6+ tetap mengikuti milestone nota/operasional terkait, bukan dipaksakan masuk M1-07/M1-08.

Detail key, schema JSON, transaksi, migration, dan 20 acceptance test M1-07 ada di [DOC-044](./M1_07_SETTINGS_CONTRACT_AND_ACCEPTANCE.md).

**Prerequisite:** M1-07 baru boleh dimulai setelah M1-05 (audit A6) dan M1-06 (onboarding A7) dinyatakan PASS sesuai acceptance masing-masing. M1-07 tidak boleh menjadi jalan pintas untuk menutup atau melewati gate tersebut.

### Klarifikasi dependency M1-02 terhadap M1-04

DOC-023 / DEC-091 menetapkan bahwa M1-02 memakai user_sessions dan registered_devices sebagai dependency teknis minimum untuk validasi session lease, pencabutan sesi saat reset/nonaktif, dan audit actor/device. Penempatan tabel pada M1-04 tetap menunjukkan kepemilikan implementasi penuh lifecycle perangkat, login umum, lock/resume, dan pergantian pengguna. Karena itu:
- M1-02 boleh menggunakan fondasi session/device minimum yang telah tersedia dan hanya menambah kebutuhan yang disetujui DEC-091.
- Jika fondasi minimum belum tersedia pada baseline implementasi, dependency tersebut harus diselesaikan sebagai prerequisite terkontrol sebelum M1-02, bukan membuat implementasi sesi kedua.
- UI login umum, manajemen multi-device, dan lifecycle penuh tetap M1-04.
- Pemakaian dependency pada M1-02 tidak berarti M1-04 telah selesai atau seluruh tabelnya lulus TECH-VERIFY.

### Batas cakupan M1-02 — akun pegawai

- Pemilik dapat mengelola akun pegawai dasar: membuat akun, mengubah data yang diizinkan, mengaktifkan/menonaktifkan akun, dan mengatur ulang PIN sesuai kontrak keamanan yang berlaku.
- Forced PIN change wajib dijalankan ketika akun ditandai harus mengganti PIN; pengguna tidak boleh melewati gerbang ini untuk masuk ke alur aplikasi yang dilindungi.
- Akun EMPLOYEE bersifat opsional; onboarding usaha tidak mewajibkan pembuatan pegawai.
- Cakupan ini tidak mencakup UI login umum, permission granular baru di luar M1-03, manajemen multi-perangkat, atau autentikasi server.
- Detail acceptance dan keputusan persetujuan tercatat pada DEC-090 serta Test Strategy Acceptance Matrix.

### Catatan audit slice M1-02 — DOC-020/DOC-021

M1-02 telah dipilih sebagai slice audit aktif pada Tahap 2. Audit source Tahap 3 menemukan bahwa mutasi pegawai saat ini bergantung pada `user_sessions` dan `registered_devices`, yang pada urutan tabel roadmap berada di M1-04. Urutan ini harus diselaraskan pada Tahap 4 sebelum slice dinyatakan siap. Audit juga menemukan gap source untuk edit data pegawai dan reset PIN oleh OWNER, serta schema export Room v5 yang belum terlacak pada tree `main`. Rincian dan status blocker ada pada DOC-021. Catatan ini tidak mengubah scope DEC-090, tidak memindahkan seluruh M1-04 ke M1-02, dan tidak mengizinkan implementasi sebelum TECH-VERIFY Tahap 5.

### Aturan implementasi M1

- Semua tabel Domain A diklasifikasikan sebagai MVP Inti pada ERD Induk, tetapi dibuat berurutan sesuai dependensi dan kapasitas pengujian.
- Semua tabel lokal milik usaha membawa `business_id`; relasi antartabel satu usaha wajib menjaga tenant boundary melalui composite foreign key sesuai spesifikasi fisik yang telah diverifikasi.
- Setiap tabel induk yang direferensikan secara komposit harus menyediakan unique key yang cocok. Jangan mengasumsikan FK hanya dari diagram konseptual.
- UUID v4 disimpan sebagai TEXT; timestamp sebagai UTC Unix milliseconds; enum divalidasi; boolean SQLite disimpan sebagai 0/1.
- Room schema version harus dinaikkan setiap kali skema berubah. Tambahkan migration eksplisit dan uji dari versi sebelumnya; destructive migration dilarang.
- Jangan mengimplementasikan tabel Domain B–H selama M1 hanya karena tabel tersebut tercantum pada ERD Induk.
- M1-02 mencakup UI pengelolaan pegawai dasar dan forced PIN change sesuai DEC-090. UI login umum, sinkronisasi server, dan multi-perangkat tetap di luar cakupan M1-02.
- PIN tidak boleh disimpan sebagai teks biasa atau hash cepat. Algoritma, versi, parameter, dan waktu derivasi harus dipertimbangkan; benchmark dilakukan pada perangkat Android sasaran.
- Operasi yang melibatkan beberapa tabel harus atomik. Nomor dokumen dan penyimpanan transaksi nantinya harus berada dalam transaksi database yang sama.
- Audit dan approval harus membedakan pemohon dari penyetuju; persetujuan terikat pada tindakan spesifik, bukan membuka akses umum.
- Pertahankan satu OWNER aktif minimal per usaha. Penonaktifan akun tidak boleh membuat usaha kehilangan seluruh akun OWNER aktif.

### Status M1 saat ini

- **M1-01:** kode dan hardening telah diaudit pada commit `052ea98785aaf339bf33436f5bd3485488c09089`; laporan lokal yang diberikan menyebut 33 unit test lulus dan Debug APK terbangun. Ini bukan bukti CI GitHub. Uji fisik pasca-perubahan masih harus dikonfirmasi.
- **M1-02:** alur fungsional employee onboarding/forced PIN change telah diuji pengguna (E01–E11); audit event DEC-091 tetap OPEN sampai A6 diintegrasikan pada M1-05.
- **M1-03/M1-04:** fondasi permission, perangkat, sesi, dan switch-user telah diuji sesuai hasil yang dilaporkan pengguna.
- **Langkah berikutnya:** M1-05 — `audit_logs`, mengikuti DOC-041. M1-02 audit compliance tidak dinyatakan lulus sebelum event akun tersimpan atomik.

## M2 — Pelanggan, CRM dasar, dan katalog layanan

Ruang lingkup:
- Profil pelanggan; nomor member opsional yang ditetapkan manual oleh Owner sesuai DEC-139.
- Nama/nomor telepon tidak diperlakukan sebagai unique key.
- Catatan, preferensi, tindak lanjut, dan persetujuan komunikasi.
- Kategori layanan, layanan, varian, biaya tambahan.
- Arsip/nonaktif untuk master yang sudah dipakai transaksi.
- Pencarian dan pagination.

Kriteria penerimaan:
- Pelanggan tanpa nomor telepon dapat dibuat.
- Duplikasi nama/telepon tidak menyebabkan penggabungan otomatis.
- Perubahan katalog tidak mengubah histori transaksi.
- Data CRM terhubung ke profil pelanggan yang sama.
- Pencarian dan daftar tetap responsif pada dataset uji.

Uji fisik:
- Tambah/edit/arsip pelanggan.
- Pelanggan tanpa nomor telepon.
- Nama dan nomor telepon duplikat.
- Tambah/edit/nonaktifkan layanan.
- Tutup paksa dan restart.

## M3 — Pesanan dan aturan transaksi

Dokumen normatif M3: [Business Rules & Functional Specification](./M3_BUSINESS_RULES_FUNCTIONAL_SPECIFICATION.md), [Physical Database Specification](./M3_PHYSICAL_DATABASE_SPECIFICATION.md), [Data Dictionary Orders](./M3_DATA_DICTIONARY_ORDERS.md), [Transaction Calculation Contract](./M3_TRANSACTION_CALCULATION_CONTRACT.md), [Test Strategy & Acceptance Matrix](./M3_TEST_STRATEGY_ACCEPTANCE_MATRIX.md), dan [Migration & Compatibility Plan](./M3_MIGRATION_COMPATIBILITY_PLAN.md).

Ruang lingkup:
- Buat pesanan dengan beberapa baris layanan.
- Kiloan dan satuan.
- Berat aktual presisi; berat tagih terpisah bila ada pembulatan kebijakan.
- Harga/kuantitas/biaya/discount dan snapshot.
- Nomor pesanan G3 yang unik dan tidak digunakan ulang.
- Revisi pesanan dengan alasan dan histori.
- Konsumsi satu kredit FEFO untuk setiap order berhasil pada mode mitra parfum; mode langganan unlimited tidak mengonsumsi kredit.
- Idempotensi untuk mencegah pesanan ganda.

Kriteria penerimaan:
- Perhitungan nominal deterministik dan tidak memakai floating point.
- Harga lama tidak berubah setelah master diubah.
- Simpan ulang/retry tidak menggandakan pesanan.
- Koreksi menyimpan before/after, aktor, waktu, dan alasan.
- Tidak ada nilai transaksi negatif yang tidak sah.

Uji fisik:
- Pesanan kiloan desimal dan satuan.
- Multi-item.
- Harga override dan diskon sesuai izin.
- Gangguan aplikasi saat penyimpanan.
- Tekan simpan berulang dan pastikan tidak ada duplikasi.

## M4 — Produksi, QC, insiden, dan serah terima

**Kontrak dokumen M4:** DOC-048 (Business Rules & Functional Specification), DOC-049 (Data Dictionary Finalization), DOC-050 (Physical Database Finalization), DOC-051 (Migration & Compatibility Plan), dan DOC-052 (Test Strategy & Acceptance Matrix). Gunakan juga DOC-029/DOC-036/DOC-037 sebagai spesifikasi fisik dan keputusan teknis pengikat.

Ruang lingkup M4 Core:
- C1–C8 dan C11–C15 (13 tabel LOCAL).
- Workflow Medium default dengan urutan DEC-092/150; Owner dapat enable/disable pre-handover stage untuk order baru. M4 hanya menyediakan Medium; Simple/Detailed ditunda setelah initial MVP oleh DEC-153. HANDED_OVER adalah stage system-managed.
- Task/assignment, event tahapan append-only, QC per item dan attempt history, insiden/event, rework.
- Packing/ready gate dan serah terima penuh.
- Partial handover OFF secara default; Owner dapat mengaktifkan sesuai DEC-093.
- Domain C tidak menulis ledger Domain D/E. Full handover menghasilkan fakta durable untuk rekonsiliasi Domain E; partial handover tidak eligible poin. Grant aktual ditunda ke milestone Domain E loyalty setelah MVP awal sesuai DEC-147; tabel/rule tetap MVP Lanjutan.
- C9/C10 (storage location) tetap MVP Lanjutan, bukan M4 Core.
- Foto/lampiran insiden tidak masuk M4 Core; belum ada kontrak storage, retention, backup, offline dan lifecycle file yang disetujui.

Kriteria penerimaan:
- Snapshot order lama tidak berubah setelah konfigurasi workflow diedit.
- Stage/event, incident/event, QC/finding, dan handover/detail atomik serta dapat ditelusuri.
- Rework memiliki tepat satu sumber (incident XOR QC) dan tetap pada order/item asal.
- Packing menolak required pre-handover stage belum selesai (HANDED_OVER dikecualikan), QC FAIL yang belum didisposisi, active rework, dan incident yang memblokir.
- Handover menggunakan gram aktual untuk KG dan integer quantity untuk layanan non-KG; agregat tidak melebihi sisa. Stage HANDED_OVER maju hanya dari transaksi C11/C12 dan tidak menjadi gate sebelum handover.
- Payment override hanya OWNER aktif dengan reason; payment gate tidak menganggap offline sebagai bukti lunas.
- Full handover mengubah status melalui kontrak Domain B dan menyimpan fakta yang dapat diproses Domain E idempotently; partial tidak eligible poin. M4 tidak mengklaim grant; earning poin pelanggan/mitra tidak tersedia pada rilis MVP awal dan menunggu milestone Domain E sesuai DEC-147.
- C tidak mengubah saldo/ledger D atau E.

Uji fisik:
- Alur produksi normal, QC FAIL → rework → QC PASS.
- Coba skip required stage, duplicate task assignment, incident/reopen, dan packing gate.
- Handover KG dan non-KG, partial OFF/ON, override Owner, serta dua aksi handover bersamaan.
- Force close/restart di antara perubahan state dan saat offline; retry dengan idempotency key/payload yang sama tidak menggandakan task, QC, incident, rework, atau handover (DEC-146).
- Uji tahap HANDED_OVER: partial → IN_PROGRESS, full → COMPLETED, cancel full handover → REOPENED bila kuantitas aktif turun di bawah penuh.
- DEC-154: upgrade v9→v10 ditolak atomik bila masih ada order aktif; selesaikan/batalkan order aktif pada versi v9 dan verifikasi backup sebelum upgrade.
- Uji akun Owner/Cashier/Production serta histori setelah aplikasi dibuka kembali.

**Migration M4:** Domain C awal (C1–C8/C11–C15) menggunakan Room v9→v10 sesuai DOC-051 dan DEC-154. Migration lanjutan v10→v11 khusus C16 `order_handover_cancellations` (DEC-156); C16 tidak digabung ke v9→v10. Baseline Room aktif kini v11. Migration v1→v11 bersifat immutable dan tidak boleh diubah/di-renumber. Gate upgrade v9→v10 untuk order aktif tetap wajib diuji sesuai DEC-154; acceptance v10→v11 diuji terpisah sesuai DEC-156.

## M5 — Keuangan MVP dan nota (sub-milestone bertahap)

Cakupan keuangan komprehensif sudah disetujui sebagai MVP. Agar tidak membangun seluruh kompleksitas sekaligus, implementasi dibagi menjadi sub-milestone tanpa memindahkan fitur yang sudah disetujui ke roadmap pasca-MVP.

### M5-A — Pembayaran dasar dan nota
- Metode pembayaran yang dapat dikonfigurasi pemilik.
- Tunai/non-tunai; konfirmasi manual; satu metode atau gabungan.
- DP, pembayaran sebagian, pelunasan, histori dan nota.
- Status belum bayar/sebagian/lunas; izin serah-terima belum lunas sesuai hak akses.
- Nota historis mempertahankan snapshot template.

### M5-B — Pembayaran lintas pesanan/pelanggan
- Satu proses pembayaran dapat mencakup beberapa pesanan dan pelanggan.
- Payer pihak ketiga didukung; payer harus berbeda secara eksplisit dari pemilik tagihan.
- Alokasi per order/customer harus atomik, idempotent, dan tidak melebihi jumlah bersih diterima.
- Pembayaran campuran harus memiliki satu identitas proses settlement yang mengelompokkan tiap instrumen/metode.

### M5-C — Piutang, deposit, saldo titipan dan refund
- Piutang per pelanggan/order, batas kredit, jatuh tempo, pengingat, pembayaran sebagian/lunas, write-off owner-approved.
- Deposit sukarela dan saldo titipan dari kelebihan pembayaran dipisah; keduanya tidak kedaluwarsa otomatis.
- Penggunaan deposit/saldo titipan ke satu atau banyak pesanan.
- Refund penuh/sebagian, pengembalian deposit, dan transfer deposit/saldo titipan antar pelanggan dengan approval owner dan debit-kredit atomik.

### M5-D — Akun keuangan dan pengeluaran
- Multi-akun kas/bank/e-wallet, saldo awal, riwayat mutasi.
- Pengeluaran operasional dan pembayaran pengeluaran.
- Transfer antar-akun, setoran tunai ke bank, penarikan tunai dari bank.
- Koreksi saldo melalui adjustment/reversal beralasan dan audit; dilarang edit saldo langsung.

Kriteria penerimaan lintas M5:
- Pembayaran aktual tidak tercampur dengan deposit/saldo titipan/kredit pelanggan.
- Payer dan pemilik tagihan selalu dapat dibedakan.
- Tunai mencatat uang diterima dan kembalian; non-tunai hanya diposting setelah verifikasi.
- Penggunaan saldo bukan penerimaan kas baru.
- Alokasi tidak melebihi dana atau kewajiban; transfer internal seimbang.
- Tidak ada duplikasi saat retry/double tap.
- Kegagalan salah satu posting/alokasi membatalkan seluruh transaksi terkait.
- Semua koreksi/refund/write-off mencatat alasan, aktor, waktu, dan referensi transaksi asal.

Uji fisik:
- Tunai dengan kembalian; transfer/QRIS manual.
- DP, cicilan, pelunasan, beberapa metode dalam satu proses.
- Pembayaran satu transaksi untuk beberapa order dan beberapa pelanggan, termasuk pembayar pihak ketiga.
- Deposit dan saldo titipan: top-up, penggunaan, refund, transfer antar pelanggan.
- Piutang: limit, jatuh tempo, pembayaran sebagian, write-off, pembayaran kembali.
- Multi-akun, pengeluaran, transfer kas-bank, setoran/penarikan dan koreksi.
- Simulasikan force close/offline/retry pada setiap alur atomik.
- Bagikan/simpan/cetak nota sesuai perangkat yang tersedia.

**Gerbang teknis:** sub-milestone M5-B/C/D tidak boleh dimulai sebelum gap schema pada Domain D ditutup di Data Dictionary, ERD, dan Physical Specification.

## M6 — Backup, pengingat, dan laporan dasar

M6 dibagi menjadi **tepat empat bagian** berdasarkan dependency teknis. Urutan bagian wajib dipertahankan; jangan menggabungkan atau menambah bagian tanpa keputusan baru.

### M6-01 — Backup Lokal dan Fondasi Pemulihan
- Backup manual dan otomatis lokal.
- FULL backup memuat database Room, metadata, seluruh attachment ACTIVE, dan manifest.
- Backup otomatis maksimal 7 arsip harian di penyimpanan privat aplikasi.
- Backup manual diekspor melalui SAF dan tidak ikut retensi otomatis.
- Arsip memakai password buatan pengguna, AES-256-GCM, PBKDF2-HMAC-SHA256, salt/nonce unik, format versioned, manifest, dan checksum.
- Parameter iterasi KDF wajib ditentukan melalui benchmark pada perangkat Android minimum.
- Backup gagal tidak boleh mengganti/menghapus backup valid terakhir. Jika ada attachment ACTIVE MISSING/tidak dapat diverifikasi, FULL backup gagal secara jelas.

### M6-02 — Restore dan Pemulihan Aman
- Validasi password, autentisitas, manifest, checksum, versi format, versi schema, dan kelengkapan attachment sebelum aktivasi.
- Restore schema sama atau lebih lama hanya jika seluruh migration tersedia; schema lebih baru/migration tidak tersedia ditolak.
- Restore ke staging/temp, verifikasi DB dan attachment, lalu swap aman/atomik bila memungkinkan.
- Kegagalan pada tahap apa pun mempertahankan database aktif sebelumnya.
- Pertahankan UUID, relasi, ledger, dan histori; dukung pemulihan lintas perangkat tanpa Android Keystore perangkat asal.

### M6-03 — Pengingat Pelanggan dan Template WhatsApp
- Pengingat operasional/pelanggan berdasarkan kondisi nyata dan status pemicu.
- Pengingat dihentikan/diubah ketika kondisi pemicu selesai.
- Template WhatsApp dapat ditinjau dan diedit staf sebelum dibagikan.
- WhatsApp tetap manual; membuka WhatsApp tidak berarti pesan terkirim. Tidak ada integrasi WhatsApp API otomatis pada M6.
- Pengelolaan dan penjadwalan lokal harus memiliki perilaku offline yang jelas.

### M6-04 — Laporan dan Ekspor
- Laporan operasional, keuangan, dan pelanggan berdasarkan data nyata.
- Filter periode dan cakupan sesuai role/permission.
- Ekspor melalui mekanisme Android yang sesuai, dengan penanganan pembatalan dan storage penuh.
- Bedakan nilai order, pembayaran uang nyata, penggunaan deposit/saldo, piutang, refund, dan saldo kas; jangan menganggap nilai order sebagai kas diterima.

Kriteria penerimaan lintas M6:
- Backup gagal tidak menimpa backup valid; FULL backup mencakup semua attachment ACTIVE.
- Restore gagal tidak merusak database aktif dan ID/histori tetap utuh.
- Password, key material, dan PII tidak bocor ke log.
- Pengingat berhenti/berubah setelah kondisi pemicu selesai.
- Membuka WhatsApp tidak dianggap pesan terkirim.
- Laporan membedakan nilai transaksi dari kas yang benar-benar diterima dan tidak memakai dummy data.

Uji fisik wajib pada Lenovo Idea Tab TB336FU dan minimal satu perangkat Android pengganti:
- Backup/restore same-device dan cross-device dengan password yang sama.
- Password salah, arsip korup/terpotong, schema lebih baru, migration hilang, attachment MISSING, dan force close.
- Storage penuh, pembatalan SAF, serta verifikasi backup valid terakhir tetap tersedia.
- Reinstall: buktikan backup privat hilang sesuai platform dan backup SAF tetap dapat dipulihkan.
- Pengingat saat offline, perubahan kondisi pemicu, WhatsApp manual, filter/ekspor laporan.
- Periksa performa, waktu KDF, penggunaan RAM, dan tidak ada operasi berat di main thread.

**Gerbang keamanan terpisah:** recovery Owner PIN/device revoke (R-SEC-05) dan kebijakan retensi PII/data operasional (R-SEC-06) belum diselesaikan oleh keputusan backup; keduanya tetap wajib ditutup sebelum rilis luas.

## Tahap lanjutan — setelah M0–M6 stabil

Tidak termasuk target awal:
- Membership dan loyalitas pelanggan lengkap.
- Program mitra parfum, kredit transaksi, poin, dan reward.
- Inventaris/pembelian/aset lengkap.
- Deposit dan kredit pelanggan serta alokasi lintas pesanan.
- Registrasi pusat, paket, langganan, trial, lisensi, dan admin pusat.
- Sinkronisasi server dan multi-perangkat.
- Promosi lanjutan dan analitik pelanggan.
- Platform desktop.

Fitur tahap lanjutan hanya dimulai setelah kebutuhan, aturan ekonomi, kontrak data/API, dan dependensinya siap.

## Audit dependensi implementasi — Langkah 5 (10 Desember 2026)

Peta berikut mengatur urutan dependency yang sudah dinyatakan pada ERD/Data Dictionary dan milestone. Ini bukan persetujuan untuk membangun semua tabel sekaligus.

| Urutan | Slice | Prasyarat dependency yang harus tersedia lebih dahulu |
|---|---|---|
| M0 → M1 | Fondasi Android ke database lokal | Gradle/app shell, DI, Room, navigasi, state/error, dan CI dasar. |
| M1-01 | `businesses` | Root tenant lokal; tidak bergantung pada tabel bisnis lain. |
| M1-02 | `users` | M1-01 / `businesses`. |
| M1-03 | `user_permissions` | M1-01 dan M1-02; permission terikat pada user dan business yang sama. |
| M1-04 | `registered_devices`, `user_sessions`, A11 `business_security_settings` | Device dan security settings memerlukan business; session memerlukan user dan registered device. |
| M1-05 | `audit_logs` | Business context dan actor user sesuai nullable/approval contract; belum menjadi implementasi saat audit. |
| M1-06 | `onboarding_progress` | Business/onboarding context sesuai definisi final; belum menjadi implementasi saat audit. |
| M1-08 | `document_number_sequences` | Business; migration Room 7→8; wajib PASS sebelum order create. Kontrak M1-08. |
| M1-07 | `business_settings`, `business_setting_versions` | Business; migration aktif Room 12→13 sesuai urutan pasca-Room v11. |
| M3 entitlement/credit slice | H2 + E11–E15 | Migration Room 8→9; H2 signed entitlement cache (DEC-132) plus one whole FEFO credit/order and atomic E14/E15 ledger/allocation (DEC-130/133/134). |
| M2 | Customer/CRM dan katalog | M1 business/user/permission; `customers` sebelum notes/preferences/follow-ups; B5 `customer_consents` ditunda sebagai MVP Lanjutan; `service_categories` sebelum `services`; `services` sebelum `service_variants`. |
| M3 | Orders dan order items | M2 customer/catalog source API + automated integration tests; G3 v8; H2 + E11–E15 v9 (DEC-130/132/134) for entitlement/conditional partner credit; B10 before B11. C/D/G1/G2 are not M3 dependencies. M2 physical-device acceptance is a release gate, not a blocker for isolated M3 coding. |
| M4 | Produksi, QC, incident, storage, handover | M3 orders/order_items; `production_workflows` sebelum `production_stages`; stage master dan order item sebelum snapshot; snapshot sebelum stage events. QC/rework dan handover harus mengikuti order/item yang sama. |
| M5-A | Pembayaran dasar dan nota | M3 order/customer; settlement/payment/payment method/account contract; receipt template/version sebelum receipt document. |
| M5-B | Pembayaran lintas order/customer | M5-A settlement/payment base dan M3 order/customer; seluruh alokasi satu proses harus atomik dan idempotent. |
| M5-C | Piutang, deposit, saldo titipan, refund/transfer | M3 customer/order dan fondasi M5 payment; ledger, transfer header, pasangan OUT/IN, approval, dan reversal harus satu slice transaksi yang dapat diuji. |
| M5-D | Akun, expense, transfer, cash count/adjustment | Financial accounts dan payment/expense source contract; posting dan adjustment harus atomik, append-only, serta idempotent. |
| M6 | Backup/restore lokal | Schema lokal yang sudah diterapkan, metadata/lampiran, manifest/checksum, SAF/storage, staging restore. Sync server bukan prasyarat M6 lokal. |
| H / Sync lanjutan | Backend dan sinkronisasi | DEC-058/OPEN-06/OPEN-07 serta keputusan auth, deployment, API, conflict policy, dan threat model; tidak memblokir M0–M6 lokal yang offline-first. |

### Keputusan terbuka yang membatasi slice tertentu

- DEC-OPEN-01 dan DEC-OPEN-11 telah ditutup melalui DEC-092/DEC-093. M4 memakai preset Medium; tahap dapat diaktifkan/nonaktifkan oleh Owner, tanpa editor workflow bebas pada MVP. Partial handover nonaktif secara default dan dapat diaktifkan Owner. Snapshot workflow order lama wajib dipertahankan.
- DEC-OPEN-04 (FIFO vs weighted average) dan DEC-OPEN-05 (konversi satuan) membatasi valuation/purchasing inventory Domain F; tidak menjadi blocker M1–M5 lokal.
- DEC-OPEN-08/09 untuk ruang lingkup backup ditutup melalui DEC-164/165; enkripsi database aktif tingkat aplikasi tidak ditambahkan pada M6. Retensi/penghapusan PII dan data operasional tetap OPEN, demikian pula recovery Owner PIN/device revoke.
- DEC-058, DEC-OPEN-06, dan DEC-OPEN-07 hanya memblokir desain server/H/sync; bukan alasan menunda slice lokal yang tidak memerlukan server.

### Temuan scope dan bukti

- Source `main` sudah memuat `EmployeeManagementScreen` dan `ForcePinChangeScreen` dari commit `4af66c4`. Scope keduanya telah disahkan melalui DEC-090: UI pengelolaan pegawai dasar dan forced PIN change termasuk M1-02; UI login umum tetap di luar cakupan. R-ROADMAP-01 ditutup. Status implementasi M1 tetap PARTIAL: CI unit test/debug build dan schema export v5 telah lulus pada PR run dan workflow CI telah merged ke main; bukti uji perangkat fisik masih diperlukan.
- Status test readiness per milestone mengikuti `TEST_STRATEGY_ACCEPTANCE_MATRIX.md` bagian Audit Langkah 5. Test ID yang belum memiliki test source tetap merupakan rencana, bukan bukti.
- Urutan di atas tidak mengubah ownership 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda), klasifikasi MVP, atau keputusan bisnis yang sudah disahkan.

## Status milestone

| Milestone | Status |
|---|---|
| M0 | PARTIALLY IMPLEMENTED — fondasi source tersedia; CI unit test/debug build pada HEAD `1a11edd431ae10396f6b906468f9fe864e1753d0` SUCCESS; bukti uji fisik belum tercatat pada repository. |
| M1 | PARTIALLY IMPLEMENTED — enam entity Room, migration sampai v5, test source, CI unit test/debug build dan schema export v5 tersedia; CI pada HEAD `1a11edd431ae10396f6b906468f9fe864e1753d0` SUCCESS; uji perangkat fisik belum tercatat, serta A6/A7 belum diimplementasikan. Scope M1-02 sudah disahkan melalui DEC-090; ini bukan blocker lagi. |
| M2 | PARTIALLY IMPLEMENTED — Room v7 B1–B4/B6–B9, DAO, repository, ViewModel, UI Customers/Service Catalog dan unit/UI test source tersedia; CI run #282 lulus unit tests. Uji fisik M2 belum VERIFIED. |
| M3 | IMPLEMENTED — order creation, calculation, M2 integration, Room v9 H2/E11–E15 and automated regression gates PASS on commit `e0c3cd44d297fabc234befcabfb044b82cae3585` / CI #489. M3-B8 physical acceptance on Lenovo Idea Tab TB336FU remains PENDING; production activation BLOCKED. |
| M4 | NOT IMPLEMENTED — belum ada slice entity/DAO/schema/test operasional C. |
| M5 | PARTIALLY IMPLEMENTED — Entity/schema Domain D v12–v14 dan trigger/constraint serta migration SQL tests tersedia; Payment/Finance DAO, repository/use case, UI integration, repository-level tests, dan physical acceptance belum tersedia. Lihat addendum M5-PAY-01 (17 Des 2026). |
| M6 | NOT IMPLEMENTED — belum ada implementasi dan test backup/restore lokal pada source tree yang diaudit. |

Status hanya boleh diperbarui berdasarkan commit, hasil CI, dan bukti uji perangkat yang benar-benar tersedia.


### Acuan UI/UX dan inventaris layar

Sebelum implementasi UI pada setiap milestone, gunakan `docs/UI_UX_SPECIFICATION.md` bersama `docs/SCREEN_INVENTORY_AND_WIREFLOW.md`. DOC-017 menetapkan inventaris dan wireflow target, bukan perintah membuat semua layar sekaligus. Desain rinci hanya diselesaikan untuk layar milestone aktif setelah keputusan/permission yang relevan tersedia.

## Acuan lintas milestone — NFR dan keamanan

Gunakan [Non-Functional Requirements](./NON_FUNCTIONAL_REQUIREMENTS.md) (DOC-016) bersama [Security, Privacy & Backup](./SECURITY_PRIVACY_BACKUP.md) sebelum merancang acceptance atau implementasi slice. DOC-013 membedakan baseline yang sudah disepakati dari kontrol usulan dan keputusan TBD. Parameter implementasi yang belum disetujui/diukur (termasuk iterasi KDF) tidak boleh ditebak oleh implementasi. Setiap slice hanya mengambil requirement yang relevan dengan milestone aktif.



## Gerbang spesifikasi fisik database per slice

Gunakan [DOC-018 Audit Spesifikasi Fisik Database per Domain](./DATABASE_PHYSICAL_AUDIT_STAGE5.md) bersama Master Table Inventory, ERD, Data Dictionary, Physical Specification, Business Rules, Decision Register, dan Test Strategy. Identity PASS tidak berarti DDL/constraint/migration TECH-VERIFIED. Implementasi hanya boleh mengambil tabel yang dibutuhkan sub-milestone aktif setelah seluruh exit criteria DOC-018 terpenuhi. Domain H tetap ditahan sampai kontrak API/sync dan keputusan backend terkait cukup final; global DDL/schema freeze tidak diotorisasi.Gunakan [DOC-018 Audit Spesifikasi Fisik Database per Domain](./DATABASE_PHYSICAL_AUDIT_STAGE5.md) bersama Master Table Inventory, ERD, Data Dictionary, Physical Specification, Business Rules, Decision Register, dan Test Strategy. Identity PASS tidak berarti DDL/constraint/migration TECH-VERIFIED. Implementasi hanya boleh mengambil tabel yang dibutuhkan sub-milestone aktif setelah seluruh exit criteria DOC-018 terpenuhi. Domain H tetap ditahan sampai kontrak API/sync dan keputusan backend terkait cukup final; global DDL/schema freeze tidak diotorisasi.


### Addendum urutan dependency M1-02 — hasil Tahap 4 (DOC-022 / DEC-091)

M1-02 memerlukan fondasi teknis minimum `user_sessions` dan `registered_devices` untuk validasi tindakan OWNER serta pencabutan sesi pegawai. `audit_logs` juga menjadi dependency minimum M1-02 untuk mencatat secara atomik pembuatan, edit nama/telepon, penonaktifan, dan reset PIN pegawai. Penetapan dependency ini **tidak** memindahkan UI login umum dari M1-04 atau seluruh sistem audit dari M1-05 ke M1-02. Detail fisik dan migration seluruh tabel tetap menunggu TECH-VERIFY Tahap 5. Lihat DOC-022 dan DEC-091.


### Addendum TECH-VERIFY M1-02 — Tahap 5 (DOC-023)

Audit source menemukan fondasi Room v5 untuk users/devices/sessions, tetapi `audit_logs` belum menjadi Entity/DAO; edit pegawai dan reset PIN OWNER belum tersedia; DB belum enforce role/status/must_change_pin. Deactivation sudah mengakhiri sesi dalam transaksi, tetapi belum mencatat audit. Schema export v5 tersedia dalam CI artifact, namun snapshot belum tracked di Git. M1-02 tetap BLOCKED sampai temuan tersebut diimplementasikan dan test lulus. UI login umum tetap M1-04. Lihat DOC-023.


### Addendum Tahap 3 — penutupan keputusan bisnis MVP (DOC-025)

DEC-092 menetapkan preset Medium sebagai default produksi, tahap yang tersedia dapat diaktifkan/nonaktifkan Owner, dan editor workflow bebas ditunda. DEC-093 menetapkan partial handover nonaktif secara default dan dapat diaktifkan Owner. Snapshot workflow order lama tidak berubah saat konfigurasi diperbarui. Kedua keputusan tidak mengubah schema/DDL atau source aplikasi; implementasi dan acceptance M4 tetap harus dibuktikan pada milestone terkait.


## Addendum M1-05 — status setelah pengujian fisik pegawai dan sesi (11 Desember 2026)

Pengguna melaporkan E01–E11 dan S01–S05 lulus. D01–D15 sebelumnya juga telah lulus. Ini menutup acceptance fisik untuk alur employee onboarding/forced PIN change dan switch-user yang diuji, tetapi tidak membuktikan audit DEC-091.

Pemeriksaan source `AppDatabase.kt` pada `main` menunjukkan Room v5 belum mendaftarkan A6 `audit_logs` sebagai Entity/DAO. Karena DEC-091 mewajibkan audit atomik untuk create/edit/deactivate/reset PIN, audit akun masih menjadi gap. M1-02 dinyatakan lulus untuk alur fungsional yang diuji, tetapi audit compliance terkait DEC-091 tetap OPEN sampai M1-05 mengintegrasikannya.

**Langkah aktif berikutnya: M1-05 — A6 `audit_logs`.** Gunakan DOC-041 `M1_05_AUDIT_LOGS_SPECIFICATION.md` sebagai acceptance slice. DEC-116 tetap mengatur migration Room v5→v6 (hardening A1–A5/A11 serta pembuatan A6/A7). Pembuatan schema A7 tidak menyelesaikan fitur M1-06. Schema export v5 telah dilacak pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`; CI #144 lulus. Tidak ada izin untuk mengubah mapping migration atau memulai Domain B–G sebelum slice A yang relevan lulus.



## Addendum urutan kerja setelah DOC-041 — 11 Desember 2026

DOC-042 `ROOM_MIGRATION_V5_V6_CONTRACT.md` telah memfinalisasi kontrak migration v5→v6. Tahap berikutnya adalah implementasi pada chat coding/repository slice:
1. Audit source dan fixture v5 terhadap schema JSON v5 otoritatif.
2. Implementasikan Entity/DAO A6 dan A7 serta constraint hardening A1–A5/A11.
3. Implementasikan Migration v5→v6 berdasarkan DOC-042.
4. Hasilkan schema export v6 dari Room/KSP.
5. Jalankan migration/negative/atomicity/instrumentation/CI test.
6. Uji upgrade pada perangkat Android fisik dengan salinan fixture.

Jangan memulai migration Domain B v6→v7 sebelum slice A v5→v6 lulus TECH-VERIFY. Tidak ada build/test yang dijalankan oleh pekerjaan dokumentasi ini.



## Addendum historis M1-07/M1-08 — mapping sebelum baseline Room v11 (11 Desember 2026; superseded untuk M1-07)

Mapping versi yang pernah disepakati melalui DEC-125 kini superseded untuk nomor migration saja oleh DEC-127:
- M1-08 hanya G3 dan migration Room 7→8.
- E11–E15 credit slice migration Room 8→9 sebagai dependency M3.
- M1-07 hanya G1/G2; mapping migration Room 11→12 pada addendum 11 Desember ini telah superseded. Urutan aktif pasca-Room v11 adalah Room 12→13.
- G4/G5/G6 serta tabel G lainnya tidak termasuk migration M1-07 historis (v11→v12) atau M1-08 (v7→v8). Urutan aktif pasca-Room v11 menempatkan G4/G5/G6/G14 pada Room 13→14; G14 dibuat sebelum G6 dan trigger allowlist G3 diperbarui melalui installer kanonis sesuai DEC-157/158/162.
- M1-07 memiliki satu setting key aktif, `business.operating_hours`; tidak membuka generic setting registry tanpa allowlist.


## Addendum Domain B — batas migration dan dependency (11 Desember 2026)

- Migration Room v6→v7 membuat B1–B4 dan B6–B13 saja sesuai DEC-126 dan [kontrak fisik Domain B](./DOMAIN_B_PHYSICAL_READINESS_AND_MIGRATION_CONTRACT.md).
- B5 `customer_consents`, B14 `order_work_groups`, dan B15 `order_work_group_items` tetap MVP Lanjutan; tidak dibuat sebagai placeholder dan belum diberi nomor migration.
- B10–B13 berada pada schema migration 6→7 bersama tabel M2 secara sengaja. DEC-127 menempatkan G3 pada v8 dan E11–E15 pada v9 agar M3 tidak menunggu schema C/D yang bukan dependency order intake. Ini bukan izin mengaktifkan order runtime sebelum M2 customer/catalog API + automated integration tests, G3 v7→v8, dan H2+E11–E15 v8→v9 lulus. Uji fisik M2 tetap release gate.
- M3 order creation wajib menunggu M1-08/G3 v7→v8 dan H2+E11–E15 v8→v9 lulus automated acceptance; schema B10 yang sudah ada tidak boleh dipakai untuk create order runtime sebelum seluruh prerequisite itu PASS.


### Addendum kesiapan Domain B Room

Paket handoff implementasi Room Domain B tersedia pada DOC-046 dan DOC-047. Statusnya READY FOR ROOM IMPLEMENTATION; M1-05 dan M1-06 sudah PASS dan bukan blocker. Migration Domain B tetap memerlukan acceptance v6→v7 tersendiri sebelum release. M2 sudah memiliki implementasi source dan CI test, tetapi uji fisik belum VERIFIED. M3 isolated coding may start with pure calculation tests and prerequisite migration work; order-create runtime waits for G3 v8 and H2/E11–E15 v9 automated acceptance plus M2 customer/catalog API integration tests. M2 physical-device acceptance is required before M3 release, not before coding.


## Status correction — 11 December 2026

The latest milestone state supersedes earlier historical addenda in this roadmap: **M1-05 (A6 `audit_logs`) PASS; M1-06 (A7 `onboarding_progress`) PASS.** M1-06 was verified with commit `e72e069`, GitHub Actions #214 PASS, and user-confirmed persistence/resume after closing and reopening the app. Do not repeat these milestone tests or use either as a blocker for Domain B. Domain B Room v6→v7 and structural CI are now implemented and passed run #282; physical-device migration acceptance and remaining negative/query-plan tests remain open. M3 order runtime is gated by G3 v7→v8 and H2 + E11–E15 v8→v9, per DEC-127/132.

### Addendum DEC-139 — customer member number

Customer member numbers are no longer auto-generated. Staff may create customers without a number; only an active Owner may assign/change a tenant-unique number with audited authorization. The required nullable B1 schema change is a separate Domain B migration task whose Room version/slot is not yet allocated. It must not be folded into G3 v7→v8 or delay the isolated G3 Component A implementation. Existing v7 schema and v1–v7 migration history remain immutable.


## Addendum status M3 — 14 Desember 2026

M3-B0 sampai M3-B7 telah selesai pada sisi implementasi dan automated CI. Commit `e0c3cd44d297fabc234befcabfb044b82cae3585` lulus GitHub Actions run #489 pada SHA yang sama ([bukti CI](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788)); Room aktif v9 dan order runtime telah tersedia. M3-B8 (uji fisik pada Lenovo Idea Tab TB336FU) belum dilakukan, sehingga penerimaan fisik/release belum PASS. Produksi tetap tidak boleh diaktifkan sebelum uji fisik, dependensi server yang relevan, dan keputusan aktivasi terpisah diselesaikan.


### Addendum M4 — penutupan scope preset dan legacy-order (14 Desember 2026)

DEC-153 membatasi M4/initial MVP ke workflow Medium saja. Simple dan Detailed ditunda ke milestone workflow lanjutan; jangan seed atau tampilkan opsi tersebut.

DEC-154 menutup kebijakan order lama: migration v9→v10 hanya berjalan jika seluruh B10 order berstatus HANDED_OVER atau CANCELLED. Jika masih ada order aktif, migration wajib rollback tanpa membuat objek v10; pengguna harus menyelesaikan/membatalkan order di aplikasi v9, membuat backup terverifikasi, lalu memperbarui aplikasi. Tidak ada snapshot produksi historis yang direkayasa. Gate ini wajib diuji pada DOC-052 sebelum release.


## Addendum roadmap finalisasi M5 — 15 Desember 2026

M5 tetap satu cakupan Keuangan MVP dengan empat slice implementasi:

- M5-A: D1/D2/D3A/D3/D4/D7/D8, G4/G5/G6, payment gate dan nota snapshot.
- M5-B: settlement lintas order/customer, payer pihak ketiga, approval lintas pelanggan dan alokasi atomik.
- M5-C: piutang, deposit, saldo titipan, kredit pelanggan, refund dan transfer saldo pelanggan.
- M5-D: multi-akun penuh, expense, transfer rekening, adjustment, modal/pinjaman pemilik dan pemeriksaan kas kecil.

Dependency schema: Room v11→v12 Domain D; v12→v13 G1/G2; v13→v14 G4/G5/G6 + G14 serta pembaruan trigger allowlist G3 sesuai DEC-157. D20 menunggu F6. Migration v1→v11 tidak diubah. Schema Domain D dibuat utuh satu kali; runtime tetap diaktifkan bertahap sesuai M5-A/B/C/D.

Status dokumentasi M5-A: specification-resolved melalui DEC-157/158/159 dan addendum DOC-030/DOC-033; implementation readiness tetap bergantung pada rekonsiliasi seluruh dokumen kanonis dan pelaksanaan TECH-VERIFY. M5-B/C/D tidak otomatis READY.


Tambahan dependency M5: D7.supplier_payment_id tetap reserved dan DB-guarded NULL sampai F6/D20 tersedia; D20 tidak dibuat sebagai placeholder. Migration v11→v12 menyiapkan akun CASH_MAIN dan metode CASH default per business; v13→v14 menyiapkan template nota ORDER_RECEIPT dan PAYMENT_RECEIPT version 1. Seed tersebut adalah konfigurasi sistem minimum, bukan transaksi dummy.


## Addendum M5-PAY-01 — audit source pembayaran (17 Desember 2026)

Audit source read-only pada `main`, commit acuan `cd569c5f0aa2c4940570c78a1988c3ca493f9a50`, menghasilkan putusan: **schema Domain D tersedia, tetapi implementasi pembayaran operasional belum siap**.

- Entity Domain D, settlement/payment/allocation, financial posting, canonical indexes, dan trigger tersedia pada schema Room v12 yang berlanjut ke v14.
- Migration v11→v12 membangun 25 tabel Domain D. Test `DomainDMigration11To12Test` memeriksa migration/rollback, constraint, dan satu lifecycle SQL payment → D7/D8 → D4 → CONFIRMED → settlement COMPLETED.
- Tidak ditemukan Payment/Finance DAO atau repository/use case; `AppDatabase` belum mengekspos DAO keuangan.
- `FinanceScreen` masih placeholder tanpa data keuangan.
- Belum ada bukti repository-level atomicity/retry, UI integration, atau end-to-end payment.

Dengan demikian, status M5 bukan “schema belum ada”. Status yang tepat adalah **schema/constraint tersedia; application data layer dan UI belum terintegrasi**. Jangan membuat schema pembayaran baru tanpa gap konkret yang dibuktikan audit. M5-UI-03 menunggu DAO/repository/use case yang teruji; M5-UI-04 tetap acceptance fisik setelah integrasi.

Laporan rinci: [M5_PAY_01_PAYMENT_AUDIT.md](M5_PAY_01_PAYMENT_AUDIT.md). Audit ini hanya mengubah dokumen; tidak ada source code, schema, migration, test, konfigurasi, atau CI yang disentuh.


## Addendum M5-UI-03 — audit integrasi Finance dan nota (17 Desember 2026)

Audit source read-only menghasilkan status **M5-UI-03 NOT READY**. `FinanceScreen` masih placeholder tanpa ViewModel/data; `MainDestination.KEUANGAN` sudah ada tetapi seluruh destination ditampilkan tanpa filter permission pada komponen navigasi. Payment/Finance DAO dan repository/use case tetap belum tersedia.

Koreksi penting: infrastruktur G4/G5/G6 receipt document/template sudah tersedia, termasuk DAO/repository, payment-confirmed gate, snapshot historis, immutable reprint, dan test source. Namun UI receipt preview/history/template settings serta integrasi PDF/WhatsApp/Bluetooth belum dibuktikan. Permission-specific enforcement untuk penerbitan nota juga perlu dipastikan sebelum dipakai UI; session/active-user check saja tidak boleh diasumsikan menggantikan permission gate.

Rincian bukti, gap, kontrak integrasi, dan acceptance: [M5_UI_03_INTEGRATION_AUDIT.md](M5_UI_03_INTEGRATION_AUDIT.md). Tidak ada source code atau CI yang diubah/dijalankan.

## Addendum M5 — Penyelesaian Implementasi Keuangan MVP & Automated Acceptance (26 Desember 2026)

Status implementasi dan verifikasi lokal pada Room schema **v17** (tidak diubah):

- **M5-A (SELESAI — automated acceptance lulus):** Pembayaran tunai/non-tunai PENDING, konfirmasi/penolakan OWNER, output nota G6 (`AndroidReceiptOutputHandler`: PDF `PdfDocument` + `FileProvider`, WhatsApp/share intent, Bluetooth ESC/POS thermal 58mm/80mm + picker dialog), dan pengelolaan template nota G5.
- **M5-B (SELESAI — automated acceptance lulus):** Alokasi multi-order/lintas pelanggan/payer, approval alokasi, dan reversal pembayaran terkonfirmasi (`PaymentReversalCoordinator`).
- **M5-C (SELESAI — automated acceptance lulus):** Refund D12 (REQUESTED→APPROVED/REJECTED→PAID), piutang D13 + write-off D14 + penegakan DEC-082 (`credit_limit_amount`: `NULL` unlimited, `0` tanpa fasilitas, `>0` batas kustom), saldo deposit D15–D17 dan kredit D18–D19A beserta transfer saldo dan konsistensi `getOrderPaymentSummary()`.
- **M5-D (SELESAI — automated acceptance lulus):** Akun keuangan D1, metode pembayaran D2, kategori & beban D9–D11 (`OWNER_ONLY`), transfer antar akun D21 + biaya, penyesuaian saldo D8A, pendanaan pemilik D22, opname kas kecil D23 (`OWNER_ONLY`), buku besar & rekonsiliasi D7/D8. **D20 `supplier_payments` tetap ditunda** sampai F6 tersedia.
- **UI terintegrasi:** `FinanceScreen` 6 tab (Summary, Payments, Receivables & Balances, Accounts & Expenses, Control, Receipt Templates) dan `OrderExtendedPaymentSection` pada `OrderDetailScreen` (via `OrderExtendedPaymentViewModel` mandiri).
- **Verifikasi lokal:** `:app:assembleDebug` **BUILD SUCCESSFUL**, `validate_reconstructed_schema.py` **PASS** (86 tabel, 203 FK, 284 CHECK, 175 trigger), seluruh suite baru M5 + regresi Batch A & Batch B lulus. **Belum diverifikasi:** eksekusi CI GitHub Actions, commit/push git (direktori `.git` tidak tersedia di workspace), render native `PdfDocument` dan printer thermal Bluetooth fisik.
- **Audit Final M5 — Output PDF & Reversal (26 Desember 2026):** `AndroidReceiptOutputHandler` diperbaiki agar kegagalan membuka chooser PDF mengembalikan `ReceiptOutputResult.Failed` (pesan dibedakan dari kegagalan membuat PDF, file tetap disimpan, `CancellationException` dipropagasikan) serta nama file PDF unik & ter-sanitasi per `(businessId, id)` di dalam `cacheDir/receipts/` tanpa memperluas `FileProvider`. Pengujian terarah lulus: `AndroidReceiptOutputHandlerTest` (8/8 PASS via test seam `pdfFileWriter` karena keterbatasan stub `PdfDocument` Robolectric) dan `PaymentNonCashAndReversalTest` (7/7 PASS, mencakup reversal top-up deposit/kredit saldo cukup & tidak cukup, penolakan saat ada refund `PAID`, serta atomicity tanpa perubahan parsial). D20/F6 tetap ditunda; uji perangkat fisik belum dilakukan.


## M7 — Pendaftaran Tenant, Verifikasi Admin, dan Aktivasi Komersial (POST-MVP)

**Kontrak QR Response lintas aplikasi:** [M7-04 QR Response Contract Laundry](QR_RESPONSE_CONTRACT_LAUNDRY.md). Dokumen ini adalah kontrak byte-level normatif bersama Platform Administrator App; M7-05A hanya boleh dimulai setelah dokumen ini tersedia pada kedua repository.

**Status:** BELUM DIIMPLEMENTASIKAN / direncanakan setelah acceptance MVP operasional. M7 tidak membatalkan kelulusan milestone M0–M6 dan tidak boleh mengulang atau merombak modul yang sudah lulus tanpa temuan blocker yang terbukti.

**Tujuan:** menutup gap pendaftaran mandiri tenant dan aktivasi resmi melalui Platform Administrator App, dengan dua model komersial yang tetap terpisah.

### Keputusan produk yang mengikat (DEC-167)
- Pemilik mengisi identitas pemilik/usaha dari aplikasi Zamira Wash.
- Zamira membuat UUID tenant_id lokal yang stabil sebagai businesses.id; ID ini tidak dibuat ulang saat retry atau pembaruan profil.
- Aplikasi menghasilkan QR Request berisi product_id, tenant_id (sama dengan businesses.id), device_id, request_id unik, challenge acak, versi protokol, dan expiry.
- Admin App membuat centralBusinessId internal yang dipetakan ke businesses.central_business_id setelah QR Response sah diterima; businesses.id tetap tidak berubah.
- Platform Administrator App memindai QR Request; memvalidasi product, tenant, device, expiry, challenge, dan replay; administrator menyetujui/mendaftarkan tenant dan menentukan entitlement.
- Admin App menerbitkan QR Response/lisensi bertanda tangan ECDSA P-256/SHA-256. Private key hanya berada di Android Keystore Admin App. Zamira Wash hanya memegang public key tepercaya.
- Zamira Wash memindai QR Response dan memvalidasi signature, key ID, product/tenant/device binding, request/challenge, entitlement, dan masa berlaku. Status pending tidak boleh dianggap aktif.
- Demo 14 hari dengan akses Premium berlaku untuk laundry umum dan laundry parfum.
- Setelah demo: laundry umum menggunakan subscription; laundry parfum menggunakan partner credit per order (satu kredit untuk satu order berhasil, mengikuti lot/FEFO dan ledger yang telah ada).
- Grace period 30 hari hanya berlaku setelah langganan berbayar laundry umum berakhir; berakhirnya demo 14 hari bukan pemicu grace period. Laundry parfum tidak memiliki grace period saldo kredit: order baru dikunci saat tidak ada kredit lot eligible, sedangkan data dan backup tetap tersedia; data, histori, backup, dan export tidak boleh dihapus/diblokir.
- Harga paket, harga/durasi subscription berbayar, rasio/top-up kredit, dan unit economics tetap OPEN. Jangan membuat angka atau kebijakan default tanpa keputusan pengguna.

### Urutan sub-milestone

| Sub-milestone | Ruang lingkup | Exit gate |
|---|---|---|
| M7-01 — Current-state audit | Audit implementasi businesses, owner setup, registered device, H2 license cache, E11–E15, entitlement dan debug-license. Petakan reuse/gap; jangan membuat duplikasi tenant atau license cache. | Matriks requirement→file/table/use case/test; gap dan blocker terverifikasi. |
| M7-02 — Tenant identity & local registration state | Reuse SetupScreen/owner setup dan businesses.id UUID yang sudah dibuat sekali oleh BusinessRepositoryImpl; jangan membuat form, tabel, atau ID tenant kedua. Pertahankan enum RegistrationStatus yang sudah ada: LOCAL_ONLY/PENDING/VERIFIED/REJECTED. DRAFT tetap direpresentasikan oleh onboarding progress; expiry berada pada request/license, bukan RegistrationStatus. businesses.central_business_id tetap null sampai M7-05 memverifikasi claim bertanda tangan. | Update profil tidak mengubah businesses.id; ID stabil lintas restart/retry; status lokal tidak mengklaim VERIFIED sebelum QR Response sah; data lama tetap utuh. M7-03 mengubah status menjadi PENDING setelah QR Request tersimpan; M7-05 menetapkan VERIFIED setelah verifikasi berhasil. |
| M7-03 — QR Request protocol | Envelope final `SBQR-REQ|v1|<base64url-payload-tanpa-padding>`. Payload ordered length-prefixed UTF-8 dengan pola `<keyByteLength>:<key>=<valueByteLength>:<value>\n` (byte length UTF-8), urutan field: `schema_version`, `request_id`, `challenge_id`, `issued_at`, `expires_at`, `product_id`, `tenant_id` (businesses.id), `device_id`, `device_fingerprint`, `request_type`, `current_sequence`; UUID request_id, challenge 32 byte SecureRandom, TTL maksimal 600.000 ms. Request unsigned dan untrusted; response wajib signed ECDSA P-256/SHA-256. | Test byte-level golden vector/round-trip, malformed/oversized, invalid Base64URL/UTF-8, expired/future timestamp, tampered, duplicate, replay, wrong product/tenant/device, clock boundary, dan fuzz parser. Pembuatan request + status PENDING atomik/idempoten. Zamira menampilkan QR bitmap yang dapat dipindai. |
| M7-04 — Admin App integration | Implementasi adapter Laundry dan issuer mengikuti [QR Response Contract](QR_RESPONSE_CONTRACT_LAUNDRY.md), verifikasi QR Request, persetujuan/pendaftaran tenant, pemilihan model/entitlement, dan penerbitan claims schema v2 yang ditandatangani. | Golden vector lintas aplikasi cocok; private key tidak keluar dari Keystore; audit admin tersedia; adapter tetap disabled sampai seluruh test lulus. |
| M7-05 — License response verification | M7-05A decode envelope dan pertahankan raw claims; M7-05B parse H2 claims schema v2 dan binding; M7-05C verifikasi JCS/ECDSA dan persist license cache + central_business_id atomik; M7-05D replay/expiry/security/regression/golden vectors. | Invalid response ditolak tanpa menimpa lisensi sah; replay/cross-device/cross-tenant ditolak. |
| M7-06 — Subscription & partner-credit entitlement | Pisahkan subscription entitlement untuk laundry umum dari partner-credit entitlement untuk laundry parfum; demo Premium 14 hari dan grace 30 hari; reuse ledger kredit mitra yang ada. | Subscription tidak mengonsumsi partner credit; partner credit tidak memakai masa subscription sebagai saldo; batas data/backup/export teruji. |
| M7-07 — Admin lifecycle & recovery | Renewal/extension, perubahan paket/model yang diizinkan, suspend/revoke, perangkat pengganti, request ulang, dan audit/recovery sesuai kontrak admin. | Tidak ada aktivasi lokal tanpa bukti sah; operasi idempotent dan dapat diaudit. |
| M7-08 — Security, migration & physical acceptance | Audit seluruh alur, migration non-destruktif bila diperlukan, negative/security tests, offline/expiry/replay tests, lalu uji perangkat fisik. | CI pada commit kandidat, migration aman, dan checklist fisik PASS; keputusan aktivasi produksi terpisah. |



**Catatan audit referensi POS untuk M7-03 (27 Desember 2026):** source POS aktual menggunakan `POSQR-REQ|v1|<base64url>` dengan 11 field berurutan dan serialisasi length-prefixed UTF-8; challenge 32 byte dari SecureRandom; TTL maksimal 10 menit. Request tidak memiliki signature. UI POS saat ini hanya menampilkan/menyalin teks payload, belum menampilkan QR bitmap. Belum ditemukan test khusus round-trip serializer request. Keputusan M7-03: Laundry memakai envelope `SBQR-REQ|v1|<base64url-payload-tanpa-padding>` dengan payload length-prefixed UTF-8, field order yang sama dengan POS, challenge 32 byte SecureRandom, TTL maksimal 10 menit, dan request unsigned. Kontrak request kini disepakati; implementasi generator QR bitmap Zamira, scanner/parser Admin, golden byte vectors, dan uji lintas aplikasi tetap belum dikerjakan. Jangan menganggap kata 'QR' berarti implementasi kamera/generator sudah tersedia.

### Batas dan larangan
- Jangan mengubah applicationId com.sumberbarokah.zamira atau namespace com.nizamkhadijah.laundrymanagement.
- Jangan mengubah makna E13–E15 partner-credit ledger atau menggabungkannya dengan Domain D customer credit/deposit/payment.
- Jangan membuat subscription sebagai pengurang satu kredit per order.
- Jangan menanam private signing key di Zamira Wash, source repository, BuildConfig, atau aset aplikasi.
- Jangan menganggap debug/test license sebagai bukti lisensi produksi.
- Jangan membuat backend/API baru atau mengasumsikan sinkronisasi online; protokol final mengikuti kontrak Platform Administrator App.
- Jangan mengubah schema/migration sebelum M7-01 memetakan struktur aktif dan membuktikan kebutuhan perubahan.
- Jangan memasukkan M7 sebagai pekerjaan yang harus diselesaikan agar M0–M6 dapat disebut selesai; M7 adalah milestone komersialisasi/onboarding pasca-MVP.

### Uji perangkat fisik wajib
- Pendaftaran baru dan draft yang dilanjutkan setelah force-close.
- QR Request kedaluwarsa, dipindai dua kali, dan dipindai pada produk/perangkat salah.
- QR Response valid, rusak, signature salah, replay, expired, serta terikat ke tenant/perangkat lain.
- Aktivasi demo 14 hari dan batas hari ke-14/15.
- Subscription laundry umum expired + grace 30 hari; partner-credit laundry parfum habis tanpa grace (order baru terkunci); backup/export tetap dapat dilakukan.
- Offline, restart perangkat, jam perangkat berubah, dan retry/double tap.

