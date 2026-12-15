#!/usr/bin/env python3
"""Structural and focused behavioral validator for reconstructed SQLite DDL.

Run from repository root:
  python3 docs/sqlite/validate_reconstructed_schema.py

Desktop SQLite validation only; not Room migration or Android validation.
"""
from pathlib import Path
import sqlite3

ROOT = Path(__file__).resolve().parent
FILES = [
    ("domain_a_schema_reconstruction.sql", 8),
    ("domain_b_schema_reconstruction.sql", 15),
    ("domain_c_schema_reconstruction.sql", 15),
    ("domain_d_schema_reconstruction.sql", 25),
    ("domain_g_schema_reconstruction.sql", 23),
]
EXPECTED_TOTAL = 86
EXPECTED_TABLES = {
    "A": {"businesses","users","user_permissions","user_sessions","registered_devices","business_security_settings","audit_logs","onboarding_progress"},
    "B": {"customers","customer_notes","customer_preferences","customer_follow_ups","customer_consents","service_categories","services","service_variants","service_additional_fees","orders","order_items","order_adjustments","order_revisions","order_work_groups","order_work_group_items"},
    "C": {"production_workflows","production_stages","order_item_production_stages","production_stage_events","tasks","task_assignees","quality_checks","quality_check_findings","storage_locations","order_item_storage","order_handovers","order_handover_items","incidents","incident_events","rework_jobs"},
    "D": {"financial_accounts","payment_methods","payment_settlements","payments","payment_order_allocations","payment_deposit_allocations","payment_credit_allocations","financial_transactions","account_transactions","account_adjustments","expense_categories","expenses","expense_payment_allocations","refunds","receivables","receivable_write_offs","customer_deposits","customer_deposit_transactions","customer_deposit_transfers","customer_credits","customer_credit_transfers","owner_funding_transactions","cash_counts","customer_credit_transactions","account_transfers"},
    "G": {"business_settings","business_setting_versions","document_number_sequences","receipt_templates","receipt_template_versions","receipt_documents","reminder_rules","reminder_instances","reminder_delivery_attempts","notifications","notification_delivery_logs","message_templates","communication_logs","attachments","order_attachments","incident_attachments","payment_attachments","attachment_revisions","backup_jobs","backup_files","restore_jobs","export_jobs","data_export_files"},
}
EXPECTED_FK_COUNTS = {
    "account_adjustments":6,"account_transactions":4,"account_transfers":6,"attachment_revisions":4,
    "attachments":3,"audit_logs":3,"backup_files":4,"backup_jobs":3,"business_security_settings":1,
    "business_setting_versions":3,"business_settings":3,"businesses":0,"cash_counts":8,
    "communication_logs":6,"customer_consents":4,"customer_credit_transactions":15,
    "customer_credit_transfers":8,"customer_credits":2,"customer_deposit_transactions":14,
    "customer_deposit_transfers":6,"customer_deposits":2,"customer_follow_ups":4,"customer_notes":4,
    "customer_preferences":4,"customers":1,"data_export_files":2,"document_number_sequences":1,
    "expense_categories":1,"expense_payment_allocations":8,"expenses":4,"export_jobs":3,
    "financial_accounts":1,"financial_transactions":12,"incident_attachments":4,"incident_events":4,
    "incidents":11,"message_templates":1,"notification_delivery_logs":2,"notifications":3,
    "onboarding_progress":1,"order_adjustments":9,"order_attachments":4,"order_handover_items":6,
    "order_handovers":4,"order_item_production_stages":6,"order_item_storage":9,"order_items":7,
    "order_revisions":6,"order_work_group_items":6,"order_work_groups":2,"orders":4,
    "owner_funding_transactions":8,"payment_attachments":4,"payment_credit_allocations":4,
    "payment_deposit_allocations":4,"payment_methods":3,"payment_order_allocations":8,
    "payment_settlements":5,"payments":12,"production_stage_events":6,"production_stages":2,
    "production_workflows":1,"quality_check_findings":4,"quality_checks":5,"receipt_documents":10,
    "receipt_template_versions":4,"receipt_templates":1,"receivable_write_offs":4,"receivables":4,
    "refunds":12,"registered_devices":1,"reminder_delivery_attempts":2,"reminder_instances":6,
    "reminder_rules":1,"restore_jobs":4,"rework_jobs":14,"service_additional_fees":2,
    "service_categories":1,"service_variants":2,"services":2,"storage_locations":1,
    "task_assignees":6,"tasks":10,"user_permissions":2,"user_sessions":4,"users":1,
}
REQUIRED_TRIGGERS = {
    "trg_audit_logs_actor_active_insert","trg_c12_handover_validate_on_complete",
    "trg_c15_incident_item_insert","trg_c15_incident_item_update",
    "trg_d8_matches_posted_d7_insert","trg_d8_matches_posted_d7_update","trg_d7_source_type_update",
    "trg_d3_no_direct_confirmed_insert","trg_d11_no_direct_confirmed_insert",
    "trg_d12_no_direct_paid_insert","trg_d8a_no_direct_posted_insert",
    "trg_d22_no_direct_posted_insert","trg_d22_active_owner_insert",
    "trg_d11_expense_total_limit_insert","trg_d11_expense_total_limit_update","trg_d11_expense_total_not_below_confirmed",
    "trg_g21_backup_state_transition","trg_g24_export_state_transition",
    "trg_g22_attachment_active_update","trg_g2_no_update","trg_g2_no_delete",
    "trg_g21_backup_no_direct_completed","trg_g24_export_no_direct_completed",
    "trg_g23_restore_initial_state",
    "trg_g3_validate_insert","trg_g3_validate_update","trg_g3_no_delete",
    "trg_d16_reversal_validate","trg_d19_reversal_validate","trg_d16_transfer_validate","trg_d19_transfer_validate",
    "trg_d4_state_validate_insert","trg_d4_state_validate_update","trg_d4_payer_approval_insert",
    "trg_d12_refund_order_limit_insert","trg_d12_refund_order_limit_update","trg_d7_immutable_source_update",
    "trg_d8_source_account_insert","trg_d8_source_account_update","trg_d3a_settlement_complete",
    "trg_d3a_cancel_guard","trg_g1_owner_update","trg_g1_key_allowlist_insert","trg_g1_key_allowlist_update","trg_g2_key_allowlist_insert","trg_g2_version_sequence","trg_g5_version_sequence",
    "trg_g6_template_source_validate","trg_g14_checksum_lowercase","trg_d5_no_update","trg_d5_no_delete","trg_d6_no_update","trg_d6_no_delete","trg_d3_initial_state","trg_d3a_state_transition","trg_d12_initial_state","trg_d12_owner_approval","trg_d23_initial_state","trg_d23_state_transition","trg_d23_approval_validate","trg_g5_no_delete","trg_g1_current_matches_latest_version","trg_g5_effective_until_once","trg_g14_reject_dot_paths","trg_d3_payment_facts_immutable","trg_d3a_terminal_immutable","trg_d3a_no_direct_terminal_insert","trg_d3_non_cash_no_change_insert","trg_d3_non_cash_no_change_update","trg_d7_source_amount","trg_d4_allocation_limit_insert_order","trg_d4_allocation_limit_update_state","trg_d12_requires_order_attribution_insert","trg_d12_requires_order_attribution_update","trg_d12_order_source_validate","trg_d12_order_source_validate_update","trg_d16_topup_requires_confirmed_payment","trg_d19_topup_requires_confirmed_payment",
}
MIN_FK = 190
MIN_CHECK = 220
MIN_INDEX = 30
MIN_TRIGGER = 20

