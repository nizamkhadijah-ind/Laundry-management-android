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


| 10 Des 2026 | DEC-085 — `business_security_settings` disahkan sebagai A11 Domain A / LOCAL / MVP Inti. A8–A10 tetap legacy pointer Domain G. ERD, Data Dictionary Final/Group A, Master Table Inventory, Project Baseline, Decision Register, Risk Register, Verification Matrix, dan Consistency Gate diselaraskan; baseline menjadi 178 identitas fisik (146 LOCAL+32 SERVER; 177 nama berbeda). | Rekonsiliasi identitas/ownership saja; implementasi Room v4 dipertahankan; tidak membuat tabel, DDL, atau migration baru. Detail fisik belum TECH-VERIFIED. | Commit dokumentasi DEC-085 | PASS — identity reconciliation; technical verification remains open |

| 10 Des 2026 | Langkah 5 — audit dependency dan kesiapan pengujian: peta dependency M0–M6/H dicatat; test readiness dinilai PARTIAL/NOT READY; baseline aktif 178 identitas diselaraskan pada dokumen arsitektur/produk/fisik/register/inventory; temuan schema Room v5 belum diekspor, CI pascaperubahan kode belum ada, belum ada androidTest, dan konflik scope UI pegawai M1 dicatat. | Roadmap, Test Strategy, Verification Matrix 2Z.6, Consistency Gate Matrix Bagian 13, Risk Register R-TEST-01/02 dan R-ROADMAP-01; referensi CI run 48506083820 pada commit 5084adcf dan code commit 4af66c4 setelahnya. | Dokumentasi saja; tidak ada DDL, Entity, DAO, migration, atau kode aplikasi diubah. | Langkah 5 IN PROGRESS / NOT PASS; gate keseluruhan tetap IN PROGRESS |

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

| 10 Des 2026 | Sinkronisasi `SYSTEM_ARCHITECTURE.md` dengan inventaris aktif: 140 identitas tabel LOCAL + 32 SERVER (172 identitas fisik; 171 nama berbeda). Status implementasi diperjelas sebagai parsial dan urutan M5 diperinci menjadi M5-A sampai M5-D tanpa mengubah seluruh cakupan keuangan dari MVP. | Hanya dokumentasi arsitektur/roadmap; pilihan backend, hosting, autentikasi, enkripsi DB, schema, DDL, migration, dan kode tidak diubah. Commit `d17abf9e037fc5527a680158944e7f9dcbf6b58d`. | PARTIAL — isi file diverifikasi ulang di GitHub; bukan verifikasi implementasi/database |

| 10 Des 2026 | Verification Matrix disinkronkan dengan Product Specification dan System Architecture yang telah diperbarui. Bagian 2W merekam koreksi inventaris 140 LOCAL+32 SERVER, total 172 identitas/171 nama, pembagian M5-A–M5-D, dan status keputusan backend/security yang tetap OPEN. Prioritas selanjutnya dialihkan ke penutupan gap desain fisik Domain D dan rekonsiliasi B-01–B-14. | Hanya status audit dan urutan kerja dokumentasi; tidak mengubah scope, keputusan bisnis, schema, DDL, migration, atau kode. Commit `517cd204601a8dc0015e373ff9cbe2e2f2289901`. | PARTIAL — perubahan diverifikasi ulang di GitHub; bukan verifikasi implementasi/database |

| 10 Des 2026 | R-FIN-05 ditutup pada `OPEN_ISSUES_RISK_REGISTER.md`: definisi 13 kolom `account_transfers` telah dipulihkan dari transkrip Rancang Aplikasi Laundry (29) dan diselaraskan di Data Dictionary, ERD, serta Inventory. Penutupan hanya mencakup kelengkapan definisi kolom; DDL dan constraint tetap OPEN. | Koreksi status issue; tidak mengubah jumlah tabel, keputusan transfer, schema, DDL, migration, atau kode. Commit `dc52863d82293cba1d09ee7f684d819cb67269fe`. | PARTIAL — rekonsiliasi sumber/spesifikasi, bukan verifikasi DDL/runtime |

| 10 Des 2026 | Decision Register menambahkan DEC-077 dan DEC-078 berdasarkan persetujuan eksplisit pada transkrip Rancang Aplikasi Laundry (7): kas kecil serta transaksi modal/pemilik (setoran, prive, pengembalian modal, pinjaman pemilik, dan pembayaran kembali). Aturan akuntansi dasarnya dicatat; desain tabel/ledger fisik belum diputuskan. | Hanya pencatatan keputusan produk yang sudah disetujui; tidak menambah tabel, schema, DDL, migration, atau kode. Commit `6d6ce72c04de04f8a30a6fe367ea6ba4676a440e`. | APPROVED-USER — keputusan sumber; desain teknis tetap OPEN |

| 10 Des 2026 | `PRODUCT_SPECIFICATION.md` bagian 11 dilengkapi dengan kas kecil sebagai akun kas tersendiri dan transaksi modal/pemilik (setoran, prive, pengembalian modal, pinjaman pemilik, pembayaran kembali), mengikuti DEC-077/DEC-078. Invarian akuntansi dicatat agar modal/prive/pinjaman tidak salah diklasifikasikan sebagai pendapatan atau biaya. | Hanya dokumentasi scope produk; desain ledger fisik tetap OPEN, tidak ada tabel/schema/DDL/migration/kode baru. Commit `88391ed795212f5a3357adaac20c582a9219817f`. | PARTIAL — scope produk tercatat; belum TECH-VERIFIED |

| 10 Des 2026 | `BUSINESS_RULES.md` bagian 8 diperluas dengan aturan kas kecil dan transaksi pemilik sesuai DEC-077/DEC-078: akun kas kecil terpisah, top-up sebagai transfer internal, cash count/selisih melalui adjustment, serta pemisahan ekuitas, prive, pinjaman pemilik, dan pembayaran kembali. | Aturan bisnis saja; belum menetapkan struktur tabel atau DDL. Tidak mengubah inventory, schema, migration, atau kode. Commit `ca350880643c0c3a077049aed256ab0fd34dd351`. | PARTIAL — aturan bisnis tercatat; desain fisik masih OPEN |

| 10 Des 2026 | Koreksi konsistensi sumber D21 `account_transfers`: Data Dictionary dan ERD kini menggunakan `transaction_type = ACCOUNT_TRANSFER` serta FK eksplisit `financial_transactions.account_transfer_id` ke `account_transfers.id`, selaras dengan whitelist sumber D7. Referensi polimorfik `source_type/source_id` dihapus dari uraian D21. | Koreksi konsistensi dokumentasi relasi; tidak mengubah 13 kolom D21, jumlah tabel, keputusan bisnis, DDL, migration, atau kode. DD commit `e8b543f0a7f51c2f64c760c562d1f24707188649`; ERD commit `c9b1fd565d0bf4be2f226dbd265f186118f066d9`. | SPECIFICATION-ALIGNED — belum TECH-VERIFIED |

| 10 Des 2026 | Koreksi daftar hal belum final pada `DATABASE_PHYSICAL_SPECIFICATION.md`: nama/13 kolom D21 `account_transfers` tidak lagi dicatat sebagai gap definisi karena telah direkonsiliasi dari transkrip (29) dan diselaraskan di DD/ERD/Inventory. Item terbuka diubah menjadi verifikasi teknis composite FK, UNIQUE/CHECK, index, atomicity, idempotency, dan migration. | Physical Specification commit `a14124f8001286a44a21096766dabfdffbef4b6c`; R-FIN-05 tetap CLOSED hanya untuk pemulihan definisi kolom. | PARTIAL — rekonsiliasi dokumentasi; DDL/runtime D21 belum diverifikasi |

| 10 Des 2026 | Risk Register menambahkan R-FIN-07: kas kecil dan transaksi pemilik yang telah disetujui sebagai MVP belum memiliki representasi lengkap pada sumber ledger Domain D. Isu ini harus diselesaikan sebelum DDL Domain D dibekukan; tidak otomatis berarti harus menambah tabel. | Hanya pencatatan gap desain; tidak mengubah keputusan, inventory, schema, DDL, migration, atau kode. Commit `a83e4a881caf2bb778f9a4a85710987f784f847a`. | OPEN — desain fisik belum diputuskan |

| 10 Des 2026 | `DATABASE_CONSTRAINT_AUDIT_A-H.md` bagian Domain D diperluas berdasarkan DEC-068–071, DEC-077/078, Data Dictionary, ERD, Risk Register, dan transkrip sumber. R-FIN-05 dipisahkan sebagai CLOSED untuk definisi kolom D21; R-FIN-01/02/03/06/07 tetap gap fisik. Konflik D7/D21 tentang source polymorphic vs FK eksplisit juga dicatat sebagai koreksi yang telah diselaraskan di DD/ERD. | Audit spesifikasi dan pencatatan gap saja; tidak menambah tabel/kolom, DDL, migration, atau kode. Commit `964a0e14b564964712ee0ee7a1f73d2ff949c104`. | PARTIAL — sumber/spesifikasi direkonsiliasi; DDL/runtime belum diverifikasi |

