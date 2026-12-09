20.11.9.24 — Spesifikasi Fisik Domain G: Pengaturan Usaha, Dokumen, Pengingat, Notifikasi, Lampiran, Backup, Restore, dan Ekspor

## Ruang lingkup dan prinsip

25 tabel. Domain G adalah lapisan pendukung konfigurasi, dokumen, komunikasi, file, backup, restore, dan ekspor. Pengaturan boleh berubah, tetapi data historis tidak boleh berubah karenanya. Nota transaksi lama harus mempertahankan snapshot format dan isi saat diterbitkan.

## Inventaris tabel (25)

| ID | Tabel | Kolom utama |
|---|---|---|
| G-01 | business_settings | id, business_id, setting_key, setting_value, value_type, setting_group, is_sensitive, version_number, updated_by, updated_at |
| G-02 | business_setting_versions | id, business_id, setting_key, previous_value, new_value, previous_version, new_version, change_reason, changed_by, changed_at |
| G-03 | document_number_sequences | id, business_id, document_type, prefix, suffix, date_format, sequence_format, current_period_key, last_sequence_number, reset_policy, minimum_digits, is_active, updated_at |
| G-04 | receipt_templates | id, business_id, template_code, template_name, template_type, is_default, is_active, created_at, updated_at |
| G-05 | receipt_template_versions | id, business_id, template_id, version_number, template_definition, visible_fields, style_configuration, effective_from, effective_until, created_by, created_at |
| G-06 | receipt_documents | id, business_id, document_number, document_type, source_type, source_id, template_id, template_version_id, document_snapshot, attachment_id, generated_at, generated_by, document_status |
| G-07 | reminder_rules | id, business_id, rule_code, rule_name, reminder_type, trigger_configuration, repeat_interval_minutes, maximum_attempts, quiet_hours_start, quiet_hours_end, is_enabled, created_at, updated_at |
| G-08 | reminder_instances | id, business_id, reminder_rule_id, source_type, source_id, recipient_user_id, scheduled_at, reminder_status, completed_at, created_at |
| G-09 | reminder_delivery_attempts | id, business_id, reminder_instance_id, delivery_channel, attempt_status, attempted_at, error_code, error_message, created_at |
| G-10 | notifications | id, business_id, recipient_user_id, notification_type, title, message, source_type, source_id, priority, is_read, read_at, created_at |
| G-11 | notification_delivery_logs | id, business_id, notification_id, delivery_channel, delivery_status, attempt_number, attempted_at, failure_reason, created_at |
| G-12 | message_templates | id, business_id, template_code, template_name, message_category, message_body, available_variables, is_default, is_active, created_at, updated_at |
| G-13 | communication_logs | id, business_id, customer_id, communication_type, channel, message_template_id, message_snapshot, communication_status, related_source_type, related_source_id, performed_by, created_at |
| G-14 | attachments | id, business_id, file_name, mime_type, file_extension, storage_type, storage_reference, file_size_bytes, sha256_checksum, encryption_status, attachment_category, attachment_status, created_by, created_at, deleted_at |
| G-15 | order_attachments | id, business_id, order_id, attachment_id, attachment_purpose, description, created_at |
| G-16 | incident_attachments | id, business_id, incident_id, attachment_id, attachment_purpose, description, created_at |
| G-17 | payment_attachments | id, business_id, payment_id, attachment_id, attachment_purpose, description, created_at |
| G-18 | asset_attachments | id, business_id, asset_id, attachment_id, attachment_purpose, created_at |
| G-19 | maintenance_attachments | id, business_id, maintenance_record_id, attachment_id, attachment_purpose, created_at |
| G-20 | attachment_revisions | id, business_id, attachment_id, previous_storage_reference, new_storage_reference, previous_checksum, new_checksum, revision_reason, revised_by, created_at |
| G-21 | backup_jobs | id, business_id, backup_number, backup_type, backup_scope, backup_status, destination_type, destination_reference, started_at, completed_at, total_size_bytes, manifest_version, backup_checksum, failure_code, failure_message, created_at |
| G-22 | backup_files | id, business_id, backup_job_id, file_category, original_reference, backup_file_reference, file_name, file_size_bytes, sha256_checksum, encryption_status, created_at |
| G-23 | restore_jobs | id, business_id, source_backup_job_id, source_manifest_reference, source_type, restore_status, preflight_result, target_business_id, started_at, completed_at, failure_code, failure_message, performed_by, created_at |
| G-24 | export_jobs | id, business_id, export_number, export_type, export_scope, filter_snapshot, export_status, requested_by, started_at, completed_at, failure_code, failure_message, created_at |
| G-25 | data_export_files | id, business_id, export_job_id, file_name, mime_type, storage_reference, file_size_bytes, sha256_checksum, created_at, expires_at |

## Relasi utama

- business_setting_versions → business_settings.
- receipt_template_versions → receipt_templates; receipt_documents → template, versi template, dan sumber transaksi.
- reminder_instances → reminder_rules; reminder_delivery_attempts → reminder_instances.
- notification_delivery_logs → notifications.
- communication_logs → customers dan message_templates.
- order_attachments → orders/attachments; incident_attachments → incidents/attachments; payment_attachments → payments/attachments; asset_attachments → assets/attachments; maintenance_attachments → maintenance records/attachments.
- attachment_revisions → attachments.
- backup_files → backup_jobs; restore_jobs → sumber backup; data_export_files → export_jobs.
- Relasi sumber polimorfik harus divalidasi oleh aplikasi/layanan; jangan menganggap source_type + source_id sebagai FK database yang aman tanpa mekanisme tambahan.