def expect_failure(label, fn, expected_error=None):
    try:
        fn()
    except sqlite3.IntegrityError as exc:
        if expected_error and expected_error not in str(exc):
            raise SystemExit(f"FAIL {label}: expected {expected_error!r}, got {str(exc)!r}")
        print(f"PASS negative constraint: {label}")
        return
    raise SystemExit(f"FAIL negative constraint was accepted: {label}")

def assert_parent_candidate_keys(db):
    for (child,) in db.execute(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
    ).fetchall():
        rows = list(db.execute(f'PRAGMA foreign_key_list("{child}")'))
        for fk_id in {row[0] for row in rows}:
            parts = sorted((row for row in rows if row[0] == fk_id), key=lambda row: row[1])
            parent = parts[0][2]
            parent_cols = tuple(row[4] for row in parts)
            candidates = []
            info = list(db.execute(f'PRAGMA table_info("{parent}")'))
            pk = tuple(row[1] for row in sorted((x for x in info if x[5]), key=lambda x: x[5]))
            if pk:
                candidates.append(pk)
            for idx in db.execute(f'PRAGMA index_list("{parent}")').fetchall():
                # Partial UNIQUE indexes are not valid FK parent keys.
                if idx[2] and not idx[4]:
                    cols = tuple(x[2] for x in sorted(
                        db.execute(f'PRAGMA index_info("{idx[1]}")').fetchall(),
                        key=lambda x: x[0]
                    ))
                    candidates.append(cols)
            if parent_cols not in candidates:
                raise SystemExit(
                    f"FAIL FK parent key: {child} -> {parent}{parent_cols}; candidates={candidates}"
                )


