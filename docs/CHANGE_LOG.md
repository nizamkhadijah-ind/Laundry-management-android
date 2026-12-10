# DOC-014 — Change Log

**Status:** RECOVERED / INITIAL HISTORY. Git commit adalah sumber rinci perubahan kode; dokumen ini mencatat perubahan spesifikasi/arsitektur.

## Aturan
Catat tanggal, dokumen/Decision ID, perubahan, alasan, dampak database/kode/migration, commit, dan status verifikasi. Jangan menggandakan seluruh commit history.

## Riwayat
| Periode | Perubahan | Dampak/sumber |
|---|---|---|
| 5–8 Des 2026 | Konsolidasi Product Specification dan Project Baseline | Visi laundry, subscriber umum vs mitra, roadmap |
| 5–8 Des 2026 | Navigasi lima menu dan dashboard data nyata | UX/app shell |
| 5–8 Des 2026 | CRM sederhana masuk MVP, terintegrasi ke profil pelanggan | Domain B |
| 5–8 Des 2026 | Nomor member otomatis; QR ditunda | Customer schema/UI |
| 5–8 Des 2026 | Nota digital/WhatsApp/PDF/Bluetooth dan template configurable + snapshot historis | Receipt domain |
| 5–8 Des 2026 | Ekspansi kafe/restoran dinyatakan visi jangka panjang, bukan scope implementasi | Batas produk |
| Tahap 20.10 | Struktur 15 dokumen induk dan status APPROVED/PROPOSED/OPEN/DEFERRED/DEPRECATED | Transkrip Rancang Aplikasi Laundry (24) |
| 7–9 Des 2026 | Pemulihan DDL Domain A sebagai kandidat historis, bukan migration final | Arsip chat lama |
| 7–9 Des 2026 | Audit Domain B: 15 tabel, empat CREATE TABLE historis, konflik ERD/dictionary | Arsip chat lama |
| 9 Des 2026 | Indeks status DOC-001 sampai DOC-015 dan catatan gap dipublikasikan | docs/arsip-chat-lama |
| 10 Des 2026 | DOC-003/004/008/010/011/012/013/014/015 dipulihkan sebagai dokumen konsolidasi | Commit pemulihan dokumen |
| 10 Des 2026 | Verification Matrix dibuat; prioritas P0/P1/P2 dan gerbang V1–V4 ditetapkan; DEC-059/R-DB-03 dan format Markdown terkait dikoreksi | `VERIFICATION_MATRIX_AND_PLAN.md`; master inventory; commit dokumentasi |
| 10 Des 2026 | Source verification Rancang Aplikasi Laundry (7): keputusan keuangan MVP DEC-068–DEC-071 dicatat; Product/MVP/Functional/Business Rules/ERD/Physical Spec/Data Dictionary/Roadmap/Test Strategy diselaraskan; gap schema dicatat | Transkrip sumber, commit dokumentasi, Risk Register R-FIN-01/02/03/05/06 |
| 10 Des 2026 | Koreksi inventaris first-pass memakai kunci `(database, table_name)`: 173 identitas fisik (141 LOCAL+32 SERVER), 172 nama berbeda; angka ini kemudian dikoreksi menjadi baseline aktif 172 identitas (140 LOCAL+32 SERVER; 171 nama) setelah `app_update_records` dikeluarkan sebagai kandidat | Master Table Inventory; audit inventaris; Decision Register DEC-059 |
| 10 Des 2026 | CRM sederhana: B2 `customer_notes`, B3 `customer_preferences`, B4 `customer_follow_ups` dikoreksi menjadi MVP Inti; test acceptance CRM ditambahkan | Data Dictionary, Audit Domain B, Test Strategy, Verification Matrix |
| 10 Des 2026 | A1–A10 Data Dictionary Group A dibandingkan dengan Data Dictionary Final; field dan tipe sama, aturan/constraint yang dibandingkan cocok; Group A ditandai mirror | `DATA_DICTIONARY_GROUP_A.md`; `DATA_DICTIONARY_FINAL.md`; Verification Matrix |
| 10 Des 2026 | Perbedaan qualified tables Domain H dipetakan sampai nama cache, acknowledgement, dan dua server additions; source-only acknowledgement tidak dihitung sebelum keputusan rename | Master Table Inventory; Audit Inventaris; Verification Matrix |
| 10 Des 2026 | DEC-OPEN-13–15 dan R-DB-11 mencatat tiga kelompok persetujuan pengguna yang dibutuhkan untuk menutup konflik ownership A/G, E/H dan D/F, serta baseline Domain H | Decision Register; Risk Register; Verification Matrix |

