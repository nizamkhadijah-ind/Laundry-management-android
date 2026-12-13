# DOC-034 — Spesifikasi Fisik Database Domain H

**Tanggal:** 10 Desember 2026  
**Status:** SPECIFICATION-RESOLVED FOR REVIEW untuk ownership dan boundary; H-L07/H-L08 definisi kandidat disepakati; DDL/runtime TECH-VERIFY OPEN. Server engine/backend/API final DEFERRED.  
**Cakupan aktif:** 8 tabel LOCAL Android + 30 tabel SERVER pusat = 38 identitas fisik. E27/E28 telah dipindahkan ke Domain E; H34/H38 lama tidak boleh dipakai sebagai identitas E atau H baru.

## 1. Prinsip boundary

- Database lokal menyimpan antrean, cache, cursor, konflik, dan state offline. Server menjadi sumber kebenaran registrasi, subscription, entitlement, lisensi, approval, sync ACK, dan pengumuman authoritative.
- Tidak ada FK lintas database. Hubungan lokal-server menggunakan stable IDs, API contract, signed response, dan tenant authorization.
- Identitas lokal A1 businesses.id berbeda dari H7 central_businesses.id; mapping lokal memakai central_business_id, bukan FK lintas DB.
- Cache lokal tidak boleh memberikan hak fitur jika signature/expiry/version belum diverifikasi.
- Outbox write dan perubahan domain lokal harus atomik. Retry memakai operation/idempotency identity stabil; payload sama dedupe, payload berbeda dengan key sama ditolak.
- Cursor hanya maju setelah semua data pada batch berhasil diproses/commit.
- Konflik ekonomi, kredit, poin, lisensi, approval, dan histori tidak menggunakan last-write-wins.
- Keputusan server ditandatangani dan dapat diverifikasi. Request lokal bukan approval final.
- DEC-058 PostgreSQL pusat masih kandidat; API endpoint/payload/version/auth belum dibekukan. Karena itu kontrak server di dokumen ini engine-independent dan belum menjadi DDL PostgreSQL.

## 2. Inventaris aktif

### 2.1 LOCAL Android (8 tabel)

| ID | Tabel | Fungsi |
|---|---|---|
| H-L01 | business_registration_requests | Outbox registrasi usaha offline |
| H-L02 | license_cache | Cache lisensi signed dari server |
| H-L03 | central_approval_request_queue | Antrean permintaan approval pusat |
| H-L04 | sync_operations | Transactional outbox |
| H-L05 | sync_cursors | Cursor per stream |
| H-L06 | sync_conflicts | Konflik lokal/server |
| H-L07 | central_announcement_cache | Cache pengumuman versi |
| H-L08 | announcement_acknowledgement_queue | Antrean ACK baca |

### 2.2 SERVER pusat (30 tabel)

| ID | Tabel |
|---|---|
| H7 | central_businesses |
| H8 | business_registrations |
| H9 | business_registration_services |
| H10 | subscription_packages |
| H11 | package_features |
| H12 | package_feature_assignments |
| H13 | business_subscriptions |
| H14 | subscription_history |
| H15 | package_addons |
| H16 | business_addon_subscriptions |
| H17 | business_feature_entitlements |
| H18 | manual_feature_grants |
| H19 | trial_policies |
| H20 | business_trials |
| H21 | subscription_invoices |
| H22 | subscription_invoice_items |
| H23 | subscription_payments |
| H24 | business_licenses |
| H25 | central_devices |
| H26 | device_license_bindings |
| H27 | license_claims |
| H28 | central_admin_users |
| H29 | central_admin_sessions |
| H30 | central_admin_audit_logs |
| H31 | central_approval_requests |
| H32 | central_approval_decisions |
| H33 | sync_events |
| H34 | central_announcements |
| H35 | announcement_targets |
| H36 | announcement_acknowledgements |

Catatan ownership: E27 partner_program_rules dan E28 central_partner_rewards adalah SERVER Domain E, bukan bagian H. H-L07/H-L08 adalah tambahan lokal yang membuat jumlah aktif H = 8 LOCAL + 30 SERVER.

## 3. Konvensi lokal H-L01–H-L08

