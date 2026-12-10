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
);