## Implementasi yang tercatat
- Android Kotlin, Jetpack Compose, Material 3, Room.
- Onboarding/setup usaha dan owner sudah diimplementasikan.
- Commit implementasi onboarding yang tercatat pada baseline konteks: 83f2a77bf8a0608941ac4af74bdc23d6040a0469.
- Alur setup/recovery/dashboard, repository onboarding, transaksi atomik business+owner, PBKDF2 PIN dan proteksi double-submit disebut dalam implementasi.
- Laporan AI Studio bukan bukti CI; changelog tidak menyatakan workflow lulus tanpa run aktual.

## Belum dapat dipastikan
Tanggal efektif beberapa revisi inventory (171/172; 139/140 local), konflik DDL/ERD/dictionary, perubahan applicationId, dan perbedaan tema awal vs baseline implementasi perlu ditelusuri ke commit/transkrip sebelum diberi tanggal final.

Format entri: YYYY-MM-DD | DOC/DEC ID | perubahan | alasan | dampak | migration | commit | status verifikasi.

| 10 Des 2026 | DEC-OPEN-13–15 disahkan mengikuti rekomendasi teknis: settings→G; approval queue dan announcement cache/outbox→H; supplier_payments→D; inventory_batch_allocations→F; Domain E=26 LOCAL+2 SERVER dan H=8 LOCAL+30 SERVER; server acknowledgement memakai `announcement_acknowledgements` | Ownership baseline disepakati; ERD/Data Dictionary masih perlu relokasi definisi dan ID; tidak ada DDL/migration dibuat |

| 10 Des 2026 | Rekonsiliasi first pass ERD/Data Dictionary: Domain E 26 LOCAL+2 SERVER (E27/E28); Domain H 8 LOCAL+30 SERVER (H-L07/H-L08); A8–A10 ditandai legacy; F memuat inventory_batch_allocations; G memuat tiga tabel pengaturan | Daftar/ownership diselaraskan; variasi field A8–A10/G1–G3 masih OPEN; app_update_records dikeluarkan sebagai kandidat; tidak ada DDL/migration dibuat |

| 10 Des 2026 | Baseline daftar ERD/DD dikoreksi menjadi 172 identitas fisik (140 LOCAL+32 SERVER; 171 nama berbeda); `app_update_records` dikeluarkan sebagai kandidat belum disahkan; kolom H-L07/H-L08 ditandai belum terverifikasi karena sumber hanya memastikan nama/fungsi | Tidak ada DDL/migration dibuat |

| 10 Des 2026 | DEC-075 menetapkan field kanonis pengaturan G: G1 NUMBER, G2 snapshot+actor+reason, G3 next_number+padding_length+reset_policy; A8–A10 menjadi legacy alias | Field dipilih mengikuti delegasi rekomendasi pengguna; constraint dan atomicity masih perlu audit |


| 10 Des 2026 | Verifikasi dokumen putaran pertama: status 12 kelompok dokumen ditandai PARTIALLY VERIFIED; enam kelompok tetap OPEN; konflik applicationId dicatat sebagai R-APP-01; baseline lama 171/139 lokal dan gap schema tetap dibuka | `VERIFICATION_MATRIX_AND_PLAN.md`; `OPEN_ISSUES_RISK_REGISTER.md`; commit verifikasi matrix `b3f20af7d92855d62be8b8e6ecf3db58431e65f4` |


| 10 Des 2026 | Koreksi verifikasi applicationId: pengguna mengonfirmasi perubahan nilai applicationId sudah sesuai; R-APP-01 ditutup dan keputusan terkini dicatat sebagai DEC-076. Klasifikasi kelengkapan dokumen dipisahkan dari status verifikasi. | `DECISION_REGISTER.md`; `OPEN_ISSUES_RISK_REGISTER.md`; `VERIFICATION_MATRIX_AND_PLAN.md` |


| 10 Des 2026 | Master Table Inventory diperkaya: 172 identitas fisik diberi klasifikasi produk, source of truth, PK, fase implementasi/migrasi, sumber dokumen, dan status verifikasi; koreksi ID `central_announcements` menjadi H34 (bukan H35); fase G1–G3 dipetakan ke M1-07/M1-08 | Cakupan produk mengikuti DOC-003; H-L07/H-L08 dan D21 tetap OPEN; belum membuat DDL/migration | Master Table Inventory; Verification Matrix; commit `3eae984b5c5064fbc41e054cd847334e94f50af8` dan `bec3ce1f8e965c1e2b79c8e082fa8b312a7843b0` | PARTIAL |

