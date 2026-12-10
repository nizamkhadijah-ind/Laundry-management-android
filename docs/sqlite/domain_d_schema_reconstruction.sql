-- RECONSTRUCTED BASELINE — D
-- Source: DATA_DICTIONARY_FINAL.md + domain physical specification.
-- NOT the lost original DDL; constraints not represented below remain documented gaps.
PRAGMA foreign_keys = ON;

-- D1: financial_accounts
CREATE TABLE `financial_accounts` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `account_code` TEXT NOT NULL,
  `account_name` TEXT NOT NULL,
  `account_type` TEXT NOT NULL,
  `provider_name` TEXT,
  `account_number_masked` TEXT,
  `opening_balance` INTEGER NOT NULL,
  `is_default` INTEGER NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D2: payment_methods
CREATE TABLE `payment_methods` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `method_code` TEXT NOT NULL,
  `method_name` TEXT NOT NULL,
  `method_type` TEXT NOT NULL,
  `requires_manual_confirmation` INTEGER NOT NULL,
  `default_account_id` TEXT,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D3A: payment_settlements
CREATE TABLE `payment_settlements` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `settlement_number` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `settlement_status` TEXT NOT NULL,
  `created_by_user_id` TEXT NOT NULL,
  `completed_by_user_id` TEXT,
  `completed_at` INTEGER,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D3: payments
CREATE TABLE `payments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_number` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `settlement_id` TEXT NOT NULL,
  `payer_customer_id` TEXT,
  `payment_method_id` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `payer_name` TEXT,
  `payer_type` TEXT NOT NULL,
  `received_amount` INTEGER NOT NULL,
  `change_amount` INTEGER NOT NULL,
  `net_received_amount` INTEGER NOT NULL,
  `payment_status` TEXT NOT NULL,
  `reference_number` TEXT,
  `confirmed_by_user_id` TEXT,
  `confirmed_at` INTEGER,
  `received_by_user_id` TEXT NOT NULL,
  `received_at` INTEGER NOT NULL,
  `notes` TEXT,
  UNIQUE (`business_id`, `id`)
);

-- D4: payment_order_allocations
CREATE TABLE `payment_order_allocations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `allocated_amount` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D5: payment_deposit_allocations
CREATE TABLE `payment_deposit_allocations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `deposit_transaction_id` TEXT NOT NULL,
  `allocated_amount` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D6: payment_credit_allocations
CREATE TABLE `payment_credit_allocations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `credit_transaction_id` TEXT NOT NULL,
  `allocated_amount` INTEGER NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D7: financial_transactions
CREATE TABLE `financial_transactions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `transaction_type` TEXT NOT NULL,
  `payment_id` TEXT,
  `expense_payment_allocation_id` TEXT,
  `refund_id` TEXT,
  `supplier_payment_id` TEXT,
  `account_transfer_id` TEXT,
  `account_adjustment_id` TEXT,
  `owner_funding_transaction_id` TEXT,
  `amount` INTEGER NOT NULL,
  `direction` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D8: account_transactions
CREATE TABLE `account_transactions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `financial_transaction_id` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `direction` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `balance_after` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D8A: account_adjustments
CREATE TABLE `account_adjustments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `adjustment_number` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `direction` TEXT NOT NULL,
  `adjustment_category` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `reason` TEXT NOT NULL,
  `evidence_reference` TEXT,
  `adjustment_status` TEXT NOT NULL,
  `requested_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `approved_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D9: expense_categories
CREATE TABLE `expense_categories` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `category_code` TEXT NOT NULL,
  `category_name` TEXT NOT NULL,
  `description` TEXT,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D10: expenses
CREATE TABLE `expenses` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `expense_number` TEXT NOT NULL,
  `category_id` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `total_amount` INTEGER NOT NULL,
  `expense_date` INTEGER NOT NULL,
  `due_date` INTEGER,
  `payment_status` TEXT NOT NULL,
  `created_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D11: expense_payment_allocations
CREATE TABLE `expense_payment_allocations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `expense_id` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `payment_method_id` TEXT NOT NULL,
  `paid_amount` INTEGER NOT NULL,
  `payment_reference` TEXT,
  `paid_by_user_id` TEXT NOT NULL,
  `paid_at` INTEGER NOT NULL,
  `payment_status` TEXT NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D12: refunds
