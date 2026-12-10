# Audit Rekonsiliasi Inventaris Database A–H (171/172 nama/173 fisik)

**Status: OPEN — rekonsiliasi nama dan kepemilikan belum selesai.**  
**Tanggal audit ulang:** 2026-12-10  
**Branch:** main  
**Sumber:** ZIP ekspor transkrip pengguna (36 percakapan Laundry), `ERD_INDUK_FINAL.md`, `DATA_DICTIONARY_FINAL.md`, `DATABASE_INVENTORY.md`, dan arsip Domain A–H.

## 1. Kesimpulan sementara

Hitungan harus membedakan nama tabel dari identitas fisik. Gabungan nama tanpa kualifikasi database menghasilkan **172 nama berbeda**. Setelah memakai kunci `(database, table_name)`, gabungan ERD dan Data Dictionary menghasilkan **173 identitas fisik sementara: 141 LOCAL + 32 SERVER**. Perbedaan satu identitas berasal dari `partner_program_rules` yang memang memiliki satu tabel cache lokal (E12) dan satu tabel sumber resmi server (H34).

Namun, **173 identitas fisik belum merupakan inventaris kanonis yang konsisten**. ERD dan Data Dictionary memuat daftar yang berbeda. Masing-masing mempunyai nama yang tidak terdapat pada dokumen lainnya, dan terdapat beberapa perbedaan pemilik domain. Karena itu, angka 173 identitas fisik/172 nama dapat dipertahankan sebagai hasil rekonsiliasi gabungan sementara, tetapi belum boleh diberi status final atau digunakan untuk membuat DDL/migration.

Angka 171 pada `DATABASE_INVENTORY.md` adalah snapshot historis yang sudah ditandai digantikan. Data Dictionary memiliki 169 nama berbeda dan 170 identitas database-qualified setelah `partner_program_rules` lokal dan server dihitung terpisah. Ketiga angka tersebut mengukur himpunan/snapshot yang berbeda; bukan bukti bahwa satu angka pasti benar dan yang lain salah.

## 2. Metode penghitungan

Penghitungan dilakukan pada nama tabel, bukan jumlah baris, heading, atau kemunculan teks:
- Heading/ID tabel Data Dictionary dibaca sebagai entri bernomor.
- ID yang muncul ulang dalam narasi atau salinan bagian tidak dihitung sebagai entitas baru.
- Nama tabel yang sama pada dua domain dihitung satu entitas fisik sampai ada bukti bahwa keduanya memang tabel berbeda.
- Tabel cache lokal dan tabel sumber resmi server tetap dihitung terpisah jika namanya berbeda dan tanggung jawabnya berbeda.

## 3. Hasil Data Dictionary Final

Pemeriksaan struktur `DATA_DICTIONARY_FINAL.md` menghasilkan:
- 181 kemunculan baris yang memuat ID/nama tabel.
- 173 ID tabel berbeda setelah pengulangan ID yang sama diabaikan.
- 169 nama tabel berbeda tanpa kualifikasi database.
- 170 identitas fisik database-qualified: 138 LOCAL +32 SERVER.

Jumlah ID unik per kelompok:
| Kelompok | ID unik |
|---|---:|
| A | 10 |
| B | 15 |
| C | 15 |
| D | 21 |
| E | 26 |
| F | 23 |
| G | 25 |
| H | 38 |
| **Total ID** | **173** |

Empat nama yang memiliki lebih dari satu ID/domain:
| Nama tabel | ID/domain yang muncul | Catatan |
|---|---|---|
| `business_settings` | A8 dan G1 | Satu nama, kepemilikan A/G belum konsisten |
| `business_setting_versions` | A9 dan G2 | Satu nama, kepemilikan A/G belum konsisten |
| `document_number_sequences` | A10 dan G3 | Satu nama, kepemilikan A/G belum konsisten |
| `partner_program_rules` | E12 LOCAL dan H34 SERVER | Dua tabel fisik berbeda: cache lokal dan sumber aturan pusat; nama sama lintas database bukan duplikasi fisik |