Semua tabel lokal mempunyai PK id TEXT UUID, business_id TEXT NOT NULL FK ke A1 businesses ON DELETE RESTRICT, UNIQUE(business_id,id), timestamps Unix milliseconds, CHECK enum/boolean, dan index FK. Foreign key lokal aktif di setiap koneksi SQLite. Jangan membuat FK ke central_businesses, central_devices, server admin, server announcements, atau server approval.

### H-L01 business_registration_requests
Kolom: id, business_id, request_idempotency_key, business_name_snapshot, owner_name_snapshot, phone_snapshot, address_snapshot?, service_types_snapshot JSON, request_status, central_business_id?, submitted_at?, resolved_at?, error_code?, created_at. UNIQUE(business_id,id), UNIQUE(business_id,request_idempotency_key). FK business A1. CHECK request_status QUEUED/SUBMITTED/APPROVED/REJECTED/FAILED. central_business_id opaque server ID, bukan FK. Approval tidak otomatis mengaktifkan lisensi; H-L02 harus diverifikasi. Rejected tidak menghapus data lokal.

### H-L02 license_cache
Kolom tetap: id, business_id, central_license_id, license_status, package_code?, feature_entitlements_snapshot JSON schema v1, license_version, issued_at, valid_until?, last_validated_at, signature_payload, signature_algorithm, signing_key_id, created_at, updated_at. Tidak menambah kolom pada slice M3. UNIQUE(business_id,id), UNIQUE(business_id,central_license_id); FK business A1; central_license_id opaque server ID, bukan FK. CHECK license_status ACTIVE/EXPIRED/SUSPENDED/REVOKED; license_version>0; last_validated_at NOT NULL. signature_algorithm wajib ECDSA_P256_SHA256. signature_payload menyimpan Base64 DER signature, bukan JSON claims. signing_key_id wajib menunjuk pinned public key yang dikenal aplikasi; key tidak diambil secara dinamis dari payload tak tepercaya.

**Signed claims dan canonicalization (DEC-140):** Android dan server membangun objek claims versioned yang sama dari nilai row/cache dan entitlement snapshot, lalu mengubahnya menjadi byte canonical menggunakan RFC 8785 JSON Canonicalization Scheme (JCS). JSON input diparse strict; malformed JSON, duplicate object keys, tipe salah, field wajib hilang, atau nilai tidak dikenal ditolak. Claims schema v1 mengikat sekurang-kurangnya schema_version, business_id, central_license_id, license_status, package_code (null bila tidak ada), license_version, issued_at, valid_until (null bila tidak ada), last_validated_at, dan feature_entitlements_snapshot. Timestamp dan tipe nilai harus canonical serta identik di kedua platform. signature_payload adalah ECDSA P-256/SHA-256 atas byte JCS claims; signature tidak dimasukkan kembali ke claims. Nilai last_validated_at dalam row harus sama persis dengan claim yang diverifikasi.

Snapshot schema v1 wajib memuat order_create.enabled (boolean) dan order_create.mode yang hanya UNLIMITED atau PARTNER_CREDIT. Field hilang, null yang tidak diizinkan, tipe salah, unknown mode, atau enabled selain true menolak order. Versi lebih rendah dari versi tersimpan ditolak. Versi sama hanya boleh memperbarui last_validated_at jika identity dan seluruh isi entitlement tidak berubah; perubahan identity/entitlement wajib memakai license_version baru. Perubahan timestamp validasi pada versi sama harus ditandatangani ulang dengan claim yang diperbarui. Status harus ACTIVE. Order hanya boleh dibuat bila signature, business identity, license identity, version, claims, dan entitlement valid serta offline validity belum melewati minimum valid_until (bila ada) dan last_validated_at + 30 hari. Cache tidak menjadi authority; H24/H17 tetap server authoritative. Key rotation melalui app release dengan overlap key; dynamic keyset/server deployment di luar scope M3 (DEC-132/140).

**Batas waktu offline:** jam perangkat bukan trusted time. Clock rollback/tampering merupakan residual risk lokal; implementasi wajib mendokumentasikan batas ini dan menolak anomali waktu yang dapat dideteksi secara aman, tetapi tidak boleh mengklaim perlindungan anti-tamper sempurna atau memperkenalkan mekanisme anti-tamper semu.

