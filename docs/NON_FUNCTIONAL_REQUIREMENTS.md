# DOC-016 — Non-Functional Requirements

**Status:** Baseline persyaratan lintas milestone. Persyaratan yang berasal dari keputusan/proyek ditandai **BASELINE**; target yang belum disetujui ditandai **TBD / NEEDS DECISION**. Dokumen ini tidak menetapkan angka performa, kebijakan keamanan, atau kompatibilitas baru sebagai keputusan produk.

## 1. Tujuan dan aturan pembacaan

DOC-016 mendefinisikan kualitas minimum sistem yang harus diperhatikan saat merancang, mengimplementasikan, dan menguji setiap slice. Requirement berlaku hanya pada milestone yang relevan; keberadaan requirement bukan izin membangun fitur di luar milestone aktif.

Status:
- **BASELINE** — prinsip atau batas yang sudah tercatat dalam arsitektur, roadmap, atau keputusan.
- **PROPOSED ENGINEERING CONTROL** — kontrol teknis yang direkomendasikan untuk dipertimbangkan; belum menjadi keputusan final.
- **TBD / NEEDS DECISION** — nilai/kebijakan harus diputuskan sebelum slice terkait dirilis.
- **NOT APPLICABLE YET** — fitur berada pada milestone lanjutan.

## 2. Kinerja dan efisiensi sumber daya

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-PERF-01 | Operasi inti tetap dapat digunakan tanpa koneksi internet; jaringan tidak boleh menjadi prasyarat untuk membaca/menyimpan data lokal yang memang menjadi kewenangan perangkat. | BASELINE; uji mode pesawat/offline |
| NFR-PERF-02 | Aplikasi ditujukan antara lain untuk perangkat Android kelas 4 GB RAM; hindari memuat seluruh dataset, gunakan pagination dan pemrosesan bertahap untuk data/berkas besar. | BASELINE arsitektur; ukur di perangkat fisik |
| NFR-PERF-03 | Pekerjaan berat tidak berjalan di main thread; UI tetap dapat menerima input dan menampilkan progres/error saat operasi panjang. | BASELINE engineering; profiling dan uji UI |
| NFR-PERF-04 | File lampiran disimpan di luar database; database menyimpan metadata, relasi, dan integritas file. | BASELINE |
| NFR-PERF-05 | Target waktu startup, query, render, backup, restore, dan ukuran maksimum dataset belum ditetapkan. Jangan membuat angka acceptance sendiri. | TBD; benchmark perangkat sasaran sebelum menetapkan target |
| NFR-PERF-06 | Penggunaan memori, ukuran APK, CPU, dan baterai harus diukur untuk alur yang relevan, terutama backup/restore dan daftar besar. | PROPOSED ENGINEERING CONTROL |

## 3. Reliabilitas dan integritas data

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-REL-01 | Operasi lintas tabel yang secara bisnis atomik harus berhasil seluruhnya atau tidak meninggalkan posting parsial. | BASELINE; integration/DAO test |
| NFR-REL-02 | Operasi yang dapat diulang akibat double tap, restart, atau retry harus memiliki identitas/idempotency sesuai domain. | BASELINE; negative/retry test |
| NFR-REL-03 | Histori transaksi/ledger yang telah diposting tidak diubah atau dihapus untuk mengoreksi saldo; gunakan reversal/adjustment sesuai aturan domain. | BASELINE |
| NFR-REL-04 | Perubahan master tidak mengubah snapshot transaksi historis. | BASELINE |
| NFR-REL-05 | Kegagalan aplikasi, proses dihentikan, atau perangkat restart tidak boleh menghasilkan status setengah tersimpan yang melanggar aturan bisnis. | BASELINE; force-stop/restart test |
| NFR-REL-06 | Migration harus eksplisit, diuji dari setiap versi yang didukung, dan tidak menggunakan destructive migration untuk menyembunyikan kehilangan data. | BASELINE roadmap |
| NFR-REL-07 | Konflik ekonomi tidak diselesaikan dengan last-write-wins. | BASELINE arsitektur; sinkronisasi hanya saat milestone H diotorisasi |
| NFR-REL-08 | Batas retensi, jumlah versi backup, dan RPO/RTO belum ditentukan. | TBD; putuskan sebelum release backup otomatis/pemulihan |

