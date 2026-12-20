# DOC-010 — Security, Privacy & Backup Specification

**Status:** SECURITY BASELINE; keputusan arsip backup M6 ditetapkan melalui DEC-164/165/166. Retensi PII/data operasional, recovery Owner PIN, dan beberapa parameter implementasi tetap OPEN.

## Prinsip
Tenant isolation wajib. Permission diperiksa di use case/repository, bukan hanya UI. Ledger/histori tidak dihapus untuk mengubah saldo. Rahasia tidak disimpan/log plaintext. Aksi sensitif memiliki otorisasi dan audit. Backup/export tidak diblokir status paket/kredit.

## PIN dan sesi
PIN pribadi enam digit untuk owner/staf; PIN mentah tidak disimpan; implementasi baseline memakai PBKDF2 dengan salt. Kebutuhan: retry/backoff, auto/manual lock, switch user, re-auth tindakan sensitif, reset/recovery owner, dan proteksi double-submit. Parameter PBKDF2, batas percobaan, angka backoff, durasi lock, recovery ketika owner lupa PIN/perangkat hilang belum dibekukan.
Sesi lifecycle: created/active/locked/expired/revoked. Pergantian user mengakhiri/mengunci konteks sebelumnya. Perangkat utama adalah asumsi MVP; multi-device butuh register/revoke dan session policy.

## Permission dan audit
Perubahan harga, diskon/koreksi, pembatalan, refund, adjustment stok, approval, konfigurasi penting menyimpan aktor, waktu, alasan, dan before/after bila relevan. Audit tidak menyimpan PIN/token/secret dan tidak boleh dihapus untuk menyembunyikan perubahan. Matriks permission granular diturunkan sebelum modul terkait dirilis.

## Privasi
Klasifikasi: credential; PII (nama/telepon/alamat); transaksi; catatan operasional/QC/foto; device/sync metadata. Kumpulkan seperlunya, batasi akses, redaksi log. Consent membership dan marketing terpisah; revoke mempertahankan histori. Retensi/penghapusan legal belum ditetapkan.

## Penyimpanan Android
Room/SQLite untuk data; jangan menyimpan credential di SharedPreferences biasa. Database aktif berada di direktori privat aplikasi dan mengandalkan enkripsi penyimpanan Android; M6 tidak menambahkan SQLCipher. Ini bukan perlindungan terhadap perangkat yang telah di-root/dikompromikan. HTTPS/TLS untuk jaringan. Lampiran di luar DB dengan metadata/checksum/relasi. SAF URI permission ditangani bila file eksternal. Logcat tidak memuat PIN/token/PII sensitif.

## Backup dan restore
- Arsip backup dienkripsi dengan password buatan pengguna agar dapat dipulihkan lintas perangkat tanpa Android Keystore perangkat asal. Primitif yang disetujui: AES-256-GCM (tag 128-bit) dan PBKDF2-HMAC-SHA256 dengan salt acak unik per arsip; nonce GCM acak/unik per arsip. Iterasi KDF ditentukan melalui benchmark pada perangkat Android minimum, bukan angka asumsi.
- Password tidak disimpan aplikasi; password hilang berarti arsip tidak dapat dipulihkan. Password/key material/PII tidak boleh masuk log, crash report, analytics, atau nama file sementara.
- Manifest versioned memuat versi format, aplikasi/schema, business identity, timestamp, daftar entry, ukuran, parameter KDF, salt, nonce, dan checksum/integrity metadata.
- FULL backup wajib mencakup seluruh attachment ACTIVE. Jika ada attachment ACTIVE MISSING atau gagal diverifikasi, FULL backup harus gagal.
- Restore schema sama atau lebih lama hanya bila seluruh migration tersedia. Schema lebih baru/migration tidak tersedia ditolak. Restore: validasi arsip → staging → verifikasi DB/relasi/attachment → konfirmasi → safe/atomic activation. Kegagalan tidak boleh merusak DB aktif. Pertahankan UUID dan histori.
- Backup otomatis maksimal 7 arsip harian di private app storage; backup manual SAF tidak ikut retensi otomatis. Hapus backup lama hanya setelah backup pengganti sukses dan terverifikasi. Storage penuh tidak boleh menghapus backup valid terakhir. Uninstall dapat menghapus backup privat; pengguna perlu ekspor manual untuk jangka panjang.

