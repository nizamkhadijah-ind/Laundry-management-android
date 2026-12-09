# DOC-012 — Test Strategy & Acceptance Matrix

**Status: KURANG PEMBAHASAN**

## Yang sudah dibahas
- Pengujian bertahap per milestone.
- Kebutuhan uji perangkat fisik Android.
- Skenario umum seperti offline, restart, kegagalan simpan, duplikasi, dan validasi alur.

## Yang belum lengkap
- Matriks requirement → business rule → data/table → UI/use case → test ID.
- Pembagian unit, DAO/database, integration, UI, instrumented, dan manual device tests.
- Data uji dan langkah reproduksi yang deterministik.
- Expected result untuk setiap skenario.
- Definisi severity dan kriteria release gate.
- Pencatatan hasil uji dan bukti CI/perangkat.

## Tindak lanjut
Setiap milestone harus memiliki checklist uji spesifik sebelum dinyatakan lulus. Jangan menganggap laporan AI Studio sebagai bukti; verifikasi artefak dan hasil test secara langsung.