| 10 Des 2026 | Verification Matrix bagian 2X mencatat pemulihan cakupan Domain D dari transkrip: DEC-077/078 untuk kas kecil dan transaksi pemilik; R-FIN-05 ditutup untuk nama kolom D21; R-FIN-01/02/03/06/07 tetap OPEN. D7/D21 diselaraskan ke FK eksplisit `account_transfer_id`. | Hanya pembaruan status audit dan traceability; tidak mengesahkan desain fisik baru, menambah tabel/kolom, DDL, migration, atau kode. Commit `1591b11b4e5bcfad7c099aca2d97c042b847aaaf`. | PARTIAL — cakupan sumber dipulihkan; skema belum TECH-VERIFIED |

| 10 Des 2026 | Verification Matrix dirapikan setelah audit Domain D: bagian 2U dipulihkan untuk Project Baseline; DEC-077/078 ditambahkan ke status SOURCE/CROSS-VERIFIED parsial; urutan prioritas diperbarui dan langkah audit constraint duplikat dihapus. | Hanya perbaikan traceability dan prioritas; tidak mengubah keputusan bisnis, schema, DDL, migration, atau kode. Commit `f195556987d539c3021b362db762df2f32bd6fe8`. | PARTIAL — status dokumen diverifikasi; implementasi belum diuji |

## Rekonsiliasi terbaru — 10 Desember 2026

> Entri historis dengan angka inventaris 172/140 LOCAL/171 nama dan Domain D 21 tetap dipertahankan sebagai riwayat keadaan saat itu. Entri tersebut telah **disupersede** oleh baseline aktif di bawah; jangan menggunakannya sebagai acuan terkini.

| Tanggal | Dokumen/keputusan | Perubahan dan alasan | Dampak database/kode/migration | Commit dan status |
|---|---|---|---|---|
| 2026-12-10 | DEC-079–DEC-082; Domain D | Struktur settlement `payment_settlements`, pemisahan tiga tabel alokasi, payer terpisah, transfer deposit/kredit berpasangan, `account_adjustments`, enam sumber eksklusif `financial_transactions`, serta semantik `credit_limit_amount` diselaraskan sebagai keputusan specification-resolved. | Domain D berubah dari 21 menjadi 24 identitas LOCAL; total inventaris berubah menjadi 175. Tidak ada DDL, migration, atau kode yang dibuat/diubah oleh keputusan dokumentasi ini. Composite FK, ownership, allocation bounds, approval, atomicity, idempotency, dan constraint tetap perlu verifikasi teknis. | Decision Register; ERD; Data Dictionary; Physical Specification; Business Rules; Constraint Audit; Verification Matrix. SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION OPEN. |
| 2026-12-10 | R-FIN-07 / DEC-083–084 | Pemetaan konseptual kas kecil dan transaksi pemilik ditutup: PETTY_CASH, transfer top-up, expense standar, D23 cash_counts, D22 owner_funding_transactions, klasifikasi `CASH_VARIANCE` pada account_adjustments, serta FK sumber ketujuh. | Domain D=26 LOCAL; baseline 177 (145 LOCAL+32 SERVER; 176 nama berbeda); 80 MVP Inti+97 MVP Lanjutan. DDL/Room migration/kode tidak dibuat; TECH-VERIFY tetap OPEN. | Decision Register `e376fef`; ERD `7ecf06f`; Data Dictionary `f6a4f68`; Physical Specification `f2f898f`; Business Rules `d3533e5`; Constraint Audit `f449e9d`; Risk Register `bcdaaaa`; Inventory `2808cb5`; Project Baseline `d79df78`; System Architecture `bd0c795`; Product Specification `caab526`; Verification Matrix `487c3ea`. SPECIFICATION-RESOLVED / TECHNICAL VERIFICATION OPEN. |
| 2026-12-10 | `PROJECT_BASELINE.md` | Diselaraskan ke baseline aktif: 177 identitas fisik (145 LOCAL+32 SERVER), 176 nama berbeda, Domain D=26, dan 80 MVP Inti+97 MVP Lanjutan. Cakupan Domain D DEC-079–084 serta R-FIN-07 dicatat dengan pemisahan status spesifikasi dan verifikasi teknis. | Dokumentasi saja; tidak mengubah schema/DDL/migration/kode. | Commit `e28c6a9b1a4a43f144e24d414bdc7346b3c84235`. DOKUMENTASI DIPERBARUI; bukan TECH-VERIFIED. |
| 2026-12-10 | `SYSTEM_ARCHITECTURE.md` | Baseline LOCAL/SERVER dan Domain D diperbarui; batas sumber kebenaran, keputusan settlement/ledger, dan status R-FIN-07 dijelaskan. | Dokumentasi arsitektur saja; tidak menetapkan framework backend, enkripsi, DDL, atau kontrak sinkronisasi final. | Commit `bd0c795ee293b95f31b23fbaf5709e98d718f6d1`. DOKUMENTASI DIPERBARUI; bukan verifikasi implementasi. |
| 2026-12-10 | `PRODUCT_SPECIFICATION.md` | Baseline inventaris diperbarui dan keputusan Domain D DEC-079–082 dimasukkan; R-FIN-07 diselesaikan pada level spesifikasi melalui DEC-083/084; D22 dan FK sumber ketujuh ditetapkan. | Dokumentasi kebutuhan produk saja; tidak membuat tabel/DDL/migration atau mengubah kode. | Commit `3e9a661065d3b8cb09fde6ad565ff78830e6060c`. DOKUMENTASI DIPERBARUI; bukan TECH-VERIFIED. |
| 2026-12-10 | `CHANGE_LOG.md` | Riwayat ini ditambah snapshot rekonsiliasi terkini dan penanda bahwa angka lama adalah histori yang telah disupersede. | Dokumentasi saja. | Entri ini; diverifikasi ulang setelah commit. |



| 2026-12-10 | Pemeriksaan kesiapan verifikasi teknis Domain D dan H | Arsip Domain D/H ditelusuri terhadap kebutuhan audit. Keduanya merupakan rekonstruksi spesifikasi, bukan paket DDL lengkap; bukti schema Room/SQLite, migration, dan schema PostgreSQL/server yang dapat diuji belum tersedia pada target pemeriksaan. | Tidak ada perubahan keputusan, schema, DDL, migration, atau kode. Domain D dan H dicatat TECHNICAL VERIFICATION BLOCKED sampai artefak implementasi aktual tersedia. | Constraint Audit bagian 10; Verification Matrix bagian 2Z. Commit audit 6abcdcc21e077b812cb6f9f832a3be0758f95141; commit matrix 7c69e540722de4105472c9816c3a8532e840be7c. |

| 2026-12-10 | Audit lanjutan implementasi aktual Domain D/H | Pemeriksaan branch `main` menemukan Room v4 hanya memuat enam entity core; Domain D 0/26 dan Domain H lokal 0/8 belum diimplementasikan. Tidak ada server schema/migration/backend H. Blueprint historis D hanya dua CREATE TABLE lengkap dan memakai source FK lama; blueprint H hanya lima CREATE TABLE server. `business_security_settings` juga ditemukan di Room v4 tetapi belum ada di Master Table Inventory. | Dokumentasi audit dan risk register diperbarui. Tidak membuat/mengubah DDL, migration, kode, atau baseline jumlah 177. Status D/H: NOT IMPLEMENTED IN AUDITED MAIN; technical verification menunggu implementasi. Tidak ada build/test yang dijalankan. | Constraint Audit `13446dc1fe4527268e280e039e9a4693cbfe6878`; Verification Matrix `faf580a591de4c795d1144e871d2e8e1711190a0`; Open Issues `ac5a5a89542f72f4b1c46176f872f67dcc78fa0a`. |

| 2026-12-10 | Penutupan provenance arsip SQL Domain D/H | Tiga berkas fragmen SQL historis (76 blok) diperiksa. D hanya memiliki dua CREATE TABLE lengkap, potongan CHECK lima-source lama, dan index alokasi; H memiliki satu partial unique index binding perangkat tanpa definisi tabel. Fragmen tidak menutup schema D/H dan tidak mengubah status implementasi. | Audit dan verification matrix diperinci. Tidak ada DDL/migration/kode yang dijalankan atau dibuat. | Constraint Audit `959f23a1b17f8ea11e09bd5c98dd6e9af531ecfb`; Verification Matrix `335edce7451a500f0f79ddea699840833b8e7f3c`. |

 
| 2026-12-10 | Audit implementasi aktual Domain A, B, C, E, F, dan G | Source tree, Room v1–v4, Master Table Inventory, layar UI, repository/DAO, dan test source diperiksa pada branch main. Domain A terpetakan 5/7; B 0/15; C 0/15; E 0/28 (26 LOCAL+2 SERVER); F 0/23; G 0/25. Entity tambahan `business_security_settings` ditemukan di Room tetapi belum tercatat di inventory. | Constraint Audit bagian 11, Verification Matrix bagian 2Z.3, dan R-DB-14 diperbarui. Tidak mengubah kode, schema, migration, atau baseline 177. Tidak menjalankan build/test/device test. | Dokumentasi audit disimpan pada commit perubahan berurutan; setiap file diverifikasi ulang setelah update. |


