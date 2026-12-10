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

    db.execute("""INSERT INTO businesses
      (id,business_name,owner_name,business_status,registration_status,business_timezone,created_at,updated_at)
      VALUES ('biz-a','Laundry A','Owner A','ACTIVE','LOCAL_ONLY','Asia/Jakarta',1,1)""")
    db.execute("""INSERT INTO businesses
      (id,business_name,owner_name,business_status,registration_status,business_timezone,created_at,updated_at)
      VALUES ('biz-b','Laundry B','Owner B','ACTIVE','LOCAL_ONLY','Asia/Jakarta',1,1)""")
    db.execute("""INSERT INTO users
      (id,business_id,display_name,pin_hash,pin_salt,role,status,created_at,must_change_pin)
      VALUES ('user-a','biz-a','Owner','hash','salt','OWNER','ACTIVE',1,0)""")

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
    expect_failure("C15 exact-one-source CHECK", lambda: db.execute("""INSERT INTO rework_jobs
      (id,business_id,order_id,order_item_id,incident_id,source_quality_check_id,rework_type,description,status,created_by_user_id)
      VALUES ('rw-x','biz-a','order-a','item-a',NULL,NULL,'REWASH','test','PENDING','user-a')"""),
      "CHECK constraint failed")
    expect_failure("C5 task target exclusivity CHECK", lambda: db.execute("""INSERT INTO tasks
      (id,business_id,task_code,title,task_type,task_scope,order_id,order_item_id,priority,status,created_by_user_id,created_at,updated_at)
      VALUES ('task-x','biz-a','T-1','Task','PRODUCTION','ORDER_ITEM','order-a','item-a','NORMAL','PENDING','user-a',1,1)"""),
      "CHECK constraint failed")

    expect_failure("D7 exactly-one-source CHECK", lambda: db.execute("""INSERT INTO financial_transactions
      (id,business_id,transaction_type,amount,direction,status,idempotency_key,created_at)
      VALUES ('ft-x','biz-a','PAYMENT',100,'IN','POSTED','ft-idem',1)"""),
      "CHECK constraint failed")
    expect_failure("D21 rejects same source/destination account", lambda: db.execute("""INSERT INTO account_transfers
      (id,business_id,transfer_number,from_account_id,to_account_id,transfer_amount,transfer_fee,transfer_status,transferred_by,created_at,idempotency_key)
      VALUES ('tr-x','biz-a','T-1','same','same',100,0,'PENDING','user-a',1,'tr-idem')"""),
      "CHECK constraint failed")

    expect_failure("G14 rejects SAF URI as permanent storage path", lambda: db.execute("""INSERT INTO attachments
      (id,business_id,file_name,mime_type,file_size_bytes,storage_path,checksum_sha256,attachment_type,status,created_at)
      VALUES ('att-x','biz-a','x.jpg','image/jpeg',1,'content://provider/x','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','PHOTO','ACTIVE',1)"""),
      "CHECK constraint failed")
    expect_failure("G22 ATTACHMENT requires attachment_id", lambda: db.execute("""INSERT INTO backup_files
      (id,business_id,backup_job_id,attachment_id,file_category,file_path,file_size_bytes,checksum_sha256,encryption_version,created_at)
      VALUES ('bf-x','biz-a','missing',NULL,'ATTACHMENT','x',1,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,1)"""),
      "CHECK constraint failed")

    print("PASS focused negative tests")
    db.close()
    print("RESULT: PASS desktop SQLite structural + focused constraint validation")
    print("LIMITATION: no Room migration, Android SQLite-version, concurrency, filesystem, or physical-device validation.")

if __name__ == "__main__":
    main()