173 ID unik tidak sama dengan 173 tabel fisik. Tiga pasangan ID A/G untuk tabel yang sama di database lokal harus digabung menjadi satu identitas fisik per nama. Sebaliknya, E12 LOCAL dan H34 SERVER `partner_program_rules` harus tetap dihitung sebagai dua identitas fisik. Hasil DD adalah 170 identitas fisik dan 169 nama berbeda.

Delapan ID juga muncul ulang pada baris/uraian lain: D19, E19, E22, E24, F21, F23, H21, dan H32. Pengulangan tersebut tidak menambah jumlah entitas.

## 4. Hasil daftar tabel terperinci ERD

### 4.1 Database lokal

Bagian 2 ERD memuat 135 baris tabel A–G. Nama `supplier_payments` muncul dua kali, yaitu pada kelompok D dan F. Karena itu:
- Baris tabel lokal: 135.
- Nama unik pada daftar lokal terperinci: 134.

### 4.2 Database server

Bagian 3 ERD memuat 31 baris tabel server. Tabel `central_partner_rewards` belum muncul pada daftar terperinci Bagian 3, tetapi disebut sebagai penambahan pada Bagian 8.1 dan tercantum di Data Dictionary sebagai H38.

### 4.3 Ketidakkonsistenan ringkasan internal ERD

- Bagian 2.8 menyatakan 135 tabel lokal.
- Bagian 3.11 menyatakan 31 tabel server.
- Bagian 8.1 kemudian menyatakan 140 lokal + 32 server = 172.

Ringkasan Bagian 8.1 tidak cocok langsung dengan daftar terperinci Bagian 2 dan 3. Perbedaan tersebut dapat dijelaskan sebagian dengan tabel yang hanya ada di Data Dictionary dan tabel yang belum dimasukkan ke daftar ERD, tetapi dokumen belum menyajikan satu daftar gabungan yang eksplisit.

## 5. Perbandingan nama ERD dan Data Dictionary

Hasil pencocokan himpunan nama:
- Nama unik ERD terperinci: 165.
- Nama berbeda Data Dictionary tanpa kualifikasi database: 169.
- Identitas fisik Data Dictionary (database-qualified): 170.
- Identitas fisik yang ada pada keduanya: 162.
- Identitas fisik hanya Data Dictionary: 8 (7 LOCAL +1 SERVER).
- Identitas fisik hanya ERD: 3 (semuanya LOCAL).
- Union identitas fisik: 173 (141 LOCAL +32 SERVER).
- Union nama berbeda tanpa kualifikasi database: 172.

### 5.1 Identitas database-qualified ada di Data Dictionary, belum ada di daftar ERD terperinci

| Nama | Dugaan lokasi | Status |
|---|---|---|
| `partner_program_rules` | Lokal (E12) | Cache aturan pusat untuk offline; belum masuk daftar lokal rinci ERD |
| `central_partner_rewards` | Server | Disebut sebagai penambahan katalog pusat; belum masuk daftar server rinci Bagian 3 |
| `inventory_batch_allocations` | Lokal | Ada di Data Dictionary F, tidak ditemukan pada daftar rinci ERD |
| `business_registration_requests` | Lokal | H1 Data Dictionary; belum masuk daftar rinci ERD |
| `license_cache` | Lokal | H2 Data Dictionary; belum masuk daftar rinci ERD |
| `sync_operations` | Lokal | H4 Data Dictionary; belum masuk daftar rinci ERD |
| `sync_cursors` | Lokal | H5 Data Dictionary; belum masuk daftar rinci ERD |
| `sync_conflicts` | Lokal | H6 Data Dictionary; belum masuk daftar rinci ERD |

### 5.2 Ada di ERD, belum ada di Data Dictionary

| Nama | Lokasi pada ERD | Status |
|---|---|---|
| `central_announcement_cache` | Lokal, kelompok G | Tidak ditemukan sebagai definisi tabel di Data Dictionary |
| `announcement_acknowledgement_queue` | Lokal, kelompok G | Tidak ditemukan sebagai definisi tabel di Data Dictionary |
| `app_update_records` | Lokal, kelompok G | Tidak ditemukan sebagai definisi tabel di Data Dictionary |