| 2026-12-10 | Pemeriksaan kesiapan implementasi database | Readiness gate menilai baseline, kontrak fisik, implementasi Room, migration/schema export, test harness, CI evidence, keamanan/backup, serta dependency lokal/server. Kesimpulan: NOT READY FOR BROAD IMPLEMENTATION; implementasi lokal boleh maju per dependency slice setelah kontrak fisik slice diverifikasi. | Verification Matrix bagian 2Z.4 diperbarui. Tidak membuat DDL/entity/migration/kode dan tidak menjalankan build/test baru. Baseline inventaris 177 tidak berubah. | Pemeriksaan pada main HEAD `5a32dd452648ecd1f9d5b74fb0215c13624fa950`; workflow sukses terakhir yang ditemukan adalah run 48506083820 pada commit kode `5084adcf4e377a56b02f2c60fc44af610117f2e5`, bukan HEAD dokumentasi audit. |


| 2026-12-10 | Pembuatan Consistency Gate Master Matrix | Dibuat register induk 23 dokumen dalam `docs/CONSISTENCY_GATE_MASTER_MATRIX.md`, hierarki sumber kebenaran, 17 pemeriksaan silang, known gaps, status awal kelompok, kriteria PASS/FAIL/OPEN/BLOCKED/NOT AUDITED, serta larangan DDL/Entity/DAO/schema/migration sebelum gate lulus. | Langkah 1 COMPLETE. Consistency gate keseluruhan tetap NOT PASSED / NOT YET AUDITED; matriks bukan bukti kelulusan audit. Tidak mengubah kode, baseline 177, DDL, schema, Entity, DAO, atau migration. | Matriks dibuat pada commit `13279c971e1db3e88ded86729b1a04e5739734ac`; pemeriksaan dilakukan pada baseline main `9fb39ec09a4415b1c25861dd300582595383dc01`. |
 
| 10 Des 2026 | Consistency Gate Langkah 2 — rekonsiliasi Domain A: A5a `business_security_settings` dikonfirmasi ada pada Data Dictionary dan Room v4 tetapi tidak ada pada ERD/inventory; baseline 177 dipertahankan menunggu keputusan eksplisit. A6/A7 dicatat sebagai gap implementasi. Audit source menemukan FK `users` dan `registered_devices` belum composite tenant-aware; `user_permissions`/`user_sessions` sesuai deklarasi. R-DB-13 menjadi blocker P1; interpretasi awal FK root tenant sebagai gap (R-DB-15) kemudian dikoreksi sebagai false positive dan ditutup. | Data Dictionary, ERD Induk, Master Table Inventory, Physical Specification, Constraint Audit Bagian 12, Verification Matrix 2Z.5, Consistency Gate Master Matrix; tidak ada perubahan kode/DDL/Entity/DAO/schema/migration; tidak ada build/test dijalankan. | Documentation-only reconciliation; commits recorded in Git history | COMPLETE sebagai pekerjaan; Domain A gate NOT PASSED |

 
| 10 Des 2026 | Koreksi audit consistency gate Domain A: interpretasi awal FK satu kolom `users.business_id`/`registered_devices.business_id` ke root `businesses(id)` dibatalkan sebagai false positive; root tenant memang direferensikan melalui PK tunggal, sedangkan composite FK berlaku pada relasi antarentitas anak. R-DB-15 ditutup; hanya R-DB-13 tetap blocker identitas A5a. | Constraint Audit Bagian 12, Physical Specification Bagian 13, Verification Matrix 2Z.5, Consistency Gate Master Matrix, Risk Register; documentation-only, tidak ada perubahan kode/DDL/migration. | Correction commits recorded in Git history | VERIFIED BY FETCH |


## 2026-12-10 — Consistency Gate Langkah 3: Audit silang seluruh identitas

- **Dokumen:** `CONSISTENCY_GATE_MASTER_MATRIX.md`, `MASTER_TABLE_INVENTORY.md`.
- **Perubahan:** mencatat hasil audit silang seluruh identitas Domain A–H; CG-02, CG-03, dan CG-04 ditegaskan PASS pada ruang lingkup identitas.
- **Hasil:** 178 identitas aktif cocok pada inventory, ERD, dan Data Dictionary; 146 LOCAL + 32 SERVER; 177 nama berbeda; `partner_program_rules` sah muncul pada LOCAL dan SERVER; `app_update_records` tetap kandidat yang dikecualikan.
- **Batas:** tidak mengubah atau menyatakan lulus audit kolom, relasi, constraint, DDL, migration, maupun implementasi.
- **Kode/DDL/migration:** tidak ada perubahan.
- **Commit hasil:** matrix `9d59d63a41c624636013612981ff81f8eb136b1e`; inventory `9816c78fd3eed8af7549bfbe0a0812b940c55a2c`.
- **Verifikasi:** kedua file di-fetch ulang dari GitHub dan kontennya cocok dengan hasil update.


## 2026-12-10 — Consistency Gate Langkah 4: Audit relasi ERD ↔ Data Dictionary

- **Dokumen bukti:** `CONSISTENCY_GATE_MASTER_MATRIX.md`.
- **Pemeriksaan:** ERD Bagian 5–6, relasi/kardinalitas Domain A–H, batas LOCAL/SERVER, serta definisi C5 `tasks` dan C6 `task_assignees`.
- **Temuan aktif:** CG-05-01 — ERD Bagian 6.3 meminta relasi target tugas eksplisit dan melarang referensi polimorfik sebagai pengganti FK; Data Dictionary C5 justru menggunakan `target_type` + `target_id` non-FK.
- **Status:** FAIL / NOT PASSED. Langkah 4 belum lulus; tidak ada keputusan desain yang dipilih sepihak.
- **Dampak:** integritas target dan tenant pada task tidak dapat dijamin oleh FK sesuai kontrak ERD saat ini.
- **Perubahan:** hanya pencatatan status dan bukti pada master gate. ERD, Data Dictionary, kode, DDL, Entity, DAO, schema server, dan migration tidak diubah.
- **Commit master gate:** `f3eac56dfd8e929a3e742bf5c694d37125e13d4e`.
- **Verifikasi:** file master gate dan Change Log di-fetch ulang setelah update.


## 2026-12-10 — Penyelesaian CG-05-01: relasi target `tasks`

- **Keputusan:** DEC-086 menetapkan `task_scope` dan target eksplisit melalui FK nullable terpisah untuk order, order item, snapshot tahap produksi, dan incident; GENERAL tidak memiliki target. Composite FK memakai `business_id`; CHECK memastikan hanya target sesuai scope yang terisi.
- **Dokumen diselaraskan:** `ERD_INDUK_FINAL.md` Bagian 5.3/6.3, `DATA_DICTIONARY_FINAL.md` C5, `DECISION_REGISTER.md`, dan `CONSISTENCY_GATE_MASTER_MATRIX.md`.
- **Hasil:** CG-05-01 RESOLVED. Kontrak tidak lagi memakai `target_type` + `target_id` non-FK.
- **Batas:** CG-05 dan Langkah 4 tetap IN PROGRESS sampai audit menyeluruh seluruh relasi/kardinalitas/FK dalam cakupannya selesai. Tidak ada DDL, Entity, DAO, schema server, migration, atau kode yang dibuat/diubah.
- **Verifikasi:** seluruh dokumen yang diperbarui di-fetch ulang dari GitHub dan konten diverifikasi.
- **Koreksi kelengkapan FK target:** Data Dictionary B11 `order_items` dan C13 `incidents` mensyaratkan UNIQUE `(business_id, id)` sebagai candidate key bagi composite FK dari `tasks`. Key yang sama telah tersedia pada `orders` dan `order_item_production_stages`.


## 2026-12-10 — Audit lanjutan Consistency Gate Langkah 4

