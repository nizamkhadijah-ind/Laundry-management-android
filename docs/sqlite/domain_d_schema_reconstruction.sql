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
  ,UNIQUE (business_id,account_code)
  ,CHECK (account_type IN ('CASH','BANK','EWALLET','PETTY_CASH','OTHER'))
  ,CHECK (opening_balance>=0)
  ,CHECK (is_default IN (0,1))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,method_code)
  ,CHECK (method_type IN ('CASH','TRANSFER','QRIS','EWALLET','CARD','OTHER'))
  ,CHECK (requires_manual_confirmation IN (0,1))
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,default_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- D3A: payment_settlements
CREATE TABLE `payment_settlements` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `settlement_number` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `payload_hash` TEXT NOT NULL,
  `settlement_status` TEXT NOT NULL,
  `created_by_user_id` TEXT NOT NULL,
  `completed_by_user_id` TEXT,
  `completed_at` INTEGER,
  `notes` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`)
  ,UNIQUE (business_id,settlement_number)
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (length(payload_hash)=64 AND payload_hash NOT GLOB '*[^0-9a-f]*')
  ,CHECK (settlement_status IN ('OPEN','COMPLETED','CANCELLED'))
  ,CHECK ((settlement_status='COMPLETED' AND completed_by_user_id IS NOT NULL AND completed_at IS NOT NULL) OR settlement_status<>'COMPLETED')
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,completed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- D3: payments
CREATE TABLE `payments` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_number` TEXT NOT NULL,
  `idempotency_key` TEXT NOT NULL,
  `payload_hash` TEXT NOT NULL,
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
  ,UNIQUE (business_id,payment_number)
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (length(payload_hash)=64 AND payload_hash NOT GLOB '*[^0-9a-f]*')
  ,CHECK (payer_type IN ('CUSTOMER','THIRD_PARTY','OTHER'))
  ,CHECK (payment_status IN ('PENDING','CONFIRMED','REJECTED','REVERSED'))
  ,CHECK (received_amount>0 AND change_amount>=0 AND change_amount<=received_amount AND net_received_amount=received_amount-change_amount AND net_received_amount>0)
  ,CHECK ((payment_status IN ('CONFIRMED','REVERSED') AND confirmed_at IS NOT NULL AND confirmed_by_user_id IS NOT NULL) OR payment_status IN ('PENDING','REJECTED'))
  ,FOREIGN KEY (business_id,settlement_id) REFERENCES payment_settlements (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,payer_customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,payment_method_id) REFERENCES payment_methods (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,confirmed_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,received_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- D4: payment_order_allocations (DEC-149/159/160)
CREATE TABLE `payment_order_allocations` (
  `id` TEXT PRIMARY KEY,
  `business_id` TEXT NOT NULL,
  `payment_id` TEXT NOT NULL,
  `order_id` TEXT NOT NULL,
  `allocated_amount` INTEGER NOT NULL,
  `allocation_status` TEXT NOT NULL DEFAULT 'CONFIRMED',
  `approval_required` INTEGER NOT NULL DEFAULT 0,
  `requested_by_user_id` TEXT NOT NULL,
  `approved_by_user_id` TEXT,
  `approved_at` INTEGER,
  `approval_reason` TEXT,
  `reversal_reason` TEXT,
  `created_at` INTEGER NOT NULL,
  UNIQUE (`business_id`, `id`),
  UNIQUE (business_id,payment_id,order_id),
  CHECK (allocated_amount>0),
  CHECK (approval_required IN (0,1)),
  CHECK (allocation_status IN ('PENDING','CONFIRMED','REJECTED','REVERSED')),
  CHECK (
    (approval_required=0 AND allocation_status='CONFIRMED'
      AND approved_by_user_id IS NULL AND approved_at IS NULL AND approval_reason IS NULL AND reversal_reason IS NULL)
    OR
    (approval_required=0 AND allocation_status='REVERSED'
      AND approved_by_user_id IS NULL AND approved_at IS NULL AND approval_reason IS NULL
      AND reversal_reason IS NOT NULL AND length(trim(reversal_reason))>0)
    OR
    (approval_required=1 AND allocation_status='PENDING'
      AND approved_by_user_id IS NULL AND approved_at IS NULL AND approval_reason IS NULL AND reversal_reason IS NULL)
    OR
    (approval_required=1 AND allocation_status IN ('CONFIRMED','REJECTED')
      AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL
      AND approval_reason IS NOT NULL AND length(trim(approval_reason))>0 AND reversal_reason IS NULL)
    OR
    (approval_required=1 AND allocation_status='REVERSED'
      AND reversal_reason IS NOT NULL AND length(trim(reversal_reason))>0)
  ),
  FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION,
  FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION,
  FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION,
  FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (allocated_amount>0)
  ,UNIQUE (business_id,payment_id,deposit_transaction_id)
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,deposit_transaction_id) REFERENCES customer_deposit_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION DEFERRABLE INITIALLY DEFERRED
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
  ,CHECK (allocated_amount>0)
  ,UNIQUE (business_id,payment_id,credit_transaction_id)
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,credit_transaction_id) REFERENCES customer_credit_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION DEFERRABLE INITIALLY DEFERRED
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
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (transaction_type IN ('PAYMENT','EXPENSE','REFUND','ACCOUNT_TRANSFER','ACCOUNT_ADJUSTMENT','OWNER_FUNDING'))
  ,CHECK (amount>0)
  ,CHECK (direction IN ('IN','OUT','TRANSFER'))
  ,CHECK (status IN ('POSTED','REVERSED'))
  ,CHECK ((payment_id IS NOT NULL)+(expense_payment_allocation_id IS NOT NULL)+(refund_id IS NOT NULL)+(supplier_payment_id IS NOT NULL)+(account_transfer_id IS NOT NULL)+(account_adjustment_id IS NOT NULL)+(owner_funding_transaction_id IS NOT NULL)=1)
  ,CHECK (supplier_payment_id IS NULL)
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,expense_payment_allocation_id) REFERENCES expense_payment_allocations (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,refund_id) REFERENCES refunds (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,account_transfer_id) REFERENCES account_transfers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,account_adjustment_id) REFERENCES account_adjustments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,owner_funding_transaction_id) REFERENCES owner_funding_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,financial_transaction_id,financial_account_id)
  ,CHECK (direction IN ('IN','OUT'))
  ,CHECK (amount>0)
  ,FOREIGN KEY (business_id,financial_transaction_id) REFERENCES financial_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,adjustment_number)
  ,CHECK (direction IN ('IN','OUT'))
  ,CHECK (adjustment_category IN ('OPENING_BALANCE','CASH_VARIANCE','DATA_CORRECTION','OTHER'))
  ,CHECK (amount>0)
  ,CHECK (adjustment_status IN ('PENDING','APPROVED','POSTED','REJECTED'))
  ,CHECK ((adjustment_status='POSTED' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL) OR adjustment_status<>'POSTED')
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,category_code)
  ,CHECK (status IN ('ACTIVE','INACTIVE'))
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,expense_number)
  ,CHECK (total_amount>0)
  ,CHECK (payment_status IN ('UNPAID','PARTIAL','PAID'))
  ,FOREIGN KEY (business_id,category_id) REFERENCES expense_categories (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (paid_amount>0)
  ,CHECK (payment_status IN ('PENDING','CONFIRMED','REVERSED'))
  ,FOREIGN KEY (business_id,expense_id) REFERENCES expenses (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,payment_method_id) REFERENCES payment_methods (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,paid_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,refund_number)
  ,CHECK (refund_amount>0)
  ,CHECK (refund_status IN ('REQUESTED','APPROVED','PAID','REJECTED'))
  ,CHECK ((refund_status='PAID' AND paid_at IS NOT NULL AND approved_by_user_id IS NOT NULL) OR (refund_status='APPROVED' AND paid_at IS NULL AND approved_by_user_id IS NOT NULL) OR (refund_status='REQUESTED' AND paid_at IS NULL AND approved_by_user_id IS NULL) OR (refund_status='REJECTED' AND paid_at IS NULL))
  ,FOREIGN KEY (business_id,payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,refund_method_id) REFERENCES payment_methods (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,refund_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,receivable_number)
  ,CHECK (original_amount>0 AND outstanding_amount>=0 AND outstanding_amount<=original_amount)
  ,CHECK (status IN ('OPEN','PARTIAL','SETTLED','WRITTEN_OFF'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (amount>0)
  ,CHECK (length(trim(reason))>0)
  ,FOREIGN KEY (business_id,receivable_id) REFERENCES receivables (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,deposit_number)
  ,CHECK (status IN ('ACTIVE','CLOSED'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (amount>0)
  ,CHECK (transaction_type IN ('TOP_UP','PAYMENT','REFUND','REVERSAL','ADJUSTMENT','TRANSFER'))
  ,CHECK (direction IN ('IN','OUT'))
  ,CHECK ((transaction_type='TOP_UP' AND direction='IN' AND source_payment_id IS NOT NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND deposit_transfer_id IS NULL) OR (transaction_type='PAYMENT' AND direction='OUT' AND source_payment_id IS NULL AND source_order_id IS NOT NULL AND reference_transaction_id IS NULL AND deposit_transfer_id IS NULL) OR (transaction_type='REFUND' AND direction='IN' AND source_payment_id IS NULL AND source_order_id IS NOT NULL AND reference_transaction_id IS NULL AND deposit_transfer_id IS NULL) OR (transaction_type='REVERSAL' AND reference_transaction_id IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND deposit_transfer_id IS NULL) OR (transaction_type='ADJUSTMENT' AND reason IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND deposit_transfer_id IS NULL) OR (transaction_type='TRANSFER' AND deposit_transfer_id IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND reason IS NULL))
  ,FOREIGN KEY (business_id,deposit_id) REFERENCES customer_deposits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,source_payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,source_order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,reference_transaction_id) REFERENCES customer_deposit_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,settlement_id) REFERENCES payment_settlements (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,deposit_transfer_id) REFERENCES customer_deposit_transfers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (source_deposit_id<>destination_deposit_id)
  ,CHECK (amount>0)
  ,CHECK (transfer_status IN ('PENDING','COMPLETED','CANCELLED'))
  ,FOREIGN KEY (business_id,source_deposit_id) REFERENCES customer_deposits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,destination_deposit_id) REFERENCES customer_deposits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,credit_number)
  ,CHECK (status IN ('ACTIVE','CLOSED'))
  ,FOREIGN KEY (business_id,customer_id) REFERENCES customers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,transfer_number)
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (source_credit_id<>destination_credit_id)
  ,CHECK (amount>0)
  ,CHECK (transfer_status IN ('PENDING','COMPLETED','CANCELLED'))
  ,FOREIGN KEY (business_id,source_credit_id) REFERENCES customer_credits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,destination_credit_id) REFERENCES customer_credits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,transaction_number)
  ,UNIQUE (business_id,idempotency_key)
  ,CHECK (owner_transaction_type IN ('CAPITAL_CONTRIBUTION','CAPITAL_RETURN','OWNER_DRAWING','OWNER_LOAN_RECEIVED','OWNER_LOAN_REPAYMENT'))
  ,CHECK (amount>0)
  ,CHECK (transaction_status IN ('PENDING','APPROVED','POSTED','REJECTED','REVERSED'))
  ,CHECK ((transaction_status='POSTED' AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL) OR transaction_status<>'POSTED')
  ,FOREIGN KEY (business_id,owner_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,requested_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,UNIQUE (business_id,cash_count_number)
  ,CHECK (ledger_balance_snapshot>=0 AND physical_amount>=0)
  ,CHECK (variance_amount=physical_amount-ledger_balance_snapshot)
  ,CHECK (count_status IN ('RECORDED','PENDING_APPROVAL','ADJUSTED','REJECTED'))
  ,FOREIGN KEY (business_id,financial_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,counted_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,approved_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,account_adjustment_id) REFERENCES account_adjustments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (amount>0)
  ,CHECK (transaction_type IN ('TOP_UP','PAYMENT','REVERSAL','ADJUSTMENT','TRANSFER'))
  ,CHECK (direction IN ('IN','OUT'))
  ,CHECK ((transaction_type='TOP_UP' AND direction='IN' AND source_payment_id IS NOT NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND credit_transfer_id IS NULL) OR (transaction_type='PAYMENT' AND direction='OUT' AND source_payment_id IS NULL AND source_order_id IS NOT NULL AND reference_transaction_id IS NULL AND credit_transfer_id IS NULL) OR (transaction_type='REVERSAL' AND reference_transaction_id IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND credit_transfer_id IS NULL) OR (transaction_type='ADJUSTMENT' AND reason IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND credit_transfer_id IS NULL) OR (transaction_type='TRANSFER' AND credit_transfer_id IS NOT NULL AND source_payment_id IS NULL AND source_order_id IS NULL AND reference_transaction_id IS NULL AND reason IS NULL))
  ,FOREIGN KEY (business_id,credit_id) REFERENCES customer_credits (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,source_payment_id) REFERENCES payments (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,source_order_id) REFERENCES orders (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,reference_transaction_id) REFERENCES customer_credit_transactions (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,settlement_id) REFERENCES payment_settlements (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,credit_transfer_id) REFERENCES customer_credit_transfers (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,created_by_user_id) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE RESTRICT ON UPDATE NO ACTION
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
  ,CHECK (from_account_id<>to_account_id)
  ,CHECK (transfer_amount>0 AND transfer_fee>=0)
  ,CHECK (transfer_status IN ('PENDING','COMPLETED','CANCELLED'))
  ,FOREIGN KEY (business_id,from_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,to_account_id) REFERENCES financial_accounts (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
  ,FOREIGN KEY (business_id,transferred_by) REFERENCES users (business_id,id) ON DELETE RESTRICT ON UPDATE NO ACTION
);

-- Indexes and DB-enforced invariants derived from the domain contracts.
CREATE UNIQUE INDEX ux_financial_accounts_default_active ON financial_accounts(business_id) WHERE is_default=1 AND status='ACTIVE';
CREATE UNIQUE INDEX ux_financial_transactions_payment ON financial_transactions(business_id,payment_id) WHERE payment_id IS NOT NULL;
CREATE UNIQUE INDEX ux_financial_transactions_expense_allocation ON financial_transactions(business_id,expense_payment_allocation_id) WHERE expense_payment_allocation_id IS NOT NULL;
CREATE UNIQUE INDEX ux_financial_transactions_refund ON financial_transactions(business_id,refund_id) WHERE refund_id IS NOT NULL;
CREATE UNIQUE INDEX ux_financial_transactions_transfer ON financial_transactions(business_id,account_transfer_id) WHERE account_transfer_id IS NOT NULL;
CREATE UNIQUE INDEX ux_financial_transactions_adjustment ON financial_transactions(business_id,account_adjustment_id) WHERE account_adjustment_id IS NOT NULL;
CREATE UNIQUE INDEX ux_financial_transactions_owner_funding ON financial_transactions(business_id,owner_funding_transaction_id) WHERE owner_funding_transaction_id IS NOT NULL;
CREATE INDEX ix_account_transactions_account_time ON account_transactions(business_id,financial_account_id,created_at);
CREATE INDEX ix_payment_allocations_payment ON payment_order_allocations(business_id,payment_id);
CREATE INDEX ix_deposit_ledger_time ON customer_deposit_transactions(business_id,deposit_id,created_at);
CREATE INDEX ix_credit_ledger_time ON customer_credit_transactions(business_id,credit_id,created_at);
CREATE TRIGGER trg_deposit_ledger_no_update BEFORE UPDATE ON customer_deposit_transactions BEGIN SELECT RAISE(ABORT,'customer_deposit_transactions is append-only'); END;
CREATE TRIGGER trg_deposit_ledger_no_delete BEFORE DELETE ON customer_deposit_transactions BEGIN SELECT RAISE(ABORT,'customer_deposit_transactions is append-only'); END;
CREATE TRIGGER trg_credit_ledger_no_update BEFORE UPDATE ON customer_credit_transactions BEGIN SELECT RAISE(ABORT,'customer_credit_transactions is append-only'); END;
CREATE TRIGGER trg_credit_ledger_no_delete BEFORE DELETE ON customer_credit_transactions BEGIN SELECT RAISE(ABORT,'customer_credit_transactions is append-only'); END;
CREATE TRIGGER trg_account_transactions_no_update BEFORE UPDATE ON account_transactions BEGIN SELECT RAISE(ABORT,'account_transactions is append-only'); END;
CREATE TRIGGER trg_account_transactions_no_delete BEFORE DELETE ON account_transactions BEGIN SELECT RAISE(ABORT,'account_transactions is append-only'); END;

CREATE UNIQUE INDEX ux_cash_counts_adjustment ON cash_counts(business_id,account_adjustment_id) WHERE account_adjustment_id IS NOT NULL;
CREATE TRIGGER trg_d7_source_type BEFORE INSERT ON financial_transactions
BEGIN
 SELECT CASE WHEN (NEW.payment_id IS NOT NULL AND NEW.transaction_type<>'PAYMENT')
   OR (NEW.expense_payment_allocation_id IS NOT NULL AND NEW.transaction_type<>'EXPENSE')
   OR (NEW.refund_id IS NOT NULL AND NEW.transaction_type<>'REFUND')
   OR (NEW.account_transfer_id IS NOT NULL AND NEW.transaction_type<>'ACCOUNT_TRANSFER')
   OR (NEW.account_adjustment_id IS NOT NULL AND NEW.transaction_type<>'ACCOUNT_ADJUSTMENT')
   OR (NEW.owner_funding_transaction_id IS NOT NULL AND NEW.transaction_type<>'OWNER_FUNDING')
   OR (NEW.payment_id IS NOT NULL AND NEW.direction<>'IN')
   OR (NEW.expense_payment_allocation_id IS NOT NULL AND NEW.direction<>'OUT')
   OR (NEW.refund_id IS NOT NULL AND NEW.direction<>'OUT')
   OR (NEW.account_transfer_id IS NOT NULL AND NEW.direction<>'TRANSFER')
   OR (NEW.account_adjustment_id IS NOT NULL AND NEW.direction<>(SELECT direction FROM account_adjustments WHERE business_id=NEW.business_id AND id=NEW.account_adjustment_id))
   OR (NEW.owner_funding_transaction_id IS NOT NULL AND NEW.direction<>(SELECT CASE WHEN owner_transaction_type IN ('CAPITAL_CONTRIBUTION','OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM owner_funding_transactions WHERE business_id=NEW.business_id AND id=NEW.owner_funding_transaction_id))
 THEN RAISE(ABORT,'financial transaction type does not match source') END;
END;
CREATE TRIGGER trg_d16_nonnegative_balance BEFORE INSERT ON customer_deposit_transactions
BEGIN
 SELECT CASE WHEN NEW.direction='OUT' AND COALESCE((SELECT SUM(CASE direction WHEN 'IN' THEN amount ELSE -amount END) FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND deposit_id=NEW.deposit_id),0)<NEW.amount
 THEN RAISE(ABORT,'customer deposit balance cannot be negative') END;
END;
CREATE TRIGGER trg_d19_nonnegative_balance BEFORE INSERT ON customer_credit_transactions
BEGIN
 SELECT CASE WHEN NEW.direction='OUT' AND COALESCE((SELECT SUM(CASE direction WHEN 'IN' THEN amount ELSE -amount END) FROM customer_credit_transactions WHERE business_id=NEW.business_id AND credit_id=NEW.credit_id),0)<NEW.amount
 THEN RAISE(ABORT,'customer credit balance cannot be negative') END;
END;
CREATE TRIGGER trg_d17_completed_pair BEFORE UPDATE OF transfer_status ON customer_deposit_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND deposit_transfer_id=NEW.id)<>2
   OR (SELECT COUNT(*) FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND deposit_transfer_id=NEW.id AND direction='OUT' AND deposit_id=NEW.source_deposit_id AND amount=NEW.amount)<>1
   OR (SELECT COUNT(*) FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND deposit_transfer_id=NEW.id AND direction='IN' AND deposit_id=NEW.destination_deposit_id AND amount=NEW.amount)<>1
 THEN RAISE(ABORT,'completed deposit transfer requires matching OUT/IN pair') END;
END;
CREATE TRIGGER trg_d19a_completed_pair BEFORE UPDATE OF transfer_status ON customer_credit_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM customer_credit_transactions WHERE business_id=NEW.business_id AND credit_transfer_id=NEW.id)<>2
   OR (SELECT COUNT(*) FROM customer_credit_transactions WHERE business_id=NEW.business_id AND credit_transfer_id=NEW.id AND direction='OUT' AND credit_id=NEW.source_credit_id AND amount=NEW.amount)<>1
   OR (SELECT COUNT(*) FROM customer_credit_transactions WHERE business_id=NEW.business_id AND credit_transfer_id=NEW.id AND direction='IN' AND credit_id=NEW.destination_credit_id AND amount=NEW.amount)<>1
 THEN RAISE(ABORT,'completed credit transfer requires matching OUT/IN pair') END;
END;
CREATE TRIGGER trg_d21_completed_pair BEFORE UPDATE OF transfer_status ON account_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND account_transfer_id=NEW.id AND transaction_type='ACCOUNT_TRANSFER' AND status='POSTED')<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.account_transfer_id=NEW.id AND ((at.direction='OUT' AND at.financial_account_id=NEW.from_account_id) OR (at.direction='IN' AND at.financial_account_id=NEW.to_account_id)) AND at.amount=NEW.transfer_amount)<>2
 THEN RAISE(ABORT,'completed account transfer requires one D7 and matching two D8 postings') END;