| 10 Des 2026 | Master Table Inventory: sumber pembahasan per domain dipetakan ke percakapan dan arsip; `account_transfers` ditandai beda nama field antara transkrip/DD; `rework_jobs` mengikuti acceptance M4 sebagai MVP Inti | Tidak mengubah DDL; mismatch D21 dan label ERD/DD tetap dicatat untuk rekonsiliasi | Master Table Inventory; commit `ecd8f10067b5b0b32304f3249accd911f790b4b8` | PARTIAL |


| 10 Des 2026 | Audit Master Table Inventory Domain A: 7/7 identitas A1–A7 cocok dengan ERD dan Data Dictionary; field/tipe/ketentuan cocok dengan Group A; klasifikasi MVP Inti dan fase M1-01–M1-06 cocok dengan Roadmap. A8–A10 dipastikan legacy pointer ke G1–G3, bukan tabel A terpisah. | Tidak mengubah struktur/DDL/migration; FK, UNIQUE, index, referential action, dan DDL SQLite tetap belum diuji | `MASTER_TABLE_INVENTORY.md`; Verification Matrix; commit inventory `42f234564e511d68471f61bce09e2b5aa982bf01`; commit matrix `aacd5565530703dfde99c4cbd0594c9ef3b8a5a5` | PARTIAL — rekonsiliasi inventaris lulus; skema fisik belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain B: 15/15 nama dan ID B1–B15 cocok antara inventaris, ERD, dan Data Dictionary; klasifikasi 12 MVP Inti/3 Lanjutan; fase roadmap cocok. ERD dikoreksi agar CRM B2–B4 menjadi MVP Inti sesuai keputusan pengguna. | Konflik field historis, relasi/constraint/index, dan DDL lengkap tetap OPEN; tidak ada perubahan tabel atau migration | ERD commit `ec3c8cc601245b601d4e73be6448da44a156786c`; inventory commit `1b25e54946fe3fbf223f8d9098408fba79ca83ae`; verification matrix commit `281cfc05a9116f8d527eb17cbbf4dcd7d8756dea` | PARTIAL — cross-check identitas dan klasifikasi lulus; schema belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain C: 15/15 nama dan ID C1–C15 cocok; klasifikasi 13 MVP Inti/2 Lanjutan dan fase M4/M4-Lanjutan dicocokkan. `rework_jobs` dinaikkan ke MVP Inti pada ERD dan Data Dictionary sesuai DOC-003 M4; tabel lokasi tetap lanjutan. | DDL/constraint/index fisik belum diuji; tidak ada tabel baru atau migration | ERD commit `1f4b8ed99099ecb26a1f4f526ed5e6119618a011`; DD commit `93fc90605a3748350a0ead281c31c354026ee67f`; inventory commit `3ab75e04cb7d47bb0fbc38c74922661138885213`; matrix commit `062aa29479ddb2e5644d98e19de762c85ea25dca` | PARTIAL — cross-check identitas dan klasifikasi lulus; schema belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain D: 21/21 nama/ID cocok; 20 MVP Inti/1 Lanjutan. ERD dikoreksi agar D1–D19 dan D21 mengikuti keputusan keuangan DEC-068–071; `supplier_payments` tetap lanjutan. Tiga tabel alokasi pembayaran dipertahankan terpisah. | D21 `account_transfers` tetap OPEN karena nama/kelengkapan field berbeda dari transkrip; settlement/payer/koreksi ledger/DDL masih perlu desain dan uji. Tidak ada tabel/migration baru | ERD commit `b93e2761c17161363ad98d7177a92093560d94a3`; inventory commit `878401962672d5e62f003d60e34656b208f32de3`; matrix commit `d9f2166d13506965397dc34586af3c6b809339b5` | PARTIAL — identitas/klasifikasi lulus; schema belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain E: 28 identitas fisik (26 LOCAL+2 SERVER), 27 nama berbeda; seluruh ID E1–E28 cocok. ERD dan Data Dictionary diselaraskan ke MVP Lanjutan untuk seluruh membership/loyalty/promo/program mitra sesuai DOC-003. | Cache LOCAL vs authoritative SERVER telah dibedakan; tidak ada FK lintas DB. Detail field/relasi/index/constraint/DDL tetap belum TECH-VERIFIED; tidak ada tabel/migration baru | ERD commit `0cef9ce8ee4db16959efcebe086602ec194e3370`; DD commit `6fef560272266e57f9f21b22b8ed34a62051af47`; inventory commit `267e3c1d3938274505c9d3f57e808b2c53ce592c`; matrix commit `782df09921581652146d9543ea98a1eb77e4255c` | PARTIAL — identitas/boundary/SoT/klasifikasi lulus; schema belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain F: 23/23 nama/ID cocok; seluruh tabel F1–F23 diklasifikasikan MVP Lanjutan sesuai DOC-003. ERD dan Data Dictionary diselaraskan dari label MVP Inti lama pada stok dasar. Boundary F11 `inventory_purchase_payments` vs D20 `supplier_payments` dan ownership F17 `inventory_batch_allocations` dipertahankan. | DDL/relasi/index/constraint fisik belum diuji; milestone F belum dijadwalkan; tidak ada tabel/migration baru | ERD commit `e94559a7477110026c99d668dc5abe3d0b6c8d12`; DD commit `28ae10a2407e468e4427d90b366f172e14c4449e`; inventory commit `9f168738bc520b26854fb76e897e591db10d2fff`; matrix commit `def980b1912d78b683bb97d7e2305967845761e5` | PARTIAL — cross-check identitas/ownership/klasifikasi lulus; schema belum TECH-VERIFIED |