- **Cakupan:** ERD Induk Final Bagian 5–6, Data Dictionary Final Domain C dan D serta relasi lintas domain, Master Table Inventory 178 identitas aktif.
- **Hasil:** CG-05-01 tetap RESOLVED. Ditemukan CG-05-02 (relasi production_stage_events ke snapshot tahap tidak eksplisit pada C4), CG-05-03 (konsistensi pasangan order_id dan order_item_id belum dijamin secara eksplisit pada C3/C4/C7/C10/C12/C13/C15), dan CG-05-04 (24 identitas aktif hanya tercantum dalam daftar inventaris ERD tanpa relasi ERD yang terdefinisi).
- **Status:** CG-05 FAIL pada temuan aktif; Langkah 4 tetap IN PROGRESS karena pencocokan seluruh relasi, kardinalitas, nullability, dan FK belum selesai.
- **Dampak:** risiko histori tahap terlepas dari snapshot yang benar, referensi silang order-item dalam tenant yang sama, dan relasi tabel tidak dapat diaudit secara eksplisit.
- **Perubahan:** hanya CONSISTENCY_GATE_MASTER_MATRIX.md dan CHANGE_LOG.md. ERD/Data Dictionary tidak diubah karena resolusi desain memerlukan rekonsiliasi, bukan asumsi sepihak. Tidak ada DDL, Entity, DAO, schema server, migration, atau kode yang dibuat/diubah.
- **Verifikasi:** kedua dokumen audit di-fetch ulang setelah update dan kontennya diverifikasi.

## 2026-12-10 — Penyelesaian CG-05-02: relasi snapshot tahap produksi dan event

- Persetujuan pengguna dicatat sebagai DEC-087.
- Dokumen diselaraskan: DATA_DICTIONARY_FINAL.md (C2–C4), ERD_INDUK_FINAL.md (Bagian 5.3), DECISION_REGISTER.md, dan CONSISTENCY_GATE_MASTER_MATRIX.md.
- C3 order_item_production_stages menyimpan composite FK tenant-aware (business_id, workflow_id, production_stage_id) ke master C2 agar tahap berasal dari workflow yang sama, serta data snapshot historis. C4 production_stage_events menyimpan FK tenant-aware order_item_production_stage_id ke snapshot C3; event tidak memiliki FK langsung ke master. Satu snapshot dapat memiliki nol atau banyak event; setiap event wajib menunjuk satu snapshot.
- Hasil: CG-05-02 RESOLVED. CG-05-03 dan CG-05-04 tetap OPEN/FAIL; CG-05 dan Langkah 4 belum lulus.
- order_id dan order_item_id pada C4 dipertahankan; konsistensi pasangannya tetap dalam CG-05-03. Tidak ada perubahan inventory, DDL, Entity, DAO, schema server, migration, atau kode. Tidak ada build/test dijalankan.
- Commit: Data Dictionary 38c8e0440a724692fec4873b5deaf7185a5c9b40; ERD 6d98bf8d4c5a1a4900ddfc11a1b0c64346fd210c; Decision Register 5098b52dd8baa2acf8d865ef6041be71a86ee863; Master Gate 2698687dde2f01ca5626f3f14423f26218c43456.
- Keempat dokumen perubahan di-fetch ulang dan diverifikasi setelah commit.


| 2026-12-10 | Penyelesaian CG-05-03 — integritas pasangan `order_id` dan `order_item_id` | Atas persetujuan pengguna (DEC-088), B11 `order_items` memperoleh candidate key `UNIQUE (business_id, order_id, id)`. C3/C4/C7/C10/C12/C13/C15 menerapkan composite FK `(business_id, order_id, order_item_id)` ke candidate key tersebut; kedua kolom tetap dipertahankan. C13 tetap mengizinkan `order_item_id` NULL untuk insiden tingkat order. ERD 5.3, Data Dictionary, Decision Register, dan Consistency Gate Master Matrix diselaraskan. | CG-05-03 RESOLVED pada level spesifikasi dokumentasi. CG-05-04 masih OPEN/FAIL sehingga CG-05 dan Langkah 4 tetap IN PROGRESS. Tidak ada DDL, Entity, DAO, schema server, migration, kode, build, atau test. | DEC-088; kelima dokumen di-fetch ulang dan diverifikasi setelah update. |


| 2026-12-10 | Rekonsiliasi cakupan relasi CG-05-04 (parsial) | ERD Bagian 5.1–5.8 ditambah relasi untuk 24 identitas yang sebelumnya tidak memiliki edge eksplisit; Data Dictionary ditambah suplemen target FK dan kardinalitas. Ditemukan dua FK nullable yang saling menunjuk antara E26 `promotion_communications.communication_log_id` dan G13 `communication_logs.promotion_communication_id`. Rekomendasi: pertahankan FK kanonis pada G13 menuju E26 dan hapus FK balik pada E26, menunggu persetujuan pengguna. | CG-05-04 PARTIAL/OPEN; seluruh 24 identitas telah dipetakan, satu keputusan relasi masih terbuka. Tidak ada perubahan DDL, Entity, DAO, migration, atau kode. | ERD, Data Dictionary, Consistency Gate Master Matrix, dan Change Log diverifikasi setelah update. |


| 2026-12-10 | Penyelesaian CG-05-04 — relasi kanonis promosi dan communication log | Atas persetujuan pengguna, DEC-089 menetapkan G13 `communication_logs.promotion_communication_id` sebagai satu-satunya FK nullable menuju E26 `promotion_communications`; kolom balik E26 `communication_log_id` dihapus dari kontrak Data Dictionary. Kardinalitas ditetapkan E26 1:N G13. ERD, Data Dictionary, Decision Register, dan Consistency Gate Master Matrix diselaraskan. | CG-05-04 RESOLVED pada level spesifikasi dokumentasi; seluruh 24 identitas dalam cakupan telah dipetakan. Langkah 4 tetap IN PROGRESS sampai pemeriksaan menyeluruhnya selesai. Tidak ada DDL, Entity, DAO, schema server, migration, kode, build, atau test. | DEC-089; seluruh lima dokumen di-fetch ulang dan diverifikasi setelah update. |


| 2026-12-10 | Langkah 4 COMPLETE — CG-05 PASS (audit relasi ERD ↔ Data Dictionary) | Menyelesaikan CG-05-05 setelah audit lanjutan seluruh relasi A–H. ERD diperluas dengan relasi lokal/server terpisah; 178 identitas fisik dicocokkan terhadap Master Table Inventory (0 missing/0 extra). Data Dictionary mendapat crosswalk FK, target, cardinality, nullability, role-based references, dan external IDs non-FK. Koreksi tambahan: financial source posting 0..1, G23 restore→backup, F23 optional expense relation, serta tenant FK H2–H6. | Langkah 4 COMPLETE dan CG-05 PASS pada level spesifikasi dokumentasi. Tidak ada DDL, Entity, DAO, schema server, migration, kode, build, atau test yang dibuat/dijalankan. Status teknis fisik tetap terpisah. | ERD latest blob 431d286bbf047e0980426f7f2317263056b5d04f; Data Dictionary latest blob 82acfd383091cf5a4e4a2dc4226a996e0d02cecc; Matrix latest blob 4ff907db5f3d81048482d2ef15ea7a10cda07b38; inventory blob 9a6d1fee39ea006149a7c256adc27e8b52bef237. |


| 10 Des 2026 | DEC-090 — pengguna menyetujui pengelolaan pegawai dasar dan forced PIN change sebagai bagian M1-02; akun pegawai opsional, UI login umum tetap di luar cakupan M1-02. Roadmap, acceptance matrix, Verification Matrix, Consistency Gate Master Matrix, dan Risk Register diselaraskan; R-ROADMAP-01 ditutup. | Keputusan cakupan dan dokumentasi saja; tidak mengubah kode, DDL, Entity, DAO, schema, atau migration; tidak menjalankan build/test. | DEC-090 APPROVED-USER; perubahan dokumen diverifikasi setelah update. |

| 10 Des 2026 | Penutupan gap CI dan Room schema export — Langkah 5 | PR #1 `fix/step5-ci-schema-readiness` menambahkan trigger otomatis push/PR, unit test, debug build, validasi tepat satu Room schema export versi 5, dan upload artifact APK/schema. PR run `48553670659` pada `aac17304c737da49c5c19b3e668be31521489df3` SUCCESS untuk unit test, build, dan schema check. PR digabung ke main pada `f5fd69c52138cf5fe1b6ee33b350111a75f69757`. Run push pasca-merge `48555619744` dibatalkan oleh push dokumentasi berikutnya; run terbaru `48556257411` sedang berjalan pada saat pencatatan. Consistency Gate, Verification Matrix, Test Strategy, Roadmap, dan Risk Register diperbarui. | CI/schema v5 gap CLOSED; device/instrumentation evidence dan test operasional B–H tetap outstanding. Tidak ada perubahan kode aplikasi, DDL, Entity, DAO, atau migration. Langkah 5 audit COMPLETE — PASS; status acceptance milestone tetap terpisah dan belum seluruhnya lulus. | PR #1; run 48553670659; run 48555619744; merge commit f5fd69c52138cf5fe1b6ee33b350111a75f69757. |