END;
CREATE TRIGGER trg_d23_initial_state BEFORE INSERT ON cash_counts
WHEN (NEW.variance_amount=0 AND NEW.count_status<>'RECORDED')
 OR (NEW.variance_amount<>0 AND NEW.count_status<>'PENDING_APPROVAL')
 OR NEW.approved_by_user_id IS NOT NULL OR NEW.approved_at IS NOT NULL
 OR NEW.account_adjustment_id IS NOT NULL
BEGIN SELECT RAISE(ABORT,'D23 must start RECORDED for zero variance or PENDING_APPROVAL for nonzero variance'); END;
CREATE TRIGGER trg_d23_state_transition BEFORE UPDATE OF count_status ON cash_counts
WHEN NOT (OLD.count_status='PENDING_APPROVAL' AND NEW.count_status IN ('ADJUSTED','REJECTED'))
BEGIN SELECT RAISE(ABORT,'invalid D23 cash count state transition'); END;
CREATE TRIGGER trg_d23_facts_immutable BEFORE UPDATE ON cash_counts
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.cash_count_number<>OLD.cash_count_number
 OR NEW.financial_account_id<>OLD.financial_account_id
 OR NEW.ledger_balance_snapshot<>OLD.ledger_balance_snapshot OR NEW.physical_amount<>OLD.physical_amount
 OR NEW.variance_amount<>OLD.variance_amount OR NEW.counted_by_user_id<>OLD.counted_by_user_id
 OR NEW.counted_at<>OLD.counted_at OR NEW.reason<>OLD.reason
 OR NEW.evidence_reference IS NOT OLD.evidence_reference OR NEW.created_at<>OLD.created_at
