# Chat Handover — Laundry Management Android

## Identitas
Repository: nizamkhadijah-ind/Laundry-management-android
Main baseline diketahui 2026-12-08: 349d9e8e52cf3dd7e74f875495bcc137ca134321
Branch recovery: docs/project-context-recovery

## Baca saat membuka chat baru
1. docs/recovery/PROJECT_MASTER_CONTEXT.md
2. docs/recovery/DATABASE_DECISION_REGISTER.md
3. docs/recovery/DECISION_CHANGELOG.md
4. docs/recovery/OPEN_ISSUES_AND_NEXT_STEPS.md

Lalu baca sumber repository:
- docs/PRODUCT_SPECIFICATION.md
- docs/PROJECT_BASELINE.md
- docs/BUSINESS_RULES.md
- docs/IMPLEMENTATION_ROADMAP.md
- docs/SYSTEM_ARCHITECTURE.md
- docs/DATABASE_INVENTORY.md
- docs/DATABASE_PHYSICAL_SPECIFICATION.md
- docs/DATABASE_ERD.md

## Instruksi melanjutkan
- Jangan meminta pengguna merangkum atau mengurutkan potongan chat.
- Kutipan lama boleh ditempel acak/tidak lengkap; asisten bertugas mengurutkan dan mengintegrasikan.
- Jangan memulai ulang desain produk; fokus pekerjaan sekarang rekonstruksi keputusan database fisik/DDL.
- Jangan menganggap tidak ada kutipan berarti keputusan tidak pernah dibuat.
- Bedakan FINAL, CONTRACT, PROPOSAL, OPEN, CONFLICT.
- Jika bertentangan, catat sumber dan chronology; jangan menebak.
- Jangan buat DDL final atau prompt AI Studio sebelum gate relevan lulus.
- Setelah AI Studio push, audit langsung repo/diff/commit/workflow/test artifacts. Jangan percaya laporan AI Studio sebagai bukti tunggal.
- Jangan klaim CI/test/build lulus tanpa bukti.
- Kerja di branch terpisah; jangan menimpa main tanpa persetujuan.

## Status saat handover
- Inventaris desain: 171 tabel (139 lokal +32 server).
- DDL belum tersedia; physical gate belum lulus.
- Tahap rekonstruksi terbaru yang tersedia: 20.11.9.26.15.
- Tahap aktif: 20.11.9.26.16 — settlement Domain D.
- Settlement_id dan bentuk alokasi deposit/kredit belum diputuskan.
- Tidak ada kode aplikasi diubah oleh pekerjaan rekonstruksi ini.
- Lima dokumen recovery ditambahkan pada branch docs/project-context-recovery; verifikasi commit setelah penulisan.

## Kalimat untuk chat baru
Lanjutkan proyek Laundry Management Android dari docs/recovery/CHAT_HANDOVER.md. Baca dokumen recovery dan sumber repository. Jangan minta saya merangkum ulang. Lanjutkan dari tahap aktif dan integrasikan kutipan chat tambahan yang saya tempel secara acak.