| 10 Des 2026 | Langkah 6 — Final Consistency Gate | Audit final 17 pasangan dokumen, adjudikasi keputusan OPEN/DEFERRED, penilaian batas implementasi dan schema freeze. CI pada HEAD `1a11edd431ae10396f6b906468f9fe864e1753d0` diverifikasi SUCCESS (run 48556510123). Master Matrix Bagian 14 dan Verification Matrix diperbarui; Roadmap dan Risk Register dikoreksi untuk mencerminkan CI terbaru. | Langkah 6 COMPLETE. Consistency gate keseluruhan NOT PASSED / BLOCKED untuk global schema freeze karena kontrak fisik/constraint belum TECH-VERIFIED, keputusan slice tertentu masih OPEN, security/backup/retensi belum final, dan bukti uji fisik belum tersedia. Tidak ada keputusan produk, DDL, Entity, DAO, schema server, migration, atau source aplikasi yang diubah. | HEAD 1a11edd431ae10396f6b906468f9fe864e1753d0; CI run 48556510123; Master Matrix Bagian 14. |


| 10 Des 2026 | Consistency Gate — Tahap 1 rekonsiliasi inkonsistensi dokumentasi | Menyelaraskan Functional Specification dengan CG-05 resolved pada tingkat spesifikasi; memperbaiki jumlah sumber finansial dari enam menjadi tujuh sesuai DEC-081/084; memperbarui status Master Table Inventory di README; memperbarui snapshot CI berdasarkan run 48559088303 SUCCESS pada HEAD 3a38b0a28259faa99c400d377b4981a1b4eeda4c; menyelaraskan tema M0 dengan baseline UI/UX; dan menetapkan M1-04 sebagai titik spesifikasi alur login umum/pergantian pengguna sebelum implementasi sesi. | Dokumentasi saja; tidak mengubah keputusan produk, source aplikasi, DDL, Entity, DAO, schema server, atau migration. Consistency Gate keseluruhan tetap BLOCKED untuk global schema freeze. | Consistency Gate Master Matrix Bagian 18; CI run 48559088303. |


## 2026-12-10 — Tahap 2: perincian spesifikasi fungsional A–H

- DOC-004 diperluas dengan kontrak umum lintas domain dan alur fungsional A–H: prasyarat, alur utama, validasi, kegagalan/pemulihan, histori, offline, serta batas akses.
- Keputusan OPEN/DEFERRED tetap ditandai dan dipetakan ke domain pemilik; tidak ada nilai/default atau endpoint yang diasumsikan.
- Penegasan batas: DOC-004 bukan spesifikasi UI, bukan kontrak fisik database, dan bukan bukti implementasi/acceptance.
- Tidak ada keputusan produk baru, perubahan baseline 178 identitas, DDL, Room Entity/DAO, migration, atau source aplikasi.


## 2026-12-10 — Tahap 3: inventaris layar dan wireflow

- Menambahkan `docs/SCREEN_INVENTORY_AND_WIREFLOW.md` (DOC-017): inventaris layar M0–M6 dan lanjutan, navigasi, wireflow utama, state, perilaku form/daftar, responsif HP/tablet, aksesibilitas/privasi, dan kriteria penerimaan UI/UX.
- Memperbarui DOC-011, README, dan Roadmap agar DOC-017 menjadi acuan turunan UI/UX.
- General login/session M1-04, permission granular, workflow/partial handover, paket, inventory valuation, keamanan, dan backend tetap dibatasi keputusan OPEN/DEFERRED; tidak diasumsikan selesai.
- Dokumen ini adalah baseline struktur/navigasi, bukan desain visual hi-fi dan bukan bukti implementasi layar.
- Tidak ada keputusan produk baru, perubahan inventaris 178 identitas, DDL, Room Entity/DAO, migration, atau source aplikasi.

## 10 Desember 2026 — Tahap 4 NFR, keamanan, privasi, dan backup

- Ditambahkan DOC-016 `docs/NON_FUNCTIONAL_REQUIREMENTS.md` sebagai baseline NFR lintas milestone: performa/sumber daya, reliabilitas/integritas, keamanan, privasi, backup/restore, kompatibilitas, usability, observability, dan maintainability.
- DOC-010 `docs/SECURITY_PRIVACY_BACKUP.md` diperluas dengan kontrol implementasi, tenant/authorization, audit/log, storage/key, backup/restore, retensi, dan matriks verifikasi minimum.
- Roadmap ditautkan ke DOC-016 agar requirement kualitas diterapkan per slice aktif.
- Status KDF/lockout, owner recovery, enkripsi database/backup, key recovery, retensi, target performa numerik, Android/printer compatibility tetap TBD/OPEN; tidak ada keputusan baru yang disahkan.
- Dokumentasi saja: tidak ada source aplikasi, DDL, Room Entity/DAO, schema, migration, atau workflow CI yang diubah.



## 10 Desember 2026 — Tahap 5: audit spesifikasi fisik database per domain

- Ditambahkan DOC-018 `docs/DATABASE_PHYSICAL_AUDIT_STAGE5.md` yang merangkum status identitas, definisi kolom, relasi/constraint, DDL/migration untuk Domain A–H berdasarkan bukti audit dokumentasi yang tersedia.
- Menegaskan perbedaan identity PASS, specification PARTIAL, dan DDL/TECH-VERIFY OPEN; tidak ada klaim bahwa 178 tabel telah TECH-VERIFIED.
- Menetapkan urutan TECH-VERIFY per slice dan exit criteria sebelum implementasi fisik.
- Keputusan OPEN/DEFERRED tetap terbuka; Domain H, valuasi persediaan, dan keputusan keamanan tidak diasumsikan selesai.
- Dokumentasi saja: tidak ada DDL, Room Entity/DAO, server schema, migration, source aplikasi, atau workflow CI yang diubah.


## 10 Desember 2026 — Tahap 6: audit akhir dokumentasi

- Ditambahkan DOC-019 `docs/FINAL_DOCUMENTATION_AUDIT_STAGE6.md` sebagai audit akhir per kelompok dokumen, status kelengkapan, gap implementasi, dan batas otorisasi.
- Benturan ID diperbaiki: Screen Inventory DOC-017, NFR DOC-016, dan Audit Fisik Database Tahap 5 DOC-018; Decision Register DOC-013, Test Strategy DOC-012, Change Log DOC-014 tetap.
- Roadmap dibersihkan dari blok gerbang spesifikasi fisik yang terduplikasi; referensi aktif pada README, Roadmap, Security, Change Log, dan Consistency Gate diselaraskan.
- Run push terbaru setelah merge PR #6 adalah 48569488772 pada commit 56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13; status saat audit `in_progress`, sehingga tidak dinyatakan lulus.
- Dokumentasi saja; tidak ada source aplikasi, DDL, Entity/DAO, server schema, migration, atau keputusan produk baru.


### Addendum Tahap 6 — hasil akhir CI setelah merge PR #6

Run push `48569488772` pada commit `56eacca6fa8c45e3cf2439e49f4b2bc38f12fd13` selesai dengan `completed / success`. Status `in_progress` pada catatan audit awal diperbarui; hasil CI ini tidak menyatakan uji perangkat fisik atau release acceptance lulus.


## 10 Desember 2026 — Tahap 2–3 persiapan implementasi M1-02

- DOC-020 menetapkan M1-02 sebagai slice audit aktif berdasarkan DEC-090 dan Roadmap; tidak membuat keputusan produk baru.
- DOC-021 mengaudit source Room/repository/UI/test dan dependency aktual: businesses, users, user_sessions, registered_devices; user_permissions tetap M1-03 dan audit_logs dicatat sebagai dependency terbuka.
- Temuan: edit data pegawai dan reset PIN oleh OWNER belum ditemukan pada source; implementasi M1-02 bergantung pada sesi/perangkat yang roadmap tempatkan di M1-04; Room schema export v5 tidak ditemukan pada tree main; CHECK SQL untuk role/status/must_change_pin belum terlihat; kebutuhan audit log akun perlu diputuskan.
- Tidak ada perubahan kode aplikasi, DDL, Entity, DAO, migration, atau keputusan produk. Tahap 3 selesai sebagai audit awal, bukan TECH-VERIFIED atau izin implementasi.


## 10 Desember 2026 — Tahap 4: penutupan keputusan M1-02

