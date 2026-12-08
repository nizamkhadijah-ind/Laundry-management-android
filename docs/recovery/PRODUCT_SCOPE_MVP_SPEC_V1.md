# Product Scope and MVP Classification — Working Specification v1.0

Status: IMPORTED FROM USER-PROVIDED CHAT; classification is recorded as the user's stated baseline. This document does not silently reconcile conflicts with older specifications.
Source archive: docs/recovery/chat-archives/2026-12-08-product-mvp-unification.md
Date recorded: 2026-12-08

## 1. Scope tiers
| Tier | Definition |
|---|---|
| MVP Inti | Minimum functions required for laundry operations |
| MVP Lanjutan | Features approved for MVP but implemented after the foundation is stable |
| MVP tahap ekosistem | Ecosystem/central-service capabilities explicitly placed within the MVP scope by this source |
| Roadmap | Post-MVP development; not required for the initial release |

**Scope governance rule:** complexity or late implementation timing is not sufficient reason to reclassify an approved MVP feature as Roadmap. Implementation sequencing and product scope are separate dimensions.

## 2. MVP module classification

### A. App foundation — MVP Inti
- Business identity and profile.
- Guided onboarding.
- Owner and employee login.
- PIN and session management.
- Individual permissions.
- Five-menu navigation.
- Local database.
- Offline-first operation.
- Audit trail.
- Theme and Indonesian language.
- Business settings.

### B. Laundry operations — MVP Inti
- Customers and automatic member numbers.
- Kiloan and satuan service catalog.
- Service variants and tariffs.
- Orders with multiple services.
- Weight and price calculation.
- Discounts and additional fees.
- Basic payments, down payments, and settlement.
- Production and QC.
- Order handover.
- Basic cancellation and refunds.
- Basic incident handling.
- Automatic order numbers.
- Digital receipt, PDF, and WhatsApp.
- Search and history.
- Operational dashboard.

### C. Finance — MVP Lanjutan
- Complete payments and cross-order allocation.
- Receivables and deposits.
- Customer-held balances.
- Advanced refunds and corrections.
- Multiple cash, bank, and e-wallet accounts.
- Inter-account transfers.
- Expenses and petty cash.
- Owner capital, drawings, and loans.
- Cash closing.
- Financial reports.

### D. Business management — MVP Lanjutan
- Inventory and stocktaking.
- Material usage.
- Assets and maintenance.
- Employee management.
- Task assignment and monitoring.
- Operational checklists.
- Reminders and notifications.
- Full complaints and rework handling.
- Basic CRM.
- Business documents and transaction evidence.
- Automatic and manual backup.
- Data restoration.

### E. Customer and growth — MVP Lanjutan
- Laundry membership.
- Points and rewards catalog.
- Vouchers and referrals.
- Promotions.
- Customer segmentation.
- Customer analytics.
- Satisfaction ratings.
- Promotion effectiveness reports.

### F. Perfume ecosystem and central services — MVP tahap ekosistem
- Perfume partner registration.
- Packages and licenses.
- Transaction credits.
- Perfume partner points.
- Grace period.
- Credit and reward redemption.
- Central approvals.
- Web administrator panel.
- Central announcements.
- Server synchronization.

All listed MVP modules remain in MVP scope under this source. The grouping controls implementation order, not removal from MVP.

## 3. Explicitly deferred to Roadmap in this source
- Multi-branch and multi-warehouse.
- Simultaneous multi-device use.
- Separate customer app or portal (source says it had previously been decided not to be part of the current roadmap; preserve this exact status and do not reinterpret).
- Desktop application or operational web platform.
- Cloud synchronization and Google Drive integration.
- Automatic bank, QRIS, and payment-gateway integration.
- External accounting integration.
- Biometric attendance, GPS, and full payroll.
- Automatic stock usage based on service recipes.
- Predictive analytics and AI.
- Advanced marketing automation.
- Supplier system and purchase payables.

## 4. Cross-module architecture requirements
| Area | Requirement |
|---|---|
| Data | Isolate each business's data |
| Transactions | Atomic and idempotent recording |
| Finance | Ledger-based; do not directly overwrite balances |
| History | Corrections append records; do not erase history |
| Pricing | Snapshot transaction-time prices and rules |
| Permissions | Enforce in business logic |
| Offline | Core operations remain available offline |
| Synchronization | Queue, unique IDs, and conflict handling |
| Backup | Encryption, validation, and safe restoration |
| Files | Store metadata in database; manage file content separately |
| Security | Android Keystore and data protection |
| Compatibility | Database evolves through migrations |

Keep these balance domains distinct: transaction credits, perfume partner points, laundry customer points, and customer payments. They have different sources, purposes, rights, and correction rules.

## 5. Proposed implementation sequence (sequence is not a scope reclassification)
1. Foundation and security: database, business identity, users, PIN, permissions, audit, onboarding.
2. Customers and service catalog: customer data, services, variants, tariffs, calculation configuration.
3. Order transaction engine: order creation, calculation, basic payment, correction, cancellation, refund.
4. Production and handover: stages, QC, basic tasks, incidents, handover.
5. Receipt and operational experience: search, history, dashboard, receipt, WhatsApp, printer.
6. Complete finance and business control: financial accounts, inventory, assets, expenses, checklists, reports, backup.
7. CRM, customers, and growth: membership, loyalty, promotions, vouchers, referrals, full complaints, analytics.
8. Perfume ecosystem and central services: licenses, credits, partner points, approvals, admin panel, synchronization.

Each phase must be divided into small milestones testable on a physical Android device.

## 6. Required consistency audit topics before implementation
- Order value changes after down payment.
- Cancellation after production work has begun.
- Partial handover: item quantities, payment, and points.
- Inventory and expenses: prevent double-counting purchases.
- Perfume credits and points: lot expiry and reversal transactions.
- Cross-device restoration using a recovery password.
- Offline synchronization conflicts and pending approvals.
- Permissions for sensitive actions and owner exceptions.
- Configuration snapshots: later price/rule/template changes must not rewrite transaction history.

A complete feature list is not evidence that the design is ready for coding. Perform dependency and consistency audits before final ERD, database structure, transaction rules, and Android architecture.

## 7. Reconciliation flags against prior project records
These are audit flags only; no automatic resolution is made here:
- This source places cloud synchronization in Roadmap, while prior technical discussions include an offline transactional outbox and central ecosystem synchronization. Distinguish local queue infrastructure from post-MVP cloud sync and define the boundary.
- This source places a web administrator panel and server synchronization in MVP ecosystem, while operational web platform is Roadmap. Define central admin web scope separately from a web interface for laundry operations.
- This source places supplier system and purchase payables in Roadmap, while inventory/purchase/accepted-receipt workflows have appeared in earlier design material. Preserve existing decisions and reconcile exact supplier/payable scope before schema changes.
- This source groups full inventory and backup in MVP Lanjutan, not MVP Inti. Do not downgrade their MVP status because of implementation timing.
- This source lists customer portal as excluded from the current roadmap; retain this exact exclusion unless the user explicitly changes it.

## 8. Decision status discipline
For each future change record: status (PROPOSED / APPROVED / DEFERRED / REJECTED), date, rationale, affected modules/documents, and whether scope classification changes. Never promote a proposal to APPROVED without explicit user confirmation.
