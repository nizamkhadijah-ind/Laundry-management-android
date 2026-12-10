# DOC-010 — Security, Privacy & Backup Specification

**Status:** RECOVERED / SECURITY BASELINE. Parameter numerik, enkripsi backup, retensi dan recovery belum final.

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
Room/SQLite untuk data; jangan menyimpan credential di SharedPreferences biasa. Android Keystore dapat dipakai untuk kunci setelah kompatibilitas/threat model dinilai. HTTPS/TLS untuk jaringan. Lampiran di luar DB dengan metadata/checksum/relasi. SAF URI permission ditangani bila file eksternal. Logcat tidak memuat PIN/token/PII sensitif. SQLCipher/enkripsi DB lokal belum diputuskan.

## Backup dan restore
Backup mencakup DB, lampiran, manifest versi aplikasi/schema, timestamp, checksum/integrity metadata dan business identity untuk validasi. Restore: validasi arsip → cek versi/checksum/ruang → pulihkan ke staging → integritas DB/relasi lampiran → konfirmasi → aktivasi. Kegagalan tidak boleh merusak DB aktif. Setelah restore, operation IDs/outbox diperiksa agar tidak replay ganda.
Belum final: format arsip, enkripsi, passphrase/key recovery, jadwal, retensi, lokasi cloud dan backup saat perangkat hilang.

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
- Backup terenkripsi AES-GCM masih berupa rencana arsitektur, bukan keputusan implementasi final. Nonce/IV, derivasi kunci, autentikasi metadata, format versi, passphrase, dan recovery harus disepakati dan diuji sebelum dipakai.
- Uji restore pada perangkat pengganti tidak boleh dijanjikan sampai strategi pemulihan kunci diputuskan.

### 8.6 Privasi, retensi, dan penghapusan
- Pisahkan kebutuhan mempertahankan histori transaksi dari data pribadi yang dapat dihapus/anonimkan.
- Revoke consent marketing tidak menghapus histori transaksi yang harus dipertahankan.
- Retensi, legal hold, penghapusan akun, penghapusan lampiran, dan penghapusan backup belum memiliki periode final; implementasi harus menunggu kebijakan yang disetujui.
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