BEGIN SELECT RAISE(ABORT,'D23 count facts are immutable'); END;
CREATE TRIGGER trg_d23_approval_validate BEFORE UPDATE OF count_status ON cash_counts
WHEN NEW.count_status IN ('ADJUSTED','REJECTED')
BEGIN
 SELECT CASE WHEN NEW.approved_by_user_id IS NULL OR NEW.approved_at IS NULL
   OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D23 nonzero variance requires ACTIVE OWNER approval') END;
 SELECT CASE WHEN NEW.count_status='ADJUSTED' AND NOT EXISTS (
   SELECT 1 FROM account_adjustments a
   WHERE a.business_id=NEW.business_id AND a.id=NEW.account_adjustment_id
     AND a.financial_account_id=NEW.financial_account_id
     AND a.adjustment_category='CASH_VARIANCE' AND a.adjustment_status='POSTED'
     AND a.amount=ABS(NEW.variance_amount)
     AND a.direction=CASE WHEN NEW.variance_amount>0 THEN 'IN' ELSE 'OUT' END
 ) THEN RAISE(ABORT,'D23 ADJUSTED requires matching POSTED D8A CASH_VARIANCE') END;
 SELECT CASE WHEN NEW.count_status='REJECTED' AND NEW.account_adjustment_id IS NOT NULL
 THEN RAISE(ABORT,'D23 rejected count cannot post adjustment') END;
END;
CREATE TRIGGER trg_d23_petty_cash_only BEFORE INSERT ON cash_counts
BEGIN
 SELECT CASE WHEN (SELECT account_type FROM financial_accounts WHERE business_id=NEW.business_id AND id=NEW.financial_account_id)<>'PETTY_CASH'
 THEN RAISE(ABORT,'cash count only supports PETTY_CASH account') END;
END;

CREATE TRIGGER trg_d4_allocation_limit BEFORE INSERT ON payment_order_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
END;
CREATE TRIGGER trg_d5_allocation_limit BEFORE INSERT ON payment_deposit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)
 THEN RAISE(ABORT,'deposit allocation must target sufficient TOP_UP transaction') END;
END;
CREATE TRIGGER trg_d6_allocation_limit BEFORE INSERT ON payment_credit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)
 THEN RAISE(ABORT,'credit allocation must target sufficient TOP_UP transaction') END;
END;
CREATE TRIGGER trg_d12_refund_limit BEFORE INSERT ON refunds
WHEN NEW.refund_status='PAID'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND refund_status='PAID'),0)+NEW.refund_amount >
   (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'paid refunds exceed net payment received') END;
END;
CREATE TRIGGER trg_d12_refund_limit_update BEFORE UPDATE OF refund_status,refund_amount ON refunds
WHEN NEW.refund_status='PAID'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND refund_status='PAID' AND id<>NEW.id),0)+NEW.refund_amount >
   (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'paid refunds exceed net payment received') END;
END;
CREATE TRIGGER trg_d22_owner_funding_caps BEFORE INSERT ON owner_funding_transactions
WHEN NEW.transaction_status='POSTED'
BEGIN
 SELECT CASE WHEN NEW.owner_transaction_type='CAPITAL_RETURN' AND NEW.amount >
   COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='CAPITAL_CONTRIBUTION' AND transaction_status='POSTED'),0)
   -COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='CAPITAL_RETURN' AND transaction_status='POSTED'),0)
 THEN RAISE(ABORT,'capital return exceeds net contribution') END;
 SELECT CASE WHEN NEW.owner_transaction_type='OWNER_LOAN_REPAYMENT' AND NEW.amount >
   COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='OWNER_LOAN_RECEIVED' AND transaction_status='POSTED'),0)
   -COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='OWNER_LOAN_REPAYMENT' AND transaction_status='POSTED'),0)
 THEN RAISE(ABORT,'owner loan repayment exceeds outstanding loan') END;
END;
CREATE TRIGGER trg_d23_petty_cash_only_update BEFORE UPDATE OF financial_account_id ON cash_counts
BEGIN
 SELECT CASE WHEN (SELECT account_type FROM financial_accounts WHERE business_id=NEW.business_id AND id=NEW.financial_account_id)<>'PETTY_CASH'
 THEN RAISE(ABORT,'cash count only supports PETTY_CASH account') END;
END;
CREATE TRIGGER trg_d17_completed_pair_insert BEFORE INSERT ON customer_deposit_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'create paired deposit ledger rows before completing transfer'); END;
CREATE TRIGGER trg_d19a_completed_pair_insert BEFORE INSERT ON customer_credit_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'create paired credit ledger rows before completing transfer'); END;
CREATE TRIGGER trg_d21_completed_pair_insert BEFORE INSERT ON account_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'create D7 and D8 postings before completing account transfer'); END;

CREATE TRIGGER trg_d4_allocation_limit_update BEFORE UPDATE OF payment_id,allocated_amount ON payment_order_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND id<>OLD.id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
END;
CREATE TRIGGER trg_d5_allocation_limit_update BEFORE UPDATE OF business_id,payment_id,deposit_transaction_id,allocated_amount ON payment_deposit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND id<>OLD.id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)
 THEN RAISE(ABORT,'deposit allocation must target sufficient TOP_UP transaction') END;
END;
CREATE TRIGGER trg_d6_allocation_limit_update BEFORE UPDATE OF business_id,payment_id,credit_transaction_id,allocated_amount ON payment_credit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND id<>OLD.id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)
 THEN RAISE(ABORT,'credit allocation must target sufficient TOP_UP transaction') END;
END;
CREATE TRIGGER trg_d14_writeoff_limit BEFORE INSERT ON receivable_write_offs
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(amount) FROM receivable_write_offs WHERE business_id=NEW.business_id AND receivable_id=NEW.receivable_id),0)+NEW.amount >
   (SELECT outstanding_amount FROM receivables WHERE business_id=NEW.business_id AND id=NEW.receivable_id)
 THEN RAISE(ABORT,'write-off exceeds receivable outstanding') END;
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'write-off requires ACTIVE OWNER approval') END;
END;
CREATE TRIGGER trg_d14_writeoff_limit_update BEFORE UPDATE OF amount,receivable_id ON receivable_write_offs
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(amount) FROM receivable_write_offs WHERE business_id=NEW.business_id AND receivable_id=NEW.receivable_id AND id<>OLD.id),0)+NEW.amount >
   (SELECT outstanding_amount FROM receivables WHERE business_id=NEW.business_id AND id=NEW.receivable_id)
 THEN RAISE(ABORT,'write-off exceeds receivable outstanding') END;
END;
CREATE TRIGGER trg_d22_owner_funding_caps_update BEFORE UPDATE OF business_id,transaction_status,amount,owner_transaction_type,owner_user_id ON owner_funding_transactions
WHEN NEW.transaction_status='POSTED'
BEGIN
 SELECT CASE WHEN NEW.owner_transaction_type='CAPITAL_RETURN' AND NEW.amount >
   COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='CAPITAL_CONTRIBUTION' AND transaction_status='POSTED' AND id<>OLD.id),0)
   -COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='CAPITAL_RETURN' AND transaction_status='POSTED' AND id<>OLD.id),0)
 THEN RAISE(ABORT,'capital return exceeds net contribution') END;
 SELECT CASE WHEN NEW.owner_transaction_type='OWNER_LOAN_REPAYMENT' AND NEW.amount >
   COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='OWNER_LOAN_RECEIVED' AND transaction_status='POSTED' AND id<>OLD.id),0)
   -COALESCE((SELECT SUM(amount) FROM owner_funding_transactions WHERE business_id=NEW.business_id AND owner_user_id=NEW.owner_user_id AND owner_transaction_type='OWNER_LOAN_REPAYMENT' AND transaction_status='POSTED' AND id<>OLD.id),0)
 THEN RAISE(ABORT,'owner loan repayment exceeds outstanding loan') END;
END;
CREATE TRIGGER trg_d3_confirm_requires_posting BEFORE UPDATE OF payment_status ON payments
WHEN NEW.payment_status='CONFIRMED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND payment_id=NEW.id AND transaction_type='PAYMENT' AND status='POSTED' AND amount=NEW.net_received_amount)<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.payment_id=NEW.id AND at.direction='IN' AND at.amount=NEW.net_received_amount)<>1
 THEN RAISE(ABORT,'confirmed payment requires one matching D7 and D8 IN posting') END;