- Ditambahkan DOC-022 `docs/M1_02_DECISION_CLOSURE_STAGE4.md` berdasarkan persetujuan pengguna atas seluruh rekomendasi Tahap 4; dicatat pada DEC-091.
- Edit pegawai dibatasi pada `display_name` dan `phone`. Reset PIN oleh OWNER menggunakan PIN sementara acak kriptografis, hanya hash+salt disimpan, forced PIN change wajib, reveal satu kali, dan sesi aktif pegawai dicabut secara atomik.
- `user_sessions`/`registered_devices` ditetapkan sebagai dependency teknis minimum M1-02; UI login umum tetap M1-04. `audit_logs` menjadi dependency minimum untuk empat event akun, tanpa memindahkan seluruh sistem audit M1-05.
- Database wajib menolak role/status/boolean yang tidak valid; metode Room/SQLite dan migration tetap menunggu TECH-VERIFY. Schema export v5 masih harus direkonsiliasi dengan artifact CI dan snapshot repository.
- Tidak ada source aplikasi, Entity, DAO, DDL, migration, schema Room, atau workflow CI yang diubah. Tahap 4 COMPLETE; readiness M1-02 tetap BLOCKED sampai Tahap 5.


## 10 Desember 2026 — Tahap 5: TECH-VERIFY M1-02

- Ditambahkan DOC-023 `docs/M1_02_TECH_VERIFY_STAGE5.md` sebagai hasil audit teknis slice M1-02.
- Dikonfirmasi Room v5 memiliki businesses, users, user_permissions, registered_devices, user_sessions, business_security_settings; users/device/session memiliki relasi tenant dan session memakai composite FK.
- Dikonfirmasi schema export CI run `48573552508` artifact `16418826737` berisi `5.json`; snapshot v5 masih belum dilacak di `app/schemas` pada repository.
- Ditemukan `audit_logs` sudah didefinisikan di Data Dictionary A6 tetapi belum menjadi Room Entity/DAO; edit pegawai dan reset PIN OWNER juga belum ditemukan. Deactivation sudah menutup sesi target dalam transaksi, tetapi belum menulis audit event.
- Constraint role/status/must_change_pin belum ditegakkan di DB. Rekomendasi strategi trigger dan matriks test dicatat, belum diimplementasikan/dijalankan.
- Tahap 5 COMPLETE sebagai deliverable audit/specification; M1-02 tetap NOT PASS/BLOCKED. Tidak ada source, Entity, DAO, DDL, migration, schema version, atau workflow CI yang diubah.


| 10 Des 2026 | PR #8 digabung ke main melalui squash merge SHA 62975424b8644c759f1d9385c7cc1fd01c1aa30b; DOC-020–DOC-023 mencatat pemilihan slice M1-02, dependency audit, DEC-091 dan TECH-VERIFY. | Perubahan dokumentasi dan keputusan; tidak menyatakan M1-02 implementation pass. |
| 10 Des 2026 | Audit penuh CG-06–CG-17 diselesaikan, termasuk CG-10. DOC-024 ditambahkan; Consistency Gate Matrix diperbarui; Architecture mengoreksi status Android Keystore; Group A ditegaskan sebagai snapshot non-kanonis; Roadmap memperjelas dependency session/device M1-02 vs M1-04; banner Database Inventory diarahkan ke Master Table Inventory baseline 178. | Dokumentasi saja; tidak ada DDL, Entity/DAO, schema server, migration, source aplikasi atau keputusan produk baru. Status CG-06–CG-17 tetap PARTIAL/OPEN/BLOCKED sesuai bukti; global schema freeze tetap NOT PASSED. Commit PR final dicatat setelah merge. |


## 10 Desember 2026 — Tahap 3: penutupan keputusan bisnis yang menghalangi MVP

- Pengguna menyetujui preset workflow Medium sebagai default; Owner dapat mengaktifkan/menonaktifkan tahap yang disediakan; editor workflow bebas tidak masuk MVP (DEC-092).
- Pengguna menyetujui partial handover nonaktif secara default; Owner dapat mengaktifkannya (DEC-093). Batas kuantitas, idempotency, authorization, dan histori tetap menjadi kewajiban implementasi/test.
- Decision Register, Business Rules, Roadmap, Test Strategy, Risk Register, dan Consistency Gate Master Matrix diselaraskan. DOC-025 ditambahkan sebagai catatan keputusan dan dampak acceptance.
- Dokumentasi/keputusan saja. Tidak ada perubahan source aplikasi, DDL, Room Entity/DAO, schema server, migration, build, atau test. M4 belum dinyatakan lulus; hanya blocker keputusan bisnis DEC-OPEN-01/11 yang ditutup.


## 10 Desember 2026 — Tahap 4: finalisasi spesifikasi fisik database per domain

- DOC-026 dibuat untuk crosswalk fisik dependency Domain A/M1-02 dan daftar acceptance teknis.
- Koreksi audit: Domain A berisi 8 tabel fisik aktif (A1–A7 + A11); A8–A10 adalah legacy pointer G1–G3. Uji DDL historis 7 tabel tidak mencakup A11.
- Status H-L07/H-L08 ditegaskan specification-resolved, tetapi DDL/index/runtime masih terbuka.
- Tidak ada perubahan DDL, Entity/DAO, migration, schema version, source aplikasi, build, atau test. Tahap 4 masih PARTIAL; Domain B–H perlu finalisasi per domain dan global schema freeze tetap BLOCKED.


## 10 Desember 2026 — Lanjutan Tahap 4: spesifikasi fisik Domain A

- DOC-027 menuntaskan kontrak spesifikasi fisik Domain A A1–A7 dan A11 pada tingkat dokumentasi review.
- Audit source aktual mengoreksi status implementasi: Entity/DAO tersedia untuk A1–A5 dan A11; A6/A7 belum ada. Room source v5, tetapi schema JSON v5 belum tracked.
- Trigger existing: satu perangkat utama aktif per business, satu sesi ACTIVE per perangkat, dan validasi timeout A11. Trigger untuk role/status/must_change_pin belum ada walau diwajibkan DEC-091.
- Status definisi Domain A SPECIFICATION-RESOLVED; implementasi tetap PARTIAL/NOT TECH-VERIFIED. Tidak ada kode, DDL, migration, build, atau test yang diubah/dijalankan.

| 10 Des 2026 | DEC-094–096 disetujui untuk Domain B: normalized customer fields dipersist, variant_code unik per service/tenant, dan service additional fee memisahkan amount Rupiah dari percentage_basis_points. DOC-028 dibuat sebagai spesifikasi fisik kandidat B1–B15; open items dan TECH-VERIFY gap tetap dicatat. | Tidak ada DDL, migration, source code, build, atau test yang dibuat/dijalankan | DECISION_REGISTER; DATA_DICTIONARY_FINAL; DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION | SPECIFICATION PARTIAL |

| 10 Des 2026 | Audit Domain B diselesaikan pada level spesifikasi: DEC-097–106 ditambahkan berdasarkan delegasi rekomendasi teknis pengguna; DOC-028 dan Data Dictionary/ERD diselaraskan untuk normalisasi, unit/status, formula fee, idempotency, revisions, dan composite FK work group. | Tidak ada DDL, migration, source code, build, atau test yang dibuat/dijalankan | DECISION_REGISTER; DOMAIN_B_PHYSICAL_DATABASE_SPECIFICATION; DATA_DICTIONARY_FINAL; ERD_INDUK_FINAL | SPECIFICATION-RESOLVED FOR REVIEW; TECH-VERIFY OPEN |


| 10 Des 2026 | DOC-029–034 dibuat untuk spesifikasi fisik kandidat Domain C–H; DOC-035 mengaudit dependency lintas-domain A–H. Domain D count dikoreksi 24→26; Domain H boundary 8 LOCAL+30 SERVER ditegaskan; konflik klasifikasi F dan open decisions dicatat. | Tidak ada DDL, Room/server migration, source code, build, atau test dibuat/dijalankan | DOMAIN_C_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_D_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_E_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_F_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_G_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_H_PHYSICAL_DATABASE_SPECIFICATION; CROSS_DOMAIN_PHYSICAL_SPEC_A-H_AUDIT; DATA_DICTIONARY_FINAL | SPECIFICATION A–H COMPLETE FOR REVIEW; TECH-VERIFY OPEN |


| 10 Des 2026 | Audit kedua DOC-030/DOC-032 menambahkan kontrol gabungan D4+D5+D6, cardinality D7/D8, provenance D23→D8A, snapshot cutoff F12/F13, dan unique movement+batch F17. | Tidak ada DDL/migration/code dibuat; CI PR otomatis berjalan terpisah dan bukan bukti TECH-VERIFY domain | DOMAIN_D_PHYSICAL_DATABASE_SPECIFICATION; DOMAIN_F_PHYSICAL_DATABASE_SPECIFICATION; CROSS_DOMAIN_PHYSICAL_SPEC_A-H_AUDIT | OPEN / TECH-VERIFY OPEN |