Kesembilan nama tersebut belum boleh ditambahkan atau dihapus secara otomatis. Nama-nama itu harus dicocokkan terhadap blueprint Domain G/H dan percakapan sumber yang membahas perpindahan domain.

### 5.3 Penjelasan komposisi 141 lokal + 32 server

Dari gabungan dua daftar:
- Daftar ERD rinci memiliki 134 nama lokal unik dan 31 nama server.
- Tujuh identitas lokal dan satu identitas server tambahan muncul di Data Dictionary tetapi belum tercantum pada daftar ERD rinci.
- Hasil gabungan menjadi 141 identitas lokal dan 32 identitas server.

Angka 172 adalah jumlah nama berbeda tanpa kualifikasi database. Karena `partner_program_rules` ada di LOCAL dan SERVER sebagai dua fungsi berbeda, jumlah identitas fisik menjadi 173. Ini tetap tidak membuktikan bahwa kedua dokumen telah sinkron.

## 6. Konflik kepemilikan domain yang wajib diselesaikan

| Nama | ERD | Data Dictionary | Masalah |
|---|---|---|---|
| `business_settings` | A | A dan G | Pemilik A/G |
| `business_setting_versions` | A | A dan G | Pemilik A/G |
| `document_number_sequences` | A | A dan G | Pemilik A/G |
| `partner_program_rules` | H (SERVER) | E12 LOCAL cache dan H34 SERVER source | Dua identitas fisik beda database; ERD belum mencantumkan cache lokal |
| `central_approval_request_queue` | E | H | Penempatan lokal E/H |
| `supplier_payments` | D dan F | D | Baris ganda pada ERD |

Catatan penting:
- `partner_rewards` dan `central_partner_rewards` adalah dua tabel berbeda: cache lokal dan katalog resmi server.
- `central_announcements` dan `central_announcement_cache` adalah dua tabel berbeda: sumber resmi dan cache lokal.
- `announcement_acknowledgements` dan `announcement_acknowledgement_queue` adalah dua tabel berbeda: bukti server dan antrean lokal.
- `supplier_payments` dan `inventory_purchase_payments` adalah dua tabel berbeda: transaksi pembayaran pemasok dan tabel penghubung pembayaran ke pembelian.

## 7. Perubahan Domain H dari sumber historis

Sumber historis tidak seragam:
- Transkrip memuat dua versi: percakapan `Rancang Aplikasi Laundry (20)` pada 2026-12-07 14:02 menyebut 6 tabel lokal + 32 server; percakapan `Rancang Aplikasi Laundry (27)` pada 2026-12-07 22:49 dan `Rancang Aplikasi Laundry (28)` pada 2026-12-07 23:08 secara eksplisit menyebut 8 tabel lokal + 30 server.
- Data Dictionary yang tersimpan saat ini membagi H menjadi 6 tabel lokal (H1–H6) dan 32 tabel server (H7–H38). Dengan demikian, dokumen saat ini tidak otomatis lebih baru/lebih otoritatif daripada percakapan 8+30; urutan keputusan dan persetujuannya masih harus ditelusuri.
- Dua nama lokal `central_announcement_cache` dan `announcement_acknowledgement_queue` muncul pada daftar Domain G/ERD, bukan pada H1–H6 Data Dictionary.
- `app_update_records` juga berada pada daftar G di ERD, tetapi belum memiliki definisi tabel pada Data Dictionary.
- `central_partner_rewards` muncul sebagai tambahan katalog hadiah pusat.
- `partner_program_rules` muncul sebagai cache lokal E12 dan sumber aturan resmi server H34. Keduanya berbeda database/fungsi, sehingga bukan satu tabel fisik; ERD perlu mencantumkan cache lokal.

Perbedaan 8+30 pada transkrip dengan 6+32 pada Data Dictionary dapat mencerminkan perubahan klasifikasi dan penempatan tabel, tetapi belum ada bukti cukup untuk menetapkan arah perubahan atau menyebutnya keputusan final. Dua tabel lokal yang muncul pada versi 8+30 juga muncul di daftar G ERD; ini mendukung hipotesis relokasi/duplikasi domain, bukan penghapusan fisik. Penambahan `central_partner_rewards` dan kelengkapan cache lokal `partner_program_rules` perlu ditelusuri sebagai perubahan terpisah.

