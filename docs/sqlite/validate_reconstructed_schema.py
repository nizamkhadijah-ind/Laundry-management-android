#!/usr/bin/env python3
"""Syntax/count smoke validator for reconstructed local SQLite DDL.

This intentionally does NOT claim FK/trigger/business-rule validation.
Run from repository root:
  python3 docs/sqlite/validate_reconstructed_schema.py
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

def main():
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    observed = {}
    for filename, expected in FILES:
        path = ROOT / filename
        sql = path.read_text(encoding="utf-8")
        db.executescript(sql)
        count = db.execute(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
        ).fetchone()[0]
        delta = count - sum(observed.values())
        observed[filename] = delta
        if delta != expected:
            raise SystemExit(f"FAIL {filename}: expected {expected} new tables, got {delta}")
        print(f"PASS syntax/table count: {filename}: {delta}")
    total = sum(observed.values())
    if total != EXPECTED_TOTAL:
        raise SystemExit(f"FAIL total: expected {EXPECTED_TOTAL}, got {total}")
    print(f"PASS total tables: {total}")
    print("LIMITATION: this validator does not establish FK, index, trigger, or business-rule correctness.")
    db.close()

if __name__ == "__main__":
    main()