## 4. Keamanan

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-SEC-01 | PIN/credential tidak disimpan atau dicatat dalam bentuk plaintext. | BASELINE |
| NFR-SEC-02 | Otorisasi harus ditegakkan pada use case/domain/repository; menyembunyikan tombol UI bukan kontrol akses. | BASELINE |
| NFR-SEC-03 | Tenant/business boundary harus diperiksa pada setiap akses dan relasi data yang relevan. | BASELINE |
| NFR-SEC-04 | Log tidak boleh memuat PIN, token, secret, atau PII sensitif yang tidak diperlukan. | BASELINE |
| NFR-SEC-05 | Tindakan sensitif mencatat aktor, waktu, alasan, dan before/after atau referensi yang relevan. | BASELINE |
| NFR-SEC-06 | Parameter KDF, retry/backoff, lockout, auto-lock, re-auth, serta recovery owner belum final. | TBD; jangan mengimplementasikan angka asumsi |
| NFR-SEC-07 | Enkripsi database lokal, algoritma/format backup terenkripsi, derivasi kunci, penyimpanan kunci, dan pemulihan kunci belum final. | TBD; wajib diputuskan sebelum release data sensitif/backup |
| NFR-SEC-08 | Threat model perangkat rooted/compromised harus menyebutkan batas perlindungan; jangan menjanjikan keamanan absolut. | PROPOSED ENGINEERING CONTROL |
| NFR-SEC-09 | Jaringan server yang kelak digunakan wajib memakai HTTPS/TLS; autentikasi/token server tetap di luar scope sampai keputusan backend disahkan. | BASELINE arsitektur / NOT APPLICABLE YET |

## 5. Privasi dan tata kelola data

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-PRIV-01 | Kumpulkan data pribadi sebatas kebutuhan operasional dan batasi akses sesuai peran/izin. | BASELINE |
| NFR-PRIV-02 | Consent membership dan pemasaran terpisah; pencabutan consent tidak menghapus histori transaksi yang wajib dipertahankan. | BASELINE |
| NFR-PRIV-03 | PII harus disamarkan pada log, diagnostik, screenshot dukungan, dan laporan bug bila tidak diperlukan. | BASELINE |
| NFR-PRIV-04 | Masa retensi, proses penghapusan/anonimisasi, legal hold, dan perlakuan data setelah usaha/perangkat tidak digunakan belum ditetapkan. | TBD; keputusan sebelum fitur retensi/penghapusan |
| NFR-PRIV-05 | Akses file lampiran mengikuti otorisasi data induk dan validasi ketersediaan/izin URI SAF. | BASELINE arsitektur |

## 6. Backup, restore, dan pemulihan

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-BKP-01 | Backup harus konsisten mencakup database, metadata/lampiran yang dipilih, manifest versi aplikasi/schema, identitas usaha, timestamp, dan checksum/integrity metadata. | BASELINE |
| NFR-BKP-02 | Restore memvalidasi arsip, versi, identitas usaha, integritas, relasi lampiran, dan ruang penyimpanan sebelum aktivasi. | BASELINE |
| NFR-BKP-03 | Restore memakai staging; kegagalan atau pembatalan tidak boleh merusak database aktif. | BASELINE |
| NFR-BKP-04 | ID operasi/outbox harus dipertahankan/diperiksa agar restore tidak memicu posting ulang. | BASELINE arsitektur |
| NFR-BKP-05 | Backup valid sebelumnya tidak boleh ditimpa oleh proses backup yang gagal. | BASELINE roadmap |
| NFR-BKP-06 | Enkripsi, passphrase/key recovery, lokasi, jadwal, retensi, jumlah salinan, dan perilaku saat perangkat hilang belum final. | TBD; DEC-OPEN-08/09 |
| NFR-BKP-07 | Uji restore harus mencakup arsip valid, korup, versi tidak kompatibel, lampiran hilang, izin SAF dicabut, storage penuh, dan proses terputus. | BASELINE test strategy |

