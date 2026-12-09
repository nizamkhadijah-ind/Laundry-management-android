# DOC-008 — API & Synchronization Contract

**Status: KURANG PEMBAHASAN**

## Yang sudah dibahas
- Arsitektur lokal-first dan pemisahan database lokal dari server.
- Arah sinkronisasi dan kebutuhan pengembangan multi-perangkat/cloud pada tahap berikutnya.
- UUID dan identitas bisnis untuk pemetaan data lintas sistem.

## Yang belum lengkap
- Daftar endpoint, method, versi API, autentikasi, dan otorisasi.
- Skema request/response dan format error.
- Idempotency key dan aturan retry/backoff.
- Strategi conflict resolution dan source of truth per jenis data.
- Cursor/watermark, pagination, tombstone, deletion, dan full resync.
- Aturan kompatibilitas versi aplikasi dan migrasi payload.
- Kontrak keamanan transport dan penyimpanan token.

## Tindak lanjut
Kontrak server tidak perlu dipaksakan untuk MVP offline lokal. Finalisasi ketika milestone sinkronisasi akan dikerjakan.
