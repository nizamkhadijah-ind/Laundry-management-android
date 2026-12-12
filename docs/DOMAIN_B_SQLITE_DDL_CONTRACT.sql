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


-- Executable row guards. The installer must install these exact statements on fresh v7 and migration v6->v7.
CREATE TRIGGER trg_b_customers_insert_guard BEFORE INSERT ON customers
WHEN NEW.customer_number IS NULL OR length(trim(NEW.customer_number))=0 OR NEW.name IS NULL OR length(trim(NEW.name))=0 OR NEW.normalized_name IS NULL OR length(trim(NEW.normalized_name))=0 OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR (NEW.credit_limit_amount IS NOT NULL AND NEW.credit_limit_amount<0) OR ((NEW.phone IS NULL) != (NEW.normalized_phone IS NULL))
BEGIN SELECT RAISE(ABORT, 'customer invariant'); END;

CREATE TRIGGER trg_b_customers_update_guard BEFORE UPDATE ON customers
WHEN NEW.customer_number IS NULL OR length(trim(NEW.customer_number))=0 OR NEW.name IS NULL OR length(trim(NEW.name))=0 OR NEW.normalized_name IS NULL OR length(trim(NEW.normalized_name))=0 OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR (NEW.credit_limit_amount IS NOT NULL AND NEW.credit_limit_amount<0) OR ((NEW.phone IS NULL) != (NEW.normalized_phone IS NULL))
BEGIN SELECT RAISE(ABORT, 'customer invariant'); END;

CREATE TRIGGER trg_b_customer_notes_insert_guard BEFORE INSERT ON customer_notes
WHEN NEW.note_type NOT IN ('GENERAL','SERVICE','COMPLAINT','OTHER') OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR length(trim(NEW.content))=0
BEGIN SELECT RAISE(ABORT, 'customer note invariant'); END;

CREATE TRIGGER trg_b_customer_notes_update_guard BEFORE UPDATE ON customer_notes
WHEN NEW.note_type NOT IN ('GENERAL','SERVICE','COMPLAINT','OTHER') OR NEW.status NOT IN ('ACTIVE','ARCHIVED') OR length(trim(NEW.content))=0
BEGIN SELECT RAISE(ABORT, 'customer note invariant'); END;

CREATE TRIGGER trg_b_customer_preferences_insert_guard BEFORE INSERT ON customer_preferences
WHEN length(trim(NEW.preference_key))=0 OR NEW.value_type NOT IN ('STRING','INTEGER','BOOLEAN','JSON') OR length(CAST(NEW.preference_value AS BLOB))>4096 OR (NEW.value_type='BOOLEAN' AND NEW.preference_value NOT IN ('true','false'))
BEGIN SELECT RAISE(ABORT, 'customer preference invariant'); END;

CREATE TRIGGER trg_b_customer_preferences_update_guard BEFORE UPDATE ON customer_preferences
WHEN length(trim(NEW.preference_key))=0 OR NEW.value_type NOT IN ('STRING','INTEGER','BOOLEAN','JSON') OR length(CAST(NEW.preference_value AS BLOB))>4096 OR (NEW.value_type='BOOLEAN' AND NEW.preference_value NOT IN ('true','false'))
BEGIN SELECT RAISE(ABORT, 'customer preference invariant'); END;

