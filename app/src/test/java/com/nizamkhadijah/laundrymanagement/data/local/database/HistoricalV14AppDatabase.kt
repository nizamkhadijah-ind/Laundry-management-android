package com.nizamkhadijah.laundrymanagement.data.local.database

import androidx.room.InvalidationTracker
import androidx.room.RoomOpenDelegate
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.room.util.TableInfo
import androidx.room.util.dropFtsSyncTriggers
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransactionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.AttachmentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AttachmentDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BackupJobDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingVersionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingVersionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositTransferDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositTransferDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerFollowUpDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerFollowUpDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerNoteDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerNoteDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerPreferenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerPreferenceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.DocumentNumberSequenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.DocumentNumberSequenceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentEventDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.IncidentEventDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCacheDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.LicenseCacheDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OnboardingProgressDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OnboardingProgressDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverCancellationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverCancellationDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverItemDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderHandoverItemDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderItemProductionStageDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderItemProductionStageDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderReferenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderReferenceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditLotDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditLotDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditTransactionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditUsageAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerCreditUsageAllocationDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PartnerProgramRuleDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentMethodDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentMethodDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.PerfumePartnerProfileDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PerfumePartnerProfileDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageEventDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionStageEventDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionWorkflowDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ProductionWorkflowDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckFindingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.QualityCheckFindingDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptDocumentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptDocumentDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateVersionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateVersionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.RegisteredDeviceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RegisteredDeviceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReworkJobDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReworkJobDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceAdditionalFeeDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceAdditionalFeeDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceCategoryDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceCategoryDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceVariantDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ServiceVariantDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskAssigneeDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskAssigneeDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.TaskDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserPermissionDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserSessionDao_Impl
import java.io.File
import kotlin.reflect.KClass
import org.json.JSONArray
import org.json.JSONObject

/**
 * Test-only RoomDatabase subclass locked to exported schema v14 (`14.json`).
 *
 * Allows historical `MIGRATION_13_14` migration and v14 schema-parity tests to continue validating
 * v13 -> v14 upgrades cleanly while production [AppDatabase] advances to v15 (G21 `backup_jobs` ledger).
 */
abstract class HistoricalV14AppDatabase : AppDatabase() {
    companion object {
        const val V14_VERSION = 14
        const val V14_IDENTITY_HASH = "c3d71c2c7f0864db2341e5da4a153e92"

        internal val v14DatabaseJson: JSONObject by lazy {
            val dbFqn = AppDatabase::class.java.name
            val schemaFile = listOf(
                File("schemas/$dbFqn/14.json"),
                File("app/schemas/$dbFqn/14.json")
            ).firstOrNull { it.exists() }
                ?: error("Exported Room schema 14.json not found for HistoricalV14AppDatabase")
            JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        }

        val v14TableNames: Set<String> by lazy {
            val entities = v14DatabaseJson.getJSONArray("entities")
            buildSet(entities.length()) {
                for (i in 0 until entities.length()) {
                    add(entities.getJSONObject(i).getString("tableName"))
                }
            }
        }

        internal fun canonicalTriggerSpecsV14(): List<ManagedTriggerSpec> =
            AppDatabase.canonicalTriggerSpecs(useV14G3Allowlist = true).filter { it.tableName in v14TableNames }

        internal fun canonicalPartialIndexSpecsV14(): List<ManagedPartialIndexSpec> =
            AppDatabase.canonicalPartialIndexSpecs().filter { it.tableName in v14TableNames }
    }
}