| 10 Des 2026 | Audit Master Table Inventory Domain G: 25/25 nama/ID cocok; 23 MVP Inti/2 Lanjutan; G1–G3 M1-07/08, nota M5-A, reminder/backup/export M6; A8–A10 legacy. Label MVP Inti G22–G24 dilengkapi pada Data Dictionary. | DDL/FK/index/constraint belum TECH-VERIFIED; backup/restore belum ada bukti uji aktual; tidak ada tabel/migration baru | DD commit `3a0aff3f65b185e60fa053ad15150a777e93e5c0`; inventory commit `f303b7b819ea70f1f1172ced76c7d42acfc8ae77`; matrix commit `639885fbfdaeb9d3a931a2f27dd80029368d142a` | PARTIAL — cross-check inventaris lulus; schema/backup belum diuji |

| 10 Des 2026 | Audit Master Table Inventory Domain H: 38 identitas (8 LOCAL+30 SERVER) cocok; seluruh Domain H diselaraskan menjadi MVP Lanjutan pada ERD/DD sesuai DOC-003. H34/H35/H36 dan H-L07/H-L08 dipertahankan sesuai ownership/nama yang ditetapkan. | H-L07/H-L08 belum memiliki definisi kolom/PK; API/sync contract dan DDL fisik tetap OPEN; tidak ada tabel/migration baru | ERD commit `5e39445bf0457acdd6fb6952c10e605ff76ce3cf`; DD commit `b983bc89e0cd0fc250e8d4589efffe24f0b1e91f`; inventory commit `b924957e82352a810010c0748d58981cc043fdfe`; matrix commit `deac50ddf29248560addf931aa934ac2c06e7d0b` | PARTIAL — identitas/boundary/SoT/klasifikasi lulus; dua tabel lokal dan kontrak sync tetap OPEN |

| 10 Des 2026 | Rekonsiliasi klasifikasi Data Dictionary lintas Domain A–H: 15 label tahap produk yang belum tercantum ditambahkan. Pemeriksaan 172 ID unik vs inventaris menghasilkan 0 label hilang dan 0 mismatch MVP Inti/Lanjutan. | Tidak mengubah nama/kolom/relasi/migration; status teknis schema tetap PARTIAL/OPEN | Data Dictionary commit `0b27a319dc14a6d3c9978052f6e45ad671d3569d`; Verification Matrix commit `5cc88acf118013986e6a59b4c0316235e78604ad` | PARTIAL — klasifikasi lintas dokumen lulus; DDL belum TECH-VERIFIED |