### H-L03 central_approval_request_queue
Kolom: id, business_id, request_idempotency_key, request_type, target_entity_id, request_payload JSON, reason, requested_by_user_id, request_status, central_request_id?, decision_snapshot?, created_at, submitted_at?, resolved_at?. UNIQUE(business_id,id), UNIQUE(business_id,request_idempotency_key). FK A1/A2 tenant-aware. CHECK status QUEUED/SUBMITTED/APPROVED/REJECTED/FAILED. Target entity ID opaque, bukan polymorphic FK. Request tidak mengubah saldo; hanya signed server decision yang dapat diterapkan. Applying same decision idempotently.

### H-L04 sync_operations
Kolom: id, business_id, operation_type, entity_type, entity_id, idempotency_key, payload JSON, payload_hash, operation_status, retry_count, last_error_code?, created_at, last_attempt_at?, synced_at?. UNIQUE(business_id,id), UNIQUE(business_id,idempotency_key). FK A1. CHECK status PENDING/PROCESSING/SYNCED/FAILED/CONFLICT; retry_count>=0; payload_hash SHA-256 canonical payload. Same key+same hash returns previous result; same key+different hash becomes conflict/reject. Insert outbox row in same local transaction as domain mutation. Retry exponential backoff+jitter; secrets/tokens must not be embedded in payload. Operation identity H-L04.id is sent as server H33.operation_id.

### H-L05 sync_cursors
Kolom: id, business_id, sync_stream, last_server_cursor?, last_successful_sync_at?, updated_at. UNIQUE(business_id,id), UNIQUE(business_id,sync_stream). FK A1. Cursor advances only in same transaction that commits all records for that page/stream. Failed page does not move cursor backwards or forwards.

### H-L06 sync_conflicts
Kolom: id, business_id, operation_id, entity_type, entity_id, local_payload JSON, server_payload JSON, conflict_type, resolution_status, resolution_payload?, resolved_by?, resolved_at?, created_at. UNIQUE(business_id,id). FK (business_id,operation_id)→H-L04(business_id,id) and A1. CHECK conflict_type VERSION/DUPLICATE/INVALID_STATE/OTHER; resolution OPEN/RESOLVED/REJECTED. Candidate partial unique one unresolved conflict per business/operation/entity; validate before DDL. Payload snapshot immutable; resolution adds outcome, not overwrite source history. No LWW for finance/credit/points/license.

### H-L07 central_announcement_cache
Kolom: id TEXT PK UUID, announcement_id, announcement_version, content_snapshot_json, category, is_mandatory, valid_from, expires_at?, target_snapshot_json, content_signature, server_updated_at, cached_at, withdrawn_at?. UNIQUE(announcement_id,announcement_version). CHECK is_mandatory 0/1; category controlled enum; expires_at>valid_from. Server is authoritative. Withdraw uses withdrawn_at, not delete while ACK/audit needs evidence. Signature verification mandatory before display as trusted content. Signature algorithm/key lifecycle not yet frozen.

### H-L08 announcement_acknowledgement_queue
Kolom: id TEXT PK UUID, announcement_id, announcement_version, user_id, idempotency_key, sync_operation_id?, read_at, sent_at?, acknowledged_at?, ack_status, created_at. UNIQUE(announcement_id,announcement_version,user_id); UNIQUE(idempotency_key). FK user_id→A2 users; FK nullable sync_operation_id→H-L04. CHECK status PENDING/SENT/ACKNOWLEDGED/FAILED. ACKNOWLEDGED requires acknowledged_at; sent_at alone is not confirmation. Retry/backoff belongs to H-L04, not a second retry engine. User ID is local user identity; mapping to server actor is authenticated API responsibility.

## 4. Kontrak server H7–H36 (engine-independent)

Semua tabel server menggunakan PK stable ID, FK server-side only, timestamps UTC Unix milliseconds atau tipe temporal native yang diputuskan pada platform server. Semua tenant-owned rows harus diotorisasi berdasarkan central_business_id; service/API authorization atau RLS wajib, tetapi pilihan mekanisme belum ditetapkan. FK child columns need matching unique parent keys and indexes. Sensitive admin secrets only hashed.

### H7 central_businesses
Kolom: id, business_code, business_name, owner_name, owner_phone, address?, status, verified_at?, created_at, updated_at. UNIQUE business_code. CHECK status ACTIVE/SUSPENDED/CLOSED. Server authority for official business identity.