CREATE TRIGGER trg_b_customer_follow_ups_insert_guard BEFORE INSERT ON customer_follow_ups
WHEN NEW.follow_up_type NOT IN ('SERVICE','COMPLAINT','PAYMENT','OTHER') OR NEW.status NOT IN ('PENDING','COMPLETED','CANCELLED') OR (NEW.status='PENDING' AND (NEW.completed_at IS NOT NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='COMPLETED' AND (NEW.completed_at IS NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='CANCELLED' AND (NEW.cancelled_at IS NULL OR NEW.completed_at IS NOT NULL))
BEGIN SELECT RAISE(ABORT, 'follow-up invariant'); END;

CREATE TRIGGER trg_b_customer_follow_ups_update_guard BEFORE UPDATE ON customer_follow_ups
WHEN NEW.follow_up_type NOT IN ('SERVICE','COMPLAINT','PAYMENT','OTHER') OR NEW.status NOT IN ('PENDING','COMPLETED','CANCELLED') OR (NEW.status='PENDING' AND (NEW.completed_at IS NOT NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='COMPLETED' AND (NEW.completed_at IS NULL OR NEW.cancelled_at IS NOT NULL)) OR (NEW.status='CANCELLED' AND (NEW.cancelled_at IS NULL OR NEW.completed_at IS NOT NULL))
BEGIN SELECT RAISE(ABORT, 'follow-up invariant'); END;

CREATE TRIGGER trg_b_service_categories_insert_guard BEFORE INSERT ON service_categories
WHEN length(trim(NEW.name))=0 OR length(trim(NEW.code))=0 OR NEW.sort_order<0 OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service category invariant'); END;

CREATE TRIGGER trg_b_service_categories_update_guard BEFORE UPDATE ON service_categories
WHEN length(trim(NEW.name))=0 OR length(trim(NEW.code))=0 OR NEW.sort_order<0 OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service category invariant'); END;

CREATE TRIGGER trg_b_services_insert_guard BEFORE INSERT ON services
WHEN length(trim(NEW.service_code))=0 OR length(trim(NEW.name))=0 OR NEW.unit_code NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.pricing_mode NOT IN ('PER_WEIGHT','PER_UNIT','FIXED') OR NEW.base_price<0 OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service invariant'); END;

CREATE TRIGGER trg_b_services_update_guard BEFORE UPDATE ON services
WHEN length(trim(NEW.service_code))=0 OR length(trim(NEW.name))=0 OR NEW.unit_code NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.pricing_mode NOT IN ('PER_WEIGHT','PER_UNIT','FIXED') OR NEW.base_price<0 OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service invariant'); END;

CREATE TRIGGER trg_b_service_variants_insert_guard BEFORE INSERT ON service_variants
WHEN length(trim(NEW.variant_code))=0 OR length(trim(NEW.name))=0 OR NEW.pricing_mode NOT IN ('FIXED_PRICE','PRICE_ADJUSTMENT') OR (NEW.pricing_mode='FIXED_PRICE' AND (NEW.fixed_price IS NULL OR NEW.fixed_price<0 OR NEW.adjustment_type IS NOT NULL OR NEW.adjustment_value IS NOT NULL)) OR (NEW.pricing_mode='PRICE_ADJUSTMENT' AND (NEW.fixed_price IS NOT NULL OR NEW.adjustment_type IS NULL OR NEW.adjustment_type NOT IN ('FIXED_AMOUNT','PERCENTAGE') OR NEW.adjustment_value IS NULL OR NEW.adjustment_value<0)) OR (NEW.minimum_weight_grams IS NOT NULL AND NEW.minimum_weight_grams<0) OR (NEW.minimum_fee IS NOT NULL AND NEW.minimum_fee<0) OR NEW.weight_rounding_mode NOT IN ('NONE','UP','DOWN','NEAREST') OR (NEW.weight_rounding_mode='NONE' AND NEW.weight_rounding_increment_grams IS NOT NULL) OR (NEW.weight_rounding_mode IN ('UP','DOWN','NEAREST') AND (NEW.weight_rounding_increment_grams IS NULL OR NEW.weight_rounding_increment_grams<=0)) OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR (NEW.cutoff_time IS NOT NULL AND (length(NEW.cutoff_time)<>5 OR substr(NEW.cutoff_time,3,1)<>':' OR substr(NEW.cutoff_time,1,2) NOT BETWEEN '00' AND '23' OR substr(NEW.cutoff_time,4,2) NOT BETWEEN '00' AND '59')) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service variant invariant'); END;

CREATE TRIGGER trg_b_service_variants_update_guard BEFORE UPDATE ON service_variants
WHEN length(trim(NEW.variant_code))=0 OR length(trim(NEW.name))=0 OR NEW.pricing_mode NOT IN ('FIXED_PRICE','PRICE_ADJUSTMENT') OR (NEW.pricing_mode='FIXED_PRICE' AND (NEW.fixed_price IS NULL OR NEW.fixed_price<0 OR NEW.adjustment_type IS NOT NULL OR NEW.adjustment_value IS NOT NULL)) OR (NEW.pricing_mode='PRICE_ADJUSTMENT' AND (NEW.fixed_price IS NOT NULL OR NEW.adjustment_type IS NULL OR NEW.adjustment_type NOT IN ('FIXED_AMOUNT','PERCENTAGE') OR NEW.adjustment_value IS NULL OR NEW.adjustment_value<0)) OR (NEW.minimum_weight_grams IS NOT NULL AND NEW.minimum_weight_grams<0) OR (NEW.minimum_fee IS NOT NULL AND NEW.minimum_fee<0) OR NEW.weight_rounding_mode NOT IN ('NONE','UP','DOWN','NEAREST') OR (NEW.weight_rounding_mode='NONE' AND NEW.weight_rounding_increment_grams IS NOT NULL) OR (NEW.weight_rounding_mode IN ('UP','DOWN','NEAREST') AND (NEW.weight_rounding_increment_grams IS NULL OR NEW.weight_rounding_increment_grams<=0)) OR (NEW.estimated_duration_minutes IS NOT NULL AND NEW.estimated_duration_minutes<=0) OR (NEW.cutoff_time IS NOT NULL AND (length(NEW.cutoff_time)<>5 OR substr(NEW.cutoff_time,3,1)<>':' OR substr(NEW.cutoff_time,1,2) NOT BETWEEN '00' AND '23' OR substr(NEW.cutoff_time,4,2) NOT BETWEEN '00' AND '59')) OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'service variant invariant'); END;

CREATE TRIGGER trg_b_service_additional_fees_insert_guard BEFORE INSERT ON service_additional_fees
WHEN length(trim(NEW.fee_code))=0 OR length(trim(NEW.name))=0 OR NEW.applicability_scope NOT IN ('SERVICE_ITEM','ORDER') OR (NEW.applicability_scope='ORDER' AND NEW.service_id IS NOT NULL) OR NEW.calculation_type NOT IN ('FIXED','PER_UNIT','PERCENTAGE') OR (NEW.calculation_type IN ('FIXED','PER_UNIT') AND (NEW.amount IS NULL OR NEW.amount<0 OR NEW.percentage_basis_points IS NOT NULL)) OR (NEW.calculation_type='PERCENTAGE' AND (NEW.amount IS NOT NULL OR NEW.percentage_basis_points IS NULL OR NEW.percentage_basis_points<0)) OR NEW.is_optional NOT IN (0,1) OR NEW.application_mode NOT IN ('MANUAL','AUTOMATIC') OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'additional fee invariant'); END;

CREATE TRIGGER trg_b_service_additional_fees_update_guard BEFORE UPDATE ON service_additional_fees
WHEN length(trim(NEW.fee_code))=0 OR length(trim(NEW.name))=0 OR NEW.applicability_scope NOT IN ('SERVICE_ITEM','ORDER') OR (NEW.applicability_scope='ORDER' AND NEW.service_id IS NOT NULL) OR NEW.calculation_type NOT IN ('FIXED','PER_UNIT','PERCENTAGE') OR (NEW.calculation_type IN ('FIXED','PER_UNIT') AND (NEW.amount IS NULL OR NEW.amount<0 OR NEW.percentage_basis_points IS NOT NULL)) OR (NEW.calculation_type='PERCENTAGE' AND (NEW.amount IS NOT NULL OR NEW.percentage_basis_points IS NULL OR NEW.percentage_basis_points<0)) OR NEW.is_optional NOT IN (0,1) OR NEW.application_mode NOT IN ('MANUAL','AUTOMATIC') OR NEW.status NOT IN ('ACTIVE','INACTIVE')
BEGIN SELECT RAISE(ABORT, 'additional fee invariant'); END;

CREATE TRIGGER trg_b_orders_insert_guard BEFORE INSERT ON orders
WHEN length(trim(NEW.order_number))=0 OR length(trim(NEW.idempotency_key))=0 OR NEW.order_status NOT IN ('RECEIVED','IN_PROGRESS','READY_FOR_HANDOVER','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED') OR NEW.payment_status NOT IN ('UNPAID','PARTIAL','PAID') OR NEW.subtotal<0 OR NEW.discount_total<0 OR NEW.additional_fee_total<0 OR NEW.grand_total<0 OR (NEW.subtotal-NEW.discount_total+NEW.additional_fee_total)<>NEW.grand_total OR length(NEW.payload_hash)<>64 OR NEW.payload_hash GLOB '*[^0-9A-Fa-f]*'
BEGIN SELECT RAISE(ABORT, 'order invariant'); END;

CREATE TRIGGER trg_b_orders_update_guard BEFORE UPDATE ON orders
WHEN NEW.order_status NOT IN ('RECEIVED','IN_PROGRESS','READY_FOR_HANDOVER','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED') OR NEW.payment_status NOT IN ('UNPAID','PARTIAL','PAID') OR NEW.subtotal<0 OR NEW.discount_total<0 OR NEW.additional_fee_total<0 OR NEW.grand_total<0 OR (NEW.subtotal-NEW.discount_total+NEW.additional_fee_total)<>NEW.grand_total OR length(NEW.payload_hash)<>64 OR NEW.payload_hash GLOB '*[^0-9A-Fa-f]*'
BEGIN SELECT RAISE(ABORT, 'order invariant'); END;

CREATE TRIGGER trg_b_order_items_insert_guard BEFORE INSERT ON order_items
WHEN NEW.unit_code_snapshot NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.quantity<=0 OR NEW.unit_price<0 OR NEW.base_price_snapshot<0 OR NEW.line_subtotal<0 OR NEW.line_discount<0 OR NEW.line_additional_fee<0 OR NEW.line_total<0 OR (NEW.unit_code_snapshot='KG' AND ((NEW.actual_weight_grams IS NOT NULL AND NEW.actual_weight_grams<=0) OR (NEW.billable_weight_grams IS NOT NULL AND NEW.billable_weight_grams<=0))) OR (NEW.unit_code_snapshot<>'KG' AND (NEW.actual_weight_grams IS NOT NULL OR NEW.billable_weight_grams IS NOT NULL))
BEGIN SELECT RAISE(ABORT, 'order item invariant'); END;

CREATE TRIGGER trg_b_order_items_update_guard BEFORE UPDATE ON order_items
WHEN NEW.unit_code_snapshot NOT IN ('KG','PCS','PAIR','ITEM') OR NEW.quantity<=0 OR NEW.unit_price<0 OR NEW.base_price_snapshot<0 OR NEW.line_subtotal<0 OR NEW.line_discount<0 OR NEW.line_additional_fee<0 OR NEW.line_total<0 OR (NEW.unit_code_snapshot='KG' AND ((NEW.actual_weight_grams IS NOT NULL AND NEW.actual_weight_grams<=0) OR (NEW.billable_weight_grams IS NOT NULL AND NEW.billable_weight_grams<=0))) OR (NEW.unit_code_snapshot<>'KG' AND (NEW.actual_weight_grams IS NOT NULL OR NEW.billable_weight_grams IS NOT NULL))
BEGIN SELECT RAISE(ABORT, 'order item invariant'); END;

CREATE TRIGGER trg_b_order_adjustments_insert_guard BEFORE INSERT ON order_adjustments
WHEN NEW.adjustment_type NOT IN ('DISCOUNT','ADDITIONAL_FEE','PRICE_CORRECTION') OR NEW.calculation_type NOT IN ('FIXED','PERCENTAGE') OR NEW.calculation_value<0 OR NEW.calculated_amount<0 OR (NEW.adjustment_type='DISCOUNT' AND NEW.adjustment_direction IS NOT 'DEDUCT') OR (NEW.adjustment_type='ADDITIONAL_FEE' AND NEW.adjustment_direction IS NOT 'ADD') OR (NEW.adjustment_type='PRICE_CORRECTION' AND (NEW.adjustment_direction IS NULL OR NEW.adjustment_direction NOT IN ('ADD','DEDUCT') OR NEW.reason IS NULL OR length(trim(NEW.reason))=0))
BEGIN SELECT RAISE(ABORT, 'order adjustment invariant'); END;

CREATE TRIGGER trg_b_order_adjustments_update_guard BEFORE UPDATE ON order_adjustments
WHEN NEW.adjustment_type NOT IN ('DISCOUNT','ADDITIONAL_FEE','PRICE_CORRECTION') OR NEW.calculation_type NOT IN ('FIXED','PERCENTAGE') OR NEW.calculation_value<0 OR NEW.calculated_amount<0 OR (NEW.adjustment_type='DISCOUNT' AND NEW.adjustment_direction IS NOT 'DEDUCT') OR (NEW.adjustment_type='ADDITIONAL_FEE' AND NEW.adjustment_direction IS NOT 'ADD') OR (NEW.adjustment_type='PRICE_CORRECTION' AND (NEW.adjustment_direction IS NULL OR NEW.adjustment_direction NOT IN ('ADD','DEDUCT') OR NEW.reason IS NULL OR length(trim(NEW.reason))=0))
BEGIN SELECT RAISE(ABORT, 'order adjustment invariant'); END;

CREATE TRIGGER trg_b_order_revisions_insert_guard BEFORE INSERT ON order_revisions
WHEN NEW.revision_number<=0 OR NEW.revision_type NOT IN ('EDIT','PRICE_CHANGE','CANCEL','OTHER') OR length(trim(NEW.reason))=0
BEGIN SELECT RAISE(ABORT, 'order revision invariant'); END;

CREATE TRIGGER trg_b_order_revisions_update_guard BEFORE UPDATE ON order_revisions
WHEN NEW.revision_number<=0 OR NEW.revision_type NOT IN ('EDIT','PRICE_CHANGE','CANCEL','OTHER') OR length(trim(NEW.reason))=0
BEGIN SELECT RAISE(ABORT, 'order revision invariant'); END;

CREATE TRIGGER trg_b_customer_follow_ups_update_transition
BEFORE UPDATE ON customer_follow_ups
WHEN OLD.status IN ('COMPLETED','CANCELLED')
  AND (NEW.status<>OLD.status OR NEW.completed_at IS NOT OLD.completed_at OR NEW.cancelled_at IS NOT OLD.cancelled_at)
BEGIN SELECT RAISE(ABORT, 'follow-up terminal state cannot be reopened or rewritten'); END;

CREATE TRIGGER trg_b_order_revisions_no_update
BEFORE UPDATE ON order_revisions
BEGIN SELECT RAISE(ABORT, 'B13 append-only'); END;

CREATE TRIGGER trg_b_order_revisions_no_delete
BEFORE DELETE ON order_revisions
BEGIN SELECT RAISE(ABORT, 'B13 append-only'); END;

-- DEC-139 MIGRATION BOUNDARY (12 Dec 2026):
-- This file remains the executable historical Room v7 / v6->v7 DDL contract.
-- Do NOT edit the existing NOT NULL customer_number definition/guards here to
-- simulate the future nullable target; v7 and its migration history are immutable.
-- A separately approved future Domain B migration must make customer_number
-- nullable, reject blank strings, retain UNIQUE(business_id, customer_number)
-- (multiple NULLs allowed), and enforce Owner-only assignment/change plus audit.
-- That migration is NOT part of G3 v7->v8. See DEC-139 and Domain B addenda.
