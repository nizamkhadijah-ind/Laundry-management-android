# DOC-010 — Security, Privacy & Backup Specification

**Status: KURANG PEMBAHASAN**

## Yang sudah dibahas
- PIN pribadi enam digit untuk owner/staff.
- Penyimpanan PIN menggunakan KDF (PBKDF2), bukan PIN mentah.
- Retry/backoff, auto-lock/manual lock, pergantian pengguna, persetujuan tindakan sensitif, dan audit.
- Prinsip data lokal dan rencana backup.

## Yang belum lengkap
- Parameter KDF final dan strategi peningkatan parameter.
- Siklus hidup sesi, batas percobaan, reset/recovery PIN, dan perlindungan data saat perangkat hilang.
- Klasifikasi data sensitif dan aturan retensi/penghapusan.
- Format backup, enkripsi, integritas, versi, restore, dan penanganan backup korup.
- Kebijakan izin Android, penyimpanan file, log redaction, dan threat model.
- Matriks pengujian keamanan dan pemulihan.

## Tindak lanjut
Lengkapi spesifikasi keamanan yang berdampak pada milestone aktif terlebih dahulu. Jangan menandai keamanan lulus hanya karena PIN sudah diimplementasikan.