## Threat/control minimum
| Ancaman | Kontrol |
|---|---|
| PIN guessing | KDF, backoff, lock, audit |
| Permission bypass | enforce use case/repository |
| PII leak | log redaction |
| Backup corrupt | manifest, checksum, staging restore |
| Tenant leak | business scope + relasi tervalidasi |
| Duplicate retry | idempotency |
| Device loss | lock/revoke bila tersedia, backup aman |
| Migration loss | backup/preflight + migration test |

## Security release gate
Uji PIN salah/berulang, lock, switch user, reset; unauthorized repository action; log redaction; restore valid/korup/tidak kompatibel/storage penuh; data dan lampiran pascarestore; migration semua versi didukung; offline/retry tanpa duplikasi.

## 8. Kontrol implementasi dan verifikasi — Tahap 4

Bagian ini memperjelas cara memverifikasi prinsip yang sudah ada. Bagian ini **tidak** menutup keputusan yang ditandai OPEN/DEFERRED.

### 8.1 Credential, PIN, dan sesi
- PIN enam digit adalah credential lokal; jangan menyimpan PIN mentah, reversible encoding, atau hash cepat tanpa KDF.
- Simpan salt unik per credential dan metadata versi algoritma/parameter agar perubahan parameter dapat dimigrasikan secara terkontrol.
- Verifikasi PIN harus memiliki jalur gagal yang konsisten dan tidak membocorkan apakah credential tertentu terdaftar.
- Operasi verifikasi, perubahan PIN, reset PIN, lock, unlock, dan revoke harus menghindari race/double-submit.
- **Belum diputuskan:** nama/parameter KDF final, jumlah percobaan, algoritma backoff, durasi lock, kebijakan reset owner, auto-lock, dan re-auth. Jangan menetapkan nilai tersebut di kode tanpa keputusan.
- Forced PIN change harus menjadi gerbang yang tidak dapat dilewati menuju protected flow; status forced-change tidak boleh hilang hanya karena aplikasi direstart.

### 8.2 Otorisasi dan tenant isolation
- Setiap operasi baca/tulis yang menyentuh data usaha harus membawa business context yang tervalidasi.
- Repository/use case harus memeriksa actor, status akun, dan permission untuk tindakan yang dilindungi; UI hanya mencerminkan hasil otorisasi.
- Relasi antar-data harus memvalidasi bahwa parent dan child berada pada business yang sama; jangan hanya mengandalkan ID yang diberikan UI.
- Tindakan sensitif harus memverifikasi ulang konteks/otorisasi pada saat commit, bukan hanya saat layar dibuka.
- Uji negatif wajib mencoba akses lintas business, user nonaktif, permission tidak ada, dan pemanggilan repository langsung tanpa melewati UI.

### 8.3 Audit dan log
- Audit bisnis mencatat actor, timestamp, action, target, alasan, dan before/after atau reference sesuai kebutuhan domain.
- Audit bisnis berbeda dari diagnostic log; diagnostic log tidak boleh menjadi satu-satunya bukti transaksi.
- PIN, token, secret, key material, dan PII yang tidak diperlukan dilarang masuk ke log, crash report, atau nama file sementara.
- Kegagalan audit untuk tindakan yang mensyaratkan audit harus menggagalkan keseluruhan transaksi atomik; jangan menyimpan perubahan bisnis tanpa audit yang diwajibkan.

### 8.4 Penyimpanan dan kunci
- Credential tidak disimpan di SharedPreferences biasa.
- Android Keystore adalah kandidat proteksi material kunci, tetapi desain key lifecycle, backup/restore, device migration, invalidation, dan recovery belum disahkan.
- Enkripsi database lokal/SQLCipher atau alternatif belum dipilih. Pilihan harus diuji terhadap kompatibilitas Room, migration, ukuran database, performa, dan perangkat sasaran.
- Jangan menganggap Keystore otomatis membuat backup dapat dipulihkan di perangkat lain; kunci yang terikat perangkat dapat membuat arsip tidak dapat dibuka setelah kehilangan perangkat.