class HistoricalV14AppDatabase_Impl : HistoricalV14AppDatabase() {
    private val _businessDao: Lazy<BusinessDao> = lazy { BusinessDao_Impl(this) }
    private val _userDao: Lazy<UserDao> = lazy { UserDao_Impl(this) }
    private val _userPermissionDao: Lazy<UserPermissionDao> = lazy { UserPermissionDao_Impl(this) }
    private val _registeredDeviceDao: Lazy<RegisteredDeviceDao> = lazy { RegisteredDeviceDao_Impl(this) }
    private val _userSessionDao: Lazy<UserSessionDao> = lazy { UserSessionDao_Impl(this) }
    private val _businessSecuritySettingsDao: Lazy<BusinessSecuritySettingsDao> = lazy { BusinessSecuritySettingsDao_Impl(this) }
    private val _auditLogDao: Lazy<AuditLogDao> = lazy { AuditLogDao_Impl(this) }
    private val _onboardingProgressDao: Lazy<OnboardingProgressDao> = lazy { OnboardingProgressDao_Impl(this) }
    private val _customerDao: Lazy<CustomerDao> = lazy { CustomerDao_Impl(this) }
    private val _customerNoteDao: Lazy<CustomerNoteDao> = lazy { CustomerNoteDao_Impl(this) }
    private val _customerPreferenceDao: Lazy<CustomerPreferenceDao> = lazy { CustomerPreferenceDao_Impl(this) }
    private val _customerFollowUpDao: Lazy<CustomerFollowUpDao> = lazy { CustomerFollowUpDao_Impl(this) }
    private val _serviceCategoryDao: Lazy<ServiceCategoryDao> = lazy { ServiceCategoryDao_Impl(this) }
    private val _serviceDao: Lazy<ServiceDao> = lazy { ServiceDao_Impl(this) }
    private val _serviceVariantDao: Lazy<ServiceVariantDao> = lazy { ServiceVariantDao_Impl(this) }
    private val _serviceAdditionalFeeDao: Lazy<ServiceAdditionalFeeDao> = lazy { ServiceAdditionalFeeDao_Impl(this) }
    private val _orderReferenceDao: Lazy<OrderReferenceDao> = lazy { OrderReferenceDao_Impl(this) }
    private val _orderDao: Lazy<OrderDao> = lazy { OrderDao_Impl(this) }
    private val _documentNumberSequenceDao: Lazy<DocumentNumberSequenceDao> = lazy { DocumentNumberSequenceDao_Impl(this) }
    private val _licenseCacheDao: Lazy<LicenseCacheDao> = lazy { LicenseCacheDao_Impl(this) }
    private val _perfumePartnerProfileDao: Lazy<PerfumePartnerProfileDao> = lazy { PerfumePartnerProfileDao_Impl(this) }
    private val _partnerProgramRuleDao: Lazy<PartnerProgramRuleDao> = lazy { PartnerProgramRuleDao_Impl(this) }
    private val _partnerCreditLotDao: Lazy<PartnerCreditLotDao> = lazy { PartnerCreditLotDao_Impl(this) }
    private val _partnerCreditTransactionDao: Lazy<PartnerCreditTransactionDao> = lazy { PartnerCreditTransactionDao_Impl(this) }
    private val _partnerCreditUsageAllocationDao: Lazy<PartnerCreditUsageAllocationDao> = lazy { PartnerCreditUsageAllocationDao_Impl(this) }
    private val _productionWorkflowDao: Lazy<ProductionWorkflowDao> = lazy { ProductionWorkflowDao_Impl(this) }
    private val _productionStageDao: Lazy<ProductionStageDao> = lazy { ProductionStageDao_Impl(this) }
    private val _orderItemProductionStageDao: Lazy<OrderItemProductionStageDao> = lazy { OrderItemProductionStageDao_Impl(this) }
    private val _productionStageEventDao: Lazy<ProductionStageEventDao> = lazy { ProductionStageEventDao_Impl(this) }
    private val _taskDao: Lazy<TaskDao> = lazy { TaskDao_Impl(this) }
    private val _taskAssigneeDao: Lazy<TaskAssigneeDao> = lazy { TaskAssigneeDao_Impl(this) }
    private val _qualityCheckDao: Lazy<QualityCheckDao> = lazy { QualityCheckDao_Impl(this) }
    private val _qualityCheckFindingDao: Lazy<QualityCheckFindingDao> = lazy { QualityCheckFindingDao_Impl(this) }
    private val _orderHandoverDao: Lazy<OrderHandoverDao> = lazy { OrderHandoverDao_Impl(this) }
    private val _orderHandoverItemDao: Lazy<OrderHandoverItemDao> = lazy { OrderHandoverItemDao_Impl(this) }
    private val _orderHandoverCancellationDao: Lazy<OrderHandoverCancellationDao> = lazy { OrderHandoverCancellationDao_Impl(this) }
    private val _incidentDao: Lazy<IncidentDao> = lazy { IncidentDao_Impl(this) }
    private val _incidentEventDao: Lazy<IncidentEventDao> = lazy { IncidentEventDao_Impl(this) }
    private val _reworkJobDao: Lazy<ReworkJobDao> = lazy { ReworkJobDao_Impl(this) }
    private val _businessSettingDao: Lazy<BusinessSettingDao> = lazy { BusinessSettingDao_Impl(this) }
    private val _businessSettingVersionDao: Lazy<BusinessSettingVersionDao> = lazy { BusinessSettingVersionDao_Impl(this) }
    private val _attachmentDao: Lazy<AttachmentDao> = lazy { AttachmentDao_Impl(this) }
    private val _receiptTemplateDao: Lazy<ReceiptTemplateDao> = lazy { ReceiptTemplateDao_Impl(this) }
    private val _receiptTemplateVersionDao: Lazy<ReceiptTemplateVersionDao> = lazy { ReceiptTemplateVersionDao_Impl(this) }
    private val _receiptDocumentDao: Lazy<ReceiptDocumentDao> = lazy { ReceiptDocumentDao_Impl(this) }
    private val _customerDepositTransferDao: Lazy<CustomerDepositTransferDao> = lazy { CustomerDepositTransferDao_Impl(this) }
    private val _financialAccountDao: Lazy<FinancialAccountDao> = lazy { FinancialAccountDao_Impl(this) }
    private val _paymentMethodDao: Lazy<PaymentMethodDao> = lazy { PaymentMethodDao_Impl(this) }
    private val _paymentSettlementDao: Lazy<PaymentSettlementDao> = lazy { PaymentSettlementDao_Impl(this) }
    private val _paymentDao: Lazy<PaymentDao> = lazy { PaymentDao_Impl(this) }
    private val _paymentOrderAllocationDao: Lazy<PaymentOrderAllocationDao> = lazy { PaymentOrderAllocationDao_Impl(this) }
    private val _paymentDepositAllocationDao: Lazy<PaymentDepositAllocationDao> = lazy { PaymentDepositAllocationDao_Impl(this) }
    private val _paymentCreditAllocationDao: Lazy<PaymentCreditAllocationDao> = lazy { PaymentCreditAllocationDao_Impl(this) }
    private val _financialTransactionDao: Lazy<FinancialTransactionDao> = lazy { FinancialTransactionDao_Impl(this) }
    private val _accountTransactionDao: Lazy<AccountTransactionDao> = lazy { AccountTransactionDao_Impl(this) }

