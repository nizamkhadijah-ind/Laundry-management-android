# Arsip Dokumen Perancangan dari Chat Lama

Folder ini memisahkan hasil pemulihan pembahasan dari ekspor chat lama. Arsip ini berada di branch `main` dan tidak mengganti dokumen aktif di folder `docs/`.

## Dokumen induk yang sudah memiliki dokumen aktif

| ID | Dokumen aktif | Status |
|---|---|---|
| DOC-001 | [Product Specification](../PRODUCT_SPECIFICATION.md) dan [Project Baseline](../PROJECT_BASELINE.md) | **LULUS PEMBAHASAN** |
| DOC-002 | [Implementation Roadmap](../IMPLEMENTATION_ROADMAP.md) dan [Product Specification](../PRODUCT_SPECIFICATION.md) | **LULUS PEMBAHASAN** |
| DOC-005 | [Database ERD](../DATABASE_ERD.md), [ERD Induk Final](../ERD_INDUK_FINAL.md), [Database Physical Specification](../DATABASE_PHYSICAL_SPECIFICATION.md) | **LULUS PEMBAHASAN** |
| DOC-006 | [Data Dictionary Final](../DATA_DICTIONARY_FINAL.md), [Data Dictionary Group A](../DATA_DICTIONARY_GROUP_A.md) | **LULUS PEMBAHASAN** |
| DOC-007 | [System Architecture](../SYSTEM_ARCHITECTURE.md) dan [Project Baseline](../PROJECT_BASELINE.md) | **LULUS PEMBAHASAN** |
| DOC-009 | [Business Rules](../BUSINESS_RULES.md) | **LULUS PEMBAHASAN** |

## Dokumen yang pembahasannya belum lengkap atau belum terkonsolidasi

| ID | Dokumen pemulihan | Status |
|---|---|---|
| DOC-003 | [MVP Scope & Acceptance Criteria](DOC-003_MVP_SCOPE_DAN_ACCEPTANCE_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-004 | [Functional Specification A–H](DOC-004_FUNCTIONAL_SPEC_A_H_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-008 | [API & Synchronization Contract](DOC-008_API_SYNC_CONTRACT_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-010 | [Security, Privacy & Backup](DOC-010_SECURITY_PRIVACY_BACKUP_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-011 | [UI/UX Navigation & Interaction](DOC-011_UI_UX_SPEC_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-012 | [Test Strategy & Acceptance Matrix](DOC-012_TEST_STRATEGY_ACCEPTANCE_GAPS.md) | **KURANG PEMBAHASAN** |
| DOC-013 | [Decision Register](DOC-013_DECISION_REGISTER_GAPS.md) | **TERSEBAR / BELUM DIREGISTER** |
| DOC-014 | [Change Log](DOC-014_CHANGE_LOG_GAPS.md) | **TERSEBAR / BELUM DIREGISTER** |
| DOC-015 | [Open Issues & Risk Register](DOC-015_OPEN_ISSUES_RISK_REGISTER_GAPS.md) | **TERSEBAR / BELUM DIREGISTER** |

## Pemulihan DDL

- [Pemulihan DDL dari transkrip](PEMULIHAN_DDL_DARI_TRANSKRIP.md): peta lokasi contoh SQL, kelompok tabel yang ditemukan, dan daftar validasi.\n- [Audit pemulihan DDL dan rekonsiliasi Room](AUDIT_PEMULIHAN_DDL_DAN_KONFLIK.md): konflik antarversi rancangan, perbandingan kandidat Domain A dengan Room v2, dan prioritas koreksi.\n- [Kandidat DDL Domain A dari percakapan (32)](sql/domain-a-chat32-candidate-historical.sql): blok SQL historis lengkap; DRAFT, bukan untuk dieksekusi langsung.
- [Audit pemulihan Domain B dan konflik skema](AUDIT_DOMAIN_B_DAN_DDL.md): 15 tabel, bukti SQL, perbedaan antarversi, aturan bisnis, dan keputusan yang masih terbuka.
- [Blueprint SQL historis Domain B dari percakapan (26)](sql/domain-b-chat26-blueprint-historical.sql): empat blok CREATE TABLE yang ditemukan; parsial dan bukan migration final.
- [Status seluruh dokumen dan pembahasan](STATUS_DOKUMEN_DAN_PEMBAHASAN.md): matriks lengkap DOC-001 sampai DOC-015.

## Makna status

- **LULUS PEMBAHASAN** tidak berarti dokumen/DDL sudah lulus audit teknis atau siap produksi.
- **KURANG PEMBAHASAN** berarti topik sudah pernah dibicarakan, tetapi masih ada bagian penting yang belum ditetapkan.
- **TERSEBAR / BELUM DIREGISTER** berarti isi keputusan ada dalam percakapan atau commit, tetapi belum dirapikan ke satu register.

## Batas arsip

Ini adalah backup hasil pemisahan dan rekonstruksi dokumen perancangan. File ekspor ZIP asli tetap menjadi sumber transkrip mentah; folder ini tidak mengklaim sebagai salinan byte-for-byte dari ZIP. Potongan DDL yang dicatat di sini adalah bahan pemulihan, bukan skrip migrasi final.