### 7.1 Jejak sumber transkrip yang relevan

| Percakapan | Waktu UTC | Temuan sumber |
|---|---|---|
| `Rancang Aplikasi Laundry (20)` | 2026-12-07 14:02 | Versi H 6 lokal + 32 server |
| `Rancang Aplikasi Laundry (27)` | 2026-12-07 22:49 | Blueprint H 8 lokal + 30 server |
| `Rancang Aplikasi Laundry (28)` | 2026-12-07 23:08 | Data Dictionary Domain H menyebut 8 lokal + 30 server; Domain G juga memuat cache pengumuman, antrean acknowledgement, dan app update |
| `Rancang Aplikasi Laundry (29)` | 2026-12-07 23:21–23:49 | `central_partner_rewards` muncul sebagai katalog resmi server dalam Domain E; inventaris H 8+30 masih dipakai |

Catatan: cuplikan sumber di atas berasal dari pesan assistant dalam ekspor. Pesan tersebut membuktikan riwayat rancangan, tetapi tidak sendirinya membuktikan persetujuan eksplisit pengguna.


### 7.2 Bukti tambahan untuk nama yang belum cocok dan dugaan salah tempat

| Nama/konflik | Bukti transkrip yang ditemukan | Penilaian sementara |
|---|---|---|
| `inventory_batch_allocations` | `Rancang Aplikasi Laundry (29)`, 2026-12-07 23:36 dan 23:49 UTC; muncul pada inventaris/definisi Domain F sebagai tabel lokal F17 | Memang bagian rancangan F; ketidakhadirannya pada daftar rinci ERD perlu diperbaiki setelah pemilik disetujui |
| `central_partner_rewards` | `Rancang Aplikasi Laundry (29)`, 2026-12-07 23:33 dan 23:49 UTC; dibedakan dari `partner_rewards` sebagai katalog resmi server | Dua tabel berbeda; ERD Bagian 3 perlu memuat tabel pusat ini |
| `business_registration_requests`, `license_cache`, `sync_operations`, `sync_cursors`, `sync_conflicts` | Blueprint Domain H `Rancang Aplikasi Laundry (27)` dan `(28)`, 2026-12-07 22:49–23:08 UTC | Lima tabel lokal H mempunyai bukti historis; daftar ERD rinci belum memuatnya |
| `central_announcement_cache`, `announcement_acknowledgement_queue` | Domain G dan Domain H pada `Rancang Aplikasi Laundry (28)`, 2026-12-07 23:05–23:08 UTC | Muncul sebagai tabel lokal di daftar G dan juga daftar H 8-tabel; harus dihitung sekali dan diberi satu pemilik |
| `app_update_records` | Domain G, antara lain `Rancang Aplikasi Laundry (18)` dan daftar G pada ERD | Ada bukti fungsi cache/update lokal; definisi tabel belum ada pada Data Dictionary saat ini |
| `supplier_payments` | Domain D pada `Rancang Aplikasi Laundry (29)–(31)`; Domain F membedakan `inventory_purchase_payments` sebagai alokasi pembelian dan memuat `inventory_batch_allocations` | ERD F yang kembali mencantumkan `supplier_payments` sangat mungkin salah salin/penggantian nama. Jangan koreksi otomatis sebelum master list dikunci |
| Tiga tabel pengaturan A/G | `Rancang Aplikasi Laundry (21)`, 2026-12-07 14:32 UTC, menyatakan A dikoreksi menjadi 7 dan tiga tabel pengaturan dipindah ke G | Ada jejak rekomendasi pemindahan, tetapi ERD sekarang masih A8–A10 dan Data Dictionary mendefinisikannya pada A serta G. Persetujuan pengguna belum dibuktikan |
| `partner_program_rules` E/H | E12 Data Dictionary adalah cache LOCAL; H34 adalah sumber aturan SERVER. ERD menyatakan aturan pusat bukan tabel lokal otoritatif | Dua tabel fisik beda database/fungsi; ERD perlu menampilkan cache lokal dan server source dengan relasi API/sync, bukan FK lintas DB |
| `central_approval_request_queue` E/H | Muncul pada daftar Domain E ERD, tetapi pada blueprint Domain H (27)/(28) sebagai antrean lokal H | Satu tabel lokal; fungsi integrasi mendukung H, tetapi perpindahan domain belum dikonfirmasi pengguna |