| 10 Des 2026 | Rekonsiliasi global Master Table Inventory A–H: 172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda, 172 DD ID unik; 75 MVP Inti/97 MVP Lanjutan. Semua nama/domain/database/DD ID cocok; 172 label tahap DD lengkap tanpa mismatch; klasifikasi ERD yang dicantumkan cocok dengan inventaris. Verification Matrix diperbarui dengan hasil global. | H-L07/H-L08 belum memiliki kolom/PK; D21 field masih konflik; provenance pesan pengguna per baris serta relasi/FK/constraint/index/DDL tetap OPEN. Tidak ada tabel/migration baru | Verification Matrix commit `9c3e9cbffe0a7c9bcc475bd6a407ec7937e9c9a2`; Master Table Inventory commit `b924957e82352a810010c0748d58981cc043fdfe`; Data Dictionary commit `0b27a319dc14a6d3c9978052f6e45ad671d3569d` | PARTIAL — rekonsiliasi identitas/klasifikasi lulus; schema belum TECH-VERIFIED |


| 10 Des 2026 | Rekonsiliasi D21 `account_transfers` dengan spesifikasi rinci transkrip Rancang Aplikasi Laundry (29): definisi 13 kolom lengkap, nama final `from_account_id`/`to_account_id`, relasi ledger, constraint, atomicity, reversal dan idempotency dicatat pada Data Dictionary dan ERD. | DDL, composite FK, UNIQUE/CHECK, index, dan atomic transaction belum diuji di SQLite/Room; H-L07/H-L08 tetap memerlukan keputusan detail schema | DD `8bb42188691cc15f47948a082596d5327ea27826`; Inventory `76bf835732d5a7b68355ea8abc45d75be29392d7`; ERD `d5bf60a605b7c8078ccb9c53095e55aa955c6877`; Matrix `eb714042bb444aab6b8540cb603b0ab85c8364d7` | PARTIAL — spesifikasi konseptual D21 direkonsiliasi; DDL belum diuji |


| 10 Des 2026 | Pemulihan spesifikasi arsip H-L07/H-L08: elemen data konseptual dan unique key ditemukan. H-L07 unik announcement+version; H-L08 unik announcement+version+user. DD, ERD, Inventory, dan Verification Matrix diperbarui. | Nama/tipe kolom fisik, PK, retry lifecycle, mapping user/device, expiry/withdrawal, dan retensi belum ditetapkan; tidak membuat DDL/migration | DD `e9a37aea0b4099844c64ecacf8c3393b44ad6034`; Inventory `1c70dff39139d16b5fa1636d37522f2eb2be3daf`; ERD `c6c9ccb80e18f15c509be1871d6ecc5dba95ab7b`; Matrix `ca1f498277e8714e1e87da918566c576c8244018` | PARTIAL — sumber historis pulih; definisi fisik menunggu keputusan |

| 10 Des 2026 | Persetujuan rancangan resmi H-L07/H-L08: PK UUIDv4 dan kolom rancangan ditetapkan; H-L07 memakai snapshot JSON + soft withdrawal; H-L08 memakai idempotency key dan ACK state; retry/backoff didelegasikan ke H-L04 `sync_operations` | Data Dictionary, Master Table Inventory, ERD, Verification Matrix; spesifikasi konseptual selesai, tetapi tipe fisik/API/DDL/index/signature verification/retensi tetap perlu uji; tidak ada DDL/migration dibuat | DD `6f87be6f4f1c37694316813cd99edbf0a9a0e644`; Inventory `85f0e9f0db90b852a11d3220724ec18b26889763`; ERD `8cb8bcd158e38b4d569b22972ee227383f7682e8`; Matrix `0d79c09da5a984b93f529de2cb8208b7cb1bcd6a` | SPECIFICATION-RESOLVED / TECHNICAL PARTIAL |

| 10 Des 2026 | Register kanonis audit constraint A–H dibuat dari hasil audit inventaris dan sumber historis; constraint Domain H dipulihkan dari arsip, H-L07/H-L08 ditandai specification-resolved, dan seluruh domain tetap belum TECH-VERIFIED sampai DDL/schema serta test integritas dibuktikan | `docs/DATABASE_CONSTRAINT_AUDIT_A-H.md`; commit `a174b27f6d5ab34fc8fb89684a13b8e81b3097e4` |

| 10 Des 2026 | Penelusuran ulang chat lama memulihkan hasil audit blueprint DDL: kandidat Domain A Chat 32 telah diuji sintaks SQLite in-memory (7 tabel/6 index, FK check kosong pada DB kosong); blueprint Domain B empat CREATE TABLE telah direview tetapi tidak lengkap/tidak diuji sebagai skrip domain; standar constraint lintas domain dan artefak SQL historis ditautkan ke register kanonis. Tidak mengubah DDL atau migration. | `docs/arsip-chat-lama/AUDIT_PEMULIHAN_DDL_DAN_KONFLIK.md`, `AUDIT_DOMAIN_B_DAN_DDL.md`, `sql/*`, `docs/DATABASE_CONSTRAINT_AUDIT_A-H.md` |