END;
CREATE TRIGGER trg_d11_confirm_requires_posting BEFORE UPDATE OF payment_status ON expense_payment_allocations
WHEN NEW.payment_status='CONFIRMED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND expense_payment_allocation_id=NEW.id AND transaction_type='EXPENSE' AND status='POSTED' AND amount=NEW.paid_amount)<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.expense_payment_allocation_id=NEW.id AND at.direction='OUT' AND at.amount=NEW.paid_amount)<>1
 THEN RAISE(ABORT,'confirmed expense allocation requires one matching D7 and D8 OUT posting') END;
END;
CREATE TRIGGER trg_d12_paid_requires_posting BEFORE UPDATE OF refund_status ON refunds
WHEN NEW.refund_status='PAID'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND refund_id=NEW.id AND transaction_type='REFUND' AND status='POSTED' AND amount=NEW.refund_amount)<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.refund_id=NEW.id AND at.direction='OUT' AND at.amount=NEW.refund_amount)<>1
 THEN RAISE(ABORT,'paid refund requires one matching D7 and D8 OUT posting') END;
END;
CREATE TRIGGER trg_d8a_posted_requires_posting BEFORE UPDATE OF adjustment_status ON account_adjustments
WHEN NEW.adjustment_status='POSTED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND account_adjustment_id=NEW.id AND transaction_type='ACCOUNT_ADJUSTMENT' AND status='POSTED' AND amount=NEW.amount)<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.account_adjustment_id=NEW.id AND at.direction=NEW.direction AND at.amount=NEW.amount)<>1
 THEN RAISE(ABORT,'posted adjustment requires one matching D7 and D8 posting') END;
END;
CREATE TRIGGER trg_d22_posted_requires_posting BEFORE UPDATE OF transaction_status ON owner_funding_transactions
WHEN NEW.transaction_status='POSTED'
BEGIN
 SELECT CASE WHEN (SELECT COUNT(*) FROM financial_transactions WHERE business_id=NEW.business_id AND owner_funding_transaction_id=NEW.id AND transaction_type='OWNER_FUNDING' AND status='POSTED' AND amount=NEW.amount)<>1
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id WHERE ft.business_id=NEW.business_id AND ft.owner_funding_transaction_id=NEW.id AND at.amount=NEW.amount)<>1
 THEN RAISE(ABORT,'posted owner funding requires one matching D7 and D8 posting') END;
END;
CREATE TRIGGER trg_d17_completed_immutable BEFORE UPDATE ON customer_deposit_transfers
WHEN OLD.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'completed deposit transfer is immutable'); END;
CREATE TRIGGER trg_d19a_completed_immutable BEFORE UPDATE ON customer_credit_transfers
WHEN OLD.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'completed credit transfer is immutable'); END;
CREATE TRIGGER trg_d21_completed_immutable BEFORE UPDATE ON account_transfers
WHEN OLD.transfer_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'completed account transfer is immutable'); END;

-- D5/D6 are one-to-one provenance links: one payment allocation per TOP_UP ledger row.
CREATE UNIQUE INDEX ux_d5_deposit_transaction_once ON payment_deposit_allocations(business_id,deposit_transaction_id);
CREATE UNIQUE INDEX ux_d6_credit_transaction_once ON payment_credit_allocations(business_id,credit_transaction_id);

-- A final state cannot be inserted directly: create the pending row, write D7/D8 atomically,
-- then transition status so the corresponding BEFORE UPDATE posting guard can validate it.
CREATE TRIGGER trg_d3_no_direct_confirmed_insert BEFORE INSERT ON payments
WHEN NEW.payment_status='CONFIRMED'
BEGIN SELECT RAISE(ABORT,'payment must be confirmed through posting transition'); END;
CREATE TRIGGER trg_d11_no_direct_confirmed_insert BEFORE INSERT ON expense_payment_allocations
WHEN NEW.payment_status='CONFIRMED'
BEGIN SELECT RAISE(ABORT,'expense payment must be confirmed through posting transition'); END;
CREATE TRIGGER trg_d12_no_direct_paid_insert BEFORE INSERT ON refunds
WHEN NEW.refund_status='PAID'
BEGIN SELECT RAISE(ABORT,'refund must be paid through posting transition'); END;
CREATE TRIGGER trg_d8a_no_direct_posted_insert BEFORE INSERT ON account_adjustments
WHEN NEW.adjustment_status='POSTED'
BEGIN SELECT RAISE(ABORT,'account adjustment must be posted through posting transition'); END;
CREATE TRIGGER trg_d22_no_direct_posted_insert BEFORE INSERT ON owner_funding_transactions
WHEN NEW.transaction_status='POSTED'
BEGIN SELECT RAISE(ABORT,'owner funding must be posted through posting transition'); END;

-- D8 must match a POSTED D7 in amount and source-specific direction.
CREATE TRIGGER trg_d8_matches_posted_d7_insert BEFORE INSERT ON account_transactions
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM financial_transactions ft
   WHERE ft.business_id=NEW.business_id AND ft.id=NEW.financial_transaction_id
     AND ft.status='POSTED' AND ft.amount=NEW.amount
     AND (
       (ft.payment_id IS NOT NULL AND NEW.direction='IN') OR
       (ft.expense_payment_allocation_id IS NOT NULL AND NEW.direction='OUT') OR
       (ft.refund_id IS NOT NULL AND NEW.direction='OUT') OR
       (ft.account_adjustment_id IS NOT NULL AND NEW.direction=(SELECT direction FROM account_adjustments WHERE business_id=ft.business_id AND id=ft.account_adjustment_id)) OR
       (ft.owner_funding_transaction_id IS NOT NULL AND NEW.direction=(SELECT CASE WHEN owner_transaction_type IN ('CAPITAL_CONTRIBUTION','OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM owner_funding_transactions WHERE business_id=ft.business_id AND id=ft.owner_funding_transaction_id)) OR
       (ft.account_transfer_id IS NOT NULL AND EXISTS (
          SELECT 1 FROM account_transfers tr WHERE tr.business_id=ft.business_id AND tr.id=ft.account_transfer_id
          AND ((NEW.direction='OUT' AND NEW.financial_account_id=tr.from_account_id) OR (NEW.direction='IN' AND NEW.financial_account_id=tr.to_account_id))
       ))
     )
 ) THEN RAISE(ABORT,'D8 must match a POSTED D7 source, amount, and direction') END;
END;
CREATE TRIGGER trg_d8_matches_posted_d7_update BEFORE UPDATE OF business_id,financial_transaction_id,financial_account_id,direction,amount ON account_transactions
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM financial_transactions ft
   WHERE ft.business_id=NEW.business_id AND ft.id=NEW.financial_transaction_id
     AND ft.status='POSTED' AND ft.amount=NEW.amount
     AND (
       (ft.payment_id IS NOT NULL AND NEW.direction='IN') OR
       (ft.expense_payment_allocation_id IS NOT NULL AND NEW.direction='OUT') OR
       (ft.refund_id IS NOT NULL AND NEW.direction='OUT') OR
       (ft.account_adjustment_id IS NOT NULL AND NEW.direction=(SELECT direction FROM account_adjustments WHERE business_id=ft.business_id AND id=ft.account_adjustment_id)) OR
       (ft.owner_funding_transaction_id IS NOT NULL AND NEW.direction=(SELECT CASE WHEN owner_transaction_type IN ('CAPITAL_CONTRIBUTION','OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM owner_funding_transactions WHERE business_id=ft.business_id AND id=ft.owner_funding_transaction_id)) OR
       (ft.account_transfer_id IS NOT NULL AND EXISTS (
          SELECT 1 FROM account_transfers tr WHERE tr.business_id=ft.business_id AND tr.id=ft.account_transfer_id
          AND ((NEW.direction='OUT' AND NEW.financial_account_id=tr.from_account_id) OR (NEW.direction='IN' AND NEW.financial_account_id=tr.to_account_id))
       ))
     )
 ) THEN RAISE(ABORT,'D8 must match a POSTED D7 source, amount, and direction') END;
END;

CREATE TRIGGER trg_d22_active_owner_insert BEFORE INSERT ON owner_funding_transactions
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.owner_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.owner_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'owner funding requires an ACTIVE OWNER') END;
END;
CREATE TRIGGER trg_d22_active_owner_update BEFORE UPDATE OF owner_user_id,business_id ON owner_funding_transactions
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.owner_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.owner_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'owner funding requires an ACTIVE OWNER') END;
END;

CREATE TRIGGER trg_d11_expense_total_limit_insert BEFORE INSERT ON expense_payment_allocations
WHEN NEW.payment_status='CONFIRMED'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(paid_amount) FROM expense_payment_allocations
   WHERE business_id=NEW.business_id AND expense_id=NEW.expense_id AND payment_status='CONFIRMED'),0)+NEW.paid_amount >
   (SELECT total_amount FROM expenses WHERE business_id=NEW.business_id AND id=NEW.expense_id)
 THEN RAISE(ABORT,'confirmed expense allocations exceed expense total') END;
END;
CREATE TRIGGER trg_d11_expense_total_limit_update BEFORE UPDATE OF business_id,expense_id,paid_amount,payment_status ON expense_payment_allocations
WHEN NEW.payment_status='CONFIRMED'
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(paid_amount) FROM expense_payment_allocations
   WHERE business_id=NEW.business_id AND expense_id=NEW.expense_id AND payment_status='CONFIRMED' AND id<>OLD.id),0)+NEW.paid_amount >
   (SELECT total_amount FROM expenses WHERE business_id=NEW.business_id AND id=NEW.expense_id)
 THEN RAISE(ABORT,'confirmed expense allocations exceed expense total') END;
END;