    override fun createOpenDelegate(): RoomOpenDelegate {
        return object : RoomOpenDelegate(V14_VERSION, V14_IDENTITY_HASH, V14_IDENTITY_HASH) {
            override fun createAllTables(connection: SQLiteConnection) {
                val dbJson = v14DatabaseJson
                val entities = dbJson.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    connection.execSQL(createSql)
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) {
                        for (j in 0 until indices.length()) {
                            val idxSql = indices.getJSONObject(j)
                                .getString("createSql")
                                .replace("\${TABLE_NAME}", tableName)
                            connection.execSQL(idxSql)
                        }
                    }
                }
                val setupQueries = dbJson.getJSONArray("setupQueries")
                for (i in 0 until setupQueries.length()) {
                    connection.execSQL(setupQueries.getString(i))
                }
            }

            override fun dropAllTables(connection: SQLiteConnection) {
                v14TableNames.forEach { tableName ->
                    connection.execSQL("DROP TABLE IF EXISTS `$tableName`")
                }
            }

            override fun onCreate(connection: SQLiteConnection) = Unit

            override fun onOpen(connection: SQLiteConnection) {
                connection.execSQL("PRAGMA foreign_keys = ON")
                internalInitInvalidationTracker(connection)
            }

            override fun onPreMigrate(connection: SQLiteConnection) {
                dropFtsSyncTriggers(connection)
            }

            override fun onPostMigrate(connection: SQLiteConnection) = Unit