| 10 Des 2026 | Audit konsolidasi Verification Matrix: status lama applicationId ditutup sesuai DEC-076; H-L07/H-L08 dan D21 ditandai specification-resolved tetapi belum TECH-VERIFIED; bukti audit historis Domain A/B dipulihkan; baseline usang Project Baseline/System Architecture dan gap finansial/DDL dicatat; klasifikasi kelengkapan ditetapkan 6 lengkap untuk perannya dan 10 belum lengkap (15 DOC + Master Table Inventory). | `VERIFICATION_MATRIX_AND_PLAN.md` bagian 2T; tidak mengubah kode, keputusan produk, schema, DDL, atau migration | `99f5f52450d841cf266009b564e6020847acd47a` | PARTIAL — audit dokumentasi, bukan verifikasi implementasi |


| 10 Des 2026 | Rekonsiliasi `PROJECT_BASELINE.md` dengan baseline aktif: 172 identitas fisik (140 LOCAL+32 SERVER), Domain E 26 LOCAL+2 SERVER, 171 nama berbeda, dan klasifikasi 75 MVP Inti+97 MVP Lanjutan. Cakupan keuangan DEC-068–071 ditegaskan sebagai MVP bertahap M5-A–M5-D; status implementasi diperjelas sebagai parsial karena onboarding/setup telah tercatat, bukan seluruh M0 selesai. Application ID/namespace dicantumkan sesuai konfigurasi dan DEC-076. | Hanya dokumentasi baseline; tidak mengubah keputusan produk, inventaris, schema, DDL, migration, atau kode. Commit `db711adfeff918582b2ec79bbc8f8d11c4cf664f`; Verification Matrix DOC-001 masih perlu diperbarui setelah rekonsiliasi silang. | PARTIAL — isi dokumen diverifikasi ulang di GitHub; bukan verifikasi implementasi atau database |

| 10 Des 2026 | Verification Matrix diperbarui setelah audit `PROJECT_BASELINE.md`: DOC-001 mencatat baseline telah direkonsiliasi, referensi 171 tabel yang masih tersisa pada Product Specification dan angka 139 LOCAL pada System Architecture dipisahkan sebagai pekerjaan berikutnya. Urutan tindakan diubah agar koreksi dokumen dilakukan satu per satu. | `VERIFICATION_MATRIX_AND_PLAN.md` bagian DOC-001, 2T.2, dan 2T.5; commit `6977ea602a7fb397bed16b1c38f5a86f13f92b59` | PARTIAL — status dokumentasi diperbarui; belum ada verifikasi implementasi/database baru |

| 10 Des 2026 | Koreksi referensi inventaris pada bagian 15 `PRODUCT_SPECIFICATION.md`: baseline database proyek diperbarui menjadi 172 identitas fisik (140 LOCAL + 32 SERVER) dan 171 nama tabel berbeda. Diperjelas bahwa angka inventaris global bukan instruksi implementasi seluruh tabel/modul persediaan pada tahap awal MVP. | Hanya dokumentasi produk; tidak mengubah scope modul persediaan, klasifikasi MVP, ownership, schema, DDL, migration, atau kode. Commit `b30e946f3d73c70d7ff2c969bfd310f537bbee7a`. | PARTIAL — isi file diverifikasi ulang di GitHub; bukan verifikasi implementasi atau database |

| 10 Des 2026 | Verification Matrix diperbarui setelah koreksi Project Baseline dan Product Specification. DOC-001 kini mencatat rekonsiliasi inventaris 172/140+32 serta cakupan keuangan MVP DEC-068–071; bagian 2U merekam rekonsiliasi baseline dan bagian 2V merekam koreksi referensi inventaris Product Specification. Prioritas berikutnya dipindahkan ke sinkronisasi System Architecture. | Hanya status dan rencana verifikasi dokumentasi; tidak mengubah keputusan bisnis, schema, DDL, migration, atau kode. Commit `219fb5893186113827db556e10c3000087590152`. | PARTIAL — perubahan diverifikasi ulang di GitHub; bukan verifikasi implementasi/database |