CREATE TRIGGER trg_d7_source_type_update BEFORE UPDATE OF business_id,transaction_type,payment_id,expense_payment_allocation_id,refund_id,supplier_payment_id,account_transfer_id,account_adjustment_id,owner_funding_transaction_id,direction ON financial_transactions
BEGIN
 SELECT CASE WHEN (NEW.payment_id IS NOT NULL AND NEW.transaction_type<>'PAYMENT')
   OR (NEW.expense_payment_allocation_id IS NOT NULL AND NEW.transaction_type<>'EXPENSE')
   OR (NEW.refund_id IS NOT NULL AND NEW.transaction_type<>'REFUND')
   OR (NEW.account_transfer_id IS NOT NULL AND NEW.transaction_type<>'ACCOUNT_TRANSFER')
   OR (NEW.account_adjustment_id IS NOT NULL AND NEW.transaction_type<>'ACCOUNT_ADJUSTMENT')
   OR (NEW.owner_funding_transaction_id IS NOT NULL AND NEW.transaction_type<>'OWNER_FUNDING')
   OR (NEW.payment_id IS NOT NULL AND NEW.direction<>'IN')
   OR (NEW.expense_payment_allocation_id IS NOT NULL AND NEW.direction<>'OUT')
   OR (NEW.refund_id IS NOT NULL AND NEW.direction<>'OUT')
   OR (NEW.account_transfer_id IS NOT NULL AND NEW.direction<>'TRANSFER')
   OR (NEW.account_adjustment_id IS NOT NULL AND NEW.direction<>(SELECT direction FROM account_adjustments WHERE business_id=NEW.business_id AND id=NEW.account_adjustment_id))
   OR (NEW.owner_funding_transaction_id IS NOT NULL AND NEW.direction<>(SELECT CASE WHEN owner_transaction_type IN ('CAPITAL_CONTRIBUTION','OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END FROM owner_funding_transactions WHERE business_id=NEW.business_id AND id=NEW.owner_funding_transaction_id))
 THEN RAISE(ABORT,'financial transaction type/direction does not match source') END;
END;

CREATE TRIGGER trg_d11_expense_total_not_below_confirmed BEFORE UPDATE OF total_amount ON expenses
BEGIN
 SELECT CASE WHEN NEW.total_amount < COALESCE((SELECT SUM(paid_amount) FROM expense_payment_allocations
   WHERE business_id=NEW.business_id AND expense_id=NEW.id AND payment_status='CONFIRMED'),0)
 THEN RAISE(ABORT,'expense total cannot be lower than confirmed payments') END;
END;


-- D correction pack: DEC-108, DEC-149, DEC-159..162.
-- Wrap each source + ledger + derived B10.payment_status mutation in one SQLite transaction.
CREATE UNIQUE INDEX ux_d16_topup_payment_deposit
  ON customer_deposit_transactions(business_id,source_payment_id,deposit_id)
  WHERE transaction_type='TOP_UP';
CREATE UNIQUE INDEX ux_d19_topup_payment_credit
  ON customer_credit_transactions(business_id,source_payment_id,credit_id)
  WHERE transaction_type='TOP_UP';
CREATE UNIQUE INDEX ux_d16_reversal_once
  ON customer_deposit_transactions(business_id,reference_transaction_id)
  WHERE transaction_type='REVERSAL';
CREATE UNIQUE INDEX ux_d19_reversal_once
  ON customer_credit_transactions(business_id,reference_transaction_id)
  WHERE transaction_type='REVERSAL';

CREATE TRIGGER trg_d16_reversal_validate BEFORE INSERT ON customer_deposit_transactions
WHEN NEW.transaction_type='REVERSAL'
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM customer_deposit_transactions o
   WHERE o.business_id=NEW.business_id AND o.id=NEW.reference_transaction_id
     AND o.deposit_id=NEW.deposit_id AND o.amount=NEW.amount
     AND o.direction<>NEW.direction AND o.transaction_type<>'REVERSAL'
 ) THEN RAISE(ABORT,'D16 reversal must fully reverse one matching original transaction') END;
END;
CREATE TRIGGER trg_d19_reversal_validate BEFORE INSERT ON customer_credit_transactions
WHEN NEW.transaction_type='REVERSAL'
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM customer_credit_transactions o
   WHERE o.business_id=NEW.business_id AND o.id=NEW.reference_transaction_id
     AND o.credit_id=NEW.credit_id AND o.amount=NEW.amount
     AND o.direction<>NEW.direction AND o.transaction_type<>'REVERSAL'
 ) THEN RAISE(ABORT,'D19 reversal must fully reverse one matching original transaction') END;
END;
CREATE TRIGGER trg_d16_transfer_validate BEFORE INSERT ON customer_deposit_transactions
WHEN NEW.transaction_type='TRANSFER'
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM customer_deposit_transfers h
   WHERE h.business_id=NEW.business_id AND h.id=NEW.deposit_transfer_id
     AND h.amount=NEW.amount
     AND ((NEW.direction='OUT' AND NEW.deposit_id=h.source_deposit_id)
       OR (NEW.direction='IN' AND NEW.deposit_id=h.destination_deposit_id))
 ) THEN RAISE(ABORT,'D16 TRANSFER must match D17 header/source/destination/amount') END;
END;
CREATE TRIGGER trg_d19_transfer_validate BEFORE INSERT ON customer_credit_transactions
WHEN NEW.transaction_type='TRANSFER'
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM customer_credit_transfers h
   WHERE h.business_id=NEW.business_id AND h.id=NEW.credit_transfer_id
     AND h.amount=NEW.amount
     AND ((NEW.direction='OUT' AND NEW.credit_id=h.source_credit_id)
       OR (NEW.direction='IN' AND NEW.credit_id=h.destination_credit_id))
 ) THEN RAISE(ABORT,'D19 TRANSFER must match D19A header/source/destination/amount') END;
END;

CREATE TRIGGER trg_d4_no_direct_terminal_insert BEFORE INSERT ON payment_order_allocations
WHEN (NEW.approval_required=0 AND NEW.allocation_status<>'CONFIRMED')
 OR (NEW.approval_required=1 AND NEW.allocation_status<>'PENDING')
BEGIN SELECT RAISE(ABORT,'D4 allocation must start CONFIRMED or PENDING according to approval_required'); END;
CREATE TRIGGER trg_d4_state_validate_insert BEFORE INSERT ON payment_order_allocations
BEGIN
 SELECT CASE WHEN (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.requested_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D4 requester must be ACTIVE user in same business') END;
 SELECT CASE WHEN (SELECT payment_status FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id) NOT IN ('PENDING','CONFIRMED')
   OR NOT EXISTS (SELECT 1 FROM financial_transactions ft WHERE ft.business_id=NEW.business_id
     AND ft.payment_id=NEW.payment_id AND ft.status='POSTED')
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft
       ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id
       WHERE ft.business_id=NEW.business_id AND ft.payment_id=NEW.payment_id AND ft.status='POSTED')<>1
 THEN RAISE(ABORT,'D4 requires a PENDING/CONFIRMED D3 with one POSTED D7 and one D8') END;
 SELECT CASE WHEN NEW.approval_required=1 AND NEW.allocation_status<>'PENDING'
   AND ((SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
     OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE')
   THEN RAISE(ABORT,'D4 approval requires ACTIVE OWNER') END;
END;
CREATE TRIGGER trg_d4_state_validate_update BEFORE UPDATE ON payment_order_allocations
BEGIN
 SELECT CASE WHEN OLD.allocation_status IN ('REJECTED','REVERSED')
   THEN RAISE(ABORT,'terminal D4 allocation is immutable') END;
 SELECT CASE WHEN NEW.business_id<>OLD.business_id OR NEW.payment_id<>OLD.payment_id
   OR NEW.order_id<>OLD.order_id OR NEW.allocated_amount<>OLD.allocated_amount
   OR NEW.requested_by_user_id<>OLD.requested_by_user_id
   OR NEW.approval_required<>OLD.approval_required
   THEN RAISE(ABORT,'D4 source, amount, requester, approval mode and identity are immutable') END;
 SELECT CASE WHEN NOT (
   (OLD.allocation_status='PENDING' AND NEW.allocation_status IN ('CONFIRMED','REJECTED','REVERSED'))
   OR (OLD.allocation_status='CONFIRMED' AND NEW.allocation_status='REVERSED')
 ) THEN RAISE(ABORT,'invalid D4 allocation state transition') END;
 SELECT CASE WHEN NEW.approval_required=1 AND NEW.allocation_status IN ('CONFIRMED','REJECTED')
   AND ((SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
     OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE')
   THEN RAISE(ABORT,'D4 approval requires ACTIVE OWNER') END;
END;

CREATE TRIGGER trg_d4_allocation_limit_update_state BEFORE UPDATE OF allocation_status,approval_required ON payment_order_allocations
BEGIN
 SELECT CASE WHEN NEW.allocation_status IN ('PENDING','CONFIRMED')
   AND COALESCE((SELECT SUM(a.allocated_amount) FROM payment_order_allocations a
      JOIN payments p ON p.business_id=a.business_id AND p.id=a.payment_id
      WHERE a.business_id=NEW.business_id AND a.order_id=NEW.order_id
        AND a.allocation_status IN ('PENDING','CONFIRMED') AND p.payment_status IN ('PENDING','CONFIRMED') AND a.id<>OLD.id),0)
       + NEW.allocated_amount
       > COALESCE((SELECT grand_total FROM orders WHERE business_id=NEW.business_id AND id=NEW.order_id),0)
       + COALESCE((SELECT SUM(refund_amount) FROM refunds
          WHERE business_id=NEW.business_id AND order_id=NEW.order_id AND refund_status='PAID'),0)
   THEN RAISE(ABORT,'D4 active allocations exceed order collectible total') END;
END;

CREATE TRIGGER trg_d12_refund_order_limit_insert BEFORE INSERT ON refunds
WHEN NEW.refund_status='PAID' AND NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id AND refund_status='PAID'),0)
   + NEW.refund_amount >
   COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
     WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
       AND allocation_status='CONFIRMED'),0)
 THEN RAISE(ABORT,'paid refund exceeds confirmed allocation for payment/order pair') END;
END;
CREATE TRIGGER trg_d12_refund_order_limit_update BEFORE UPDATE OF refund_status,refund_amount,order_id,payment_id ON refunds
WHEN NEW.refund_status='PAID' AND NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
     AND refund_status='PAID' AND id<>OLD.id),0) + NEW.refund_amount >
   COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
     WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
       AND allocation_status='CONFIRMED'),0)
 THEN RAISE(ABORT,'paid refund exceeds confirmed allocation for payment/order pair') END;
END;

CREATE TRIGGER trg_d3_reverse_requires_no_paid_refund BEFORE UPDATE OF payment_status ON payments
WHEN NEW.payment_status='REVERSED'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.id AND refund_status='PAID')
 THEN RAISE(ABORT,'D3 cannot be reversed after a PAID refund') END;
 SELECT CASE WHEN EXISTS (SELECT 1 FROM financial_transactions
   WHERE business_id=NEW.business_id AND payment_id=NEW.id AND status<>'REVERSED')
 THEN RAISE(ABORT,'D3 reversal requires D7 to be REVERSED in the same transaction') END;
END;

CREATE TRIGGER trg_d7_immutable_source_update BEFORE UPDATE ON financial_transactions
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.transaction_type<>OLD.transaction_type
 OR NEW.payment_id IS NOT OLD.payment_id
 OR NEW.expense_payment_allocation_id IS NOT OLD.expense_payment_allocation_id
 OR NEW.refund_id IS NOT OLD.refund_id OR NEW.supplier_payment_id IS NOT OLD.supplier_payment_id
 OR NEW.account_transfer_id IS NOT OLD.account_transfer_id
 OR NEW.account_adjustment_id IS NOT OLD.account_adjustment_id
 OR NEW.owner_funding_transaction_id IS NOT OLD.owner_funding_transaction_id
 OR NEW.amount<>OLD.amount OR NEW.direction<>OLD.direction
 OR NEW.idempotency_key<>OLD.idempotency_key OR NEW.created_at<>OLD.created_at
 OR NOT (OLD.status='POSTED' AND NEW.status='REVERSED')