### H8 business_registrations
Kolom: id, central_business_id, registration_number, request_idempotency_key, registration_status, submitted_at, reviewed_by_admin_id?, reviewed_at?, rejection_reason?, created_at. UNIQUE registration_number and request_idempotency_key; FK H7 and H28 admin. CHECK PENDING/APPROVED/REJECTED. One registration request ID dedupes retries.

### H9 business_registration_services
Kolom: id, registration_id, service_type_code, service_name_snapshot, created_at. FK H8; UNIQUE(registration_id,service_type_code). Snapshot preserves submitted service labels.

### H10 subscription_packages
Kolom: id, package_code, package_name, description?, price_amount, billing_period, status, created_at, updated_at. UNIQUE package_code. CHECK price>=0; billing_period MONTHLY/YEARLY/OTHER; status ACTIVE/INACTIVE.

### H11 package_features
Kolom: id, feature_code, feature_name, description?, feature_type, status. UNIQUE feature_code. CHECK feature_type BOOLEAN/LIMIT/QUOTA; status ACTIVE/INACTIVE.

### H12 package_feature_assignments
Kolom: id, package_id, feature_id, feature_value, created_at. UNIQUE(package_id,feature_id); FK H10/H11. Feature value validated against H11.feature_type.

### H13 business_subscriptions
Kolom: id, central_business_id, package_id, subscription_status, starts_at, expires_at?, created_at. FK H7/H10. CHECK ACTIVE/EXPIRED/CANCELLED; one effective active subscription per business at a time (temporal overlap prevention must be transactional/exclusion constraint or equivalent). Snapshot package pricing/features in invoice/history where needed.

### H14 subscription_history
Kolom: id, subscription_id, previous_package_id?, new_package_id?, change_type, reason?, changed_by_admin_id?, created_at. FK H13, H10, H28. CHECK CREATED/UPGRADED/DOWNGRADED/RENEWED/CANCELLED. Append-only.

### H15 package_addons
Kolom: id, addon_code, addon_name, description?, price_amount, status, created_at. UNIQUE addon_code. CHECK price>=0; status ACTIVE/INACTIVE.

### H16 business_addon_subscriptions
Kolom: id, central_business_id, addon_id, status, starts_at, expires_at?, created_at. FK H7/H15. CHECK ACTIVE/EXPIRED/CANCELLED; prevent invalid overlapping active periods.

### H17 business_feature_entitlements
Kolom: id, central_business_id, feature_id, feature_value, source_subscription_id?, source_addon_subscription_id?, source_trial_id?, source_manual_grant_id?, effective_from, effective_until?, created_at. FK H7/H11 and nullable sources H13/H16/H20/H18. CHECK exactly one source FK populated; effective_until>effective_from. Entitlement changes are versioned/effective-dated.

### H18 manual_feature_grants
Kolom: id, central_business_id, feature_id, feature_value, reason, granted_by_admin_id, starts_at, expires_at?, created_at. FK H7/H11/H28. Reason nonempty; expiry after start. Grant/revoke audited.

### H19 trial_policies
Kolom: id, policy_name, duration_days, feature_snapshot JSON, device_limit?, employee_limit?, extension_allowed, status, created_at. CHECK duration>0; limits positive if present; extension_allowed 0/1; status ACTIVE/INACTIVE. Policy versions should not rewrite existing trial snapshots.

### H20 business_trials
Kolom: id, central_business_id, trial_policy_id, trial_status, starts_at, expires_at, extended_until?, created_at. FK H7/H19. CHECK ACTIVE/EXPIRED/CONVERTED/CANCELLED; expires_at>starts_at; extension must be authorized and audited.

### H21 subscription_invoices
Kolom: id, central_business_id, invoice_number, total_amount, invoice_status, issued_at, due_at?, created_at. UNIQUE invoice_number. FK H7. CHECK total_amount>=0; status DRAFT/ISSUED/PAID/OVERDUE/CANCELLED. Invoice totals reconcile to H22 items; issued invoice snapshot immutable.

### H22 subscription_invoice_items
Kolom: id, invoice_id, item_type, reference_id?, unit_price, line_total. FK H21. CHECK item_type PACKAGE/ADDON/OTHER; unit_price>=0; line_total>=0. Snapshot package/addon name, quantity, tax/discount fields are not fully defined in current DD and remain a schema gap before DDL.

