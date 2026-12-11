-- DOC-047 — Domain B SQLite structural DDL contract (Room v6 -> v7)
-- Normative scope: B1-B4 and B6-B13 only. No B5/B14/B15.
-- This file is a SQL reference for the Room implementer, not a script to run on production.
-- All managed validation triggers must be installed by one canonical Kotlin installer
-- on both fresh-install and migration paths. Do not inline CHECK constraints that Room
-- cannot reproduce in its exported entity schema; enforce those rules with triggers
-- and transaction validation as specified in DOC-045/DOC-046.

PRAGMA foreign_keys = ON;

CREATE TABLE customers (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  customer_number TEXT NOT NULL,
  name TEXT NOT NULL,
  normalized_name TEXT NOT NULL,
  phone TEXT,
  normalized_phone TEXT,
  address TEXT,
  notes TEXT,
  status TEXT NOT NULL,
  credit_limit_amount INTEGER DEFAULT 0,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_customers_business_id_id ON customers(business_id,id);
CREATE UNIQUE INDEX ux_b_customers_customer_number ON customers(business_id,customer_number);
CREATE INDEX idx_b_customers_normalized_name ON customers(business_id,normalized_name,id);
CREATE INDEX idx_b_customers_normalized_phone ON customers(business_id,normalized_phone,id) WHERE normalized_phone IS NOT NULL;

CREATE TABLE customer_notes (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  customer_id TEXT NOT NULL,
  note_type TEXT NOT NULL,
  content TEXT NOT NULL,
  created_by_user_id TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  status TEXT NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,customer_id) REFERENCES customers(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,created_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_customer_notes_business_id_id ON customer_notes(business_id,id);
CREATE INDEX idx_b_customer_notes_customer_created ON customer_notes(business_id,customer_id,created_at DESC,id);

CREATE TABLE customer_preferences (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  customer_id TEXT NOT NULL,
  preference_key TEXT NOT NULL,
  preference_value TEXT NOT NULL,
  value_type TEXT NOT NULL,
  updated_by_user_id TEXT,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,customer_id) REFERENCES customers(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,updated_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_customer_preferences_business_id_id ON customer_preferences(business_id,id);
CREATE UNIQUE INDEX ux_b_customer_preferences_customer_key ON customer_preferences(business_id,customer_id,preference_key);

CREATE TABLE customer_follow_ups (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  customer_id TEXT NOT NULL,
  follow_up_type TEXT NOT NULL,
  description TEXT NOT NULL,
  due_at INTEGER,
  status TEXT NOT NULL,
  assigned_user_id TEXT,
  completed_at INTEGER,
  cancelled_at INTEGER,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,customer_id) REFERENCES customers(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,assigned_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_customer_follow_ups_business_id_id ON customer_follow_ups(business_id,id);
CREATE INDEX idx_b_customer_follow_ups_customer_created ON customer_follow_ups(business_id,customer_id,created_at DESC,id);
CREATE INDEX idx_b_customer_follow_ups_pending_due ON customer_follow_ups(business_id,status,due_at,id) WHERE status='PENDING';
CREATE INDEX idx_b_customer_follow_ups_assigned_due ON customer_follow_ups(business_id,assigned_user_id,status,due_at) WHERE assigned_user_id IS NOT NULL;

CREATE TABLE service_categories (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  name TEXT NOT NULL,
  code TEXT NOT NULL,
  description TEXT,
  sort_order INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_service_categories_business_id_id ON service_categories(business_id,id);
CREATE UNIQUE INDEX ux_b_service_categories_code ON service_categories(business_id,code);
CREATE INDEX idx_b_service_categories_status_order ON service_categories(business_id,status,sort_order,id);

CREATE TABLE services (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  category_id TEXT NOT NULL,
  service_code TEXT NOT NULL,
  name TEXT NOT NULL,
  unit_code TEXT NOT NULL,
  pricing_mode TEXT NOT NULL,
  base_price INTEGER NOT NULL,
  estimated_duration_minutes INTEGER,
  description TEXT,
  status TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,category_id) REFERENCES service_categories(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_services_business_id_id ON services(business_id,id);
CREATE UNIQUE INDEX ux_b_services_service_code ON services(business_id,service_code);
CREATE INDEX idx_b_services_category ON services(business_id,category_id);
CREATE INDEX idx_b_services_status_name ON services(business_id,status,name,id);

CREATE TABLE service_variants (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  service_id TEXT NOT NULL,
  variant_code TEXT NOT NULL,
  name TEXT NOT NULL,
  pricing_mode TEXT NOT NULL,
  fixed_price INTEGER,
  adjustment_type TEXT,
  adjustment_value INTEGER,
  minimum_weight_grams INTEGER,
  minimum_fee INTEGER,
  weight_rounding_mode TEXT NOT NULL,
  weight_rounding_increment_grams INTEGER,
  estimated_duration_minutes INTEGER,
  cutoff_time TEXT,
  status TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,service_id) REFERENCES services(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_service_variants_business_id_id ON service_variants(business_id,id);
CREATE UNIQUE INDEX ux_b_service_variants_business_service_id ON service_variants(business_id,service_id,id);
CREATE UNIQUE INDEX ux_b_service_variants_service_code ON service_variants(business_id,service_id,variant_code);

CREATE TABLE service_additional_fees (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  service_id TEXT,
  fee_code TEXT NOT NULL,
  name TEXT NOT NULL,
  applicability_scope TEXT NOT NULL,
  calculation_type TEXT NOT NULL,
  amount INTEGER,
  percentage_basis_points INTEGER,
  is_optional INTEGER NOT NULL,
  application_mode TEXT NOT NULL,
  description TEXT,
  status TEXT NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,service_id) REFERENCES services(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_service_additional_fees_business_id_id ON service_additional_fees(business_id,id);
CREATE INDEX idx_b_service_additional_fees_service ON service_additional_fees(business_id,service_id) WHERE service_id IS NOT NULL;
CREATE INDEX idx_b_service_additional_fees_status_scope_service ON service_additional_fees(business_id,status,applicability_scope,service_id);

CREATE TABLE orders (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  customer_id TEXT NOT NULL,
  order_number TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  payload_hash TEXT NOT NULL,
  order_status TEXT NOT NULL,
  payment_status TEXT NOT NULL,
  subtotal INTEGER NOT NULL,
  discount_total INTEGER NOT NULL,
  additional_fee_total INTEGER NOT NULL,
  grand_total INTEGER NOT NULL,
  estimated_completion_at INTEGER,
  actual_completed_at INTEGER,
  handed_over_at INTEGER,
  notes TEXT,
  created_by_user_id TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,customer_id) REFERENCES customers(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,created_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_orders_business_id_id ON orders(business_id,id);
CREATE UNIQUE INDEX ux_b_orders_order_number ON orders(business_id,order_number);
CREATE UNIQUE INDEX ux_b_orders_idempotency_key ON orders(business_id,idempotency_key);
CREATE INDEX idx_b_orders_customer_created ON orders(business_id,customer_id,created_at DESC,id);
CREATE INDEX idx_b_orders_status_created ON orders(business_id,order_status,created_at DESC,id);

CREATE TABLE order_items (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  order_id TEXT NOT NULL,
  service_id TEXT NOT NULL,
  service_name_snapshot TEXT NOT NULL,
  service_code_snapshot TEXT NOT NULL,
  unit_code_snapshot TEXT NOT NULL,
  variant_id TEXT,
  variant_name_snapshot TEXT,
  quantity INTEGER NOT NULL,
  actual_weight_grams INTEGER,
  billable_weight_grams INTEGER,
  unit_price INTEGER NOT NULL,
  base_price_snapshot INTEGER NOT NULL,
  pricing_formula_snapshot TEXT NOT NULL,
  line_subtotal INTEGER NOT NULL,
  line_discount INTEGER NOT NULL,
  line_additional_fee INTEGER NOT NULL,
  line_total INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,order_id) REFERENCES orders(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,service_id) REFERENCES services(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,service_id,variant_id) REFERENCES service_variants(business_id,service_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_order_items_business_id_id ON order_items(business_id,id);
CREATE UNIQUE INDEX ux_b_order_items_order_id_id ON order_items(business_id,order_id,id);
CREATE INDEX idx_b_order_items_service ON order_items(business_id,service_id,id);

CREATE TABLE order_adjustments (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  order_id TEXT NOT NULL,
  order_item_id TEXT,
  adjustment_type TEXT NOT NULL,
  calculation_type TEXT NOT NULL,
  calculation_value INTEGER NOT NULL,
  calculated_amount INTEGER NOT NULL,
  adjustment_direction TEXT,
  service_additional_fee_id TEXT,
  fee_code_snapshot TEXT,
  fee_name_snapshot TEXT,
  calculation_type_snapshot TEXT,
  calculation_value_snapshot INTEGER,
  calculation_base_amount_snapshot INTEGER,
  reason TEXT,
  approved_by_user_id TEXT,
  created_by_user_id TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,order_id) REFERENCES orders(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items(business_id,order_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,service_additional_fee_id) REFERENCES service_additional_fees(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,created_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_order_adjustments_business_id_id ON order_adjustments(business_id,id);
CREATE INDEX idx_b_order_adjustments_order_created ON order_adjustments(business_id,order_id,created_at,id);
CREATE INDEX idx_b_order_adjustments_order_item ON order_adjustments(business_id,order_id,order_item_id) WHERE order_item_id IS NOT NULL;

CREATE TABLE order_revisions (
  id TEXT NOT NULL PRIMARY KEY,
  business_id TEXT NOT NULL,
  order_id TEXT NOT NULL,
  revision_number INTEGER NOT NULL,
  revision_type TEXT NOT NULL,
  before_snapshot TEXT NOT NULL,
  after_snapshot TEXT NOT NULL,
  reason TEXT NOT NULL,
  created_by_user_id TEXT NOT NULL,
  approved_by_user_id TEXT,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (business_id) REFERENCES businesses(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,order_id) REFERENCES orders(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,created_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT,
  FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users(business_id,id) ON UPDATE NO ACTION ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_b_order_revisions_business_id_id ON order_revisions(business_id,id);
CREATE UNIQUE INDEX ux_b_order_revisions_order_revision ON order_revisions(business_id,order_id,revision_number);

-- Trigger installer contract (install identically on fresh v7 and upgraded v6):
-- 1) enum/non-empty/boolean/numeric/cross-column guards for B1-B12 per DOC-045/DOC-046.
-- 2) B4 status/timestamp consistency and PENDING -> COMPLETED/CANCELLED-only transitions.
-- 3) B13 BEFORE UPDATE and BEFORE DELETE triggers: RAISE(ABORT,'B13 append-only').
-- 4) Verify exact sqlite_master SQL for every managed trigger on open; fail closed on mismatch.
-- 5) B3 JSON parsing/canonicalization and B1 Unicode normalization are Kotlin validations;
--    do not depend on SQLite JSON1 or locale-specific SQL functions.
-- 6) Cross-row totals, minimum-one-item, idempotency, revision sequencing, approval,
--    G3 allocation and A6 audit are transaction-level invariants, not row CHECKs.
