package com.nizamkhadijah.laundrymanagement.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountAdjustmentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransferDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AttachmentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CashCountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BackupJobDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingVersionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerCreditDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositTransferDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerFollowUpDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerNoteDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerPreferenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.DocumentNumberSequenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ExpenseDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinanceLedgerDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCacheDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OnboardingProgressDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderReferenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditLotDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditUsageAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentMethodDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PerfumePartnerProfileDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptDocumentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateVersionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RegisteredDeviceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceAdditionalFeeDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceCategoryDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceVariantDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ExportJobDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.DataExportFileDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentEventDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverCancellationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverItemDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderItemProductionStageDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageEventDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionWorkflowDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckFindingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReworkJobDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CommunicationLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.MessageTemplateDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDeliveryLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OwnerFundingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableReadDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RefundDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderDeliveryAttemptDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderInstanceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReportReadDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskAssigneeDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TenantRegistrationRequestDao
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransferEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BackupJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingVersionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CashCountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransferEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransferEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerNoteEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerPreferenceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.DocumentNumberSequenceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpenseEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExpensePaymentAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialAccountEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEventEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverCancellationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderRevisionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OwnerFundingTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerProgramRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentCreditAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentDepositAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentOrderAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentSettlementEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEventEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionWorkflowEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.QualityCheckFindingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptDocumentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateVersionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableWriteOffEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RefundEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReworkJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskAssigneeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CommunicationLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.MessageTemplateEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationDeliveryLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderDeliveryAttemptEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderInstanceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExportJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.DataExportFileEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TenantRegistrationRequestEntity