### H23 subscription_payments
Kolom: id, invoice_id, payment_reference, amount, payment_method, payment_status, provider_reference?, paid_at?, created_at. UNIQUE payment_reference; FK H21. CHECK amount>0; status PENDING/CONFIRMED/FAILED/REFUNDED. Confirmed payment idempotently settles invoice; webhook signature verification and duplicate callback protection required.

### H24 business_licenses
Kolom: id, central_business_id, license_code, license_status, issued_at, expires_at?, license_version, created_at. UNIQUE license_code. FK H7. CHECK ACTIVE/EXPIRED/SUSPENDED/REVOKED; license_version>0. Signed payload generation and key rotation must be defined.

### H25 central_devices
Kolom: id, device_uuid, platform, device_label?, app_version?, device_status, first_registered_at, last_seen_at?. UNIQUE device_uuid. CHECK platform ANDROID/OTHER; status ACTIVE/BLOCKED/REVOKED. Do not collect IMEI or sensitive hardware identifiers.

### H26 device_license_bindings
Kolom: id, license_id, device_id, binding_status, bound_at, revoked_at?. UNIQUE(license_id,device_id) or equivalent active binding constraint. FK H24/H25. CHECK ACTIVE/REVOKED; revoked_at required for REVOKED. One primary device policy must align with DEC-? and local A5; multi-device remains deferred.

### H27 license_claims
Kolom: id, license_id, device_id, claim_idempotency_key, claim_status, claimed_at, resolved_at?. UNIQUE claim_idempotency_key. FK H24/H25. CHECK PENDING/APPROVED/REJECTED. Claim retries return previous result; approved claim updates binding atomically.

### H28 central_admin_users
Kolom: id, username, email, password_hash, password_salt, mfa_enabled, admin_status, created_at, last_login_at?. UNIQUE username and email. CHECK mfa_enabled 0/1; status ACTIVE/LOCKED/DISABLED. Never store plaintext password/session token; enforce strong password hashing, MFA, rate limits and admin audit.

### H29 central_admin_sessions
Kolom: id, admin_user_id, session_token_hash, started_at, last_activity_at, expires_at, revoked_at?. UNIQUE session_token_hash. FK H28. CHECK expires_at>started_at; only token hash stored; revoked/expired sessions cannot authorize.

### H30 central_admin_audit_logs
Kolom: id, admin_user_id?, action_code, entity_type, entity_id?, before_snapshot?, after_snapshot?, reason?, ip_address?, created_at. FK nullable H28. Append-only; indexes admin/time and entity/time. Never log passwords, session tokens, MFA secrets or signing keys.

### H31 central_approval_requests
Kolom: id, central_business_id, request_idempotency_key, request_type, target_entity_id, request_payload JSON, reason, request_status, submitted_at, created_at. UNIQUE(central_business_id,request_idempotency_key). FK H7. CHECK PENDING/APPROVED/REJECTED. Request is immutable after submit except lifecycle metadata; payload hash recommended for same-key/different-payload conflict.

### H32 central_approval_decisions
Kolom: id, approval_request_id, decision, decision_payload JSON, decided_by_admin_id, decision_reason?, decision_signature, decided_at. FK H31/H28. CHECK APPROVED/REJECTED. One final decision per request unless a versioned re-open process is explicitly defined; signature must bind request ID, decision, payload, timestamp and signing key version.

### H33 sync_events
Kolom: id, central_business_id, operation_id, operation_type, payload_hash, processing_status, server_sequence, received_at, processed_at?. UNIQUE(central_business_id,operation_id); UNIQUE(central_business_id,server_sequence). FK H7. CHECK status RECEIVED/PROCESSED/REJECTED. Same operation_id+same hash returns stored result; same operation_id+different hash rejected. Sequence monotonically increasing per business/stream according to final cursor design. Server processing and result persistence atomic.

### H34 central_announcements
Kolom currently recorded: id, content, category, priority, is_mandatory, published_at?, expires_at?, created_by_admin_id, created_at. PK id; CHECK category GENERAL/UPDATE/POLICY/CRITICAL; priority LOW/NORMAL/HIGH/CRITICAL; is_mandatory 0/1; FK H28. **Schema gap:** H-L07 requires announcement_version, server_updated_at, signature and withdrawal lifecycle, but current H34 DD does not fully specify version, content format, target version, or signing-key metadata. These fields/contracts must be resolved before DDL; do not infer them.