## 7. Kompatibilitas dan integrasi perangkat

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-COMP-01 | Aplikasi ditujukan untuk Android; versi minimum/target SDK dan matriks vendor/perangkat harus mengikuti konfigurasi proyek yang disahkan. | TBD untuk matriks final; jangan menebak |
| NFR-COMP-02 | UI harus dapat digunakan pada HP dan tablet sesuai inventaris layar; ukuran layar tidak boleh memotong aksi utama atau menutup input oleh keyboard/insets. | BASELINE DOC-017 |
| NFR-COMP-03 | Pemilihan dan penyimpanan file eksternal memakai Storage Access Framework dan menangani URI permission yang hilang/kedaluwarsa. | BASELINE arsitektur |
| NFR-COMP-04 | Fitur cetak nota harus mendeteksi/menangani printer Bluetooth yang kompatibel; daftar model/protokol yang dijamin belum ditetapkan. | BASELINE produk; matriks printer TBD |
| NFR-COMP-05 | WhatsApp adalah alur berbagi manual; membuka aplikasi/intent tidak boleh dilaporkan sebagai pesan terkirim. | BASELINE |
| NFR-COMP-06 | Operasi inti tetap dapat berjalan saat offline; integrasi pusat/sinkronisasi hanya aktif setelah milestone dan kontraknya disahkan. | BASELINE |

## 8. Usability, aksesibilitas, dan observabilitas

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-UX-01 | Setiap layar relevan menyediakan state loading, content, empty, validation error, operation error, offline, pending, permission denied, conflict, success, dan unsaved changes sesuai konteks. | BASELINE DOC-017 |
| NFR-UX-02 | Pesan error menjelaskan masalah dan langkah aman berikutnya; jangan menampilkan stack trace atau detail rahasia kepada pengguna. | BASELINE engineering |
| NFR-UX-03 | Aksi destruktif/finansial penting meminta konfirmasi dan menampilkan ringkasan dampak sebelum commit bila sesuai aturan domain. | BASELINE prinsip UI/keamanan |
| NFR-UX-04 | Form mendukung keyboard yang tepat, validasi dekat field, pencegahan double-submit, dan pemulihan input yang aman bila operasi gagal. | PROPOSED ENGINEERING CONTROL |
| NFR-OBS-01 | Kegagalan teknis dapat ditelusuri dengan correlation/operation ID tanpa merekam secret atau PII berlebihan. | PROPOSED ENGINEERING CONTROL |
| NFR-OBS-02 | Diagnostik lokal harus terbatas, dapat dibersihkan sesuai kebijakan, dan tidak mengubah data bisnis. | TBD untuk retensi diagnostik |

## 9. Maintainability dan kualitas pengembangan

| ID | Persyaratan | Status / verifikasi |
|---|---|---|
| NFR-MAINT-01 | Ikuti arsitektur satu application module awal; pemecahan Gradle module hanya jika ada kebutuhan terukur. | BASELINE |
| NFR-MAINT-02 | UI tidak mengakses DAO langsung; aturan bisnis tidak diletakkan hanya di UI. | BASELINE |
| NFR-MAINT-03 | Test harus mencakup unit, DAO/Room, integration, UI, security, recovery, dan uji perangkat sesuai risiko slice. | BASELINE DOC-017 |
| NFR-MAINT-04 | Perubahan skema harus disertai migration/schema test dan pembaruan artefak schema. | BASELINE |
| NFR-MAINT-05 | CI/build/test hanya dinyatakan lulus berdasarkan run aktual yang dapat ditelusuri. | BASELINE governance |
| NFR-MAINT-06 | Secret/signing key tidak boleh masuk repository; konfigurasi sensitif memakai mekanisme secret yang sesuai. | BASELINE |

## 10. Keputusan yang wajib ditutup sebelum slice terkait

1. **Sebelum hardening autentikasi/session release:** parameter KDF, retry/backoff/lockout, auto-lock, re-auth, reset PIN, dan recovery owner/perangkat.
2. **Sebelum data sensitif/backup dinyatakan siap rilis:** enkripsi database, format/enkripsi backup, pengelolaan dan pemulihan kunci, serta uji kompatibilitas/performa perangkat sasaran.
3. **Sebelum retention/deletion diimplementasikan:** masa retensi, kategori data, penghapusan/anonimisasi, dan pengecualian histori/ketentuan hukum.
4. **Sebelum menyatakan kompatibilitas perangkat:** minimum/target Android dan matriks perangkat/printer yang benar-benar diuji.
5. **Sebelum sinkronisasi/server:** keputusan backend, autentikasi, kontrak API, konflik, dan otoritas data pusat.

## 11. Batas dokumen

DOC-016 adalah baseline kualitas lintas milestone, bukan bukti implementasi atau hasil uji. Nilai TBD tidak boleh diterjemahkan menjadi konstanta/kebijakan kode tanpa keputusan. Kriteria numerik performa, kompatibilitas Android/printer, RPO/RTO, retensi, dan parameter keamanan akan ditetapkan saat ada data benchmark, threat model, serta persetujuan yang diperlukan.
