# DOC-008 — API & Synchronization Contract

**Status:** RECOVERED / ARCHITECTURAL BASELINE. Endpoint dan payload belum dibekukan; sync bukan dependensi MVP lokal pertama.

## Batas dan sumber kebenaran
Android menggunakan Room/SQLite; database pusat terpisah. PostgreSQL masih kandidat. Tidak ada FK lintas database. Operasi lokal MVP tetap berjalan offline. Server authoritative untuk registrasi pusat, lisensi/paket, approval, dan ledger kredit/poin mitra. Cache lokal bukan approval atau saldo pusat.

## Identitas dan tenant
UUID v4 stabil untuk pemetaan. Data tenant membawa business scope, tetapi server wajib mengambil tenant context dari autentikasi dan memvalidasi payload. Nomor order/member bukan pengganti UUID.

## Semantik operasi
Setiap operasi sync membutuhkan operation/idempotency ID stabil, entity type/id, business context, operation type, schema version, waktu UTC, payload, serta actor/device bila relevan. Respons membedakan applied/accepted, duplicate, pending approval, conflict, rejected validation/authorization, retryable error, dan permanent error. Nama field JSON belum ditetapkan.

## Idempotency dan retry
Same operation ID + payload sama → deduplicate dan kembalikan hasil sebelumnya. ID sama + payload berbeda → conflict. Retry menggunakan ID sama. Backoff bertahap dengan jitter direkomendasikan; jangan retry error permanen tanpa batas. Mutasi yang saling bergantung harus atomik pada sistem pemilik data. UI harus menyebut pending secara jujur.

## Conflict dan cursor
Conflict resolution ditentukan per entity; jangan last-write-wins global untuk ledger, approval, atau transaksi. Ledger append-only; koreksi reversal. Master dapat memakai revision/version. Cursor/watermark dan pagination harus stabil. Tombstone untuk archive/delete sah; histori transaksi tidak hilang. Full resync harus idempotent dan menjaga dependency order.

## Security dan versi
HTTPS/TLS produksi. Token tidak disimpan plaintext atau ditulis ke log. Server-side tenant authorization. PII/secret di-redact. Detail JWT/OAuth, refresh/revoke, device binding, expiry, MFA belum dibekukan. API version dan payload schema version eksplisit; local/server migration terpisah; breaking change memiliki deprecation window. Restore mempertahankan operation ID agar tidak replay ganda.

## Endpoint yang perlu dirinci saat milestone sync
Registrasi/status usaha; lisensi/paket; device register/revoke; push outbox/pull changes; approval; konfigurasi/pengumuman; audit terbatas. Method, URL, request/response, error code, rate limit, pagination, SLA belum disepakati dan tidak boleh direka sebagai final.

## Release gate
Source of truth per entity; endpoint/error schema; idempotency/conflict test; offline-online/retry/duplicate/out-of-order/partial failure/restart/restore; cross-tenant negative test; kompatibilitas versi aplikasi; monitoring dan recovery manual harus ditetapkan.