| 10 Des 2026 | DATABASE_PHYSICAL_SPECIFICATION.md diperbarui sebagai indeks kanonis DOC-027–035 untuk spesifikasi fisik A–H dan cross-domain audit. | Tidak ada DDL/migration/code dibuat; CI PR otomatis terpisah dari TECH-VERIFY schema | DATABASE_PHYSICAL_SPECIFICATION; DOC-027–035 | SPECIFICATION A–H COMPLETE FOR REVIEW |

| 11 Des 2026 | DOC-036 finalisasi teknis keputusan fisik A–H; DEC-107–115 menutup C composite keys/source, D deposit-credit source mapping, E redemption lifecycle, F movement sequence/stocktake watermark, G sequence/document whitelist/attachment storage, dan H local sync contract/server schema requirements. Semua dokumen domain A–H diberi addendum status yang merujuk DOC-036. | Keputusan desain fisik ditutup dengan batas deferred eksplisit; tidak membuat DDL, Room Entity/DAO, migration, server schema, build, atau test. TECH-VERIFY dan global schema freeze tetap BLOCKED sampai bukti implementasi per slice tersedia. | PR #11 branch `docs/stage4-physical-db-finalization` | SPECIFICATION-RESOLVED / NOT TECH-VERIFIED |

| 11 Des 2026 | Koreksi presisi DEC-108: enum TRANSFER ditambahkan pada D16/D19 untuk dua entry ledger OUT/IN yang dibuat D17/D19A; reversal deposit/kredit dibatasi full reversal satu kali per sumber; D16/D19 tidak membuat cash posting D7/D8 kedua. Residual H22 invoice item fields dicatat OPEN. | Penyelarasan source mapping dan mencegah double-posting; tidak membuat DDL, migration, atau implementasi. | DOC-036, Data Dictionary, Domain D, Decision Register | SPECIFICATION-RESOLVED / NOT TECH-VERIFIED |

| 11 Des 2026 | DOC-037 menetapkan target implementasi database lokal A/B/C/D/G: 86 tabel, tenant-aware composite FK, integer money, append-only ledger/audit, transaksi atomik, dan dependency deferral D20/G18/G19/G13→E26. DEC-116–122 menutup keputusan teknis migration v5–v10, D21 idempotency, G22 attachment mapping, D22 balance limit, A7 timestamp, dan G3 compatibility. | Target DDL divalidasi pada SQLite desktop 3.46.1: 86 tabel, 141 index, 181 trigger, foreign_key_check kosong, smoke test terpilih PASS. Room migration/Entity/DAO dan Android verification belum dilakukan. | DOC-037–040; DATA_DICTIONARY_FINAL; ERD_INDUK_FINAL; DECISION_REGISTER; Domain A/B/C/D/G | STRUCTURAL VALIDATION PASS / ROOM TECH-VERIFY OPEN |




## 11 Desember 2026 — DOC-041: spesifikasi M1-05 Audit Logs

- Ditambahkan `docs/M1_05_AUDIT_LOGS_SPECIFICATION.md` untuk kontrak A6, katalog event M1, tenant-aware actor, JSON metadata aman, append-only, transaksi fail-closed, migration, dan acceptance.
- Audit source `AppDatabase.kt` pada `main` mengonfirmasi Room v5 belum mendaftarkan A6 Entity/DAO. E01–E11 dan S01–S05 dilaporkan lulus secara fisik, tetapi audit DEC-091 belum terbukti; audit create/edit/deactivate/reset PIN tetap menjadi gap yang harus ditutup M1-05.
- Schema export v5 sudah dilacak pada commit `57aa1c76fefd5eb590b8f30acc659475e3028534`; CI #144 lulus. DEC-116 tetap menjadi otoritas migration v5→v6.
- Dokumentasi saja. Tidak ada source aplikasi, Entity/DAO, DDL, migration, schema version, build, atau test yang diubah/dijalankan. M1-05 NOT PASS; Room/Android TECH-VERIFY tetap menunggu implementasi.



## 11 Desember 2026 — Finalisasi prasyarat M1-07

- Ditambahkan DOC-044 `M1_07_SETTINGS_CONTRACT_AND_ACCEPTANCE.md` berisi allowlist setting M1-07, schema JSON, default, validasi, otorisasi, versioning immutable, atomicity, migration, dan 20 acceptance test.
- DEC-125 memisahkan Room migration 9→10 (G1/G2, M1-07) dari 10→11 (G3, M1-08). G4/G5 dan tabel G lain tetap mengikuti milestone pemilik fungsinya.
- Roadmap, spesifikasi fisik Domain G, migration plan, Decision Register, dan Test Strategy disinkronkan.
- G2 dipastikan benar-benar append-only: effective_until dihitung dari effective_from versi berikutnya; tidak ada UPDATE untuk menutup row lama.
- Dokumentasi saja. Tidak ada Room Entity/DAO, DDL, migration code, schema export, build, atau test yang dibuat/dijalankan. M1-07 belum PASS/TECH-VERIFIED.

| 12 Des 2026 | DEC-132/133/134 dan finalisasi kesiapan dokumen M3: H2 license_cache dan E11–E15 LOCAL dipromosikan sebagai MVP Inti terbatas untuk entitlement/partner-credit order; ECDSA P-256/SHA-256, pinned signing_key_id, entitlement schema v1, offline window 30 hari; satu kredit partner M3 diambil dari satu lot FEFO; approval queue offline dibatasi pada reversal/operasi yang memerlukan approval. ERD, Master Inventory (87 Core/91 Lanjutan), Data Dictionary, Domain H, Business Rules, M1-08, enam dokumen M3, Roadmap, dan Verification Matrix diselaraskan. | Spesifikasi dokumentasi saja; tidak ada kode, Entity, DAO, Room migration, atau GitHub Actions yang diubah/dijalankan. M3 DOCUMENT READINESS PASS; order-runtime tetap menunggu prerequisite migrations dan automated acceptance. | Commit dokumentasi 12 Des 2026; documentation commits recorded directly on main; verify final branch HEAD from GitHub commit history | PASS — file di-fetch ulang; runtime belum diimplementasikan |


## 12 Desember 2026 — Audit dokumen induk dan rekonsiliasi keputusan DEC-127–134

- Baseline Proyek diperbarui ke snapshot 12 Desember; preset workflow Medium dipindahkan dari daftar keputusan terbuka ke keputusan terselesaikan (DEC-092), sementara parameter ekonomi mitra penuh tetap terbuka.
- ERD Induk Domain B diselaraskan: B5 `customer_consents`, B14 `order_work_groups`, dan B15 `order_work_group_items` diklasifikasikan MVP Lanjutan sesuai DOC-003, Master Inventory, dan DEC-126.
- DOC-003 bagian hal terbuka diperbarui untuk memisahkan keputusan desain yang telah ditutup dari verifikasi fisik/implementasi yang masih terbuka.
- Roadmap dan DOC-044 M1-07 diperbaiki agar migration mengikuti DEC-127: M1-08/G3 v7→v8; H2+E11–E15 v8→v9; Domain C v9→v10; Domain D v10→v11; M1-07/G1–G2 v11→v12. Referensi urutan lama DEC-125 dinyatakan superseded.
- Dokumentasi saja; tidak ada source aplikasi, DDL, Entity/DAO, Room migration code, build, test, atau GitHub Actions yang diubah/dijalankan. Status TECH-VERIFY dan acceptance fisik tetap terpisah.


### Koreksi lanjutan audit dokumen induk — 12 Desember 2026

- Project Baseline §4.3 kini menyatakan preset produksi Medium sebagai default, tahap yang disediakan dapat diaktifkan/nonaktifkan Owner, editor workflow bebas di luar MVP, dan partial handover nonaktif secara default sesuai DEC-092/093.
- Tidak ada perubahan keputusan; hanya menghapus dua pernyataan baseline yang tertinggal dari keputusan yang sudah disetujui.


### 12 Desember 2026 — Recheck silang Master Inventory, ERD, dan Data Dictionary

- Consistency Gate identitas 178/178 dari 10 Desember dipertahankan; recheck pasca-DEC-085/132/134 mengonfirmasi 146 LOCAL + 32 SERVER dan 177 nama berbeda.
- Master Inventory: baris A11 `business_security_settings` diformat ulang agar tetap menjadi bagian tabel Markdown; tidak mengubah identitas.
- ERD Induk: ringkasan lama 143/175/166 diperbarui ke 146 LOCAL + 32 SERVER = 178; Domain A 8 dan Domain D 26; klasifikasi `inventory_stock_batches` dinormalisasi menjadi MVP Lanjutan.
- Data Dictionary: tanggal baseline diperbarui, jumlah Domain A dibedakan antara 8 identitas fisik dan 3 referensi legacy A8–A10, serta contoh hitungan 172 yang sudah usang diperbarui.
- Verification Matrix mencatat hasil dan batas audit. Tidak ada keputusan bisnis baru dan tidak ada perubahan kode/DDL/Room migration.

### 12 Desember 2026 — DEC-139: nomor member manual oleh Owner