## Aturan konfigurasi dan dokumen

1. Perubahan setting menyimpan versi lama/baru, alasan, aktor, dan waktu.
2. Nomor dokumen dibuat secara atomik agar dua order bersamaan tidak mendapat nomor sama; perubahan format tidak mengubah nomor lama.
3. Template nota mempunyai versi. Nota yang telah diterbitkan menyimpan document_snapshot, template_version_id, dan referensi file bila ada.
4. Digital receipt, PDF, cetak, serta Bluetooth printer kompatibel menggunakan snapshot nota yang sama.
5. Template pesan yang berubah tidak mengubah pesan historis.
6. Communication status harus membedakan disiapkan, dibuka, dan benar-benar dikonfirmasi terkirim. Membuka WhatsApp bukan bukti pesan terkirim.

## Aturan reminder dan notifikasi

- Reminder memiliki rule, instance, dan delivery attempts yang terpisah.
- Reminder dihentikan atau diselesaikan ketika kondisi pemicu tidak lagi berlaku (misalnya order sudah diserahkan).
- Percobaan ulang dibatasi maximum_attempts, interval, dan quiet hours.
- Kegagalan delivery dicatat; jangan menandai sukses tanpa konfirmasi provider.
- Notifikasi dalam aplikasi dan log delivery eksternal tidak boleh disatukan.

## Aturan lampiran dan file

- File disimpan di luar database; tabel attachments menyimpan metadata, lokasi, ukuran, checksum, status enkripsi, dan status file.
- SHA-256 dipakai untuk pemeriksaan integritas.
- Penggantian file menghasilkan attachment_revisions, bukan menimpa histori tanpa jejak.
- Akses file mengikuti business_id, permission, dan kebijakan privasi.
- Backup harus menyertakan file lampiran atau referensi yang dapat dipulihkan; backup metadata tanpa file tidak lengkap.

## Aturan backup dan restore

1. Backup mencakup database dan seluruh file/lampiran yang termasuk scope; manifest mencatat versi skema, daftar file, ukuran, checksum, dan status enkripsi.
2. Backup dienkripsi; kredensial/kunci tidak ditulis ke log atau disimpan bersama backup dalam bentuk terbuka.
3. Backup yang gagal atau checksum tidak valid tidak boleh menggantikan backup valid terakhir.
4. Restore menjalankan preflight: validasi manifest, checksum, versi, identitas bisnis, ruang penyimpanan, dan kunci.
5. Restore ke perangkat baru harus memverifikasi identitas dan otorisasi pemilik.
6. Restore tidak boleh menggandakan order, payment, ledger, atau operasi sinkronisasi.
7. Restore gagal tidak boleh merusak database aktif; gunakan staging/atomic swap dan rollback aman.
8. Riwayat backup/restore disimpan untuk audit.

## Constraint minimum

- business_settings UNIQUE (business_id, setting_key); business_setting_versions UNIQUE setting + version.
- document_number_sequences UNIQUE (business_id, document_type).
- receipt_templates UNIQUE template_code; receipt_template_versions UNIQUE template + version.
- receipt_documents UNIQUE (business_id, document_number).
- reminder_rules UNIQUE rule_code per usaha; reminder_instances mencegah instance duplikat; attempts bernomor positif.
- notifications diindeks recipient + read status; notification_delivery_logs UNIQUE notification + channel + attempt.
- message_templates UNIQUE template_code; communication_logs diindeks customer + waktu.
- attachments memvalidasi ID/checksum; relasi attachment menghindari duplikasi pasangan sumber/attachment/purpose.
- attachment_revisions menjaga urutan revisi.
- backup_jobs UNIQUE backup_number; backup_files UNIQUE backup + file reference.
- restore_jobs memiliki transisi status tervalidasi.
- export_jobs UNIQUE export_number; data_export_files UNIQUE export + file reference.

## Kriteria penerimaan

- Perubahan setting mencatat versi.
- Nomor dokumen tidak ganda dan nomor lama tidak berubah.
- Perubahan template nota tidak mengubah nota lama; digital/PDF/print menggunakan snapshot.
- Reminder dapat diaktifkan/dinonaktifkan dan berhenti saat kondisi selesai; retry tidak tak terbatas.
- WhatsApp tidak dianggap terkirim hanya karena dibuka.
- File dan checksum divalidasi; file hilang/rusak ditangani.
- Backup manual/otomatis diuji saat storage hampir penuh; backup gagal tidak menimpa backup valid.
- Restore backup rusak atau password salah ditolak.
- Restore perangkat baru menyertakan lampiran, tidak menggandakan transaksi, dan kegagalan tidak merusak data aktif.
- Ekspor menghormati permission.
- Uji fisik pada Android RAM 4 GB dengan data dan lampiran besar; pantau memori, hang, dan akses file setelah restore.

## Status arsip

Spesifikasi fisik Domain G dipulihkan dari transkrip. Ini bukan DDL final atau migration. Snapshot nota, backup file lengkap, pemulihan perangkat baru, enkripsi, dan relasi polimorfik tetap memerlukan validasi teknis sebelum implementasi.