def assert_expected_inventory(db):
    expected = set().union(*EXPECTED_TABLES.values())
    actual = {row[0] for row in db.execute(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
    )}
    if actual != expected:
        raise SystemExit(f"FAIL table inventory: missing={sorted(expected-actual)}, unexpected={sorted(actual-expected)}")
    print("PASS exact 86-table inventory by domain")
    for domain, tables in EXPECTED_TABLES.items():
        if len(tables) != next(n for name, n in FILES if name == {
            "A":"domain_a_schema_reconstruction.sql","B":"domain_b_schema_reconstruction.sql",
            "C":"domain_c_schema_reconstruction.sql","D":"domain_d_schema_reconstruction.sql",
            "G":"domain_g_schema_reconstruction.sql"}[domain]):
            raise SystemExit(f"FAIL expected inventory count for domain {domain}")
        for table in tables:
            count = len(list(db.execute(f'PRAGMA foreign_key_list("{table}")')))
            expected_count = EXPECTED_FK_COUNTS.get(table)
            if expected_count is None or count != expected_count:
                raise SystemExit(f"FAIL {domain}.{table}: expected {expected_count} FK components, got {count}")
    print("PASS every expected table has declared FK(s)")
    # DEC-108/149/157..162 schema contract cross-checks.
    for table, required in {
        "customer_deposit_transfers": {"transfer_number"},
        "payment_settlements": {"payload_hash"},
        "payments": {"payload_hash"},
        "payment_order_allocations": {
            "allocation_status","approval_required","requested_by_user_id",
            "approved_by_user_id","approved_at","approval_reason","reversal_reason"
        },
    }.items():
        actual = {row[1] for row in db.execute(f'PRAGMA table_info("{table}")')}
        if not required.issubset(actual):
            raise SystemExit(f"FAIL {table} missing required columns: {sorted(required-actual)}")
    d17_sql = db.execute("SELECT sql FROM sqlite_master WHERE type='table' AND name='customer_deposit_transfers'").fetchone()[0]
    if "UNIQUE (business_id,transfer_number)" not in d17_sql:
        raise SystemExit("FAIL D17 transfer_number must be unique per business")
    d7_sql = db.execute("SELECT sql FROM sqlite_master WHERE type='table' AND name='financial_transactions'").fetchone()[0]
    if "CHECK (supplier_payment_id IS NULL)" not in d7_sql or "'SUPPLIER_PAYMENT'" in d7_sql:
        raise SystemExit("FAIL D7 supplier_payment_id must remain reserved NULL until F6/D20")
    if db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='supplier_payments'").fetchone() is not None:
        raise SystemExit("FAIL D20 supplier_payments must remain deferred")
    for table in ("customer_deposit_transactions","customer_credit_transactions"):
        sql = db.execute("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone()[0]
        if "'TRANSFER'" not in sql:
            raise SystemExit(f"FAIL {table} missing DEC-108 TRANSFER enum")
    for table in ("receipt_templates","receipt_documents"):
        sql = db.execute("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone()[0]
        if "OTHER" in sql:
            raise SystemExit(f"FAIL {table} must not allow OTHER for MVP receipts")
    for name in (
        "ux_d5_deposit_transaction_once","ux_d6_credit_transaction_once",
        "ux_d16_reversal_once","ux_d19_reversal_once",
        "ux_d16_topup_payment_deposit","ux_d19_topup_payment_credit"
    ):
        if not db.execute("SELECT 1 FROM sqlite_master WHERE type='index' AND name=?", (name,)).fetchone():
            raise SystemExit(f"FAIL required unique index missing: {name}")
    g3_sql = "\\n".join(row[0] or "" for row in db.execute(
        "SELECT sql FROM sqlite_master WHERE type='trigger' AND name IN ('trg_g3_validate_insert','trg_g3_validate_update')"
    ))
    for doc_type in ("SETTLEMENT","REFUND","RECEIVABLE","DEPOSIT_TRANSFER","CREDIT_TRANSFER",
                     "ACCOUNT_TRANSFER","ACCOUNT_ADJUSTMENT","OWNER_FUNDING","CASH_COUNT","SUPPLIER_PAYMENT"):
        if doc_type not in g3_sql:
            raise SystemExit(f"FAIL G3 DEC-157 allowlist missing {doc_type}")
    d3a_sql = db.execute("SELECT sql FROM sqlite_master WHERE type='trigger' AND name='trg_d3a_settlement_complete'").fetchone()[0]
    if "customer_deposit_transactions" not in d3a_sql or "customer_credit_transactions" not in d3a_sql:
        raise SystemExit("FAIL D3A must support deposit/credit-only settlement completion")
    for table in ("customer_deposit_transactions","customer_credit_transactions"):
        sql = db.execute("SELECT sql FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone()[0]
        if "settlement_id IS NOT NULL" not in sql:
            raise SystemExit(f"FAIL {table} TOP_UP/PAYMENT settlement linkage missing")
    print("PASS D3A deposit/credit-only settlement linkage")
    print("PASS G3 DEC-157 allowlist cross-check")
    print("PASS Domain D/G decision-to-DDL contract cross-check")
    for table in expected:
        seen_unique = set()
        for idx in db.execute(f'PRAGMA index_list("{table}")').fetchall():
            if not idx[2] or idx[4]:  # skip non-unique and partial indexes
                continue
            cols = tuple(row[2] for row in sorted(
                db.execute(f'PRAGMA index_info("{idx[1]}")').fetchall(), key=lambda row: row[0]
            ))
            if cols in seen_unique:
                raise SystemExit(f"FAIL {table}: duplicate UNIQUE index on {cols}")
            seen_unique.add(cols)
    print("PASS no duplicate non-partial UNIQUE index signatures")
    sec = {row[1]: row for row in db.execute('PRAGMA table_info("business_security_settings")')}
    if sec["business_id"][5] != 1:
        raise SystemExit("FAIL A11 business_id must be PRIMARY KEY")
    for col in ("idle_timeout","background_timeout"):
        if sec[col][4] != "'FIVE_MINUTES'":
            raise SystemExit(f"FAIL A11 {col} default must be FIVE_MINUTES")
    missing = REQUIRED_TRIGGERS - {r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='trigger'")}
    if missing:
        raise SystemExit(f"FAIL required behavioral guard triggers missing: {sorted(missing)}")
    print("PASS critical cross-row and lifecycle trigger inventory")

def main():
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    if db.execute("PRAGMA foreign_keys").fetchone()[0] != 1:
        raise SystemExit("FAIL PRAGMA foreign_keys is not enabled")

    observed = {}
    for filename, expected in FILES:
        sql = (ROOT / filename).read_text(encoding="utf-8")
        before = db.execute(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
        ).fetchone()[0]
        db.executescript(sql)
        after = db.execute(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
        ).fetchone()[0]
        delta = after - before
        observed[filename] = delta
        if delta != expected:
            raise SystemExit(f"FAIL {filename}: expected {expected} new tables, got {delta}")
        print(f"PASS SQL execution/table count: {filename}: {delta}")

    total = sum(observed.values())
    if total != EXPECTED_TOTAL:
        raise SystemExit(f"FAIL total tables: expected {EXPECTED_TOTAL}, got {total}")

    fk_constraints = 0
    fk_columns = 0
    table_names = [row[0] for row in db.execute(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
    ).fetchall()]
    for table_name in table_names:
        fk_rows = list(db.execute(f'PRAGMA foreign_key_list("{table_name}")'))
        fk_columns += len(fk_rows)
        fk_constraints += len({row[0] for row in fk_rows})
    counts = {
        "foreign_key_constraints": fk_constraints,
        "foreign_key_columns": fk_columns,
        "checks": 0,
        "indexes": db.execute(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='index' AND sql IS NOT NULL"
        ).fetchone()[0],
        "triggers": db.execute(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='trigger'"
        ).fetchone()[0],
    }
    for (table_sql,) in db.execute(
        "SELECT sql FROM sqlite_master WHERE type='table' AND sql IS NOT NULL"
    ).fetchall():
        counts["checks"] += table_sql.upper().count("CHECK")

    if counts["foreign_key_constraints"] < MIN_FK:
        raise SystemExit(f"FAIL FK declarations: {counts['foreign_key_constraints']} < {MIN_FK}")
    if counts["checks"] < MIN_CHECK:
        raise SystemExit(f"FAIL CHECK declarations: {counts['checks']} < {MIN_CHECK}")
    if counts["indexes"] < MIN_INDEX:
        raise SystemExit(f"FAIL explicit indexes: {counts['indexes']} < {MIN_INDEX}")
    if counts["triggers"] < MIN_TRIGGER:
        raise SystemExit(f"FAIL triggers: {counts['triggers']} < {MIN_TRIGGER}")
    print(f"SQLite runtime: {sqlite3.sqlite_version}")
    print(f"PASS schema object minimums: {counts}")

    assert_parent_candidate_keys(db)
    print("PASS every declared FK references a full PK/UNIQUE parent key")
    violations = list(db.execute("PRAGMA foreign_key_check"))
    if violations:
        raise SystemExit(f"FAIL foreign_key_check: {violations[:10]}")
    print("PASS PRAGMA foreign_key_check: 0 violations")
    assert_expected_inventory(db)

    db.execute("""INSERT INTO businesses
      (id,business_name,owner_name,business_status,registration_status,business_timezone,created_at,updated_at)
      VALUES ('biz-a','Laundry A','Owner A','ACTIVE','LOCAL_ONLY','Asia/Jakarta',1,1)""")
    db.execute("""INSERT INTO businesses
      (id,business_name,owner_name,business_status,registration_status,business_timezone,created_at,updated_at)
      VALUES ('biz-b','Laundry B','Owner B','ACTIVE','LOCAL_ONLY','Asia/Jakarta',1,1)""")

    # G3: strict field validation, configuration freeze across all periods,
    # immutable identity, monotonic sequence and Long.MAX_VALUE sentinel.
    db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-a','biz-a','ORDER','2026-12',NULL,1,6,'MONTHLY',1)""")
    db.execute("UPDATE document_number_sequences SET next_number=2,updated_at=2 WHERE id='seq-a'")
    expect_failure("G3 rejects malformed lowercase prefix", lambda: db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-bad-prefix','biz-a','ORDER','2027-01','ord',1,6,'MONTHLY',2)"""),
      "G3 prefix must be trimmed uppercase ASCII alphanumeric")
    expect_failure("G3 rejects invalid monthly period", lambda: db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-bad-period','biz-a','ORDER','2026-13',NULL,1,6,'MONTHLY',2)"""),
      "G3 period_key does not match reset_policy")
    expect_failure("G3 rejects padding outside 1..12", lambda: db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-bad-padding','biz-a','ORDER','2027-01',NULL,1,0,'MONTHLY',2)"""),
      "G3 padding_length must be 1..12")
    expect_failure("G3 rejects disabled OTHER document type", lambda: db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-other','biz-a','OTHER','',NULL,1,6,'NEVER',2)"""),
      "G3 OTHER is disabled")
    expect_failure("G3 freezes config update after first allocation", lambda: db.execute(
      "UPDATE document_number_sequences SET prefix='NEW' WHERE id='seq-a'"),
      "G3 configuration frozen after first committed allocation")
    expect_failure("G3 freezes mismatched config on a new period", lambda: db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-mismatch','biz-a','ORDER','2027-01','NEW',1,6,'MONTHLY',3)"""),
      "G3 configuration frozen across periods")
    # NULL and explicit ORD are semantically equivalent for ORDER.
    db.execute("""INSERT INTO document_number_sequences
      (id,business_id,document_type,period_key,prefix,next_number,padding_length,reset_policy,updated_at)
      VALUES ('seq-next-period','biz-a','ORDER','2027-01','ORD',1,6,'MONTHLY',3)""")
    expect_failure("G3 sequence identity cannot be changed", lambda: db.execute(
      "UPDATE document_number_sequences SET period_key='2027-02' WHERE id='seq-a'"),
      "G3 sequence identity is immutable")
    expect_failure("G3 next_number cannot decrease/reset", lambda: db.execute(
      "UPDATE document_number_sequences SET next_number=1 WHERE id='seq-a'"),
      "G3 next_number must increase monotonically")
    expect_failure("G3 sequence row cannot be deleted", lambda: db.execute(
      "DELETE FROM document_number_sequences WHERE id='seq-a'"),
      "G3 sequence rows cannot be deleted")
    # The greatest issuable candidate is MAX-1; incrementing it stores MAX as
    # the exhausted sentinel. A subsequent allocation must fail closed.
    db.execute("UPDATE document_number_sequences SET next_number=9223372036854775806 WHERE id='seq-a'")
    db.execute("UPDATE document_number_sequences SET next_number=next_number+1 WHERE id='seq-a'")
    if db.execute("SELECT next_number FROM document_number_sequences WHERE id='seq-a'").fetchone()[0] != 9223372036854775807:
        raise SystemExit("FAIL G3 Long.MAX_VALUE sentinel was not stored")
    expect_failure("G3 cannot increment exhausted sentinel", lambda: db.execute(
      "UPDATE document_number_sequences SET next_number=next_number+1 WHERE id='seq-a'"),
      "G3 next_number must be positive signed INTEGER")

    db.execute("""INSERT INTO users
      (id,business_id,display_name,pin_hash,pin_salt,role,status,created_at,must_change_pin)
      VALUES ('user-a','biz-a','Owner','hash','salt','OWNER','ACTIVE',1,0)""")

    db.execute("""INSERT INTO business_settings
      (id,business_id,setting_key,setting_value,value_type,updated_by_user_id,updated_at)
      VALUES ('setting-hours','biz-a','business.operating_hours',
      '{"schema_version":1,"configured":false,"days":{}}','JSON','user-a',1)""")
    db.execute("""INSERT INTO business_setting_versions
      (id,business_id,setting_key,version_number,setting_value_snapshot,effective_from,changed_by_user_id,created_at)
      VALUES ('setting-hours-v1','biz-a','business.operating_hours',1,
      '{"schema_version":1,"configured":false,"days":{}}',1,'user-a',1)""")

    expect_failure("G1 rejects unapproved setting key", lambda: db.execute("""INSERT INTO business_settings
      (id,business_id,setting_key,setting_value,value_type,updated_by_user_id,updated_at)
      VALUES ('setting-x','biz-a','business.secret','x','STRING','user-a',2)"""),
      "M1-07 only allows business.operating_hours JSON")
    expect_failure("G2 rejects unapproved setting key", lambda: db.execute("""INSERT INTO business_setting_versions
      (id,business_id,setting_key,version_number,setting_value_snapshot,effective_from,changed_by_user_id,created_at)
      VALUES ('setting-x-v1','biz-a','business.secret',1,'x',2,'user-a',2)"""),
      "M1-07 G2 only versions business.operating_hours")

    db.execute("""INSERT INTO business_security_settings (business_id,updated_at) VALUES ('biz-a',1)""")
    settings = db.execute("SELECT idle_timeout,background_timeout FROM business_security_settings WHERE business_id='biz-a'").fetchone()
    if settings != ("FIVE_MINUTES","FIVE_MINUTES"):
        raise SystemExit(f"FAIL A11 defaults: {settings}")
    expect_failure("A11 one settings row per business", lambda: db.execute("""INSERT INTO business_security_settings (business_id,updated_at) VALUES ('biz-a',2)"""), "UNIQUE constraint failed")
    db.execute("""INSERT INTO users (id,business_id,display_name,pin_hash,pin_salt,role,status,created_at,must_change_pin)
      VALUES ('user-inactive','biz-a','Inactive','hash','salt','EMPLOYEE','INACTIVE',1,0)""")
    expect_failure("A6 rejects inactive USER actor", lambda: db.execute("""INSERT INTO audit_logs
      (id,business_id,actor_user_id,actor_type,action,entity_type,entity_id,created_at)
      VALUES ('audit-x','biz-a','user-inactive','USER','UPDATE','ORDER','order-x',1)"""),
      "audit log USER actor must be ACTIVE")

    expect_failure("G2 rejects UPDATE (append-only)", lambda: db.execute(
      "UPDATE business_setting_versions SET change_reason='tamper' WHERE id='setting-hours-v1'"),
      "business_setting_versions is append-only")
    expect_failure("G2 rejects DELETE (append-only)", lambda: db.execute(
      "DELETE FROM business_setting_versions WHERE id='setting-hours-v1'"),
      "business_setting_versions is append-only")

    expect_failure("A2 rejects invalid role", lambda: db.execute("""INSERT INTO users
      (id,business_id,display_name,pin_hash,pin_salt,role,status,created_at,must_change_pin)
      VALUES ('bad-role','biz-a','Bad','h','s','ADMIN','ACTIVE',1,0)"""),
      "CHECK constraint failed")
    expect_failure("A3 tenant-aware user FK", lambda: db.execute("""INSERT INTO user_permissions
      (id,business_id,user_id,permission_code,is_allowed,created_at,updated_at)
      VALUES ('perm-x','biz-b','user-a','ORDER_READ',1,1,1)"""),
      "FOREIGN KEY constraint failed")
    expect_failure("A7 SKIPPED requires completed_at", lambda: db.execute("""INSERT INTO onboarding_progress
      (id,business_id,step_code,status,completed_at,updated_at)
      VALUES ('onb-x','biz-a','STEP_X','SKIPPED',NULL,1)"""),
      "CHECK constraint failed")
    expect_failure("A last ACTIVE OWNER cannot be deactivated", lambda: db.execute(
      "UPDATE users SET status='INACTIVE' WHERE id='user-a'"),
      "business must retain at least one ACTIVE OWNER")

    db.execute("""INSERT INTO customers
      (id,business_id,customer_number,name,normalized_name,status,credit_limit_amount,created_at,updated_at)
      VALUES ('cust-a','biz-a','C-1','Customer','customer','ACTIVE',0,1,1)""")
    expect_failure("B1 tenant-aware customer FK", lambda: db.execute("""INSERT INTO orders
      (id,business_id,customer_id,order_number,idempotency_key,payload_hash,order_status,payment_status,
       subtotal,discount_total,additional_fee_total,grand_total,created_by_user_id,created_at,updated_at)
      VALUES ('order-x','biz-b','cust-a','O-1','idem','hash','RECEIVED','UNPAID',0,0,0,0,'user-a',1,1)"""),
      "FOREIGN KEY constraint failed")

    db.execute("""INSERT INTO service_categories
      (id,business_id,name,code,sort_order,status,created_at,updated_at)
      VALUES ('cat-a','biz-a','Category','CAT',0,'ACTIVE',1,1)""")
    db.execute("""INSERT INTO services
      (id,business_id,category_id,service_code,name,unit_code,pricing_mode,base_price,status,created_at,updated_at)
      VALUES ('svc-a','biz-a','cat-a','SVC','Service','PCS','FIXED',100,'ACTIVE',1,1)""")
    db.execute("""INSERT INTO orders
      (id,business_id,customer_id,order_number,idempotency_key,payload_hash,order_status,payment_status,
       subtotal,discount_total,additional_fee_total,grand_total,created_by_user_id,created_at,updated_at)
      VALUES ('order-a','biz-a','cust-a','O-1','idem-a','hash-a','RECEIVED','UNPAID',100,0,0,100,'user-a',1,1)""")
    db.execute("""INSERT INTO order_items
      (id,business_id,order_id,service_id,service_name_snapshot,service_code_snapshot,unit_code_snapshot,
       quantity,unit_price,base_price_snapshot,pricing_formula_snapshot,line_subtotal,line_discount,
       line_additional_fee,line_total,created_at)
      VALUES ('item-a','biz-a','order-a','svc-a','Service','SVC','PCS',1,100,100,'FIXED',100,0,0,100,1)""")
    # C12 must validate all item quantities when a handover is completed, not only on detail writes.
    db.execute("""INSERT INTO order_handovers
      (id,business_id,order_id,handover_number,handover_status,payment_override_used,handed_over_by_user_id,handed_over_at,created_at)
      VALUES ('handover-x','biz-a','order-a',1,'CANCELLED',0,'user-a',1,1)""")
    db.execute("""INSERT INTO order_handover_items
      (id,business_id,handover_id,order_id,order_item_id,quantity_handed_over,created_at)
      VALUES ('handover-item-x','biz-a','handover-x','order-a','item-a',2,1)""")
    expect_failure("C12 completion rejects aggregate handover overrun",
      lambda: db.execute("UPDATE order_handovers SET handover_status='COMPLETED' WHERE id='handover-x'"),
      "handover exceeds ordered item quantity")

    # C10 storage capacity is the unhanded-over remainder, not the original order quantity.
    db.execute("""INSERT INTO storage_locations
      (id,business_id,location_code,location_name,status,created_at,updated_at)
      VALUES ('loc-a','biz-a','RACK-A','Rack A','ACTIVE',1,1)""")
    db.execute("""INSERT INTO order_item_storage
      (id,business_id,order_id,order_item_id,storage_location_id,quantity,stored_at)
      VALUES ('storage-x','biz-a','order-a','item-a','loc-a',1,1)""")
    db.execute("""INSERT INTO order_handovers
      (id,business_id,order_id,handover_number,handover_status,payment_override_used,handed_over_by_user_id,handed_over_at,created_at)
      VALUES ('handover-storage','biz-a','order-a',2,'CANCELLED',0,'user-a',1,1)""")
    db.execute("""INSERT INTO order_handover_items
      (id,business_id,handover_id,order_id,order_item_id,quantity_handed_over,created_at)
      VALUES ('handover-item-storage','biz-a','handover-storage','order-a','item-a',1,1)""")
    expect_failure("C10 handover completion cannot consume quantity still in storage",
      lambda: db.execute("UPDATE order_handovers SET handover_status='COMPLETED' WHERE id='handover-storage'"),
      "storage quantity exceeds remaining item quantity after handover")
    db.execute("UPDATE order_item_storage SET removed_at=2 WHERE id='storage-x'")
    db.execute("UPDATE order_handovers SET handover_status='COMPLETED' WHERE id='handover-storage'")
    expect_failure("C10 new storage is capped by unhanded-over quantity", lambda: db.execute("""INSERT INTO order_item_storage
      (id,business_id,order_id,order_item_id,storage_location_id,quantity,stored_at)
      VALUES ('storage-y','biz-a','order-a','item-a','loc-a',1,3)"""),
      "storage quantity exceeds remaining item quantity")

    # C15 must reject an incident tied to a different item in the same order.
    db.execute("""INSERT INTO order_items
      (id,business_id,order_id,service_id,service_name_snapshot,service_code_snapshot,unit_code_snapshot,
       quantity,unit_price,base_price_snapshot,pricing_formula_snapshot,line_subtotal,line_discount,
       line_additional_fee,line_total,created_at)
      VALUES ('item-b','biz-a','order-a','svc-a','Service','SVC','PCS',1,100,100,'FIXED',100,0,0,100,1)""")
    db.execute("""INSERT INTO incidents
      (id,business_id,order_id,order_item_id,incident_number,incident_type,severity,description,
       reported_by_user_id,status,created_at,updated_at)
      VALUES ('incident-b','biz-a','order-a','item-b','I-1','DAMAGE','LOW','test','user-a','OPEN',1,1)""")
    expect_failure("C15 rejects incident bound to another order item", lambda: db.execute("""INSERT INTO rework_jobs
      (id,business_id,order_id,order_item_id,incident_id,source_quality_check_id,rework_type,description,status,created_by_user_id)
      VALUES ('rw-mismatch','biz-a','order-a','item-a','incident-b',NULL,'REWASH','test','PENDING','user-a')"""),
      "rework incident item must match rework item or be order-level")

    expect_failure("C15 exact-one-source CHECK", lambda: db.execute("""INSERT INTO rework_jobs
      (id,business_id,order_id,order_item_id,incident_id,source_quality_check_id,rework_type,description,status,created_by_user_id)
      VALUES ('rw-x','biz-a','order-a','item-a',NULL,NULL,'REWASH','test','PENDING','user-a')"""),
      "CHECK constraint failed")
    expect_failure("C5 task target exclusivity CHECK", lambda: db.execute("""INSERT INTO tasks
      (id,business_id,task_code,title,task_type,task_scope,order_id,order_item_id,priority,status,created_by_user_id,created_at,updated_at)
      VALUES ('task-x','biz-a','T-1','Task','PRODUCTION','ORDER_ITEM','order-a','item-a','NORMAL','PENDING','user-a',1,1)"""),
      "CHECK constraint failed")

    expect_failure("D8 rejects posting when financial source record is absent", lambda: db.execute("""INSERT INTO account_transactions
      (id,business_id,financial_transaction_id,financial_account_id,direction,amount,created_at)
      VALUES ('d8-orphan','biz-a','missing-d7','missing-account','IN',100,1)"""),
      "D8 account must match financial source account")

    # D8 must independently reject a fully valid source/account/amount/direction
    # when its D7 row is not POSTED. This avoids the source-account guard masking
    # the status guard in the negative test above.
    db.execute("""INSERT INTO financial_accounts
      (id,business_id,account_code,account_name,account_type,opening_balance,is_default,status,created_at,updated_at)
      VALUES ('d8-account','biz-a','D8-CASH','D8 test cash','CASH',0,0,'ACTIVE',1,1)""")
    db.execute("""INSERT INTO payment_methods
      (id,business_id,method_code,method_name,method_type,requires_manual_confirmation,default_account_id,status,created_at,updated_at)
      VALUES ('d8-method','biz-a','D8-CASH','D8 cash','CASH',0,'d8-account','ACTIVE',1,1)""")
    db.execute("""INSERT INTO payment_settlements
      (id,business_id,settlement_number,idempotency_key,payload_hash,settlement_status,created_by_user_id,created_at)
      VALUES ('d8-settlement','biz-a','D8-S-1','d8-settlement-idem',lower(hex(zeroblob(32))),'OPEN','user-a',1)""")
    db.execute("""INSERT INTO payments
      (id,business_id,payment_number,idempotency_key,payload_hash,settlement_id,payer_customer_id,
       payment_method_id,financial_account_id,payer_type,received_amount,change_amount,net_received_amount,
       payment_status,received_by_user_id,received_at)
      VALUES ('d8-payment','biz-a','D8-P-1','d8-payment-idem',lower(hex(zeroblob(32))),
       'd8-settlement','cust-a','d8-method','d8-account','CUSTOMER',100,0,100,'PENDING','user-a',1)""")
    db.execute("""INSERT INTO financial_transactions
      (id,business_id,transaction_type,payment_id,amount,direction,status,idempotency_key,created_at)
      VALUES ('d8-d7-reversed','biz-a','PAYMENT','d8-payment',100,'IN','REVERSED','d8-d7-idem',1)""")
    expect_failure("D8 rejects valid source whose D7 is REVERSED, not POSTED", lambda: db.execute("""INSERT INTO account_transactions
      (id,business_id,financial_transaction_id,financial_account_id,direction,amount,created_at)
      VALUES ('d8-nonposted','biz-a','d8-d7-reversed','d8-account','IN',100,2)"""),
      "D8 must match a POSTED D7 source, amount, and direction")

    expect_failure("D7 exactly-one-source CHECK", lambda: db.execute("""INSERT INTO financial_transactions
      (id,business_id,transaction_type,amount,direction,status,idempotency_key,created_at)
      VALUES ('ft-x','biz-a','PAYMENT',100,'IN','POSTED','ft-idem',1)"""),
      "CHECK constraint failed")
    expect_failure("D21 rejects same source/destination account", lambda: db.execute("""INSERT INTO account_transfers
      (id,business_id,transfer_number,from_account_id,to_account_id,transfer_amount,transfer_fee,transfer_status,transferred_by,created_at,idempotency_key)
      VALUES ('tr-x','biz-a','T-1','same','same',100,0,'PENDING','user-a',1,'tr-idem')"""),
      "CHECK constraint failed")

    # D17: verify transfer identity, idempotency, paired ledger rows, and terminal immutability.
    db.execute("""INSERT INTO customer_deposits
      (id,business_id,customer_id,deposit_number,status,created_at,updated_at)
      VALUES ('deposit-a','biz-a','cust-a','DEP-A','ACTIVE',1,1)""")
    db.execute("""INSERT INTO customer_deposits
      (id,business_id,customer_id,deposit_number,status,created_at,updated_at)
      VALUES ('deposit-b','biz-a','cust-a','DEP-B','ACTIVE',1,1)""")
    db.execute("""INSERT INTO customer_deposit_transactions
      (id,business_id,deposit_id,transaction_type,direction,amount,reason,created_by_user_id,created_at)
      VALUES ('deposit-seed','biz-a','deposit-a','ADJUSTMENT','IN',500,'validator seed','user-a',1)""")
    db.execute("""INSERT INTO customer_deposit_transfers
      (id,business_id,transfer_number,source_deposit_id,destination_deposit_id,amount,reason,
       transfer_status,idempotency_key,approved_by_user_id,created_at)
      VALUES ('deposit-transfer-a','biz-a','DTR-000001','deposit-a','deposit-b',200,'validator transfer',
       'PENDING','deposit-transfer-idem-a','user-a',2)""")
    expect_failure("D17 rejects duplicate transfer_number per business", lambda: db.execute("""INSERT INTO customer_deposit_transfers
      (id,business_id,transfer_number,source_deposit_id,destination_deposit_id,amount,reason,
       transfer_status,idempotency_key,approved_by_user_id,created_at)
      VALUES ('deposit-transfer-duplicate-number','biz-a','DTR-000001','deposit-a','deposit-b',10,'duplicate number',
       'PENDING','deposit-transfer-idem-b','user-a',3)"""),
      "UNIQUE constraint failed")
    expect_failure("D17 rejects duplicate idempotency key", lambda: db.execute("""INSERT INTO customer_deposit_transfers
      (id,business_id,transfer_number,source_deposit_id,destination_deposit_id,amount,reason,
       transfer_status,idempotency_key,approved_by_user_id,created_at)
      VALUES ('deposit-transfer-duplicate-idem','biz-a','DTR-000002','deposit-a','deposit-b',10,'duplicate idem',
       'PENDING','deposit-transfer-idem-a','user-a',3)"""),
      "UNIQUE constraint failed")
    db.execute("""INSERT INTO customer_deposit_transactions
      (id,business_id,deposit_id,transaction_type,direction,amount,deposit_transfer_id,created_by_user_id,created_at)
      VALUES ('deposit-transfer-out','biz-a','deposit-a','TRANSFER','OUT',200,'deposit-transfer-a','user-a',3)""")
    db.execute("""INSERT INTO customer_deposit_transactions
      (id,business_id,deposit_id,transaction_type,direction,amount,deposit_transfer_id,created_by_user_id,created_at)
      VALUES ('deposit-transfer-in','biz-a','deposit-b','TRANSFER','IN',200,'deposit-transfer-a','user-a',3)""")
    db.execute("UPDATE customer_deposit_transfers SET transfer_status='COMPLETED' WHERE id='deposit-transfer-a'")
    balances = db.execute("""SELECT deposit_id,SUM(CASE direction WHEN 'IN' THEN amount ELSE -amount END)
      FROM customer_deposit_transactions WHERE business_id='biz-a' AND deposit_id IN ('deposit-a','deposit-b')
      GROUP BY deposit_id ORDER BY deposit_id""").fetchall()
    if balances != [('deposit-a',300),('deposit-b',200)]:
        raise SystemExit(f"FAIL D17 transfer ledger balances: {balances}")
    expect_failure("D17 completed transfer is immutable", lambda: db.execute(
      "UPDATE customer_deposit_transfers SET reason='tampered' WHERE id='deposit-transfer-a'"),
      "completed deposit transfer is immutable")
    db.execute("""INSERT INTO customer_deposit_transfers
      (id,business_id,transfer_number,source_deposit_id,destination_deposit_id,amount,reason,
       transfer_status,idempotency_key,approved_by_user_id,created_at)
      VALUES ('deposit-transfer-incomplete','biz-a','DTR-000003','deposit-a','deposit-b',50,'incomplete pair',
       'PENDING','deposit-transfer-idem-c','user-a',4)""")
    db.execute("""INSERT INTO customer_deposit_transactions
      (id,business_id,deposit_id,transaction_type,direction,amount,deposit_transfer_id,created_by_user_id,created_at)
      VALUES ('deposit-transfer-incomplete-out','biz-a','deposit-a','TRANSFER','OUT',50,'deposit-transfer-incomplete','user-a',5)""")
    expect_failure("D17 rejects completion without matching OUT/IN pair", lambda: db.execute(
      "UPDATE customer_deposit_transfers SET transfer_status='COMPLETED' WHERE id='deposit-transfer-incomplete'"),
      "completed deposit transfer requires matching OUT/IN pair")
    print("PASS D17 transfer_number uniqueness, idempotency, paired ledger, balance, and immutability")

    expect_failure("G21 rejects direct COMPLETED backup insert", lambda: db.execute("""INSERT INTO backup_jobs
      (id,business_id,backup_type,backup_scope,status,completed_at,manifest_checksum,created_at)
      VALUES ('backup-direct','biz-a','MANUAL','FULL','COMPLETED',2,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1)"""),
      "backup job must start in QUEUED")
    expect_failure("G24 rejects direct COMPLETED export insert", lambda: db.execute("""INSERT INTO export_jobs
      (id,business_id,export_type,file_format,filter_snapshot,status,requested_by_user_id,completed_at,created_at)
      VALUES ('export-direct','biz-a','CUSTOMERS','CSV','{}','COMPLETED','user-a',2,1)"""),
      "export job must start in QUEUED")
    expect_failure("G23 restore must start in PREFLIGHT", lambda: db.execute("""INSERT INTO restore_jobs
      (id,business_id,source_manifest_checksum,status,started_at,initiated_by_user_id,created_at)
      VALUES ('restore-direct','biz-a','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','RUNNING',2,'user-a',1)"""),
      "restore job must start in PREFLIGHT")

    expect_failure("G14 rejects SAF URI as permanent storage path", lambda: db.execute("""INSERT INTO attachments
      (id,business_id,file_name,mime_type,file_size_bytes,storage_path,checksum_sha256,attachment_type,status,created_at)
      VALUES ('att-x','biz-a','x.jpg','image/jpeg',1,'content://provider/x','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','PHOTO','ACTIVE',1)"""),
      "G14 storage_path must be a normalized relative app-private path")
    expect_failure("G22 ATTACHMENT requires attachment_id", lambda: db.execute("""INSERT INTO backup_files
      (id,business_id,backup_job_id,attachment_id,file_category,file_path,file_size_bytes,checksum_sha256,encryption_version,created_at)
      VALUES ('bf-x','biz-a','missing',NULL,'ATTACHMENT','x',1,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,1)"""),
      "CHECK constraint failed")

    print("PASS G3 field validation, cross-period config freeze, identity, monotonicity, delete guard, and overflow sentinel")
    print("PASS focused negative tests + A11 defaults/PK + active audit actor")
    db.close()
    print("RESULT: PASS desktop SQLite structural + focused constraint validation")
    print("LIMITATION: no Room migration, Android SQLite-version, concurrency, filesystem, or physical-device validation.")

if __name__ == "__main__":
    main()