**Catatan persetujuan:** pada rentang percakapan yang relevan, balasan pengguna umumnya berupa “Lanjut”. README arsip sudah mengingatkan bahwa “Lanjut” tidak otomatis berarti persetujuan atas seluruh rekomendasi sebelumnya. Karena itu, baris yang bersumber dari kesimpulan assistant tetap berstatus bukti riwayat/rekomendasi, bukan keputusan pengguna yang sudah disahkan.

### 7.3 Perbedaan qualified table pada Domain H blueprint dan Data Dictionary

| Aspek | Blueprint Domain H (8 LOCAL +30 SERVER) | Data Dictionary H (6 LOCAL +32 SERVER) | Penilaian |
|---|---|---|---|
| Cache pengumuman | `central_announcement_cache` sebagai H-L07 LOCAL | Tidak ada di H; ERD menempatkannya di Domain G LOCAL | Database tetap LOCAL; ownership G/H belum diputuskan |
| Antrean acknowledgement | `announcement_acknowledgement_queue` sebagai H-L08 LOCAL | Tidak ada di H; ERD menempatkannya di Domain G LOCAL | Database tetap LOCAL; ownership G/H belum diputuskan |
| Bukti acknowledgement server | `central_announcement_acknowledgements` SERVER | `announcement_acknowledgements` H37 SERVER | Kandidat rename; perlu cocokkan kolom dan relasi |
| Aturan program mitra | Tidak ada pada daftar server H-S01–H-S30 | `partner_program_rules` H34 SERVER; E12 LOCAL adalah cache | Penambahan server source dan cache lokal perlu direkonsiliasi |
| Katalog hadiah pusat | Tidak ada pada daftar server H-S01–H-S30 | `central_partner_rewards` H38 SERVER | Penambahan server catalog perlu direkonsiliasi |

Jadi perbedaan H8+30 dan H6+32 bukan sekadar perubahan angka. Ada perpindahan owner dua tabel cache lokal G/H, satu kandidat rename tabel acknowledgement server, dan dua tabel server yang muncul pada Data Dictionary. Semua sumber H blueprint yang diperiksa merupakan pesan assistant; belum ditemukan persetujuan eksplisit pengguna atas pemetaan tersebut. Status tetap OPEN.

## 8. Status bukti dan persetujuan

Dokumen konsolidasi dan sebagian inventaris historis berisi keluaran assistant yang merangkum rancangan. Keluaran tersebut merupakan bukti riwayat pembahasan, tetapi tidak otomatis membuktikan persetujuan eksplisit pengguna atas setiap perubahan jumlah atau pemilik domain.

Karena itu:
- Jangan menganggap label “final” pada judul dokumen sebagai bukti bahwa setiap baris sudah disetujui.
- Jangan mengubah pemilik tabel hanya berdasarkan kalimat rekomendasi assistant.
- Keputusan yang belum dapat ditautkan ke persetujuan pengguna harus diberi status OPEN/NEEDS_CONFIRMATION.
- Jangan mengubah schema Room atau membuat migration dari hasil rekonsiliasi ini.

## 9. Rencana penutupan rekonsiliasi

1. Buat satu master inventory dengan satu baris per identitas fisik `(database, table_name)`, bukan satu baris per nama tanpa kualifikasi.
2. Cocokkan 173 identitas fisik sementara (172 nama berbeda) terhadap percakapan sumber, bukan hanya dokumen konsolidasi.
3. Putuskan kepemilikan tiga tabel pengaturan A/G dan `central_approval_request_queue`; konfirmasi dua identitas `partner_program_rules` LOCAL/SERVER sebagai cache dan authoritative source.
4. Selesaikan tabel yang belum cocok: `inventory_batch_allocations`, tiga cache/update lokal, enam tabel H lokal, dan `central_partner_rewards`.
5. Perbaiki daftar terperinci ERD agar sama persis dengan master inventory.
6. Perbaiki Data Dictionary agar setiap nama fisik mempunyai satu ID/domain kanonis dan definisi kolom lengkap.
7. Hitung ulang subtotal domain, lokal, server, dan total setelah semua nama unik dan pemiliknya disepakati.
8. Baru setelah itu perbarui `DATABASE_INVENTORY.md`, ringkasan ERD, README, status dokumen, dan Decision Register secara konsisten.