- Keputusan terbaru membatalkan seluruh nomor member otomatis dan menggantikan DEC-010. Staf dapat membuat pelanggan tanpa nomor; hanya Owner aktif dapat menetapkan/mengubah nomor, unik per business, dengan audit actor/waktu/nilai lama/nilai baru/alasan.
- Menyelaraskan MVP Scope, Business Rules, Product Specification, Functional Specification A–H, Domain B physical/readiness/Room handoff, Data Dictionary, ERD, Roadmap, dan M3/migration boundary.
- customer_number menjadi nullable pada target schema. Namun Room v7 dan migration v1–v7 tetap historis/immutable; DDL v7 tidak diubah. Customer schema migration khusus belum diberi nomor versi dan tidak boleh dimasukkan ke G3 v7→v8.
- DEC-138 yang menyatakan CUS-001 ditunda dan DEC-010 tetap aktif dinyatakan SUPERSEDED. G3 M1-08 tetap terpisah dan dapat diimplementasikan sesuai DEC-137.
- Perubahan dokumentasi saja; tidak ada kode aplikasi, Entity/DAO, schema export, Room migration, build, test, atau GitHub Actions yang diubah/dijalankan.


### 14 Desember 2026 — Penyelesaian implementasi M3-B0 sampai M3-B7

- Implementasi M3-B0–B7 pada branch `main` dinyatakan selesai pada sisi source dan automated acceptance. Commit kandidat M3-B7: `e0c3cd44d297fabc234befcabfb044b82cae3585`.
- Commit tersebut mengubah `OrderCreationViewModel.kt` untuk validasi business/session/customer dan menambahkan tiga test suite: M2 integration/end-to-end, concurrency/failure injection, serta migration regression v7→v9.
- GitHub Actions run #489 (`49207097788`) pada SHA yang sama berstatus SUCCESS; automated test, debug build, Room schema export/verification, dan artifact gates selesai. Bukti: [CI #489](https://github.com/nizamkhadijah-ind/Laundry-management-android/actions/runs/49207097788).
- Room v8→v9 H2 + E11–E15 dan M3 order runtime tidak lagi berstatus planned/not implemented pada dokumen M3.
- **M3-B8 uji fisik Lenovo Idea Tab TB336FU belum dilakukan** dan tetap PENDING. Tidak ada klaim PASS untuk physical acceptance atau production release.
- Production activation tetap BLOCKED sampai physical acceptance, dependensi server yang diperlukan, dan keputusan aktivasi terpisah diselesaikan.
- Perubahan ini adalah pembaruan status dokumentasi berdasarkan source commit dan CI yang ada; tidak mengubah kode, schema, migration, keputusan bisnis, atau menjalankan workflow baru.


### 14 Desember 2026 — Rekonsiliasi dokumen M4 dan scope loyalty

- Menyelaraskan DOC-048–052, DOC-029, Domain C physical specification, ERD, Data Dictionary, Business Rules, Product Specification, MVP Scope, Functional Specification A–H, Master Table Inventory, Verification Matrix, dan README terhadap DEC-146–149.
- Menegaskan DEC-147/148 sebagai keputusan penundaan loyalty dari rilis MVP awal; M4 hanya menyimpan fakta full handover untuk rekonsiliasi Domain E mendatang. Tidak ada point grant/redemption pada M4.
- Menegaskan DEC-146 sebagai kontrak idempotency create command C5/C7/C11/C13/C15.
- Mengoreksi referensi registry M4 menjadi DOC-048–052 dan menghapus tautan README lama DOC-038–042.
- Status DOC-048 tetap DRAFT sampai field-level physical verification selesai. DOC-049–052 tetap berstatus spesifikasi/rencana; tidak ada implementasi Room, migration v9→v10, test, CI, atau uji fisik yang diklaim dari perubahan dokumentasi ini.
- Perubahan dokumentasi dilakukan langsung pada `main`; tidak ada kode aplikasi atau migration v1–v9 yang diubah dan tidak ada workflow GitHub Actions yang dipicu.


### 14 Desember 2026 — Resolusi workflow/handover M4

- Audit menemukan potensi deadlock karena stage Diserahkan pada workflow Medium dapat dibaca sebagai prasyarat readiness, sementara handover hanya boleh dilakukan setelah readiness.
- DEC-150 menetapkan HANDED_OVER sebagai stage terminal system-managed, dikecualikan dari readiness dan diproyeksikan dari agregat C11/C12 dengan event C4 atomik; pembatalan yang mengurangi kuantitas penuh memicu REOPENED.
- Menetapkan urutan stage Medium dan kode stabil sesuai DEC-092/150. Preset Simple/Detailed tetap DEC-OPEN-19; kebijakan order lama pada upgrade M4 tetap DEC-OPEN-20.
- Menyelaraskan DOC-048–052, DOC-029, Verification Matrix dan Decision Register. Tidak ada kode aplikasi, migration, test, CI, atau uji perangkat yang dijalankan.


### 14 Desember 2026 — Kontrak pembatalan handover M4

- DEC-151 menetapkan pembatalan handover sebagai aksi beralasan, default OWNER-only (employee perlu permission A3), idempotent, dan atomik bersama C11/C12/C3/C4/B10 serta A6 audit.
- DOC-048, DOC-050, DOC-052 dan Verification Matrix diselaraskan. Tidak ada kolom baru, perubahan schema, implementasi, migration, test, CI, atau uji fisik yang dilakukan.


### 14 Desember 2026 — Integritas detail handover C12

- DEC-152 menetapkan UNIQUE `(business_id,order_id,handover_id,order_item_id)` agar satu handover hanya memiliki satu baris agregat per item.
- DOC-029, DOC-049, DOC-050, DOC-051 dan DOC-052 diselaraskan. Tidak ada kolom/tabel baru, implementasi, migration, test, CI, atau uji fisik yang dijalankan.

- Menambahkan constraint DEC-152 ke Data Dictionary kanonis Kelompok C agar Data Dictionary global dan DOC-049/DOC-029 konsisten.


### 14 Desember 2026 — Status penerimaan M2 Tahap E

- Mencatat Tahap E (Kalkulator Harga) sebagai PASS sesuai konfirmasi eksplisit pengguna; M2-36 sampai M2-41 dicatat PASS.
- Batas evidensi dicatat: alur pesanan belum tersedia untuk checklist UI pesanan, sehingga perubahan dokumentasi ini tidak mengklaim enam skenario telah dieksekusi pada perangkat fisik. Unit test kalkulator dan verifikasi integrasi saat alur pesanan tersedia tetap menjadi bukti teknis terpisah.
- Hanya dokumentasi status yang diubah; tidak ada source aplikasi, database, migration, build, test, atau workflow CI yang dijalankan.

### 15 Desember 2026 — Penyelarasan spesifikasi C16 dan migration v11

- Menambahkan DEC-155 untuk memisahkan migration C16 v10→v11 dan menggeser Domain D ke v11→v12 serta Domain G ke v12→v13. DEC-155 menggantikan hanya alokasi versi Domain D/G pada jadwal lama DEC-127.
- Menambahkan DEC-156 dan spesifikasi C16 order_handover_cancellations sebagai persistent idempotency record pembatalan C11.
- Menyelaraskan ERD, Master Table Inventory, Data Dictionary, spesifikasi fisik Domain C, dokumen M4 DOC-049–052, migration plan, risk register, verification matrix, dan pending migration register.
- Baseline setelah C16: 179 identitas fisik (147 LOCAL + 32 SERVER; 178 nama berbeda), Domain C 16 identitas. C16 telah diimplementasikan pada Room v11; lihat koreksi status implementasi 15 Desember 2026.
- Migration v9→v10 tetap dipertahankan sebagai schema v10 M4 yang telah diimplementasikan dan CI #701 sukses; physical migration acceptance masih pending.
- Dokumentasi saja; tidak ada source code, Room schema, Entity, DAO, repository, migration v10→v11, test, build, atau workflow yang dijalankan.


### 15 Desember 2026 — Koreksi status implementasi C16
- C16 `order_handover_cancellations` telah diimplementasikan pada commit `06ca833698151a295256113654a1daaa6d8a6e4a`; Room aktif v11 dan migration v10→v11 terdaftar.
- CI run #710 (`49423890813`) pada commit tersebut SUCCESS: unit tests, Debug APK, schema export v11 guard, dan artifact steps. Ini bukti CI saja, bukan uji migrasi pada database v10 nyata atau uji fisik tablet.
- DEC-155/156 tetap berlaku; alokasi berikutnya Domain D v11→v12 dan Domain G1/G2 v12→v13. Migration v1→v10 tidak diubah.
- Dokumentasi yang menyebut C16 belum diimplementasikan adalah snapshot sebelum commit ini dan disupersede oleh addendum ini.