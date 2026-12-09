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