## 10. Keputusan sementara

- Angka 171: snapshot historis, bukan acuan final.
- Angka 169: jumlah nama unik Data Dictionary saat ini.
- Angka 165: jumlah nama unik daftar tabel terperinci ERD Bagian 2 dan 3 saat ini.
- Angka 172 (140 lokal + 32 server): dapat direkonstruksi dari gabungan nama unik ERD dan Data Dictionary, tetapi belum menjadi master inventory yang disepakati.
- Status rekonsiliasi: **OPEN**.
- Prioritas: **P1 — sebelum ERD dan Data Dictionary dibekukan**.
- Tidak ada tabel yang dihapus, ditambahkan, atau dipindahkan pada audit ini.
- Tidak ada DDL final atau migration yang dibuat.

## 11. Hasil keputusan ownership — 2026-12-10

Status konflik ownership kini **RESOLVED AT DOMAIN-OWNERSHIP LEVEL** berdasarkan instruksi eksplisit pengguna agar mengikuti rekomendasi teknis. Tidak ada tabel fisik yang ditambah atau dihapus.

| Konflik lama | Keputusan |
|---|---|
| Tiga tabel pengaturan A/G | Satu tabel fisik per nama di G LOCAL; G1–G3 kanonis; A8–A10 duplikasi historis. |
| `central_approval_request_queue` E/H | H LOCAL. |
| `supplier_payments` D/F | D LOCAL saja; F menggunakan `inventory_purchase_payments` untuk alokasi pembelian. |
| `inventory_batch_allocations` | F LOCAL. |
| `central_announcement_cache`, `announcement_acknowledgement_queue` | H LOCAL. |
| `partner_program_rules` dan `central_partner_rewards` | Domain E SERVER; `partner_program_rules` juga memiliki cache LOCAL E12. |
| Baseline H | 8 LOCAL+30 SERVER; dua tabel mitra server ditempatkan di E sehingga total server global tetap 32. |
| Server acknowledgement | `announcement_acknowledgements`; tidak membuat tabel berbeda bernama `central_announcement_acknowledgements` tanpa bukti struktur berbeda. |

Komposisi disepakati: E=26 LOCAL+2 SERVER; H=8 LOCAL+30 SERVER; total global sementara tetap 141 LOCAL+32 SERVER=173 identitas fisik dan 172 nama berbeda.

**Batas:** relokasi ID/definisi kolom (E27/E28, H-L07/H-L08, A8–A10) dan sinkronisasi daftar rinci ERD/DD masih OPEN. Jangan menurunkan DDL sebelum technical verification selesai.

## 12. Koreksi baseline setelah rekonsiliasi first pass — 2026-12-10

Bagian historis di atas mempertahankan hitungan lama 173 identitas/172 nama untuk menjelaskan proses audit. Baseline aktif setelah daftar ERD dan Data Dictionary diselaraskan adalah **172 identitas fisik (140 LOCAL+32 SERVER), 171 nama berbeda**. Tiga definisi A8–A10 dihitung sebagai legacy alias, bukan tabel fisik tambahan.

`app_update_records` muncul dalam output assistant pada Rancang Aplikasi Laundry (11), tetapi tidak ditemukan persetujuan eksplisit pengguna atau definisi Data Dictionary. Tabel ini dikeluarkan dari ERD aktif dan tidak dihitung sampai ada kebutuhan serta persetujuan.

Domain E=26 LOCAL+2 SERVER; Domain H=8 LOCAL+30 SERVER. H-L07/H-L08 telah dicatat sebagai nama/fungsi, tetapi kolomnya belum dapat diverifikasi dari transkrip dan tidak boleh dianggap sebagai DDL.