BEGIN SELECT RAISE(ABORT,'D7 source and amount are immutable; only POSTED to REVERSED is allowed'); END;
CREATE TRIGGER trg_d7_no_delete BEFORE DELETE ON financial_transactions
BEGIN SELECT RAISE(ABORT,'D7 financial transaction history is immutable'); END;

CREATE TRIGGER trg_d8a_owner_approval BEFORE UPDATE OF adjustment_status ON account_adjustments
WHEN NEW.adjustment_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
   OR NEW.approved_at IS NULL
 THEN RAISE(ABORT,'D8A approval requires ACTIVE OWNER and timestamp') END;
END;
CREATE TRIGGER trg_d22_owner_approval BEFORE UPDATE OF transaction_status ON owner_funding_transactions
WHEN NEW.transaction_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
   OR NEW.approved_at IS NULL
 THEN RAISE(ABORT,'D22 approval requires ACTIVE OWNER and timestamp') END;
END;

-- Remaining mandatory checks (D3A settlement state, D8 cardinality, reversal audit,
-- aggregate concurrency, and B10 recalculation) are transactional application/Room
-- responsibilities and are NOT certified by this reconstructed desktop DDL.


-- M5-A/D4 aggregate and lifecycle hardening.
CREATE TRIGGER trg_d3_initial_state BEFORE INSERT ON payments
WHEN NEW.payment_status<>'PENDING'
BEGIN SELECT RAISE(ABORT,'D3 payment must start PENDING and be confirmed through posting'); END;
CREATE TRIGGER trg_d3_confirmation_actor BEFORE UPDATE OF payment_status ON payments
WHEN NEW.payment_status='CONFIRMED'
BEGIN
 SELECT CASE WHEN NEW.confirmed_by_user_id IS NULL OR NEW.confirmed_at IS NULL
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.confirmed_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D3 confirmation requires ACTIVE user and timestamp') END;
END;
CREATE TRIGGER trg_d3_payment_state_transition BEFORE UPDATE OF payment_status ON payments
WHEN NOT (OLD.payment_status=NEW.payment_status
  OR (OLD.payment_status='PENDING' AND NEW.payment_status IN ('CONFIRMED','REJECTED'))
  OR (OLD.payment_status='CONFIRMED' AND NEW.payment_status='REVERSED'))
BEGIN SELECT RAISE(ABORT,'invalid D3 payment state transition'); END;
CREATE TRIGGER trg_d3_non_cash_no_change_insert BEFORE INSERT ON payments
WHEN (SELECT method_type FROM payment_methods WHERE business_id=NEW.business_id AND id=NEW.payment_method_id)<>'CASH'
 AND NEW.change_amount<>0
BEGIN SELECT RAISE(ABORT,'non-cash D3 payment cannot contain change'); END;
CREATE TRIGGER trg_d3_non_cash_no_change_update BEFORE UPDATE OF payment_method_id,change_amount ON payments
WHEN (SELECT method_type FROM payment_methods WHERE business_id=NEW.business_id AND id=NEW.payment_method_id)<>'CASH'
 AND NEW.change_amount<>0
BEGIN SELECT RAISE(ABORT,'non-cash D3 payment cannot contain change'); END;
CREATE TRIGGER trg_d3_account_active_insert BEFORE INSERT ON payments
BEGIN
 SELECT CASE WHEN (SELECT status FROM financial_accounts
   WHERE business_id=NEW.business_id AND id=NEW.financial_account_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D3 requires ACTIVE financial account') END;
 SELECT CASE WHEN (SELECT default_account_id FROM payment_methods
   WHERE business_id=NEW.business_id AND id=NEW.payment_method_id) IS NOT NULL
   AND NEW.financial_account_id IS NOT (SELECT default_account_id FROM payment_methods
     WHERE business_id=NEW.business_id AND id=NEW.payment_method_id)
 THEN RAISE(ABORT,'D3 account must match payment method default account') END;
END;

CREATE TRIGGER trg_d3a_no_direct_terminal_insert BEFORE INSERT ON payment_settlements
WHEN NEW.settlement_status<>'OPEN'
BEGIN SELECT RAISE(ABORT,'D3A must start OPEN'); END;
CREATE TRIGGER trg_d3a_state_transition BEFORE UPDATE OF settlement_status ON payment_settlements
WHEN NOT (OLD.settlement_status='OPEN' AND NEW.settlement_status IN ('COMPLETED','CANCELLED'))
BEGIN SELECT RAISE(ABORT,'invalid D3A settlement state transition'); END;
CREATE TRIGGER trg_d3a_settlement_complete BEFORE UPDATE OF settlement_status ON payment_settlements
WHEN NEW.settlement_status='COMPLETED'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM payments
   WHERE business_id=NEW.business_id AND settlement_id=NEW.id AND payment_status='PENDING')
 THEN RAISE(ABORT,'D3A cannot complete while a payment component is PENDING') END;
 SELECT CASE WHEN NOT EXISTS (SELECT 1 FROM payments
   WHERE business_id=NEW.business_id AND settlement_id=NEW.id AND payment_status='CONFIRMED')
 THEN RAISE(ABORT,'D3A requires at least one CONFIRMED payment component') END;
 SELECT CASE WHEN EXISTS (
   SELECT 1 FROM payments p WHERE p.business_id=NEW.business_id AND p.settlement_id=NEW.id
     AND p.payment_status='CONFIRMED'
     AND (EXISTS (SELECT 1 FROM payment_order_allocations pa
          WHERE pa.business_id=p.business_id AND pa.payment_id=p.id AND pa.allocation_status='PENDING')
       OR p.net_received_amount<>(
       COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
         WHERE business_id=p.business_id AND payment_id=p.id AND allocation_status IN ('PENDING','CONFIRMED')),0)
       + COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations
         WHERE business_id=p.business_id AND payment_id=p.id),0)
       + COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations
         WHERE business_id=p.business_id AND payment_id=p.id),0)))
 ) THEN RAISE(ABORT,'D3A confirmed payment components must be fully allocated and approved') END;
END;
CREATE TRIGGER trg_d3a_cancel_guard BEFORE UPDATE OF settlement_status ON payment_settlements
WHEN NEW.settlement_status='CANCELLED'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM payments
   WHERE business_id=NEW.business_id AND settlement_id=NEW.id
     AND (payment_status='CONFIRMED' OR EXISTS (
       SELECT 1 FROM financial_transactions WHERE business_id=NEW.business_id
         AND payment_id=payments.id AND status='POSTED')))
 THEN RAISE(ABORT,'D3A with confirmed money/posting cannot be cancelled') END;
 SELECT CASE WHEN EXISTS (SELECT 1 FROM payment_order_allocations a
   JOIN payments p ON p.business_id=a.business_id AND p.id=a.payment_id
   WHERE p.business_id=NEW.business_id AND p.settlement_id=NEW.id)
   OR EXISTS (SELECT 1 FROM payment_deposit_allocations a
     JOIN payments p ON p.business_id=a.business_id AND p.id=a.payment_id
     WHERE p.business_id=NEW.business_id AND p.settlement_id=NEW.id)
   OR EXISTS (SELECT 1 FROM payment_credit_allocations a
     JOIN payments p ON p.business_id=a.business_id AND p.id=a.payment_id
     WHERE p.business_id=NEW.business_id AND p.settlement_id=NEW.id)
 THEN RAISE(ABORT,'D3A with allocations cannot be cancelled') END;
END;
CREATE TRIGGER trg_d3a_terminal_immutable BEFORE UPDATE ON payment_settlements
WHEN OLD.settlement_status IN ('COMPLETED','CANCELLED')
BEGIN SELECT RAISE(ABORT,'terminal D3A settlement is immutable'); END;
CREATE TRIGGER trg_d3a_completed_immutable BEFORE UPDATE ON payment_settlements
WHEN OLD.settlement_status='COMPLETED'
BEGIN SELECT RAISE(ABORT,'completed D3A settlement is immutable'); END;

CREATE TRIGGER trg_d4_payer_approval_insert BEFORE INSERT ON payment_order_allocations
BEGIN
 SELECT CASE WHEN
   ((SELECT payer_type FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)='CUSTOMER'
    AND (SELECT payer_customer_id FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
       = (SELECT customer_id FROM orders WHERE business_id=NEW.business_id AND id=NEW.order_id)
    AND NEW.approval_required<>0)
   OR
   (((SELECT payer_type FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)<>'CUSTOMER'
      OR (SELECT payer_customer_id FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
         IS NOT (SELECT customer_id FROM orders WHERE business_id=NEW.business_id AND id=NEW.order_id))
    AND NEW.approval_required<>1)
 THEN RAISE(ABORT,'D4 approval_required must match payer/debtor relationship') END;
END;

CREATE TRIGGER trg_d4_allocation_limit_insert_order BEFORE INSERT ON payment_order_allocations
WHEN NEW.allocation_status IN ('PENDING','CONFIRMED')
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(a.allocated_amount) FROM payment_order_allocations a
   JOIN payments p ON p.business_id=a.business_id AND p.id=a.payment_id
   WHERE a.business_id=NEW.business_id AND a.order_id=NEW.order_id
     AND a.allocation_status IN ('PENDING','CONFIRMED') AND p.payment_status IN ('PENDING','CONFIRMED')),0)+NEW.allocated_amount
   > COALESCE((SELECT grand_total FROM orders WHERE business_id=NEW.business_id AND id=NEW.order_id),0)
     + COALESCE((SELECT SUM(refund_amount) FROM refunds
        WHERE business_id=NEW.business_id AND order_id=NEW.order_id AND refund_status='PAID'),0)
 THEN RAISE(ABORT,'D4 active allocations exceed order collectible total') END;
END;
CREATE TRIGGER trg_d4_allocation_limit_update_state BEFORE UPDATE OF allocation_status,approval_required ON payment_order_allocations
BEGIN
 SELECT CASE WHEN NEW.allocation_status IN ('PENDING','CONFIRMED')
   AND COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
      WHERE business_id=NEW.business_id AND order_id=NEW.order_id
        AND allocation_status IN ('PENDING','CONFIRMED') AND id<>OLD.id),0)
       + NEW.allocated_amount
       > COALESCE((SELECT grand_total FROM orders WHERE business_id=NEW.business_id AND id=NEW.order_id),0)
       + COALESCE((SELECT SUM(refund_amount) FROM refunds
          WHERE business_id=NEW.business_id AND order_id=NEW.order_id AND refund_status='PAID'),0)
   THEN RAISE(ABORT,'D4 active allocations exceed order collectible total') END;