CREATE TABLE `refunds` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `refund_number` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `order_id` TEXT,
  `refund_amount` INTEGER NOT NULL,
  `refund_method_id` TEXT NOT NULL,
  `refund_account_id` TEXT NOT NULL,
  `reason` TEXT NOT NULL,
  `refund_status` TEXT NOT NULL,
  `requested_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `paid_at` INTEGER,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D13: receivables
CREATE TABLE `receivables` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `order_id` TEXT,
  `receivable_number` TEXT NOT NULL,
  `original_amount` INTEGER NOT NULL,
  `outstanding_amount` INTEGER NOT NULL,
  `due_date` INTEGER,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D14: receivable_write_offs
CREATE TABLE `receivable_write_offs` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `receivable_id` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `reason` TEXT NOT NULL,
  `approved_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D15: customer_deposits
CREATE TABLE `customer_deposits` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `deposit_number` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D16: customer_deposit_transactions
CREATE TABLE `customer_deposit_transactions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `deposit_id` TEXT NOT NULL,
  `transaction_type` TEXT NOT NULL,
  `direction` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `source_payment_id` TEXT,
  `source_order_id` TEXT,
  `reference_transaction_id` TEXT,
  `settlement_id` TEXT,
  `deposit_transfer_id` TEXT,
  `reason` TEXT,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D17: customer_deposit_transfers
CREATE TABLE `customer_deposit_transfers` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `source_deposit_id` TEXT NOT NULL,
  `destination_deposit_id` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `reason` TEXT NOT NULL,
  `transfer_status` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `approved_by_user_id` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D18: customer_credits
CREATE TABLE `customer_credits` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `customer_id` TEXT NOT NULL,
  `credit_number` TEXT NOT NULL,
  `status` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  `updated_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D19A: customer_credit_transfers
CREATE TABLE `customer_credit_transfers` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `transfer_number` TEXT NOT NULL,
  `source_credit_id` TEXT NOT NULL,
  `destination_credit_id` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `reason` TEXT NOT NULL,
  `transfer_status` TEXT NOT NULL,
  `requested_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `completed_at` INTEGER,
  `idempotency_key` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D22: owner_funding_transactions
CREATE TABLE `owner_funding_transactions` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `transaction_number` TEXT NOT NULL,
  `owner_user_id` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `owner_transaction_type` TEXT NOT NULL,
  `amount` INTEGER NOT NULL,
  `transaction_date` INTEGER NOT NULL,
  `description` TEXT NOT NULL,
  `evidence_reference` TEXT,
  `transaction_status` TEXT NOT NULL,
  `requested_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `approved_at` INTEGER,
  `idempotency_key` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D23: cash_counts
CREATE TABLE `cash_counts` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `cash_count_number` TEXT NOT NULL,
  `financial_account_id` TEXT NOT NULL,
  `ledger_balance_snapshot` INTEGER NOT NULL,
  `physical_amount` INTEGER NOT NULL,
  `variance_amount` INTEGER NOT NULL,
  `counted_by_user_id` TEXT NOT NULL,
  `counted_at` INTEGER NOT NULL,
  `reason` TEXT NOT NULL,
  `evidence_reference` TEXT,
  `count_status` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `approved_at` INTEGER,
  `account_adjustment_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
);

-- D19: customer_credit_transactions (field contract from DOMAIN_D spec)
CREATE TABLE `customer_credit_transactions` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `credit_id` TEXT NOT NULL,
  `transaction_type` TEXT NOT NULL,
  `direction` TEXT NOT NULL,
  `amount` INTEGER NOT NULL CHECK (`amount` > 0),
  `source_payment_id` TEXT,
  `source_order_id` TEXT,
  `reference_transaction_id` TEXT,
  `settlement_id` TEXT,
  `credit_transfer_id` TEXT,
  `reason` TEXT,
  `created_by_user_id` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`,`id`)
);

-- D21: account_transfers (DEC-118 idempotency key included)
CREATE TABLE `account_transfers` (
  `id` TEXT PRIMARY KEY NOT NULL,
  `business_id` TEXT NOT NULL,
  `transfer_number` TEXT NOT NULL,
  `from_account_id` TEXT NOT NULL,
  `to_account_id` TEXT NOT NULL,
  `transfer_amount` INTEGER NOT NULL CHECK (`transfer_amount` > 0),
  `transfer_fee` INTEGER NOT NULL DEFAULT 0 CHECK (`transfer_fee` >= 0),
  `transfer_status` TEXT NOT NULL CHECK (`transfer_status` IN ('PENDING','COMPLETED','CANCELLED')),
  `transfer_reference` TEXT,
  `transfer_reason` TEXT,
  `transferred_by` TEXT NOT NULL,
  `completed_at` INTEGER,
  `idempotency_key` TEXT NOT NULL,
  `created_at` INTEGER NOT NULL,
  CHECK (`from_account_id` <> `to_account_id`),
  UNIQUE (`business_id`,`id`),
  UNIQUE (`business_id`,`transfer_number`),
  UNIQUE (`business_id`,`idempotency_key`)
);