@Database(
    entities = [
        BusinessEntity::class,
        UserEntity::class,
        UserPermissionEntity::class,
        RegisteredDeviceEntity::class,
        UserSessionEntity::class,
        BusinessSecuritySettingsEntity::class,
        AuditLogEntity::class,
        OnboardingProgressEntity::class,
        CustomerEntity::class,
        CustomerNoteEntity::class,
        CustomerPreferenceEntity::class,
        CustomerFollowUpEntity::class,
        ServiceCategoryEntity::class,
        ServiceEntity::class,
        ServiceVariantEntity::class,
        ServiceAdditionalFeeEntity::class,
        OrderEntity::class,
        OrderItemEntity::class,
        OrderAdjustmentEntity::class,
        OrderRevisionEntity::class,
        DocumentNumberSequenceEntity::class,
        LicenseCacheEntity::class,
        PerfumePartnerProfileEntity::class,
        PartnerProgramRuleEntity::class,
        PartnerCreditLotEntity::class,
        PartnerCreditTransactionEntity::class,
        PartnerCreditUsageAllocationEntity::class,
        ProductionWorkflowEntity::class,
        ProductionStageEntity::class,
        OrderItemProductionStageEntity::class,
        ProductionStageEventEntity::class,
        TaskEntity::class,
        TaskAssigneeEntity::class,
        QualityCheckEntity::class,
        QualityCheckFindingEntity::class,
        OrderHandoverEntity::class,
        OrderHandoverItemEntity::class,
        OrderHandoverCancellationEntity::class,
        IncidentEntity::class,
        IncidentEventEntity::class,
        ReworkJobEntity::class,
        FinancialAccountEntity::class,
        PaymentMethodEntity::class,
        PaymentSettlementEntity::class,
        PaymentEntity::class,
        PaymentOrderAllocationEntity::class,
        PaymentDepositAllocationEntity::class,
        PaymentCreditAllocationEntity::class,
        FinancialTransactionEntity::class,
        AccountTransactionEntity::class,
        AccountAdjustmentEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseEntity::class,
        ExpensePaymentAllocationEntity::class,
        RefundEntity::class,
        ReceivableEntity::class,
        ReceivableWriteOffEntity::class,
        CustomerDepositEntity::class,
        CustomerDepositTransactionEntity::class,
        CustomerDepositTransferEntity::class,
        CustomerCreditEntity::class,
        CustomerCreditTransferEntity::class,
        CustomerCreditTransactionEntity::class,
        AccountTransferEntity::class,
        OwnerFundingTransactionEntity::class,
        CashCountEntity::class,
        BusinessSettingEntity::class,
        BusinessSettingVersionEntity::class,
        AttachmentEntity::class,
        ReceiptTemplateEntity::class,
        ReceiptTemplateVersionEntity::class,
        ReceiptDocumentEntity::class,
        BackupJobEntity::class,
        ReminderRuleEntity::class,
        ReminderInstanceEntity::class,
        ReminderDeliveryAttemptEntity::class,
        NotificationEntity::class,
        NotificationDeliveryLogEntity::class,
        MessageTemplateEntity::class,
        CommunicationLogEntity::class,
        ExportJobEntity::class,
        DataExportFileEntity::class,
        TenantRegistrationRequestEntity::class
    ],
    version = 18,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun businessDao(): BusinessDao

    abstract fun userDao(): UserDao

    abstract fun userPermissionDao(): UserPermissionDao

    abstract fun registeredDeviceDao(): RegisteredDeviceDao

    abstract fun userSessionDao(): UserSessionDao

    abstract fun businessSecuritySettingsDao(): BusinessSecuritySettingsDao

    abstract fun auditLogDao(): AuditLogDao

    abstract fun onboardingProgressDao(): OnboardingProgressDao

    abstract fun customerDao(): CustomerDao

    abstract fun customerNoteDao(): CustomerNoteDao

    abstract fun customerPreferenceDao(): CustomerPreferenceDao

    abstract fun customerFollowUpDao(): CustomerFollowUpDao

    abstract fun serviceCategoryDao(): ServiceCategoryDao

    abstract fun serviceDao(): ServiceDao

    abstract fun serviceVariantDao(): ServiceVariantDao

    abstract fun serviceAdditionalFeeDao(): ServiceAdditionalFeeDao

    abstract fun orderReferenceDao(): OrderReferenceDao

    abstract fun orderDao(): OrderDao

    abstract fun documentNumberSequenceDao(): DocumentNumberSequenceDao

    abstract fun licenseCacheDao(): LicenseCacheDao

    abstract fun perfumePartnerProfileDao(): PerfumePartnerProfileDao

    abstract fun partnerProgramRuleDao(): PartnerProgramRuleDao

    abstract fun partnerCreditLotDao(): PartnerCreditLotDao

    abstract fun partnerCreditTransactionDao(): PartnerCreditTransactionDao

    abstract fun partnerCreditUsageAllocationDao(): PartnerCreditUsageAllocationDao

    abstract fun productionWorkflowDao(): ProductionWorkflowDao
    abstract fun productionStageDao(): ProductionStageDao
    abstract fun orderItemProductionStageDao(): OrderItemProductionStageDao
    abstract fun productionStageEventDao(): ProductionStageEventDao
    abstract fun taskDao(): TaskDao
    abstract fun taskAssigneeDao(): TaskAssigneeDao
    abstract fun qualityCheckDao(): QualityCheckDao
    abstract fun qualityCheckFindingDao(): QualityCheckFindingDao
    abstract fun orderHandoverDao(): OrderHandoverDao
    abstract fun orderHandoverItemDao(): OrderHandoverItemDao
    abstract fun orderHandoverCancellationDao(): OrderHandoverCancellationDao
    abstract fun incidentDao(): IncidentDao
    abstract fun incidentEventDao(): IncidentEventDao
    abstract fun reworkJobDao(): ReworkJobDao
    abstract fun businessSettingDao(): BusinessSettingDao
    abstract fun businessSettingVersionDao(): BusinessSettingVersionDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun receiptTemplateDao(): ReceiptTemplateDao
    abstract fun receiptTemplateVersionDao(): ReceiptTemplateVersionDao
    abstract fun receiptDocumentDao(): ReceiptDocumentDao
    abstract fun customerDepositTransferDao(): CustomerDepositTransferDao
    abstract fun financialAccountDao(): FinancialAccountDao
    abstract fun paymentMethodDao(): PaymentMethodDao
    abstract fun paymentSettlementDao(): PaymentSettlementDao
    abstract fun paymentDao(): PaymentDao
    abstract fun paymentOrderAllocationDao(): PaymentOrderAllocationDao
    abstract fun paymentDepositAllocationDao(): PaymentDepositAllocationDao
    abstract fun paymentCreditAllocationDao(): PaymentCreditAllocationDao
    abstract fun financialTransactionDao(): FinancialTransactionDao
    abstract fun accountTransactionDao(): AccountTransactionDao
    abstract fun backupJobDao(): BackupJobDao
    abstract fun receivableReadDao(): ReceivableReadDao
    abstract fun reminderRuleDao(): ReminderRuleDao
    abstract fun reminderInstanceDao(): ReminderInstanceDao
    abstract fun reminderDeliveryAttemptDao(): ReminderDeliveryAttemptDao
    abstract fun notificationDao(): NotificationDao
    abstract fun notificationDeliveryLogDao(): NotificationDeliveryLogDao
    abstract fun messageTemplateDao(): MessageTemplateDao
    abstract fun communicationLogDao(): CommunicationLogDao
    abstract fun exportJobDao(): ExportJobDao
    abstract fun dataExportFileDao(): DataExportFileDao
    abstract fun reportReadDao(): ReportReadDao
    abstract fun refundDao(): RefundDao
    abstract fun receivableDao(): ReceivableDao
    abstract fun customerDepositDao(): CustomerDepositDao
    abstract fun customerCreditDao(): CustomerCreditDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun accountAdjustmentDao(): AccountAdjustmentDao
    abstract fun accountTransferDao(): AccountTransferDao
    abstract fun ownerFundingDao(): OwnerFundingDao
    abstract fun cashCountDao(): CashCountDao
    abstract fun financeLedgerDao(): FinanceLedgerDao
    abstract fun tenantRegistrationRequestDao(): TenantRegistrationRequestDao

    companion object {
        const val DATABASE_NAME = "zamira_wash_local.db"
        const val DATABASE_VERSION = 18

        private inline fun runLoggedMigration(
            fromVersion: Int,
            toVersion: Int,
            db: SupportSQLiteDatabase,
            block: () -> Unit
        ) {
            DatabaseStartupDiagnostics.logMigrationStart(fromVersion, toVersion, db)
            try {
                block()
                DatabaseStartupDiagnostics.logMigrationSuccess(fromVersion, toVersion, db)
            } catch (t: Throwable) {
                DatabaseStartupDiagnostics.logMigrationFailure(fromVersion, toVersion, db, t)
                throw t
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(1, 2, db) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `users` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL,
                        `phone` TEXT,
                        `pin_hash` TEXT NOT NULL,
                        `pin_salt` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `last_login_at` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_business_id_id` ON `users` (`business_id`, `id`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(2, 3, db) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_permissions` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `permission_code` TEXT NOT NULL,
                        `is_allowed` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_user_permissions_business_id_user_id_permission_code` ON `user_permissions` (`business_id`, `user_id`, `permission_code`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_permissions_business_id_permission_code` ON `user_permissions` (`business_id`, `permission_code`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_permissions_user_id` ON `user_permissions` (`user_id`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(3, 4, db) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `registered_devices` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `device_name` TEXT NOT NULL,
                        `device_type` TEXT NOT NULL,
                        `app_installation_id` TEXT NOT NULL,
                        `central_device_id` TEXT,
                        `is_primary` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `registered_at` INTEGER NOT NULL,
                        `last_seen_at` INTEGER,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_registered_devices_business_id_id` ON `registered_devices` (`business_id`, `id`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_registered_devices_business_id_app_installation_id` ON `registered_devices` (`business_id`, `app_installation_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_registered_devices_business_id_is_primary_status` ON `registered_devices` (`business_id`, `is_primary`, `status`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_sessions` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `device_id` TEXT NOT NULL,
                        `started_at` INTEGER NOT NULL,
                        `last_activity_at` INTEGER NOT NULL,
                        `locked_at` INTEGER,
                        `ended_at` INTEGER,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`, `user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`business_id`, `device_id`) REFERENCES `registered_devices`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_user_id` ON `user_sessions` (`business_id`, `user_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_device_id` ON `user_sessions` (`business_id`, `device_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_device_id_status` ON `user_sessions` (`business_id`, `device_id`, `status`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_sessions_business_id_status` ON `user_sessions` (`business_id`, `status`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_security_settings` (
                        `business_id` TEXT NOT NULL,
                        `idle_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
                        `background_timeout` TEXT NOT NULL DEFAULT 'FIVE_MINUTES',
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`business_id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `business_security_settings` (
                        `business_id`, `idle_timeout`, `background_timeout`, `updated_at`
                    )
                    SELECT `id`, 'FIVE_MINUTES', 'FIVE_MINUTES', `updated_at`
                    FROM `businesses`
                    """.trimIndent()
                )

                installConstraintTriggers(db)
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(4, 5, db) {
                db.execSQL(
                    "ALTER TABLE `users` ADD COLUMN `must_change_pin` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(5, 6, db) {
                preflightV5DataOrThrow(db)

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audit_logs` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `actor_user_id` TEXT,
                        `actor_type` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `entity_type` TEXT NOT NULL,
                        `entity_id` TEXT NOT NULL,
                        `before_data` TEXT,
                        `after_data` TEXT,
                        `reason` TEXT,
                        `device_id` TEXT,
                        `correlation_id` TEXT,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`business_id`, `actor_user_id`) REFERENCES `users`(`business_id`, `id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_audit_logs_business_id_id` ON `audit_logs` (`business_id`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_logs_business_id_created_at_id` ON `audit_logs` (`business_id`, `created_at`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_logs_business_id_entity_type_entity_id_created_at_id` ON `audit_logs` (`business_id`, `entity_type`, `entity_id`, `created_at`, `id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_audit_logs_business_id_actor_user_id_created_at_id` ON `audit_logs` (`business_id`, `actor_user_id`, `created_at`, `id`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `onboarding_progress` (
                        `id` TEXT NOT NULL,
                        `business_id` TEXT NOT NULL,
                        `step_code` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `completed_at` INTEGER,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`business_id`) REFERENCES `businesses`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_onboarding_progress_business_id_id` ON `onboarding_progress` (`business_id`, `id`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_onboarding_progress_business_id_step_code` ON `onboarding_progress` (`business_id`, `step_code`)"
                )

                installConstraintTriggers(db)
                assertForeignKeyCheckClean(db, "pasca migrasi v5 -> v6")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(6, 7, db) {
                assertForeignKeyCheckClean(db, "preflight migrasi v6 -> v7")
                DomainBDatabaseContract.execCreateTablesAndIndexes6To7(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                assertForeignKeyCheckClean(db, "pasca migrasi v6 -> v7")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(7, 8, db) {
                assertForeignKeyCheckClean(db, "preflight migrasi v7 -> v8")
                DomainGDatabaseContract.execCreateTablesAndIndexes7To8(db)
                installConstraintTriggers(db)
                assertForeignKeyCheckClean(db, "pasca migrasi v7 -> v8")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) = runLoggedMigration(8, 9, db) {
                assertForeignKeyCheckClean(db, "preflight migrasi v8 -> v9")
                DomainHAndEM3DatabaseContract.execCreateTablesAndIndexes8To9(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                assertForeignKeyCheckClean(db, "pasca migrasi v8 -> v9")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate9To10(db = db, midMigrationHook = null)
            }
        }

        internal fun migrate9To10(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(9, 10, db) {
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                // DEC-154 wajib dilaksanakan PERTAMA sebelum membuat tabel, indeks, trigger, atau seed apa pun.
                assertDec154LegacyOrdersTerminalOrThrow(db)
                assertForeignKeyCheckClean(db, "preflight migrasi v9 -> v10")

                DomainCDatabaseContract.execCreateTablesAndIndexes9To10(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                DomainCDatabaseContract.seedDefaultMediumWorkflows9To10(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v9 -> v10")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate10To11(db = db, midMigrationHook = null)
            }
        }

        internal fun migrate10To11(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(10, 11, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v10 -> v11")

                DomainCDatabaseContract.execCreateTablesAndIndexes10To11(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v10 -> v11")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate11To12(db = db, midMigrationHook = null)
            }
        }

        internal fun migrate11To12(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(11, 12, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v11 -> v12")

                DomainDDatabaseContract.execCreateTablesAndIndexes11To12(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                DomainDDatabaseContract.seedMinimumAccountsAndMethods11To12(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v11 -> v12")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate12To13(db = db)
            }
        }

        internal fun migrate12To13(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null,
            perBusinessSeedHook: ((String, SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(12, 13, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v12 -> v13")

                DomainGDatabaseContract.execCreateTablesAndIndexes12To13(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                DomainGDatabaseContract.seedDefaultSettings12To13(
                    db = db,
                    perBusinessHook = perBusinessSeedHook
                )

                assertForeignKeyCheckClean(db, "pasca migrasi v12 -> v13")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate13To14(db = db)
            }
        }

        internal fun migrate13To14(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null,
            perBusinessSeedHook: ((String, SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(13, 14, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v13 -> v14")

                DomainGDatabaseContract.execCreateTablesAndIndexes13To14(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                DomainGDatabaseContract.seedDefaultReceiptTemplates13To14(
                    db = db,
                    perBusinessHook = perBusinessSeedHook
                )

                assertForeignKeyCheckClean(db, "pasca migrasi v13 -> v14")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate14To15(db = db)
            }
        }

        internal fun migrate14To15(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(14, 15, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v14 -> v15")

                DomainGDatabaseContract.execCreateTablesAndIndexes14To15(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v14 -> v15")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate15To16(db = db)
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate16To17(db = db)
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrate17To18(db = db)
            }
        }

        internal fun migrate15To16(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(15, 16, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v15 -> v16")

                DomainGM603DatabaseContract.execCreateTablesAndIndexes15To16(db)
                midMigrationHook?.invoke(db)
                installCanonicalPartialIndexes(db)
                installConstraintTriggers(db)
                DomainGM603DatabaseContract.seedDefaultRulesAndTemplates15To16(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v15 -> v16")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        internal fun migrate16To17(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(16, 17, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v16 -> v17")

                DomainGM604DatabaseContract.execCreateTablesAndIndexes16To17(db)
                midMigrationHook?.invoke(db)
                installConstraintTriggers(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v16 -> v17")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        internal fun migrate17To18(
            db: SupportSQLiteDatabase,
            midMigrationHook: ((SupportSQLiteDatabase) -> Unit)? = null
        ) = runLoggedMigration(17, 18, db) {
            if (!db.inTransaction()) {
                db.setForeignKeyConstraintsEnabled(true)
            }
            val ownTransaction = !db.inTransaction()
            if (ownTransaction) {
                db.beginTransaction()
            }
            try {
                assertForeignKeyCheckClean(db, "preflight migrasi v17 -> v18")

                TenantRegistrationDatabaseContract.execCreateTablesAndIndexes17To18(db)
                midMigrationHook?.invoke(db)
                installConstraintTriggers(db)

                assertForeignKeyCheckClean(db, "pasca migrasi v17 -> v18")
                if (ownTransaction) {
                    db.setTransactionSuccessful()
                }
            } finally {
                if (ownTransaction) {
                    db.endTransaction()
                }
            }
        }

        private fun assertDec154LegacyOrdersTerminalOrThrow(db: SupportSQLiteDatabase) {
            val breakdown = mutableListOf<String>()
            var totalNonTerminal = 0
            db.query(
                """
                SELECT COALESCE(`order_status`, '<NULL>') AS st, COUNT(*) AS cnt
                FROM `orders`
                WHERE `order_status` IS NULL
                   OR `order_status` NOT IN ('HANDED_OVER', 'CANCELLED')
                GROUP BY `order_status`
                ORDER BY st ASC
                """.trimIndent()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val status = cursor.getString(0)
                    val count = cursor.getInt(1)
                    totalNonTerminal += count
                    breakdown += "$status=$count"
                }
            }
            if (totalNonTerminal > 0) {
                throw IllegalStateException(
                    "DEC-154: Migrasi v9 -> v10 ditolak karena masih terdapat $totalNonTerminal pesanan nonterminal (${breakdown.joinToString(", ")}). Selesaikan atau batalkan seluruh pesanan sebelum upgrade."
                )
            }
        }

        private fun preflightV5DataOrThrow(db: SupportSQLiteDatabase) {
            assertForeignKeyCheckClean(db, "preflight migrasi v5 -> v6")

            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `businesses` WHERE `business_status` NOT IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')",
                label = "businesses.business_status tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `businesses` WHERE `registration_status` NOT IN ('LOCAL_ONLY', 'PENDING', 'VERIFIED', 'REJECTED')",
                label = "businesses.registration_status tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `users` WHERE `role` NOT IN ('OWNER', 'EMPLOYEE')",
                label = "users.role tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `users` WHERE `status` NOT IN ('ACTIVE', 'INACTIVE')",
                label = "users.status tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `users` WHERE `must_change_pin` NOT IN (0, 1)",
                label = "users.must_change_pin tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `user_permissions` WHERE `is_allowed` NOT IN (0, 1)",
                label = "user_permissions.is_allowed tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `registered_devices` WHERE `device_type` NOT IN ('PHONE', 'TABLET', 'OTHER')",
                label = "registered_devices.device_type tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `registered_devices` WHERE `status` NOT IN ('ACTIVE', 'REVOKED', 'REPLACED')",
                label = "registered_devices.status tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `registered_devices` WHERE `is_primary` NOT IN (0, 1)",
                label = "registered_devices.is_primary tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = """
                    SELECT COUNT(*) FROM (
                        SELECT `business_id` FROM `registered_devices`
                        WHERE `is_primary` = 1 AND `status` = 'ACTIVE'
                        GROUP BY `business_id`
                        HAVING COUNT(*) > 1
                    )
                """.trimIndent(),
                label = "lebih dari satu perangkat primary ACTIVE per business"
            )
            assertZeroViolations(
                db = db,
                sql = "SELECT COUNT(*) FROM `user_sessions` WHERE `status` NOT IN ('ACTIVE', 'LOCKED', 'ENDED')",
                label = "user_sessions.status tidak valid"
            )
            assertZeroViolations(
                db = db,
                sql = """
                    SELECT COUNT(*) FROM `user_sessions`
                    WHERE (`status` = 'ACTIVE' AND (`locked_at` IS NOT NULL OR `ended_at` IS NOT NULL))
                       OR (`status` = 'LOCKED' AND (`locked_at` IS NULL OR `ended_at` IS NOT NULL))
                       OR (`status` = 'ENDED' AND `ended_at` IS NULL)
                """.trimIndent(),
                label = "user_sessions tidak memenuhi invarian timestamp status/locked_at/ended_at"
            )
            assertZeroViolations(
                db = db,
                sql = """
                    SELECT COUNT(*) FROM (
                        SELECT `business_id`, `device_id` FROM `user_sessions`
                        WHERE `status` = 'ACTIVE'
                        GROUP BY `business_id`, `device_id`
                        HAVING COUNT(*) > 1
                    )
                """.trimIndent(),
                label = "lebih dari satu sesi ACTIVE per perangkat"
            )
            assertZeroViolations(
                db = db,
                sql = """
                    SELECT COUNT(*) FROM `business_security_settings`
                    WHERE `idle_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                       OR `background_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                """.trimIndent(),
                label = "business_security_settings berisi durasi auto-lock tidak valid"
            )
        }

        private fun assertZeroViolations(
            db: SupportSQLiteDatabase,
            sql: String,
            label: String
        ) {
            val count = db.query(sql).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            if (count > 0) {
                throw IllegalStateException(
                    "Migrasi v5 -> v6 ditolak pada preflight: $label ($count baris melanggar)"
                )
            }
        }

        private fun assertForeignKeyCheckClean(
            db: SupportSQLiteDatabase,
            stage: String
        ) {
            db.query("PRAGMA foreign_key_check").use { cursor ->
                if (cursor.moveToFirst()) {
                    val table = cursor.getString(0)
                    val rowId = cursor.getLong(1)
                    val parent = cursor.getString(2)
                    throw IllegalStateException(
                        "Migrasi mendeteksi pelanggaran foreign key pada $stage: table=$table, rowid=$rowId, parent=$parent"
                    )
                }
            }
        }

        private val canonicalTriggerSpecs: List<ManagedTriggerSpec> = listOf(
            ManagedTriggerSpec(
                name = "trg_businesses_validate_insert",
                tableName = "businesses",
                createSql = """
                    CREATE TRIGGER `trg_businesses_validate_insert`
                    BEFORE INSERT ON `businesses`
                    WHEN NEW.`business_status` NOT IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')
                      OR NEW.`registration_status` NOT IN ('LOCAL_ONLY', 'PENDING', 'VERIFIED', 'REJECTED')
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid businesses status');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_businesses_validate_update",
                tableName = "businesses",
                createSql = """
                    CREATE TRIGGER `trg_businesses_validate_update`
                    BEFORE UPDATE ON `businesses`
                    WHEN NEW.`business_status` NOT IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')
                      OR NEW.`registration_status` NOT IN ('LOCAL_ONLY', 'PENDING', 'VERIFIED', 'REJECTED')
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid businesses status');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_users_validate_insert",
                tableName = "users",
                createSql = """
                    CREATE TRIGGER `trg_users_validate_insert`
                    BEFORE INSERT ON `users`
                    WHEN NEW.`role` NOT IN ('OWNER', 'EMPLOYEE')
                      OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                      OR NEW.`must_change_pin` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid users attributes');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_users_validate_update",
                tableName = "users",
                createSql = """
                    CREATE TRIGGER `trg_users_validate_update`
                    BEFORE UPDATE ON `users`
                    WHEN NEW.`role` NOT IN ('OWNER', 'EMPLOYEE')
                      OR NEW.`status` NOT IN ('ACTIVE', 'INACTIVE')
                      OR NEW.`must_change_pin` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid users attributes');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_users_preserve_active_owner",
                tableName = "users",
                createSql = """
                    CREATE TRIGGER `trg_users_preserve_active_owner`
                    BEFORE UPDATE ON `users`
                    WHEN OLD.`role` = 'OWNER'
                      AND OLD.`status` = 'ACTIVE'
                      AND (
                          NEW.`role` != 'OWNER'
                          OR NEW.`status` != 'ACTIVE'
                          OR NEW.`business_id` != OLD.`business_id`
                      )
                    BEGIN
                        SELECT RAISE(ABORT, 'Business must retain at least one ACTIVE OWNER')
                        WHERE NOT EXISTS (
                            SELECT 1 FROM `users`
                            WHERE `business_id` = OLD.`business_id`
                              AND `role` = 'OWNER'
                              AND `status` = 'ACTIVE'
                              AND `id` != OLD.`id`
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_users_preserve_active_owner_delete",
                tableName = "users",
                createSql = """
                    CREATE TRIGGER `trg_users_preserve_active_owner_delete`
                    BEFORE DELETE ON `users`
                    WHEN OLD.`role` = 'OWNER' AND OLD.`status` = 'ACTIVE'
                    BEGIN
                        SELECT RAISE(ABORT, 'Business must retain at least one ACTIVE OWNER')
                        WHERE NOT EXISTS (
                            SELECT 1 FROM `users`
                            WHERE `business_id` = OLD.`business_id`
                              AND `role` = 'OWNER'
                              AND `status` = 'ACTIVE'
                              AND `id` != OLD.`id`
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_permissions_validate_insert",
                tableName = "user_permissions",
                createSql = """
                    CREATE TRIGGER `trg_user_permissions_validate_insert`
                    BEFORE INSERT ON `user_permissions`
                    WHEN NEW.`is_allowed` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: user_permissions.is_allowed must be 0 or 1');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_permissions_validate_update",
                tableName = "user_permissions",
                createSql = """
                    CREATE TRIGGER `trg_user_permissions_validate_update`
                    BEFORE UPDATE ON `user_permissions`
                    WHEN NEW.`is_allowed` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: user_permissions.is_allowed must be 0 or 1');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_registered_devices_validate_insert",
                tableName = "registered_devices",
                createSql = """
                    CREATE TRIGGER `trg_registered_devices_validate_insert`
                    BEFORE INSERT ON `registered_devices`
                    WHEN NEW.`device_type` NOT IN ('PHONE', 'TABLET', 'OTHER')
                      OR NEW.`status` NOT IN ('ACTIVE', 'REVOKED', 'REPLACED')
                      OR NEW.`is_primary` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid registered_devices attributes');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_registered_devices_validate_update",
                tableName = "registered_devices",
                createSql = """
                    CREATE TRIGGER `trg_registered_devices_validate_update`
                    BEFORE UPDATE ON `registered_devices`
                    WHEN NEW.`device_type` NOT IN ('PHONE', 'TABLET', 'OTHER')
                      OR NEW.`status` NOT IN ('ACTIVE', 'REVOKED', 'REPLACED')
                      OR NEW.`is_primary` NOT IN (0, 1)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid registered_devices attributes');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_registered_devices_one_primary_active_insert",
                tableName = "registered_devices",
                createSql = """
                    CREATE TRIGGER `trg_registered_devices_one_primary_active_insert`
                    BEFORE INSERT ON `registered_devices`
                    WHEN NEW.`is_primary` = 1 AND NEW.`status` = 'ACTIVE'
                    BEGIN
                        SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active primary device per business')
                        WHERE EXISTS (
                            SELECT 1 FROM `registered_devices`
                            WHERE `business_id` = NEW.`business_id`
                              AND `is_primary` = 1
                              AND `status` = 'ACTIVE'
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_registered_devices_one_primary_active_update",
                tableName = "registered_devices",
                createSql = """
                    CREATE TRIGGER `trg_registered_devices_one_primary_active_update`
                    BEFORE UPDATE ON `registered_devices`
                    WHEN NEW.`is_primary` = 1 AND NEW.`status` = 'ACTIVE'
                    BEGIN
                        SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active primary device per business')
                        WHERE EXISTS (
                            SELECT 1 FROM `registered_devices`
                            WHERE `business_id` = NEW.`business_id`
                              AND `is_primary` = 1
                              AND `status` = 'ACTIVE'
                              AND `id` != NEW.`id`
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_sessions_validate_insert",
                tableName = "user_sessions",
                createSql = """
                    CREATE TRIGGER `trg_user_sessions_validate_insert`
                    BEFORE INSERT ON `user_sessions`
                    WHEN NEW.`status` NOT IN ('ACTIVE', 'LOCKED', 'ENDED')
                      OR (NEW.`status` = 'ACTIVE' AND (NEW.`locked_at` IS NOT NULL OR NEW.`ended_at` IS NOT NULL))
                      OR (NEW.`status` = 'LOCKED' AND (NEW.`locked_at` IS NULL OR NEW.`ended_at` IS NOT NULL))
                      OR (NEW.`status` = 'ENDED' AND NEW.`ended_at` IS NULL)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid user_sessions state or timestamps');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_sessions_validate_update",
                tableName = "user_sessions",
                createSql = """
                    CREATE TRIGGER `trg_user_sessions_validate_update`
                    BEFORE UPDATE ON `user_sessions`
                    WHEN NEW.`status` NOT IN ('ACTIVE', 'LOCKED', 'ENDED')
                      OR (NEW.`status` = 'ACTIVE' AND (NEW.`locked_at` IS NOT NULL OR NEW.`ended_at` IS NOT NULL))
                      OR (NEW.`status` = 'LOCKED' AND (NEW.`locked_at` IS NULL OR NEW.`ended_at` IS NOT NULL))
                      OR (NEW.`status` = 'ENDED' AND NEW.`ended_at` IS NULL)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid user_sessions state or timestamps');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_sessions_one_active_per_device_insert",
                tableName = "user_sessions",
                createSql = """
                    CREATE TRIGGER `trg_user_sessions_one_active_per_device_insert`
                    BEFORE INSERT ON `user_sessions`
                    WHEN NEW.`status` = 'ACTIVE'
                    BEGIN
                        SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active session per device')
                        WHERE EXISTS (
                            SELECT 1 FROM `user_sessions`
                            WHERE `business_id` = NEW.`business_id`
                              AND `device_id` = NEW.`device_id`
                              AND `status` = 'ACTIVE'
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_user_sessions_one_active_per_device_update",
                tableName = "user_sessions",
                createSql = """
                    CREATE TRIGGER `trg_user_sessions_one_active_per_device_update`
                    BEFORE UPDATE ON `user_sessions`
                    WHEN NEW.`status` = 'ACTIVE'
                    BEGIN
                        SELECT RAISE(ABORT, 'UNIQUE constraint failed: max 1 active session per device')
                        WHERE EXISTS (
                            SELECT 1 FROM `user_sessions`
                            WHERE `business_id` = NEW.`business_id`
                              AND `device_id` = NEW.`device_id`
                              AND `status` = 'ACTIVE'
                              AND `id` != NEW.`id`
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_business_security_settings_validate_insert",
                tableName = "business_security_settings",
                createSql = """
                    CREATE TRIGGER `trg_business_security_settings_validate_insert`
                    BEFORE INSERT ON `business_security_settings`
                    WHEN NEW.`idle_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                      OR NEW.`background_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid auto_lock duration option');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_business_security_settings_validate_update",
                tableName = "business_security_settings",
                createSql = """
                    CREATE TRIGGER `trg_business_security_settings_validate_update`
                    BEFORE UPDATE ON `business_security_settings`
                    WHEN NEW.`idle_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                      OR NEW.`background_timeout` NOT IN ('FIVE_MINUTES', 'TEN_MINUTES', 'NEVER')
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid auto_lock duration option');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_audit_logs_validate_insert",
                tableName = "audit_logs",
                createSql = """
                    CREATE TRIGGER `trg_audit_logs_validate_insert`
                    BEFORE INSERT ON `audit_logs`
                    WHEN trim(NEW.`action`) = ''
                      OR trim(NEW.`entity_type`) = ''
                      OR trim(NEW.`entity_id`) = ''
                      OR NEW.`actor_type` NOT IN ('USER', 'SYSTEM', 'ADMIN')
                      OR (NEW.`actor_type` = 'USER' AND NEW.`actor_user_id` IS NULL)
                      OR (NEW.`actor_type` IN ('SYSTEM', 'ADMIN') AND NEW.`actor_user_id` IS NOT NULL)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid audit_logs metadata or actor invariant');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_audit_logs_actor_active_insert",
                tableName = "audit_logs",
                createSql = """
                    CREATE TRIGGER `trg_audit_logs_actor_active_insert`
                    BEFORE INSERT ON `audit_logs`
                    WHEN NEW.`actor_type` = 'USER'
                    BEGIN
                        SELECT RAISE(ABORT, 'audit_logs USER actor must exist and be ACTIVE in same business')
                        WHERE NOT EXISTS (
                            SELECT 1 FROM `users`
                            WHERE `business_id` = NEW.`business_id`
                              AND `id` = NEW.`actor_user_id`
                              AND `status` = 'ACTIVE'
                        );
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_audit_logs_no_update",
                tableName = "audit_logs",
                createSql = """
                    CREATE TRIGGER `trg_audit_logs_no_update`
                    BEFORE UPDATE ON `audit_logs`
                    BEGIN
                        SELECT RAISE(ABORT, 'audit_logs is append-only');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_audit_logs_no_delete",
                tableName = "audit_logs",
                createSql = """
                    CREATE TRIGGER `trg_audit_logs_no_delete`
                    BEFORE DELETE ON `audit_logs`
                    BEGIN
                        SELECT RAISE(ABORT, 'audit_logs is append-only');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_onboarding_progress_validate_insert",
                tableName = "onboarding_progress",
                createSql = """
                    CREATE TRIGGER `trg_onboarding_progress_validate_insert`
                    BEFORE INSERT ON `onboarding_progress`
                    WHEN trim(NEW.`step_code`) = ''
                      OR NEW.`status` NOT IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')
                      OR (NEW.`status` IN ('COMPLETED', 'SKIPPED') AND NEW.`completed_at` IS NULL)
                      OR (NEW.`status` IN ('NOT_STARTED', 'IN_PROGRESS') AND NEW.`completed_at` IS NOT NULL)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid onboarding_progress state or completed_at');
                    END
                """.trimIndent()
            ),
            ManagedTriggerSpec(
                name = "trg_onboarding_progress_validate_update",
                tableName = "onboarding_progress",
                createSql = """
                    CREATE TRIGGER `trg_onboarding_progress_validate_update`
                    BEFORE UPDATE ON `onboarding_progress`
                    WHEN trim(NEW.`step_code`) = ''
                      OR NEW.`status` NOT IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED')
                      OR (NEW.`status` IN ('COMPLETED', 'SKIPPED') AND NEW.`completed_at` IS NULL)
                      OR (NEW.`status` IN ('NOT_STARTED', 'IN_PROGRESS') AND NEW.`completed_at` IS NOT NULL)
                    BEGIN
                        SELECT RAISE(ABORT, 'CHECK constraint failed: invalid onboarding_progress state or completed_at');
                    END
                """.trimIndent()
            )
        ) + DomainBDatabaseContract.canonicalTriggerSpecs +
            DomainGDatabaseContract.canonicalTriggerSpecs +
            DomainHAndEM3DatabaseContract.canonicalTriggerSpecs +
            DomainCDatabaseContract.canonicalTriggerSpecs +
            DomainDDatabaseContract.canonicalTriggerSpecs +
            TenantRegistrationDatabaseContract.canonicalTriggerSpecs

        private val canonicalTriggerSpecsLegacyG3: List<ManagedTriggerSpec> =
            canonicalTriggerSpecs.filterNot {
                it.name == "trg_g3_validate_insert" || it.name == "trg_g3_validate_update"
            } + DomainGDatabaseContract.canonicalTriggerSpecs(useV14G3Allowlist = false)
                .filter { it.name == "trg_g3_validate_insert" || it.name == "trg_g3_validate_update" }

        private val canonicalPartialIndexSpecs: List<ManagedPartialIndexSpec> =
            DomainBDatabaseContract.canonicalPartialIndexSpecs +
                DomainGDatabaseContract.canonicalPartialIndexSpecs +
                DomainHAndEM3DatabaseContract.canonicalPartialIndexSpecs +
                DomainCDatabaseContract.canonicalPartialIndexSpecs +
                DomainDDatabaseContract.canonicalPartialIndexSpecs +
                TenantRegistrationDatabaseContract.canonicalPartialIndexSpecs

        internal fun canonicalTriggerSpecs(useV14G3Allowlist: Boolean = true): List<ManagedTriggerSpec> =
            if (useV14G3Allowlist) canonicalTriggerSpecs else canonicalTriggerSpecsLegacyG3

        internal fun canonicalPartialIndexSpecs(): List<ManagedPartialIndexSpec> =
            canonicalPartialIndexSpecs

        private fun tableExists(db: SupportSQLiteDatabase, tableName: String): Boolean {
            return db.query(
                "SELECT 1 FROM `sqlite_master` WHERE `type` = 'table' AND `name` = ? LIMIT 1",
                arrayOf(tableName)
            ).use { cursor -> cursor.moveToFirst() }
        }

        private data class TriggerMasterRecord(
            val tableName: String,
            val sql: String
        )

        private fun readTriggerMasterRecord(
            db: SupportSQLiteDatabase,
            triggerName: String
        ): TriggerMasterRecord? {
            return db.query(
                "SELECT `tbl_name`, `sql` FROM `sqlite_master` WHERE `type` = 'trigger' AND `name` = ? LIMIT 1",
                arrayOf(triggerName)
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val tblName = cursor.getString(0) ?: ""
                val sql = cursor.getString(1) ?: ""
                TriggerMasterRecord(tableName = tblName, sql = sql)
            }
        }

        internal fun normalizeTriggerSql(sql: String): String {
            val trimmed = sql.trim().trimEnd(';').trim()
            val out = StringBuilder(trimmed.length)
            var inSingleQuote = false
            var inBacktick = false
            var pendingSpace = false
            var i = 0
            while (i < trimmed.length) {
                val ch = trimmed[i]
                when {
                    inSingleQuote -> {
                        out.append(ch)
                        if (ch == '\'') {
                            if (i + 1 < trimmed.length && trimmed[i + 1] == '\'') {
                                i++
                                out.append(trimmed[i])
                            } else {
                                inSingleQuote = false
                            }
                        }
                    }
                    inBacktick -> {
                        out.append(ch)
                        if (ch == '`') {
                            inBacktick = false
                        }
                    }
                    ch == '\'' -> {
                        if (pendingSpace && out.isNotEmpty()) {
                            out.append(' ')
                        }
                        pendingSpace = false
                        inSingleQuote = true
                        out.append(ch)
                    }
                    ch == '`' -> {
                        if (pendingSpace && out.isNotEmpty()) {
                            out.append(' ')
                        }
                        pendingSpace = false
                        inBacktick = true
                        out.append(ch)
                    }
                    ch.isWhitespace() -> {
                        if (out.isNotEmpty()) {
                            pendingSpace = true
                        }
                    }
                    else -> {
                        if (pendingSpace && out.isNotEmpty()) {
                            out.append(' ')
                        }
                        pendingSpace = false
                        out.append(ch)
                    }
                }
                i++
            }
            return out.toString()
        }

        internal fun installConstraintTriggers(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) {
                verifyManagedTriggersStrict(db)
                return
            }

            val useV14G3Allowlist = tableExists(db, "receipt_templates")
            val applicableSpecs = canonicalTriggerSpecs(useV14G3Allowlist)
                .filter { tableExists(db, it.tableName) }
            if (applicableSpecs.isEmpty()) return

            val pendingActions = mutableListOf<Pair<ManagedTriggerSpec, Boolean>>() // Boolean: needsDropFirst
            for (spec in applicableSpecs) {
                val existing = readTriggerMasterRecord(db, spec.name)
                if (existing == null) {
                    pendingActions.add(spec to false)
                } else {
                    val matchesTable = existing.tableName == spec.tableName
                    val matchesSql = normalizeTriggerSql(existing.sql) == normalizeTriggerSql(spec.createSql)
                    if (!matchesTable || !matchesSql) {
                        pendingActions.add(spec to true)
                    }
                }
            }

            if (pendingActions.isNotEmpty()) {
                val ownTransaction = !db.inTransaction()
                if (ownTransaction) {
                    db.beginTransaction()
                }
                try {
                    for ((spec, needsDrop) in pendingActions) {
                        if (needsDrop) {
                            db.execSQL("DROP TRIGGER IF EXISTS `${spec.name}`")
                        }
                        db.execSQL(spec.createSql)
                    }
                    if (ownTransaction) {
                        db.setTransactionSuccessful()
                    }
                } finally {
                    if (ownTransaction) {
                        db.endTransaction()
                    }
                }
            }

            verifyManagedTriggersStrict(db)
        }

        internal fun verifyManagedTriggersStrict(db: SupportSQLiteDatabase) {
            val useV14G3Allowlist = tableExists(db, "receipt_templates")
            val applicableSpecs = canonicalTriggerSpecs(useV14G3Allowlist)
                .filter { tableExists(db, it.tableName) }
            val diagnostics = mutableListOf<String>()
            for (spec in applicableSpecs) {
                val actual = readTriggerMasterRecord(db, spec.name)
                when {
                    actual == null -> {
                        diagnostics.add("missing trigger `${spec.name}` on `${spec.tableName}`")
                    }
                    actual.tableName != spec.tableName -> {
                        diagnostics.add(
                            "trigger `${spec.name}` table mismatch: expected `${spec.tableName}`, actual `${actual.tableName}`"
                        )
                    }
                    normalizeTriggerSql(actual.sql) != normalizeTriggerSql(spec.createSql) -> {
                        diagnostics.add(
                            "trigger `${spec.name}` SQL drift detected (readOnly=${db.isReadOnly}): actual=`${normalizeTriggerSql(actual.sql)}` != canonical=`${normalizeTriggerSql(spec.createSql)}`"
                        )
                    }
                }
            }
            if (diagnostics.isNotEmpty()) {
                throw IllegalStateException(
                    "Canonical constraint trigger verification failed (${diagnostics.size} issue(s)): ${diagnostics.joinToString("; ")}"
                )
            }
        }

        private fun readIndexMasterRecord(
            db: SupportSQLiteDatabase,
            indexName: String
        ): TriggerMasterRecord? {
            return db.query(
                "SELECT `tbl_name`, `sql` FROM `sqlite_master` WHERE `type` = 'index' AND `name` = ? LIMIT 1",
                arrayOf(indexName)
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val tblName = cursor.getString(0) ?: ""
                val sql = cursor.getString(1) ?: ""
                TriggerMasterRecord(tableName = tblName, sql = sql)
            }
        }

        internal fun installCanonicalPartialIndexes(db: SupportSQLiteDatabase) {
            if (db.isReadOnly) {
                verifyManagedPartialIndexesStrict(db)
                return
            }

            val applicableSpecs = canonicalPartialIndexSpecs
                .filter { tableExists(db, it.tableName) }
            if (applicableSpecs.isEmpty()) return

            val pendingActions = mutableListOf<Pair<ManagedPartialIndexSpec, Boolean>>()
            for (spec in applicableSpecs) {
                val existing = readIndexMasterRecord(db, spec.name)
                if (existing == null) {
                    pendingActions.add(spec to false)
                } else {
                    val matchesTable = existing.tableName == spec.tableName
                    val matchesSql = normalizeTriggerSql(existing.sql) == normalizeTriggerSql(spec.createSql)
                    if (!matchesTable || !matchesSql) {
                        pendingActions.add(spec to true)
                    }
                }
            }

            if (pendingActions.isNotEmpty()) {
                val ownTransaction = !db.inTransaction()
                if (ownTransaction) {
                    db.beginTransaction()
                }
                try {
                    for ((spec, needsDrop) in pendingActions) {
                        if (needsDrop) {
                            db.execSQL("DROP INDEX IF EXISTS `${spec.name}`")
                        }
                        db.execSQL(spec.createSql)
                    }
                    if (ownTransaction) {
                        db.setTransactionSuccessful()
                    }
                } finally {
                    if (ownTransaction) {
                        db.endTransaction()
                    }
                }
            }

            verifyManagedPartialIndexesStrict(db)
        }

        internal fun verifyManagedPartialIndexesStrict(db: SupportSQLiteDatabase) {
            val applicableSpecs = canonicalPartialIndexSpecs
                .filter { tableExists(db, it.tableName) }
            val diagnostics = mutableListOf<String>()
            for (spec in applicableSpecs) {
                val actual = readIndexMasterRecord(db, spec.name)
                when {
                    actual == null -> {
                        diagnostics.add("missing partial index `${spec.name}` on `${spec.tableName}`")
                    }
                    actual.tableName != spec.tableName -> {
                        diagnostics.add(
                            "partial index `${spec.name}` table mismatch: expected `${spec.tableName}`, actual `${actual.tableName}`"
                        )
                    }
                    normalizeTriggerSql(actual.sql) != normalizeTriggerSql(spec.createSql) -> {
                        diagnostics.add(
                            "partial index `${spec.name}` SQL drift detected (readOnly=${db.isReadOnly}): actual=`${normalizeTriggerSql(actual.sql)}` != canonical=`${normalizeTriggerSql(spec.createSql)}`"
                        )
                    }
                }
            }
            if (diagnostics.isNotEmpty()) {
                throw IllegalStateException(
                    "Canonical partial index verification failed (${diagnostics.size} issue(s)): ${diagnostics.joinToString("; ")}"
                )
            }
        }

        internal val constraintCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                DatabaseStartupDiagnostics.logCallbackStart("onCreate", db)
                try {
                    super.onCreate(db)
                    installCanonicalPartialIndexes(db)
                    installConstraintTriggers(db)
                    DatabaseStartupDiagnostics.logCallbackSuccess(
                        event = "onCreate",
                        db = db,
                        partialIndexCount = canonicalPartialIndexSpecs.size,
                        triggerCount = canonicalTriggerSpecs.size
                    )
                } catch (t: Throwable) {
                    DatabaseStartupDiagnostics.logCallbackFailure("onCreate", db, t)
                    throw t
                }
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                DatabaseStartupDiagnostics.logDatabaseOpenAndSchemaValidation(
                    db = db,
                    expectedVersion = DATABASE_VERSION
                )
                DatabaseStartupDiagnostics.logCallbackStart("onOpen", db)
                try {
                    super.onOpen(db)
                    if (!db.isReadOnly) {
                        if (!db.inTransaction()) {
                            db.setForeignKeyConstraintsEnabled(true)
                        }
                        installCanonicalPartialIndexes(db)
                        installConstraintTriggers(db)
                    } else {
                        verifyManagedPartialIndexesStrict(db)
                        verifyManagedTriggersStrict(db)
                    }
                    DatabaseStartupDiagnostics.logCallbackSuccess(
                        event = "onOpen",
                        db = db,
                        partialIndexCount = canonicalPartialIndexSpecs.size,
                        triggerCount = canonicalTriggerSpecs.size
                    )
                } catch (t: Throwable) {
                    DatabaseStartupDiagnostics.logCallbackFailure("onOpen", db, t)
                    throw t
                }
            }

            override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                DatabaseStartupDiagnostics.logDestructiveMigrationInvoked(db)
                super.onDestructiveMigration(db)
            }
        }

        internal val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18
        )

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            val existing = instance
            if (existing != null) {
                DatabaseStartupDiagnostics.logInitializationComplete(
                    databaseName = DATABASE_NAME,
                    reusedExistingInstance = true
                )
                return existing
            }
            return synchronized(this) {
                val synchronizedExisting = instance
                if (synchronizedExisting != null) {
                    DatabaseStartupDiagnostics.logInitializationComplete(
                        databaseName = DATABASE_NAME,
                        reusedExistingInstance = true
                    )
                    synchronizedExisting
                } else {
                    val appContext = context.applicationContext
                    DatabaseStartupDiagnostics.logInitializationStart(appContext, DATABASE_NAME)
                    try {
                        Room.databaseBuilder(
                            appContext,
                            AppDatabase::class.java,
                            DATABASE_NAME
                        )
                            .addMigrations(*ALL_MIGRATIONS)
                            .addCallback(constraintCallback)
                            .build()
                            .also { created ->
                                instance = created
                                DatabaseStartupDiagnostics.logInitializationComplete(
                                    databaseName = DATABASE_NAME,
                                    reusedExistingInstance = false
                                )
                            }
                    } catch (t: Throwable) {
                        DatabaseStartupDiagnostics.logFailure(
                            stage = DatabaseStartupDiagnostics.Stage.DATABASE_INITIALIZATION,
                            throwable = t,
                            extraContext = "origin=AppDatabase.getInstance"
                        )
                        throw t
                    }
                }
            }
        }

        internal fun resetInstanceForTesting() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
