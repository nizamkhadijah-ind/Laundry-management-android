20.11.9.20 — Spesifikasi Fisik Domain C: Produksi, QC, Serah Terima, Insiden, Penyimpanan, dan Rework

## Ruang lingkup dan prinsip

15 tabel. Domain C mengatur perjalanan pekerjaan setelah pesanan dibuat sampai seluruh barang diserahkan kepada pelanggan. Status pesanan, status produksi, status pembayaran, dan status serah terima adalah konsep berbeda dan tidak boleh disatukan.

Keputusan sumber:
- Pemilik memilih workflow Simple, Medium, atau Detailed.
- Tahap dapat diaktifkan/dinonaktifkan.
- Perubahan workflow hanya berlaku untuk pesanan baru; pesanan lama menyimpan snapshot.
- Setiap tahap memiliki waktu mulai/selesai dan pelaksana.
- QC dilakukan per item; QC gagal dapat memicu pengerjaan ulang.
- Serah terima dapat sebagian jika diizinkan. Serah terima sebagian tidak berarti pesanan selesai.
- Poin pelanggan hanya layak setelah seluruh item diserahkan.
- Lokasi penyimpanan opsional.
- Rework tidak membuat pesanan baru dan tidak memotong kredit transaksi lagi.
- Domain C tidak mengubah saldo pembayaran atau poin secara langsung.

## Inventaris tabel dan kolom

| ID | Tabel | Kolom sumber |
|---|---|---|
| C-01 | production_workflows | id, business_id, workflow_name, workflow_code, workflow_version, is_default, is_active, created_at, updated_at |
| C-02 | production_stages | id, business_id, workflow_id, stage_code, stage_name, stage_order, is_required, is_enabled, can_be_repeated, estimated_duration_minutes, created_at, updated_at |
| C-03 | order_item_production_stages | id, business_id, order_id, order_item_id, workflow_id, workflow_version, stage_code_snapshot, stage_name_snapshot, stage_order_snapshot, stage_status, started_at, completed_at, assigned_user_id, created_at, updated_at |
| C-04 | production_stage_events | id, business_id, order_id, order_item_id, production_stage_id, event_type, previous_status, new_status, actor_user_id, event_note, occurred_at, operation_id |
| C-05 | tasks | id, business_id, order_id, order_item_id, production_stage_id, task_title, task_description, task_type, task_priority, task_status, due_at, completed_at, created_by, created_at, updated_at |
| C-06 | task_assignees | id, business_id, task_id, user_id, assignment_status, assigned_by, assigned_at, completed_at |
| C-07 | quality_checks | id, business_id, order_id, order_item_id, production_stage_id, check_number, check_result, checked_by, checked_at, check_notes, rework_required, created_at |
| C-08 | quality_check_findings | id, business_id, quality_check_id, finding_code, finding_description, severity, resolution_type, resolved_at, resolved_by, created_at |
| C-09 | order_handovers | id, business_id, order_id, handover_number, handover_status, recipient_name, recipient_relation, handed_over_by, handed_over_at, handover_notes, created_at |
| C-10 | order_handover_items | id, business_id, handover_id, order_id, order_item_id, handed_over_quantity, created_at |
| C-11 | incidents | id, business_id, order_id, order_item_id, incident_number, incident_type, incident_title, incident_description, incident_severity, incident_status, reported_by, assigned_to, reported_at, resolved_at |
| C-12 | incident_events | id, business_id, incident_id, event_type, previous_status, new_status, event_description, actor_user_id, occurred_at, operation_id |
| C-13 | storage_locations | id, business_id, location_code, location_name, location_description, is_active, created_at, updated_at |
| C-14 | order_item_storage | id, business_id, order_id, order_item_id, storage_location_id, stored_quantity, storage_status, stored_at, removed_at, recorded_by, storage_notes |
| C-15 | rework_jobs | id, business_id, order_id, order_item_id, quality_check_id, incident_id, rework_type, rework_reason, rework_status, assigned_user_id, started_at, completed_at, resolution_notes, created_at |

Semua ID bertipe TEXT UUID; business_id menjadi batas tenant. Timestamp pada rancangan fisik menggunakan INTEGER/epoch milliseconds sesuai standar lokal yang telah digunakan.

## Relasi

- production_stages → production_workflows.
- order_item_production_stages → orders dan order_items.
- production_stage_events → order_item_production_stages.
- tasks → orders, order_items, dan tahap produksi.
- task_assignees → tasks dan users.
- quality_checks → orders dan order_items; quality_check_findings → quality_checks.
- order_handovers → orders; order_handover_items → order_handovers, orders, order_items.
- incidents → orders/order_items; incident_events → incidents.
- order_item_storage → orders, order_items, storage_locations.
- rework_jobs → orders, order_items, quality_checks, incidents.

## Constraint dan aturan fisik