### H35 announcement_targets
Kolom: id, announcement_id, target_type, target_reference_id?, created_at. FK H34. CHECK target_type ALL/PACKAGE/BUSINESS/PARTNER. ALL requires target_reference_id NULL; other types require reference. Current polymorphic reference has no FK enforcement; either accept service-level typed validation with explicit tests or normalize to typed FK columns/target tables after decision. Do not claim referential integrity for polymorphic ID.

### H36 announcement_acknowledgements
Kolom: id, announcement_id, central_business_id, user_reference_id?, acknowledged_at, announcement_version. FK H34/H7. CHECK announcement_version>0. Unique acknowledgement must be defined per announcement/version/business/user. Because user_reference_id is nullable, use separate partial unique indexes for user-specific and business-level acknowledgements or another deterministic key; ordinary UNIQUE with NULL may permit duplicates. Server ACK is authoritative; local H-L08 is queue only.

## 5. Transaction and API invariants

1. Registration: H-L01 request ID/key → H8 registration; H9 service rows + H7 business creation/approval consistent and idempotent.
2. License: H24/H26/H27 changes server-authoritative; H-L02 cache updated only after strict schema validation, JCS canonicalization, ECDSA signature verification with pinned key, exact claim-to-row binding (including last_validated_at), and monotonic license_version. Same-version refresh cannot change identity or entitlement content.
3. Approval: H-L03 request → H31/H32 signed decision; local effect applies once after signature verification; rejected/pending does not mutate credit/points.
4. Outbox: local domain write + H-L04 insert atomically; server H33 dedupe and persist result atomically; local ACK state update and H-L05 cursor update only after commit.
5. Conflict: H-L06 stores both payload snapshots; economic conflicts resolved by explicit domain rules and approval, never LWW.
6. Announcement: H34 version published + H35 target; H-L07 verified cache; H-L08 queue; H36 authoritative ACK. ACK of old version does not satisfy new version.
7. E27/E28 server Domain E rules/rewards remain separate ownership but use H28/H30 admin identities where approved; no FK from local E12/E20 to server E27/E28.
8. Restore G23 must coordinate H-L04/H-L05/H-L06/H-L08 to prevent replaying already-applied operations or losing pending operations.

## 6. Index minimum candidate

LOCAL: H-L01 request idempotency; H-L02 business/license and version; H-L03 idempotency/status; H-L04 unique idempotency + status/created_at; H-L05 unique business/stream; H-L06 operation/status; H-L07 announcement/version; H-L08 announcement/version/user + idempotency.
SERVER: H7 business_code; H8 registration_number/request key; H9 registration/service; H10 package_code; H11 feature_code; H12 package/feature unique; H13 business/status/effective time; H14 subscription/time; H15 addon_code; H16 business/addon/status; H17 business/feature/effective time; H18 business/feature/effective; H19 status; H20 business/status; H21 invoice_number/business/status; H22 invoice_id; H23 payment_reference/invoice/status; H24 license_code/business/status; H25 device_uuid/status; H26 license/device/status; H27 claim key/license/device; H28 username/email; H29 token_hash/admin/expiry; H30 admin/time and entity/time; H31 business/idempotency/status; H32 approval_request unique; H33 business/operation_id and business/server_sequence unique; H34 status/published_at; H35 announcement/type/reference; H36 announcement/version/business/user partial unique. All FK indexes and query plans must be verified.

## 7. Open/deferred decisions and blockers

| ID | Item | Status |
|---|---|---|
| H-ENGINE-01 | DEC-058 server database/hosting (PostgreSQL candidate) | DEFERRED |
| H-API-02 | Endpoint, payload schema, API versioning, auth/session and response contract | DEFERRED |
| H-OFFLINE-03 | License cache maximum staleness and offline order entitlement | RESOLVED by DEC-132/140: 30-day validation window bounded by valid_until; revocation not yet synced remains unknowable offline and applies after successful sync; local clock rollback is residual risk |
| H-SIGN-04 | H2 MVP signature and key trust policy | RESOLVED for local M3 verification by DEC-132/140: ECDSA P-256/SHA-256, RFC 8785 JCS, exact signed-claim binding, strict parsing, pinned signing_key_id and app-release key rotation with overlap; server signing implementation/key operations remain deferred |
| H-ANN-05 | H34 announcement version/signature/withdrawal schema must align H-L07 | OPEN |
| H-TARGET-06 | H35 polymorphic target reference has no FK integrity | OPEN |
| H-ACK-07 | H36 uniqueness for nullable user_reference_id needs partial unique/normalized key | OPEN |
| H-ENTITLE-08 | H17 exact-one-source rule and temporal overlap constraints need executable design | TECH-VERIFY OPEN |
| H-SYNC-09 | H33 server sequence scope and cursor pagination semantics must match H-L05 | OPEN |
| H-RESTORE-10 | G23 restore + outbox/cursor replay reconciliation | CROSS-DOMAIN OPEN |
| H-SEC-11 | Server tenant authorization/RLS, admin MFA/session controls, audit retention | TECH-VERIFY OPEN |