END;

CREATE TRIGGER trg_d12_refund_order_limit_insert BEFORE INSERT ON refunds
WHEN NEW.refund_status='PAID' AND NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id AND refund_status='PAID'),0)
   + NEW.refund_amount >
   COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
     WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
       AND allocation_status='CONFIRMED'),0)
 THEN RAISE(ABORT,'paid refund exceeds confirmed allocation for payment/order pair') END;
END;
CREATE TRIGGER trg_d12_refund_order_limit_update BEFORE UPDATE OF refund_status,refund_amount,order_id,payment_id ON refunds
WHEN NEW.refund_status='PAID' AND NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(refund_amount) FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
     AND refund_status='PAID' AND id<>OLD.id),0) + NEW.refund_amount >
   COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
     WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
       AND allocation_status='CONFIRMED'),0)
 THEN RAISE(ABORT,'paid refund exceeds confirmed allocation for payment/order pair') END;
END;

CREATE TRIGGER trg_d3_reverse_requires_no_paid_refund BEFORE UPDATE OF payment_status ON payments
WHEN NEW.payment_status='REVERSED'
BEGIN
 SELECT CASE WHEN EXISTS (SELECT 1 FROM refunds
   WHERE business_id=NEW.business_id AND payment_id=NEW.id AND refund_status='PAID')
 THEN RAISE(ABORT,'D3 cannot be reversed after a PAID refund') END;
 SELECT CASE WHEN EXISTS (SELECT 1 FROM financial_transactions
   WHERE business_id=NEW.business_id AND payment_id=NEW.id AND status<>'REVERSED')
 THEN RAISE(ABORT,'D3 reversal requires D7 to be REVERSED in the same transaction') END;
END;

CREATE TRIGGER trg_d7_immutable_source_update BEFORE UPDATE ON financial_transactions
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.transaction_type<>OLD.transaction_type
 OR NEW.payment_id IS NOT OLD.payment_id
 OR NEW.expense_payment_allocation_id IS NOT OLD.expense_payment_allocation_id
 OR NEW.refund_id IS NOT OLD.refund_id OR NEW.supplier_payment_id IS NOT OLD.supplier_payment_id
 OR NEW.account_transfer_id IS NOT OLD.account_transfer_id
 OR NEW.account_adjustment_id IS NOT OLD.account_adjustment_id
 OR NEW.owner_funding_transaction_id IS NOT OLD.owner_funding_transaction_id
 OR NEW.amount<>OLD.amount OR NEW.direction<>OLD.direction
 OR NEW.idempotency_key<>OLD.idempotency_key OR NEW.created_at<>OLD.created_at
 OR NOT (OLD.status='POSTED' AND NEW.status='REVERSED')
BEGIN SELECT RAISE(ABORT,'D7 source and amount are immutable; only POSTED to REVERSED is allowed'); END;
CREATE TRIGGER trg_d7_no_delete BEFORE DELETE ON financial_transactions
BEGIN SELECT RAISE(ABORT,'D7 financial transaction history is immutable'); END;

CREATE TRIGGER trg_d8a_owner_approval BEFORE UPDATE OF adjustment_status ON account_adjustments
WHEN NEW.adjustment_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
   OR NEW.approved_at IS NULL
 THEN RAISE(ABORT,'D8A approval requires ACTIVE OWNER and timestamp') END;
END;
CREATE TRIGGER trg_d22_owner_approval BEFORE UPDATE OF transaction_status ON owner_funding_transactions
WHEN NEW.transaction_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
   OR NEW.approved_at IS NULL
 THEN RAISE(ABORT,'D22 approval requires ACTIVE OWNER and timestamp') END;
END;

-- Correct D4 aggregate allocation calculation: only PENDING/CONFIRMED reserve funds.
DROP TRIGGER trg_d4_allocation_limit;
DROP TRIGGER trg_d5_allocation_limit;
DROP TRIGGER trg_d6_allocation_limit;
DROP TRIGGER trg_d4_allocation_limit_update;
DROP TRIGGER trg_d5_allocation_limit_update;
DROP TRIGGER trg_d6_allocation_limit_update;
CREATE TRIGGER trg_d4_allocation_limit BEFORE INSERT ON payment_order_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id
     AND allocation_status IN ('PENDING','CONFIRMED')),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
END;
CREATE TRIGGER trg_d5_allocation_limit BEFORE INSERT ON payment_deposit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id
     AND allocation_status IN ('PENDING','CONFIRMED')),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_deposit_transactions WHERE business_id=NEW.business_id AND id=NEW.deposit_transaction_id)
 THEN RAISE(ABORT,'deposit allocation must target exact TOP_UP from same payment') END;
END;
CREATE TRIGGER trg_d6_allocation_limit BEFORE INSERT ON payment_credit_allocations
BEGIN
 SELECT CASE WHEN COALESCE((SELECT SUM(allocated_amount) FROM payment_order_allocations
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id
     AND allocation_status IN ('PENDING','CONFIRMED')),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_deposit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +COALESCE((SELECT SUM(allocated_amount) FROM payment_credit_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id),0)
   +NEW.allocated_amount > (SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
 THEN RAISE(ABORT,'payment allocations exceed net received amount') END;
 SELECT CASE WHEN (SELECT transaction_type FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>'TOP_UP'
   OR (SELECT source_payment_id FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)<>NEW.payment_id
   OR NEW.allocated_amount<>(SELECT amount FROM customer_credit_transactions WHERE business_id=NEW.business_id AND id=NEW.credit_transaction_id)
 THEN RAISE(ABORT,'credit allocation must target exact TOP_UP from same payment') END;
END;

-- D8 posting account must equal the source's financial account, not merely have the right direction.
CREATE TRIGGER trg_d8_source_account_insert BEFORE INSERT ON account_transactions
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM financial_transactions ft
   WHERE ft.business_id=NEW.business_id AND ft.id=NEW.financial_transaction_id AND (
     (ft.payment_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM payments WHERE business_id=ft.business_id AND id=ft.payment_id))
     OR (ft.expense_payment_allocation_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM expense_payment_allocations WHERE business_id=ft.business_id AND id=ft.expense_payment_allocation_id))
     OR (ft.refund_id IS NOT NULL AND NEW.financial_account_id=(SELECT refund_account_id FROM refunds WHERE business_id=ft.business_id AND id=ft.refund_id))
     OR (ft.account_adjustment_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM account_adjustments WHERE business_id=ft.business_id AND id=ft.account_adjustment_id))
     OR (ft.owner_funding_transaction_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM owner_funding_transactions WHERE business_id=ft.business_id AND id=ft.owner_funding_transaction_id))
     OR (ft.account_transfer_id IS NOT NULL AND NEW.financial_account_id IN (
       SELECT from_account_id FROM account_transfers WHERE business_id=ft.business_id AND id=ft.account_transfer_id
       UNION ALL SELECT to_account_id FROM account_transfers WHERE business_id=ft.business_id AND id=ft.account_transfer_id))
   )
 ) THEN RAISE(ABORT,'D8 account must match financial source account') END;
END;
CREATE TRIGGER trg_d8_source_account_update BEFORE UPDATE OF financial_account_id,financial_transaction_id ON account_transactions
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM financial_transactions ft
   WHERE ft.business_id=NEW.business_id AND ft.id=NEW.financial_transaction_id AND (
     (ft.payment_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM payments WHERE business_id=ft.business_id AND id=ft.payment_id))
     OR (ft.expense_payment_allocation_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM expense_payment_allocations WHERE business_id=ft.business_id AND id=ft.expense_payment_allocation_id))
     OR (ft.refund_id IS NOT NULL AND NEW.financial_account_id=(SELECT refund_account_id FROM refunds WHERE business_id=ft.business_id AND id=ft.refund_id))
     OR (ft.account_adjustment_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM account_adjustments WHERE business_id=ft.business_id AND id=ft.account_adjustment_id))
     OR (ft.owner_funding_transaction_id IS NOT NULL AND NEW.financial_account_id=(SELECT financial_account_id FROM owner_funding_transactions WHERE business_id=ft.business_id AND id=ft.owner_funding_transaction_id))
     OR (ft.account_transfer_id IS NOT NULL AND NEW.financial_account_id IN (
       SELECT from_account_id FROM account_transfers WHERE business_id=ft.business_id AND id=ft.account_transfer_id
       UNION ALL SELECT to_account_id FROM account_transfers WHERE business_id=ft.business_id AND id=ft.account_transfer_id))
   )
 ) THEN RAISE(ABORT,'D8 account must match financial source account') END;
END;

-- The aggregate triggers still require a single BEGIN IMMEDIATE transaction for race safety.


-- Additional D checks: source amount/cardinality, actor approval, and G3 sequence references.
CREATE TRIGGER trg_d7_source_amount BEFORE INSERT ON financial_transactions
BEGIN
 SELECT CASE WHEN
   (NEW.payment_id IS NOT NULL AND (
      NEW.amount<>(SELECT net_received_amount FROM payments WHERE business_id=NEW.business_id AND id=NEW.payment_id)
      OR NEW.transaction_type<>'PAYMENT' OR NEW.direction<>'IN'))
   OR (NEW.expense_payment_allocation_id IS NOT NULL AND (
      NEW.amount<>(SELECT paid_amount FROM expense_payment_allocations WHERE business_id=NEW.business_id AND id=NEW.expense_payment_allocation_id)
      OR NEW.transaction_type<>'EXPENSE' OR NEW.direction<>'OUT'))
   OR (NEW.refund_id IS NOT NULL AND (
      NEW.amount<>(SELECT refund_amount FROM refunds WHERE business_id=NEW.business_id AND id=NEW.refund_id)
      OR NEW.transaction_type<>'REFUND' OR NEW.direction<>'OUT'))
   OR (NEW.account_transfer_id IS NOT NULL AND (
      NEW.amount<>(SELECT transfer_amount FROM account_transfers WHERE business_id=NEW.business_id AND id=NEW.account_transfer_id)
      OR NEW.transaction_type<>'ACCOUNT_TRANSFER' OR NEW.direction<>'TRANSFER'))
   OR (NEW.account_adjustment_id IS NOT NULL AND (
      NEW.amount<>(SELECT amount FROM account_adjustments WHERE business_id=NEW.business_id AND id=NEW.account_adjustment_id)
      OR NEW.transaction_type<>'ACCOUNT_ADJUSTMENT'
      OR NEW.direction<>(SELECT direction FROM account_adjustments WHERE business_id=NEW.business_id AND id=NEW.account_adjustment_id)))
   OR (NEW.owner_funding_transaction_id IS NOT NULL AND (
      NEW.amount<>(SELECT amount FROM owner_funding_transactions WHERE business_id=NEW.business_id AND id=NEW.owner_funding_transaction_id)
      OR NEW.transaction_type<>'OWNER_FUNDING'
      OR NEW.direction<>(SELECT CASE WHEN owner_transaction_type IN ('CAPITAL_CONTRIBUTION','OWNER_LOAN_RECEIVED') THEN 'IN' ELSE 'OUT' END
        FROM owner_funding_transactions WHERE business_id=NEW.business_id AND id=NEW.owner_funding_transaction_id)))
 THEN RAISE(ABORT,'D7 amount/type/direction must match exactly one source') END;
 SELECT CASE WHEN NEW.supplier_payment_id IS NOT NULL
 THEN RAISE(ABORT,'D20 supplier source is deferred until F6 exists') END;