            override fun onValidateSchema(connection: SQLiteConnection): ValidationResult {
                val entities = v14DatabaseJson.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val pkColumns = entity.getJSONObject("primaryKey")
                        .getJSONArray("columnNames")
                        .toStringListV14()

                    val columns = mutableMapOf<String, TableInfo.Column>()
                    val fields = entity.getJSONArray("fields")
                    for (f in 0 until fields.length()) {
                        val field = fields.getJSONObject(f)
                        val columnName = field.getString("columnName")
                        val pkIdx = pkColumns.indexOf(columnName)
                        val defaultValue = if (field.has("defaultValue") && !field.isNull("defaultValue")) {
                            field.getString("defaultValue")
                        } else {
                            null
                        }
                        columns[columnName] = TableInfo.Column(
                            columnName,
                            field.getString("affinity"),
                            field.optBoolean("notNull", false),
                            if (pkIdx >= 0) pkIdx + 1 else 0,
                            defaultValue,
                            TableInfo.CREATED_FROM_ENTITY
                        )
                    }

                    val foreignKeys = mutableSetOf<TableInfo.ForeignKey>()
                    val fksArray = entity.optJSONArray("foreignKeys")
                    if (fksArray != null) {
                        for (k in 0 until fksArray.length()) {
                            val fk = fksArray.getJSONObject(k)
                            foreignKeys.add(
                                TableInfo.ForeignKey(
                                    fk.getString("table"),
                                    fk.getString("onDelete"),
                                    fk.getString("onUpdate"),
                                    fk.getJSONArray("columns").toStringListV14(),
                                    fk.getJSONArray("referencedColumns").toStringListV14()
                                )
                            )
                        }
                    }

                    val indices = mutableSetOf<TableInfo.Index>()
                    val idxArray = entity.optJSONArray("indices")
                    if (idxArray != null) {
                        for (x in 0 until idxArray.length()) {
                            val idx = idxArray.getJSONObject(x)
                            val colNames = idx.getJSONArray("columnNames").toStringListV14()
                            val ordersRaw = idx.optJSONArray("orders")?.toStringListV14().orEmpty()
                            val orders = if (ordersRaw.isEmpty()) {
                                List(colNames.size) { "ASC" }
                            } else {
                                ordersRaw
                            }
                            indices.add(
                                TableInfo.Index(
                                    idx.getString("name"),
                                    idx.optBoolean("unique", false),
                                    colNames,
                                    orders
                                )
                            )
                        }
                    }

                    val expected = TableInfo(tableName, columns, foreignKeys, indices)
                    val existing = TableInfo.read(connection, tableName)
                    if (expected != existing) {
                        return ValidationResult(
                            false,
                            "$tableName (HistoricalV14AppDatabase).\n Expected:\n$expected\n\n Found:\n$existing"
                        )
                    }
                }
                return ValidationResult(true, null)
            }
        }
    }

    override fun createInvalidationTracker(): InvalidationTracker {
        return InvalidationTracker(
            this,
            mutableMapOf(),
            mutableMapOf(),
            *v14TableNames.toTypedArray()
        )
    }

    override fun clearAllTables() {
        super.performClear(
            true,
            *v14TableNames.reversed().toTypedArray()
        )
    }

    override fun getRequiredTypeConverterClasses(): Map<KClass<*>, List<KClass<*>>> {
        return mapOf(
            BusinessDao::class to BusinessDao_Impl.getRequiredConverters(),
            UserDao::class to UserDao_Impl.getRequiredConverters(),
            UserPermissionDao::class to UserPermissionDao_Impl.getRequiredConverters(),
            RegisteredDeviceDao::class to RegisteredDeviceDao_Impl.getRequiredConverters(),
            UserSessionDao::class to UserSessionDao_Impl.getRequiredConverters(),
            BusinessSecuritySettingsDao::class to BusinessSecuritySettingsDao_Impl.getRequiredConverters(),
            AuditLogDao::class to AuditLogDao_Impl.getRequiredConverters(),
            OnboardingProgressDao::class to OnboardingProgressDao_Impl.getRequiredConverters(),
            CustomerDao::class to CustomerDao_Impl.getRequiredConverters(),
            CustomerNoteDao::class to CustomerNoteDao_Impl.getRequiredConverters(),
            CustomerPreferenceDao::class to CustomerPreferenceDao_Impl.getRequiredConverters(),
            CustomerFollowUpDao::class to CustomerFollowUpDao_Impl.getRequiredConverters(),
            ServiceCategoryDao::class to ServiceCategoryDao_Impl.getRequiredConverters(),
            ServiceDao::class to ServiceDao_Impl.getRequiredConverters(),
            ServiceVariantDao::class to ServiceVariantDao_Impl.getRequiredConverters(),
            ServiceAdditionalFeeDao::class to ServiceAdditionalFeeDao_Impl.getRequiredConverters(),
            OrderReferenceDao::class to OrderReferenceDao_Impl.getRequiredConverters(),
            OrderDao::class to OrderDao_Impl.getRequiredConverters(),
            DocumentNumberSequenceDao::class to DocumentNumberSequenceDao_Impl.getRequiredConverters(),
            LicenseCacheDao::class to LicenseCacheDao_Impl.getRequiredConverters(),
            PerfumePartnerProfileDao::class to PerfumePartnerProfileDao_Impl.getRequiredConverters(),
            PartnerProgramRuleDao::class to PartnerProgramRuleDao_Impl.getRequiredConverters(),
            PartnerCreditLotDao::class to PartnerCreditLotDao_Impl.getRequiredConverters(),
            PartnerCreditTransactionDao::class to PartnerCreditTransactionDao_Impl.getRequiredConverters(),
            PartnerCreditUsageAllocationDao::class to PartnerCreditUsageAllocationDao_Impl.getRequiredConverters(),
            ProductionWorkflowDao::class to ProductionWorkflowDao_Impl.getRequiredConverters(),
            ProductionStageDao::class to ProductionStageDao_Impl.getRequiredConverters(),
            OrderItemProductionStageDao::class to OrderItemProductionStageDao_Impl.getRequiredConverters(),
            ProductionStageEventDao::class to ProductionStageEventDao_Impl.getRequiredConverters(),
            TaskDao::class to TaskDao_Impl.getRequiredConverters(),
            TaskAssigneeDao::class to TaskAssigneeDao_Impl.getRequiredConverters(),
            QualityCheckDao::class to QualityCheckDao_Impl.getRequiredConverters(),
            QualityCheckFindingDao::class to QualityCheckFindingDao_Impl.getRequiredConverters(),
            OrderHandoverDao::class to OrderHandoverDao_Impl.getRequiredConverters(),
            OrderHandoverItemDao::class to OrderHandoverItemDao_Impl.getRequiredConverters(),
            OrderHandoverCancellationDao::class to OrderHandoverCancellationDao_Impl.getRequiredConverters(),
            IncidentDao::class to IncidentDao_Impl.getRequiredConverters(),
            IncidentEventDao::class to IncidentEventDao_Impl.getRequiredConverters(),
            ReworkJobDao::class to ReworkJobDao_Impl.getRequiredConverters(),
            BusinessSettingDao::class to BusinessSettingDao_Impl.getRequiredConverters(),
            BusinessSettingVersionDao::class to BusinessSettingVersionDao_Impl.getRequiredConverters(),
            AttachmentDao::class to AttachmentDao_Impl.getRequiredConverters(),
            ReceiptTemplateDao::class to ReceiptTemplateDao_Impl.getRequiredConverters(),
            ReceiptTemplateVersionDao::class to ReceiptTemplateVersionDao_Impl.getRequiredConverters(),
            ReceiptDocumentDao::class to ReceiptDocumentDao_Impl.getRequiredConverters(),
            CustomerDepositTransferDao::class to CustomerDepositTransferDao_Impl.getRequiredConverters(),
            FinancialAccountDao::class to FinancialAccountDao_Impl.getRequiredConverters(),
            PaymentMethodDao::class to PaymentMethodDao_Impl.getRequiredConverters(),
            PaymentSettlementDao::class to PaymentSettlementDao_Impl.getRequiredConverters(),
            PaymentDao::class to PaymentDao_Impl.getRequiredConverters(),
            PaymentOrderAllocationDao::class to PaymentOrderAllocationDao_Impl.getRequiredConverters(),
            PaymentDepositAllocationDao::class to PaymentDepositAllocationDao_Impl.getRequiredConverters(),
            PaymentCreditAllocationDao::class to PaymentCreditAllocationDao_Impl.getRequiredConverters(),
            FinancialTransactionDao::class to FinancialTransactionDao_Impl.getRequiredConverters(),
            AccountTransactionDao::class to AccountTransactionDao_Impl.getRequiredConverters()
        )
    }

    override fun getRequiredAutoMigrationSpecClasses(): Set<KClass<out AutoMigrationSpec>> = emptySet()

    override fun createAutoMigrations(
        autoMigrationSpecs: Map<KClass<out AutoMigrationSpec>, AutoMigrationSpec>
    ): List<Migration> = emptyList()

    override fun businessDao(): BusinessDao = _businessDao.value
    override fun userDao(): UserDao = _userDao.value
    override fun userPermissionDao(): UserPermissionDao = _userPermissionDao.value
    override fun registeredDeviceDao(): RegisteredDeviceDao = _registeredDeviceDao.value
    override fun userSessionDao(): UserSessionDao = _userSessionDao.value
    override fun businessSecuritySettingsDao(): BusinessSecuritySettingsDao = _businessSecuritySettingsDao.value
    override fun auditLogDao(): AuditLogDao = _auditLogDao.value
    override fun onboardingProgressDao(): OnboardingProgressDao = _onboardingProgressDao.value
    override fun customerDao(): CustomerDao = _customerDao.value
    override fun customerNoteDao(): CustomerNoteDao = _customerNoteDao.value
    override fun customerPreferenceDao(): CustomerPreferenceDao = _customerPreferenceDao.value
    override fun customerFollowUpDao(): CustomerFollowUpDao = _customerFollowUpDao.value
    override fun serviceCategoryDao(): ServiceCategoryDao = _serviceCategoryDao.value
    override fun serviceDao(): ServiceDao = _serviceDao.value
    override fun serviceVariantDao(): ServiceVariantDao = _serviceVariantDao.value
    override fun serviceAdditionalFeeDao(): ServiceAdditionalFeeDao = _serviceAdditionalFeeDao.value
    override fun orderReferenceDao(): OrderReferenceDao = _orderReferenceDao.value
    override fun orderDao(): OrderDao = _orderDao.value
    override fun documentNumberSequenceDao(): DocumentNumberSequenceDao = _documentNumberSequenceDao.value
    override fun licenseCacheDao(): LicenseCacheDao = _licenseCacheDao.value
    override fun perfumePartnerProfileDao(): PerfumePartnerProfileDao = _perfumePartnerProfileDao.value
    override fun partnerProgramRuleDao(): PartnerProgramRuleDao = _partnerProgramRuleDao.value
    override fun partnerCreditLotDao(): PartnerCreditLotDao = _partnerCreditLotDao.value
    override fun partnerCreditTransactionDao(): PartnerCreditTransactionDao = _partnerCreditTransactionDao.value
    override fun partnerCreditUsageAllocationDao(): PartnerCreditUsageAllocationDao = _partnerCreditUsageAllocationDao.value
    override fun productionWorkflowDao(): ProductionWorkflowDao = _productionWorkflowDao.value
    override fun productionStageDao(): ProductionStageDao = _productionStageDao.value
    override fun orderItemProductionStageDao(): OrderItemProductionStageDao = _orderItemProductionStageDao.value
    override fun productionStageEventDao(): ProductionStageEventDao = _productionStageEventDao.value
    override fun taskDao(): TaskDao = _taskDao.value
    override fun taskAssigneeDao(): TaskAssigneeDao = _taskAssigneeDao.value
    override fun qualityCheckDao(): QualityCheckDao = _qualityCheckDao.value
    override fun qualityCheckFindingDao(): QualityCheckFindingDao = _qualityCheckFindingDao.value
    override fun orderHandoverDao(): OrderHandoverDao = _orderHandoverDao.value
    override fun orderHandoverItemDao(): OrderHandoverItemDao = _orderHandoverItemDao.value
    override fun orderHandoverCancellationDao(): OrderHandoverCancellationDao = _orderHandoverCancellationDao.value
    override fun incidentDao(): IncidentDao = _incidentDao.value
    override fun incidentEventDao(): IncidentEventDao = _incidentEventDao.value
    override fun reworkJobDao(): ReworkJobDao = _reworkJobDao.value
    override fun businessSettingDao(): BusinessSettingDao = _businessSettingDao.value
    override fun businessSettingVersionDao(): BusinessSettingVersionDao = _businessSettingVersionDao.value
    override fun attachmentDao(): AttachmentDao = _attachmentDao.value
    override fun receiptTemplateDao(): ReceiptTemplateDao = _receiptTemplateDao.value
    override fun receiptTemplateVersionDao(): ReceiptTemplateVersionDao = _receiptTemplateVersionDao.value
    override fun receiptDocumentDao(): ReceiptDocumentDao = _receiptDocumentDao.value
    override fun customerDepositTransferDao(): CustomerDepositTransferDao = _customerDepositTransferDao.value
    override fun financialAccountDao(): FinancialAccountDao = _financialAccountDao.value
    override fun paymentMethodDao(): PaymentMethodDao = _paymentMethodDao.value
    override fun paymentSettlementDao(): PaymentSettlementDao = _paymentSettlementDao.value
    override fun paymentDao(): PaymentDao = _paymentDao.value
    override fun paymentOrderAllocationDao(): PaymentOrderAllocationDao = _paymentOrderAllocationDao.value
    override fun paymentDepositAllocationDao(): PaymentDepositAllocationDao = _paymentDepositAllocationDao.value
    override fun paymentCreditAllocationDao(): PaymentCreditAllocationDao = _paymentCreditAllocationDao.value
    override fun financialTransactionDao(): FinancialTransactionDao = _financialTransactionDao.value
    override fun accountTransactionDao(): AccountTransactionDao = _accountTransactionDao.value
    override fun backupJobDao(): BackupJobDao = error("backupJobDao is not available in HistoricalV14AppDatabase")
    override fun receivableReadDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableReadDao = error("receivableReadDao is not available in HistoricalV14AppDatabase")
    override fun reminderRuleDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderRuleDao = error("reminderRuleDao is not available in HistoricalV14AppDatabase")
    override fun reminderInstanceDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderInstanceDao = error("reminderInstanceDao is not available in HistoricalV14AppDatabase")
    override fun reminderDeliveryAttemptDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderDeliveryAttemptDao = error("reminderDeliveryAttemptDao is not available in HistoricalV14AppDatabase")
    override fun notificationDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDao = error("notificationDao is not available in HistoricalV14AppDatabase")
    override fun notificationDeliveryLogDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDeliveryLogDao = error("notificationDeliveryLogDao is not available in HistoricalV14AppDatabase")
    override fun messageTemplateDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.MessageTemplateDao = error("messageTemplateDao is not available in HistoricalV14AppDatabase")
    override fun communicationLogDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CommunicationLogDao = error("communicationLogDao is not available in HistoricalV14AppDatabase")
    override fun exportJobDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ExportJobDao = error("exportJobDao is not available in HistoricalV14AppDatabase")
    override fun tenantRegistrationRequestDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.TenantRegistrationRequestDao = error("tenantRegistrationRequestDao is not available in HistoricalV14AppDatabase")
    override fun dataExportFileDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.DataExportFileDao = error("dataExportFileDao is not available in HistoricalV14AppDatabase")
    override fun reportReadDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReportReadDao = error("reportReadDao is not available in HistoricalV14AppDatabase")
    override fun refundDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.RefundDao = error("refundDao is not available in HistoricalV14AppDatabase")
    override fun receivableDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableDao = error("receivableDao is not available in HistoricalV14AppDatabase")
    override fun customerDepositDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositDao = error("customerDepositDao is not available in HistoricalV14AppDatabase")
    override fun customerCreditDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerCreditDao = error("customerCreditDao is not available in HistoricalV14AppDatabase")
    override fun expenseDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ExpenseDao = error("expenseDao is not available in HistoricalV14AppDatabase")
    override fun accountAdjustmentDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.AccountAdjustmentDao = error("accountAdjustmentDao is not available in HistoricalV14AppDatabase")
    override fun accountTransferDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransferDao = error("accountTransferDao is not available in HistoricalV14AppDatabase")
    override fun ownerFundingDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.OwnerFundingDao = error("ownerFundingDao is not available in HistoricalV14AppDatabase")
    override fun cashCountDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CashCountDao = error("cashCountDao is not available in HistoricalV14AppDatabase")
    override fun financeLedgerDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.FinanceLedgerDao = error("financeLedgerDao is not available in HistoricalV14AppDatabase")
}

private fun JSONArray.toStringListV14(): List<String> = buildList(length()) {
    for (i in 0 until length()) {
        add(getString(i))
    }
}