## 8. Acceptance TECH-VERIFY

- SQLite/Room local H-L01–H-L08 DDL, migration, schema export, FK ON every connection.
- Registration retry same key/payload dedupes; different payload conflicts.
- H2 tests: valid JCS signature; payload/claim tampering; malformed JSON, duplicate keys, wrong types and unknown mode; unknown key; business/license mismatch; version rollback; same-version entitlement mutation; last_validated_at row/claim mismatch; offline 30-day and valid_until boundaries; SUSPENDED/REVOKED/EXPIRED denial; detectable clock rollback policy.
- Approval pending/rejected does not change ledger; signed decision applied once.
- Outbox atomic with business mutation; same id/hash dedupes; different hash conflict; retry/backoff and cursor commit tested.
- Sync conflicts preserve local/server payload; no LWW for finance/credit/points.
- Announcement signature/version/target and old-version ACK behavior tested.
- PostgreSQL/server DDL, FK/unique/index, tenant authorization/RLS, transaction atomicity, idempotency, signing, admin auth/MFA, audit and migration tested after engine/API decisions.
- G23 restore must prove no data loss, no duplicate outbox replay, no lost pending ACK.
- Physical Android tests offline/online, network interruption, app force-close, duplicate retry, device registration and license expiry.

**Putusan:** H memiliki 8 LOCAL + 30 SERVER dan ownership/boundary telah direkonsiliasi. H-L07/H-L08 memiliki kontrak kolom dan unique key untuk review. Server physical DDL belum dapat dibekukan karena backend/API/auth/signature decisions masih deferred/open. Tidak ada SQL, Room migration, server migration, build, atau test yang dibuat/dijalankan.

## Addendum finalisasi teknis — DOC-036 (11 Desember 2026)

DOC-036 `docs/TECHNICAL_FINALIZATION_DECISIONS_A-H.md` dan DEC-107–115 pada Decision Register adalah keputusan teknis terbaru dan mengesampingkan status residual yang lebih lama pada dokumen ini bila berbeda.

**Status:** H-L01–H-L08 kontrak LOCAL RESOLVED; H34–H36 server field/typed target requirements ditetapkan engine-independent. Backend/API/auth/signature deployment tetap DEFERRED; server DDL BLOCKED. Spesifikasi keputusan tidak sama dengan DDL/migration/runtime TECH-VERIFY. Tidak ada implementasi atau pengujian yang diklaim dari addendum dokumentasi ini.


## Addendum M3 — finalisasi H2 LOCAL berdasarkan DEC-140 (13 Desember 2026)

DEC-140 melengkapi DEC-132 dan menjadi aturan normatif H-L02 untuk M3. RFC 8785 JCS, schema claims v1, strict JSON parsing, Base64 DER signature semantics, exact claim-to-row binding, same-version refresh rule, fail-closed cases, dan residual risk jam perangkat sebagaimana dirinci pada H-L02 wajib dipakai bersama oleh implementasi Android dan kontrak server. Tidak ada kolom baru pada H-L02 untuk M3; claims direkonstruksi secara deterministik dari kolom yang ada dan snapshot. Jika implementasi membutuhkan klaim/field yang tidak dapat direkonstruksi dari kontrak ini, hentikan dan ajukan revisi keputusan, jangan menambah kolom diam-diam.

**Status:** H2 LOCAL specification resolved for M3 design review; executable Room schema, cryptographic implementation, server signing/API contract, migration v8→v9, and runtime acceptance remain TECH-VERIFY/implementation work. No server DDL or API is declared complete.