END;

CREATE TRIGGER trg_d16_topup_requires_confirmed_payment BEFORE INSERT ON customer_deposit_transactions
WHEN NEW.transaction_type='TOP_UP'
BEGIN
 SELECT CASE WHEN (SELECT payment_status FROM payments
   WHERE business_id=NEW.business_id AND id=NEW.source_payment_id) NOT IN ('PENDING','CONFIRMED')
   OR NOT EXISTS (SELECT 1 FROM financial_transactions ft WHERE ft.business_id=NEW.business_id
     AND ft.payment_id=NEW.source_payment_id AND ft.status='POSTED')
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft
       ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id
       WHERE ft.business_id=NEW.business_id AND ft.payment_id=NEW.source_payment_id AND ft.status='POSTED')<>1
 THEN RAISE(ABORT,'D16 TOP_UP requires pending/confirmed payment with posted D7/D8') END;
END;
CREATE TRIGGER trg_d19_topup_requires_confirmed_payment BEFORE INSERT ON customer_credit_transactions
WHEN NEW.transaction_type='TOP_UP'
BEGIN
 SELECT CASE WHEN (SELECT payment_status FROM payments
   WHERE business_id=NEW.business_id AND id=NEW.source_payment_id) NOT IN ('PENDING','CONFIRMED')
   OR NOT EXISTS (SELECT 1 FROM financial_transactions ft WHERE ft.business_id=NEW.business_id
     AND ft.payment_id=NEW.source_payment_id AND ft.status='POSTED')
   OR (SELECT COUNT(*) FROM account_transactions at JOIN financial_transactions ft
       ON ft.business_id=at.business_id AND ft.id=at.financial_transaction_id
       WHERE ft.business_id=NEW.business_id AND ft.payment_id=NEW.source_payment_id AND ft.status='POSTED')<>1
 THEN RAISE(ABORT,'D19 TOP_UP requires pending/confirmed payment with posted D7/D8') END;
END;

CREATE TRIGGER trg_d17_active_owner_approval BEFORE INSERT ON customer_deposit_transfers
BEGIN
 SELECT CASE WHEN (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D17 transfer requires ACTIVE OWNER approval') END;
END;
CREATE TRIGGER trg_d19a_completed_owner_approval BEFORE UPDATE OF transfer_status ON customer_credit_transfers
WHEN NEW.transfer_status='COMPLETED'
BEGIN
 SELECT CASE WHEN NEW.approved_by_user_id IS NULL OR NEW.completed_at IS NULL
   OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D19A completion requires ACTIVE OWNER approval and timestamp') END;
END;
CREATE TRIGGER trg_d8a_owner_approval_insert BEFORE INSERT ON account_adjustments
WHEN NEW.adjustment_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN NEW.approved_by_user_id IS NULL OR NEW.approved_at IS NULL
   OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D8A approval requires ACTIVE OWNER and timestamp') END;
END;
CREATE TRIGGER trg_d22_owner_approval_insert BEFORE INSERT ON owner_funding_transactions
WHEN NEW.transaction_status IN ('APPROVED','POSTED')
BEGIN
 SELECT CASE WHEN NEW.approved_by_user_id IS NULL OR NEW.approved_at IS NULL
   OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D22 approval requires ACTIVE OWNER and timestamp') END;
END;
CREATE TRIGGER trg_d4_reversal_preserves_approval BEFORE UPDATE ON payment_order_allocations
WHEN OLD.allocation_status='CONFIRMED' AND NEW.allocation_status='REVERSED'
 AND (NEW.approved_by_user_id IS NOT OLD.approved_by_user_id
   OR NEW.approved_at IS NOT OLD.approved_at
   OR NEW.approval_reason IS NOT OLD.approval_reason)
BEGIN SELECT RAISE(ABORT,'D4 reversal must preserve original approval evidence'); END;


CREATE TRIGGER trg_d3_payment_facts_immutable BEFORE UPDATE ON payments
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.payment_number<>OLD.payment_number
 OR NEW.idempotency_key<>OLD.idempotency_key OR NEW.payload_hash<>OLD.payload_hash
 OR NEW.settlement_id<>OLD.settlement_id OR NEW.payer_customer_id IS NOT OLD.payer_customer_id
 OR NEW.payment_method_id<>OLD.payment_method_id OR NEW.financial_account_id<>OLD.financial_account_id
 OR NEW.payer_name IS NOT OLD.payer_name OR NEW.payer_type<>OLD.payer_type
 OR NEW.received_amount<>OLD.received_amount OR NEW.change_amount<>OLD.change_amount
 OR NEW.net_received_amount<>OLD.net_received_amount OR NEW.reference_number IS NOT OLD.reference_number
 OR NEW.received_by_user_id<>OLD.received_by_user_id OR NEW.received_at<>OLD.received_at
 OR NEW.notes IS NOT OLD.notes
BEGIN SELECT RAISE(ABORT,'D3 payment facts are immutable after receipt'); END;

CREATE TRIGGER trg_d3_confirmed_metadata_immutable BEFORE UPDATE ON payments
WHEN OLD.payment_status IN ('CONFIRMED','REVERSED')
 AND (NEW.confirmed_by_user_id IS NOT OLD.confirmed_by_user_id OR NEW.confirmed_at IS NOT OLD.confirmed_at)
BEGIN SELECT RAISE(ABORT,'D3 confirmation evidence is immutable after confirmation'); END;

-- D5/D6 allocations are immutable provenance links; correction uses ledger reversal.
CREATE TRIGGER trg_d5_no_update BEFORE UPDATE ON payment_deposit_allocations
BEGIN SELECT RAISE(ABORT,'D5 payment/deposit provenance is immutable'); END;
CREATE TRIGGER trg_d5_no_delete BEFORE DELETE ON payment_deposit_allocations
BEGIN SELECT RAISE(ABORT,'D5 payment/deposit provenance is immutable'); END;
CREATE TRIGGER trg_d6_no_update BEFORE UPDATE ON payment_credit_allocations
BEGIN SELECT RAISE(ABORT,'D6 payment/credit provenance is immutable'); END;
CREATE TRIGGER trg_d6_no_delete BEFORE DELETE ON payment_credit_allocations
BEGIN SELECT RAISE(ABORT,'D6 payment/credit provenance is immutable'); END;

CREATE TRIGGER trg_d12_requires_order_attribution_insert BEFORE INSERT ON refunds
WHEN NEW.order_id IS NULL AND EXISTS (
 SELECT 1 FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id
)
BEGIN SELECT RAISE(ABORT,'D12 refund must identify order when payment has D4 allocations'); END;
CREATE TRIGGER trg_d12_requires_order_attribution_update BEFORE UPDATE OF order_id,payment_id ON refunds
WHEN NEW.order_id IS NULL AND EXISTS (
 SELECT 1 FROM payment_order_allocations WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id
)
BEGIN SELECT RAISE(ABORT,'D12 refund must identify order when payment has D4 allocations'); END;
CREATE TRIGGER trg_d12_order_source_validate_update BEFORE UPDATE OF payment_id,order_id ON refunds
WHEN NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM payment_order_allocations
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
 ) THEN RAISE(ABORT,'D12 order attribution must match payment/order D4 allocation') END;
END;
CREATE TRIGGER trg_d12_order_source_validate BEFORE INSERT ON refunds
WHEN NEW.order_id IS NOT NULL
BEGIN
 SELECT CASE WHEN NOT EXISTS (
   SELECT 1 FROM payment_order_allocations
   WHERE business_id=NEW.business_id AND payment_id=NEW.payment_id AND order_id=NEW.order_id
 ) THEN RAISE(ABORT,'D12 order attribution must match payment/order D4 allocation') END;
END;
CREATE TRIGGER trg_d12_initial_state BEFORE INSERT ON refunds
WHEN NEW.refund_status<>'REQUESTED'
BEGIN SELECT RAISE(ABORT,'D12 refund must start REQUESTED'); END;
CREATE TRIGGER trg_d12_owner_approval BEFORE UPDATE OF refund_status ON refunds
WHEN NEW.refund_status IN ('APPROVED','PAID')
BEGIN
 SELECT CASE WHEN NEW.approved_by_user_id IS NULL
   OR (SELECT role FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'OWNER'
   OR (SELECT status FROM users WHERE business_id=NEW.business_id AND id=NEW.approved_by_user_id)<>'ACTIVE'
 THEN RAISE(ABORT,'D12 approval requires ACTIVE OWNER') END;
END;
CREATE TRIGGER trg_d12_facts_immutable BEFORE UPDATE ON refunds
WHEN NEW.id<>OLD.id OR NEW.business_id<>OLD.business_id OR NEW.refund_number<>OLD.refund_number
 OR NEW.payment_id<>OLD.payment_id OR NEW.order_id IS NOT OLD.order_id
 OR NEW.refund_amount<>OLD.refund_amount OR NEW.refund_method_id<>OLD.refund_method_id
 OR NEW.refund_account_id<>OLD.refund_account_id OR NEW.reason<>OLD.reason
 OR NEW.requested_by_user_id<>OLD.requested_by_user_id OR NEW.created_at<>OLD.created_at
 OR (OLD.refund_status='PAID' AND NEW.refund_status='PAID')
BEGIN SELECT RAISE(ABORT,'D12 refund facts are immutable; only status/approval metadata may change'); END;
CREATE TRIGGER trg_d12_state_transition BEFORE UPDATE OF refund_status ON refunds
WHEN NOT (OLD.refund_status=NEW.refund_status
 OR (OLD.refund_status='REQUESTED' AND NEW.refund_status IN ('APPROVED','REJECTED'))
 OR (OLD.refund_status='APPROVED' AND NEW.refund_status IN ('PAID','REJECTED')))
BEGIN SELECT RAISE(ABORT,'invalid D12 refund state transition'); END;
