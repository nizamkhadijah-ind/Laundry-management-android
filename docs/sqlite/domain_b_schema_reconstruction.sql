-- RECONSTRUCTED BASELINE — B
-- Source: DATA_DICTIONARY_FINAL.md + domain physical specification.
-- NOT the lost original DDL; constraints not represented below remain documented gaps.
PRAGMA foreign_keys = ON;

-- B1: customers
CREATE TABLE `customers` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_number` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `normalized_name` TEXT NOT NULL,
  `phone` TEXT,
  `normalized_phone` TEXT,
  `address` TEXT,
  `notes` TEXT,
  `status` TEXT NOT NULL,
  `credit_limit_amount` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,customer_number)
  ,CHECK (status IN ('ACTIVE','INACTIVE','ARCHIVED'))
  ,CHECK (credit_limit_amount>=0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B2: customer_notes
CREATE TABLE `customer_notes` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `note_type` TEXT NOT NULL,
  `content` TEXT NOT NULL,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (note_type IN ('GENERAL','SERVICE','COMPLAINT','OTHER'))
  ,CHECK (status IN ('ACTIVE','ARCHIVED'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B3: customer_preferences
CREATE TABLE `customer_preferences` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `preference_key` TEXT NOT NULL,
  `preference_value` TEXT NOT NULL,
  `value_type` TEXT NOT NULL,
  `updated_by_user_id` TEXT,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (value_type IN ('STRING','NUMBER','BOOLEAN','JSON'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,updated_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B4: customer_follow_ups
CREATE TABLE `customer_follow_ups` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `follow_up_type` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `due_at` INTEGER,
  `status` TEXT NOT NULL,
  `assigned_user_id` TEXT,
  `completed_at` INTEGER,
  `cancelled_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (status IN ('PENDING','COMPLETED','CANCELLED','OVERDUE'))
  ,CHECK (completed_at IS NULL OR completed_at>=created_at)
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,assigned_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B5: customer_consents
CREATE TABLE `customer_consents` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `consent_type` TEXT NOT NULL,
  `consent_status` TEXT NOT NULL,
  `source` TEXT NOT NULL,
  `recorded_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  `notes` TEXT,
  UNIQUE (`business_id`, `id`)
  ,CHECK (consent_type IN ('MARKETING','MEMBERSHIP','OTHER'))
  ,CHECK (consent_status IN ('GRANTED','REVOKED'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,recorded_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B6: service_categories
CREATE TABLE `service_categories` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `code` TEXT NOT NULL,
  `description` TEXT,
  `sort_order` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,code)
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,CHECK (length(trim(name))>0 AND length(trim(code))>0)
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B7: services
CREATE TABLE `services` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `category_id` TEXT NOT NULL,
  `service_code` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `unit_code` TEXT NOT NULL,
  `pricing_mode` TEXT NOT NULL,
  `base_price` INTEGER NOT NULL,
  `estimated_duration_minutes` INTEGER,
  `description` TEXT,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,service_code)
  ,CHECK (unit_code IN ('KG','PCS','PAIR','ITEM'))
  ,CHECK (pricing_mode IN ('FIXED','PER_UNIT','PER_WEIGHT'))
  ,CHECK (base_price>=0)
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id,category_id) REFERENCES service_categories (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B8: service_variants
CREATE TABLE `service_variants` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `variant_code` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `pricing_mode` TEXT NOT NULL,
  `fixed_price` INTEGER,
  `adjustment_type` TEXT NOT NULL,
  `adjustment_value` INTEGER,
  `minimum_weight_grams` INTEGER,
  `minimum_fee` INTEGER,
  `weight_rounding_mode` TEXT NOT NULL,
  `weight_rounding_increment_grams` INTEGER,
  `estimated_duration_minutes` INTEGER,
  `cutoff_time` TEXT,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,service_id,variant_code)
  ,UNIQUE (business_id,service_id,id)
  ,CHECK (pricing_mode IN ('FIXED','ADJUSTMENT'))
  ,CHECK (adjustment_type IN ('NONE','FIXED','PERCENTAGE'))
  ,CHECK (fixed_price IS NULL OR fixed_price>=0)
  ,CHECK (adjustment_value IS NULL OR adjustment_value>=0)
  ,CHECK (minimum_weight_grams IS NULL OR minimum_weight_grams>=0)
  ,CHECK (minimum_fee IS NULL OR minimum_fee>=0)
  ,CHECK (weight_rounding_increment_grams IS NULL OR weight_rounding_increment_grams>0)
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id,service_id) REFERENCES services (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B9: service_additional_fees
CREATE TABLE `service_additional_fees` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `service_id` TEXT,
  `fee_code` TEXT NOT NULL,
  `name` TEXT NOT NULL,
  `applicability_scope` TEXT NOT NULL,
  `calculation_type` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `percentage_basis_points` INTEGER NOT NULL,
  `is_optional` INTEGER NOT NULL,
  `application_mode` TEXT NOT NULL,
  `description` TEXT,
  `status` TEXT NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (applicability_scope IN ('SERVICE_ITEM','ORDER'))
  ,CHECK (calculation_type IN ('FIXED','PER_UNIT','PERCENTAGE'))
  ,CHECK (amount>=0 AND percentage_basis_points>=0)
  ,CHECK (is_optional IN (0,1))
  ,CHECK (application_mode IN ('AUTO','MANUAL'))
  ,CHECK ((calculation_type IN ('FIXED','PER_UNIT') AND amount>=0) OR (calculation_type='PERCENTAGE' AND percentage_basis_points>=0))
  ,FOREIGN KEY (business_id,service_id) REFERENCES services (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B10: orders
CREATE TABLE `orders` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `order_number` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `payload_hash` TEXT NOT NULL,
  `order_status` TEXT NOT NULL,
  `payment_status` TEXT NOT NULL,
  `subtotal` INTEGER NOT NULL,
  `discount_total` INTEGER NOT NULL,
  `additional_fee_total` INTEGER NOT NULL,
  `grand_total` INTEGER NOT NULL,
  `estimated_completion_at` INTEGER,
  `actual_completed_at` INTEGER,
  `handed_over_at` INTEGER,
  `notes` TEXT,
  `created_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,order_number)
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (order_status IN ('RECEIVED','IN_PROGRESS','READY_FOR_HANDOVER','PARTIALLY_HANDED_OVER','HANDED_OVER','CANCELLED'))
  ,CHECK (payment_status IN ('UNPAID','PARTIAL','PAID'))
  ,CHECK (subtotal>=0 AND discount_total>=0 AND additional_fee_total>=0 AND grand_total>=0)
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B11: order_items
CREATE TABLE `order_items` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `service_name_snapshot` TEXT NOT NULL,
  `service_code_snapshot` TEXT NOT NULL,
  `unit_code_snapshot` TEXT NOT NULL,
  `variant_id` TEXT,
  `variant_name_snapshot` TEXT,
  `quantity` INTEGER NOT NULL,
  `actual_weight_grams` INTEGER,
  `billable_weight_grams` INTEGER,
  `unit_price` INTEGER NOT NULL,
  `base_price_snapshot` INTEGER NOT NULL,
  `pricing_formula_snapshot` TEXT NOT NULL,
  `line_subtotal` INTEGER NOT NULL,
  `line_discount` INTEGER NOT NULL,
  `line_additional_fee` INTEGER NOT NULL,
  `line_total` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,order_id,id)
  ,UNIQUE (business_id,order_id,id)
  ,CHECK (quantity>0)
  ,CHECK (actual_weight_grams IS NULL OR actual_weight_grams>=0)
  ,CHECK (billable_weight_grams IS NULL OR billable_weight_grams>=0)
  ,CHECK (unit_code_snapshot IN ('KG','PCS','PAIR','ITEM'))
  ,CHECK (unit_price>=0 AND base_price_snapshot>=0 AND line_subtotal>=0 AND line_discount>=0 AND line_additional_fee>=0 AND line_total>=0)
  ,CHECK ((variant_id IS NULL AND variant_name_snapshot IS NULL) OR (variant_id IS NOT NULL AND variant_name_snapshot IS NOT NULL))
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,service_id) REFERENCES services (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,service_id,variant_id) REFERENCES service_variants (business_id,service_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B12: order_adjustments
CREATE TABLE `order_adjustments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `order_item_id` TEXT,
  `adjustment_type` TEXT NOT NULL,
  `calculation_type` TEXT NOT NULL,
  `calculation_value` INTEGER NOT NULL,
  `calculated_amount` INTEGER NOT NULL,
  `adjustment_direction` TEXT NOT NULL,
  `service_additional_fee_id` TEXT,
  `fee_code_snapshot` TEXT,
  `fee_name_snapshot` TEXT,
  `calculation_type_snapshot` TEXT,
  `calculation_value_snapshot` INTEGER,
  `calculation_base_amount_snapshot` INTEGER,
  `reason` TEXT,
  `approved_by_user_id` TEXT,
  `created_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,CHECK (adjustment_type IN ('DISCOUNT','ADDITIONAL_FEE','PRICE_CORRECTION'))
  ,CHECK (calculation_type IN ('FIXED','PERCENTAGE'))
  ,CHECK (calculation_value>=0 AND calculated_amount>=0)
  ,CHECK (adjustment_direction IN ('ADD','DEDUCT'))
  ,CHECK ((adjustment_type='DISCOUNT' AND adjustment_direction='DEDUCT') OR (adjustment_type='ADDITIONAL_FEE' AND adjustment_direction='ADD') OR adjustment_type='PRICE_CORRECTION')
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B13: order_revisions
CREATE TABLE `order_revisions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `revision_number` INTEGER NOT NULL,
  `revision_type` TEXT NOT NULL,
  `before_snapshot` TEXT NOT NULL,
  `after_snapshot` TEXT NOT NULL,
  `reason` TEXT NOT NULL,
  `created_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,order_id,revision_number)
  ,CHECK (revision_number>0)
  ,CHECK (revision_type IN ('EDIT','PRICE_CHANGE','CANCEL','OTHER'))
  ,CHECK (length(trim(reason))>0)
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B14: order_work_groups
CREATE TABLE `order_work_groups` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `group_name` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,order_id,id)
  ,UNIQUE (business_id,order_id,id)
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- B15: order_work_group_items
CREATE TABLE `order_work_group_items` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `work_group_id` TEXT NOT NULL,
  `order_item_id` TEXT NOT NULL,
  `allocated_quantity` INTEGER NOT NULL,
  `allocation_unit_code_snapshot` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,work_group_id,order_item_id)
  ,CHECK (allocated_quantity>0)
  ,FOREIGN KEY (business_id,order_id,work_group_id) REFERENCES order_work_groups (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id,order_item_id) REFERENCES order_items (business_id,order_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- Indexes and DB-enforced invariants derived from the domain contracts.
CREATE INDEX ix_customers_search_name ON customers(business_id,normalized_name);
CREATE INDEX ix_customers_search_phone ON customers(business_id,normalized_phone);
CREATE INDEX ix_orders_status_created ON orders(business_id,order_status,created_at);
CREATE INDEX ix_orders_customer_created ON orders(business_id,customer_id,created_at);
CREATE INDEX ix_customer_followups_status_due ON customer_follow_ups(business_id,status,due_at);
CREATE INDEX ix_order_items_order ON order_items(business_id,order_id);
CREATE INDEX ix_order_adjustments_item ON order_adjustments(business_id,order_id,order_item_id);
CREATE TRIGGER trg_customer_consents_no_update BEFORE UPDATE ON customer_consents BEGIN SELECT RAISE(ABORT,'customer_consents is append-only'); END;
CREATE TRIGGER trg_customer_consents_no_delete BEFORE DELETE ON customer_consents BEGIN SELECT RAISE(ABORT,'customer_consents is append-only'); END;
CREATE TRIGGER trg_order_revisions_no_update BEFORE UPDATE ON order_revisions BEGIN SELECT RAISE(ABORT,'order_revisions is append-only'); END;
CREATE TRIGGER trg_order_revisions_no_delete BEFORE DELETE ON order_revisions BEGIN SELECT RAISE(ABORT,'order_revisions is append-only'); END;

CREATE UNIQUE INDEX ux_b10_order_idempotency ON orders(business_id,idempotency_key);
CREATE TRIGGER trg_b15_allocation_limit BEFORE INSERT ON order_work_group_items
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_quantity) FROM order_work_group_items WHERE business_id=NEW.business_id AND order_item_id=NEW.order_item_id),0)+NEW.allocated_quantity >
   (SELECT CASE WHEN unit_code_snapshot='KG' THEN COALESCE(actual_weight_grams,0) ELSE quantity END FROM order_items WHERE business_id=NEW.business_id AND id=NEW.order_item_id)
 THEN RAISE(ABORT,'work group allocation exceeds item quantity') END;
END;

CREATE TRIGGER trg_b15_allocation_limit_update BEFORE UPDATE OF allocated_quantity,order_item_id ON order_work_group_items
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_quantity) FROM order_work_group_items WHERE business_id=NEW.business_id AND order_item_id=NEW.order_item_id AND id<>OLD.id),0)+NEW.allocated_quantity >
   (SELECT CASE WHEN unit_code_snapshot='KG' THEN COALESCE(actual_weight_grams,0) ELSE quantity END FROM order_items WHERE business_id=NEW.business_id AND id=NEW.order_item_id)
 THEN RAISE(ABORT,'work group allocation exceeds item quantity') END;
END;