### 8.5 Backup dan restore
- Format backup harus memiliki manifest eksplisit: versi format, versi aplikasi/schema, business identity, waktu pembuatan, daftar file, ukuran, dan checksum/integrity metadata.
- Restore wajib menolak arsip yang korup, tidak lengkap, berasal dari business yang tidak sesuai, atau tidak kompatibel; alasan penolakan disampaikan tanpa mengubah database aktif.
- Restore harus menggunakan staging dan validasi relasi lampiran sebelum aktivasi; rollback tersedia jika aktivasi gagal.
- DEC-164 menetapkan AES-256-GCM + PBKDF2-HMAC-SHA256; jumlah iterasi KDF masih harus dikalibrasi dan diuji pada perangkat Android minimum.
- Pemulihan pada perangkat pengganti didukung dengan password arsip; jangan gunakan Android Keystore perangkat asal sebagai satu-satunya kunci arsip.

### 8.6 Privasi, retensi, dan penghapusan
- Pisahkan kebutuhan mempertahankan histori transaksi dari data pribadi yang dapat dihapus/anonimkan.
- Revoke consent marketing tidak menghapus histori transaksi yang harus dipertahankan.
- Retensi backup otomatis diatur DEC-165 (maksimal 7 harian; SAF manual dikecualikan). Periode retensi PII, legal hold, penghapusan akun, lampiran, dan data operasional masih OPEN; jangan menyamakan retensi backup dengan kebijakan retensi PII.
- Penghapusan harus mencakup salinan relevan (database aktif, backup, lampiran, cache, dan log) sesuai kebijakan final; jangan mengklaim penghapusan menyeluruh bila salinan masih ada.

### 8.7 Matriks verifikasi minimum

| Area | Kasus positif | Kasus negatif / pemulihan |
|---|---|---|
| PIN | PIN valid, forced change, reset berotorisasi | PIN salah berulang, race, lock, restart saat forced change |
| Permission | actor berizin melakukan aksi | tanpa izin, user nonaktif, akses langsung repository |
| Tenant | relasi dalam business yang sama | ID parent/child beda business |
| Audit/log | audit tercatat saat transaksi commit | audit gagal, secret/PII terdeteksi di log |
| Backup | arsip valid dan identitas cocok | korup, versi tak didukung, storage penuh, file hilang |
| Restore | restore staging sukses dan relasi utuh | cancel/interupsi/aktivasi gagal tanpa merusak DB aktif |
| Kunci | round-trip pada perangkat yang didukung | kunci hilang/invalidation/perangkat pengganti |
| Privasi | revoke consent tercatat | penghapusan menyalahi histori/retensi yang wajib |

**Gerbang:** area yang masih memiliki keputusan OPEN tidak boleh dinyatakan production-ready. DOC-016 menjadi daftar requirement lintas milestone; acceptance test rinci diturunkan saat slice terkait dikerjakan.



## Addendum keamanan akun M1-02 — DEC-091 (10 Desember 2026)

- Reset PIN oleh OWNER harus menghasilkan PIN sementara menggunakan random kriptografis; simpan hash+salt saja. PIN plaintext hanya boleh berada pada reveal state singkat untuk satu kali penyerahan, lalu dibersihkan ketika layar ditutup, navigasi berubah, atau sesi berakhir.
- Jangan menulis PIN sementara, PIN lama/baru, hash, salt, token, atau secret ke audit log, analytics, crash report, maupun log debug.
- Reset PIN mengaktifkan forced PIN change dan mencabut sesi aktif pegawai dalam transaksi atomik. Jika salah satu bagian gagal, seluruh operasi rollback.
- Audit event wajib untuk create/edit/deactivate/reset PIN, dengan actor, tenant, target, action, timestamp, result, dan metadata aman. Audit record ditulis atomik bersama mutasi; kegagalan audit menyebabkan rollback.
- Parameter KDF, panjang/karakter PIN, lockout/rate limit, owner recovery, enkripsi DB/backup, dan retensi tetap mengikuti DEC/issue yang OPEN; DEC-091 tidak menetapkan nilai numerik baru.
- Detail implementasi, schema, indeks, dan migration menunggu TECH-VERIFY Tahap 5.