- production_workflows: UNIQUE (business_id, workflow_code, workflow_version); maksimal satu workflow default aktif per usaha; workflow yang telah dipakai tidak dihapus.
- production_stages: UNIQUE (business_id, workflow_id, stage_code) dan (business_id, workflow_id, stage_order); stage_order positif.
- Tahap pesanan adalah snapshot. Perubahan status membuat event; tahapan opsional yang dilewati tetap dicatat SKIPPED. Event append-only dan operasi berulang harus idempotent.
- task_assignees: UNIQUE (business_id, task_id, user_id); pegawai harus dari usaha yang sama. Task bukan pengganti status produksi.
- quality_checks: UNIQUE (business_id, order_item_id, check_number); hasil hanya PASS/FAIL. QC berulang tidak menghapus histori. QC gagal wajib memiliki temuan dan dapat memicu task/rework.
- order_handovers: UNIQUE (business_id, order_id, handover_number); serah terima tidak dihapus, koreksi melalui pembatalan beralasan dan audit.
- order_handover_items: handed_over_quantity > 0; item harus berasal dari pesanan yang sama. Total kuantitas serah terima aktif tidak boleh melebihi kuantitas pesanan. Validasi harus atomik.
- incidents: jenis awal CLOTHING_DAMAGED, STAIN_REMAINED, COLOR_BLEEDING, ITEM_LOST, ITEM_MISMATCH, QUANTITY_MISMATCH, CUSTOMER_COMPLAINT, PROCESSING_ERROR, OTHER. Insiden tidak otomatis membatalkan pesanan atau membuat refund.
- incident_events append-only.
- storage_locations: UNIQUE (business_id, location_code). Penyimpanan opsional; jika satu item berada di beberapa lokasi, buat beberapa record. Perpindahan harus menyisakan histori.
- rework_jobs tetap terhubung ke pesanan/item asli; tidak membuat order baru, tidak memotong kredit lagi, dan tidak otomatis menambah tagihan.
- Foto/bukti tidak disimpan sebagai BLOB pada tabel Domain C; gunakan metadata/referensi lampiran Domain G.

## Aturan lintas-domain

| Aturan | Ketentuan |
|---|---|
| B–C | Item produksi harus berasal dari pesanan yang sama; validasi komposit. |
| B–C | Snapshot tahapan tidak mengikuti perubahan master workflow. |
| B–C | QC harus mengacu pada item yang diperiksa. |
| B–C | Kuantitas serah terima tidak boleh melebihi kuantitas pesanan. |
| C | Pembatalan serah terima mengoreksi kuantitas efektif tanpa menghapus histori. |
| C–D | Pembayaran tidak menentukan produksi selesai. |
| C–E | Serah terima penuh memicu kelayakan poin satu kali; bukan setiap kali handover dibuat. |
| C–D | Insiden tidak otomatis menghasilkan refund; keputusan keuangan terpisah. |
| C–E | Rework tidak mengonsumsi kredit transaksi baru. |
| C–G | Foto insiden dan bukti disimpan melalui sistem lampiran. |

## Indeks minimum yang tercatat

production_workflows UNIQUE (business_id, workflow_code, workflow_version); production_stages UNIQUE (business_id, workflow_id, stage_code); order_item_production_stages INDEX (business_id, order_item_id, stage_order_snapshot); production_stage_events INDEX (business_id, order_item_id, occurred_at); tasks INDEX (business_id, task_status, due_at); task_assignees UNIQUE (business_id, task_id, user_id); quality_checks UNIQUE (business_id, order_item_id, check_number); quality_check_findings INDEX (business_id, quality_check_id); order_handovers UNIQUE (business_id, order_id, handover_number); order_handover_items INDEX (business_id, order_item_id); incidents UNIQUE (business_id, incident_number); incident_events INDEX (business_id, incident_id, occurred_at); storage_locations UNIQUE (business_id, location_code); order_item_storage INDEX (business_id, order_item_id, storage_status); rework_jobs INDEX (business_id, order_item_id, rework_status).

## Kriteria penerimaan dari sumber

- Workflow Simple/Medium/Detailed dapat dipilih; workflow baru tidak mengubah pesanan lama.
- Histori tahap tersimpan; tugas dapat diberikan kepada pegawai.
- QC per item, QC gagal dapat memicu rework, QC ulang tidak menghapus hasil lama.
- Serah terima sebagian dapat dilakukan sesuai konfigurasi dan tidak melebihi jumlah pesanan.
- Pesanan belum selesai selama masih ada barang belum diserahkan.
- Poin tidak diberikan pada serah terima sebagian dan hanya dipicu sekali setelah serah terima penuh.
- Insiden tidak otomatis mengubah pembayaran/status pesanan.
- Lokasi penyimpanan dapat dicatat dengan histori.
- Rework tidak membuat order atau pemotongan kredit baru.

## Status arsip

Dipulihkan dari spesifikasi fisik 20.11.9.20 dalam transkrip. Ini arsip spesifikasi sumber yang diringkas secara struktural, bukan DDL final, migration, atau klaim implementasi. Validasi kuantitas serah terima, pembatalan, dan event poin masih merupakan audit lintas-domain.