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
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentMethodDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AttachmentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.AuditLogDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSecuritySettingsDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingVersionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositTransferDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerFollowUpDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerFollowUpDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerNoteDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerNoteDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerPreferenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerPreferenceDao_Impl
import com.nizamkhadijah.laundrymanagement.data.local.dao.DocumentNumberSequenceDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.DocumentNumberSequenceDao_Impl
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
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.ReceiptTemplateVersionDao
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
 * Test-only RoomDatabase subclass locked to exported schema v9 (`9.json`).
 *
 * Allows historical v1..v9 migration, parity, and repository tests to open and validate genuine
 * v9 SQLite databases through `Room.databaseBuilder(...)` and pass an `AppDatabase` instance
 * into existing repositories while production [AppDatabase] remains at schema v10 without
 * introducing `MIGRATION_9_10` (reserved for M4.3).
 */
abstract class HistoricalV9AppDatabase : AppDatabase() {
    companion object {
        const val V9_VERSION = 9
        const val V9_IDENTITY_HASH = "0e0ddddb700db707513678d44d421b05"

        internal val v9DatabaseJson: JSONObject by lazy {
            val dbFqn = AppDatabase::class.java.name
            val schemaFile = listOf(
                File("schemas/$dbFqn/9.json"),
                File("app/schemas/$dbFqn/9.json")
            ).firstOrNull { it.exists() }
                ?: error("Exported Room schema 9.json not found for HistoricalV9AppDatabase")
            JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        }

        val v9TableNames: Set<String> by lazy {
            val entities = v9DatabaseJson.getJSONArray("entities")
            buildSet(entities.length()) {
                for (i in 0 until entities.length()) {
                    add(entities.getJSONObject(i).getString("tableName"))
                }
            }
        }

        internal fun canonicalTriggerSpecsV9(): List<ManagedTriggerSpec> =
            AppDatabase.canonicalTriggerSpecs(useV14G3Allowlist = false).filter { it.tableName in v9TableNames }

        internal fun canonicalPartialIndexSpecsV9(): List<ManagedPartialIndexSpec> =
            AppDatabase.canonicalPartialIndexSpecs().filter { it.tableName in v9TableNames }
    }
}

class HistoricalV9AppDatabase_Impl : HistoricalV9AppDatabase() {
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

    override fun createOpenDelegate(): RoomOpenDelegate {
        return object : RoomOpenDelegate(V9_VERSION, V9_IDENTITY_HASH, V9_IDENTITY_HASH) {
            override fun createAllTables(connection: SQLiteConnection) {
                val dbJson = v9DatabaseJson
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
                v9TableNames.forEach { tableName ->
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
                val entities = v9DatabaseJson.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val pkColumns = entity.getJSONObject("primaryKey")
                        .getJSONArray("columnNames")
                        .toStringList()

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
                                    fk.getJSONArray("columns").toStringList(),
                                    fk.getJSONArray("referencedColumns").toStringList()
                                )
                            )
                        }
                    }

                    val indices = mutableSetOf<TableInfo.Index>()
                    val idxArray = entity.optJSONArray("indices")
                    if (idxArray != null) {
                        for (x in 0 until idxArray.length()) {
                            val idx = idxArray.getJSONObject(x)
                            val colNames = idx.getJSONArray("columnNames").toStringList()
                            val ordersRaw = idx.optJSONArray("orders")?.toStringList().orEmpty()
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
                            "$tableName (HistoricalV9AppDatabase).\n Expected:\n$expected\n\n Found:\n$existing"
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
            *v9TableNames.toTypedArray()
        )
    }

    override fun clearAllTables() {
        super.performClear(
            true,
            "user_permissions",
            "user_sessions",
            "users",
            "registered_devices",
            "business_security_settings",
            "audit_logs",
            "onboarding_progress",
            "customer_notes",
            "customer_preferences",
            "customer_follow_ups",
            "customers",
            "service_variants",
            "services",
            "service_categories",
            "order_adjustments",
            "service_additional_fees",
            "order_items",
            "order_revisions",
            "orders",
            "document_number_sequences",
            "license_cache",
            "partner_credit_transactions",
            "perfume_partner_profiles",
            "partner_program_rules",
            "partner_credit_usage_allocations",
            "partner_credit_lots",
            "businesses"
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
            ReworkJobDao::class to ReworkJobDao_Impl.getRequiredConverters()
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
    override fun businessSettingDao(): BusinessSettingDao = error("businessSettingDao is not available in HistoricalV9AppDatabase")
    override fun businessSettingVersionDao(): BusinessSettingVersionDao = error("businessSettingVersionDao is not available in HistoricalV9AppDatabase")
    override fun attachmentDao(): AttachmentDao = error("attachmentDao is not available in HistoricalV9AppDatabase")
    override fun receiptTemplateDao(): ReceiptTemplateDao = error("receiptTemplateDao is not available in HistoricalV9AppDatabase")
    override fun receiptTemplateVersionDao(): ReceiptTemplateVersionDao = error("receiptTemplateVersionDao is not available in HistoricalV9AppDatabase")
    override fun receiptDocumentDao(): ReceiptDocumentDao = error("receiptDocumentDao is not available in HistoricalV9AppDatabase")
    override fun backupJobDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.BackupJobDao = error("backupJobDao is not available in HistoricalV9AppDatabase")
    override fun receivableReadDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableReadDao = error("receivableReadDao is not available in HistoricalV9AppDatabase")
    override fun reminderRuleDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderRuleDao = error("reminderRuleDao is not available in HistoricalV9AppDatabase")
    override fun reminderInstanceDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderInstanceDao = error("reminderInstanceDao is not available in HistoricalV9AppDatabase")
    override fun reminderDeliveryAttemptDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReminderDeliveryAttemptDao = error("reminderDeliveryAttemptDao is not available in HistoricalV9AppDatabase")
    override fun notificationDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDao = error("notificationDao is not available in HistoricalV9AppDatabase")
    override fun notificationDeliveryLogDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.NotificationDeliveryLogDao = error("notificationDeliveryLogDao is not available in HistoricalV9AppDatabase")
    override fun messageTemplateDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.MessageTemplateDao = error("messageTemplateDao is not available in HistoricalV9AppDatabase")
    override fun communicationLogDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CommunicationLogDao = error("communicationLogDao is not available in HistoricalV9AppDatabase")
    override fun customerDepositTransferDao(): CustomerDepositTransferDao = error("customerDepositTransferDao is not available in HistoricalV9AppDatabase")
    override fun financialAccountDao(): FinancialAccountDao = error("financialAccountDao is not available in HistoricalV9AppDatabase")
    override fun paymentMethodDao(): PaymentMethodDao = error("paymentMethodDao is not available in HistoricalV9AppDatabase")
    override fun paymentSettlementDao(): PaymentSettlementDao = error("paymentSettlementDao is not available in HistoricalV9AppDatabase")
    override fun paymentDao(): PaymentDao = error("paymentDao is not available in HistoricalV9AppDatabase")
    override fun paymentOrderAllocationDao(): PaymentOrderAllocationDao = error("paymentOrderAllocationDao is not available in HistoricalV9AppDatabase")
    override fun paymentDepositAllocationDao(): PaymentDepositAllocationDao = error("paymentDepositAllocationDao is not available in HistoricalV9AppDatabase")
    override fun paymentCreditAllocationDao(): PaymentCreditAllocationDao = error("paymentCreditAllocationDao is not available in HistoricalV9AppDatabase")
    override fun financialTransactionDao(): FinancialTransactionDao = error("financialTransactionDao is not available in HistoricalV9AppDatabase")
    override fun accountTransactionDao(): AccountTransactionDao = error("accountTransactionDao is not available in HistoricalV9AppDatabase")
    override fun exportJobDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ExportJobDao = error("exportJobDao is not available in HistoricalV9AppDatabase")
    override fun tenantRegistrationRequestDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.TenantRegistrationRequestDao = error("tenantRegistrationRequestDao is not available in HistoricalV9AppDatabase")
    override fun dataExportFileDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.DataExportFileDao = error("dataExportFileDao is not available in HistoricalV9AppDatabase")
    override fun reportReadDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReportReadDao = error("reportReadDao is not available in HistoricalV9AppDatabase")
    override fun refundDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.RefundDao = error("refundDao is not available in HistoricalV9AppDatabase")
    override fun receivableDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ReceivableDao = error("receivableDao is not available in HistoricalV9AppDatabase")
    override fun customerDepositDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositDao = error("customerDepositDao is not available in HistoricalV9AppDatabase")
    override fun customerCreditDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerCreditDao = error("customerCreditDao is not available in HistoricalV9AppDatabase")
    override fun expenseDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.ExpenseDao = error("expenseDao is not available in HistoricalV9AppDatabase")
    override fun accountAdjustmentDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.AccountAdjustmentDao = error("accountAdjustmentDao is not available in HistoricalV9AppDatabase")
    override fun accountTransferDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransferDao = error("accountTransferDao is not available in HistoricalV9AppDatabase")
    override fun ownerFundingDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.OwnerFundingDao = error("ownerFundingDao is not available in HistoricalV9AppDatabase")
    override fun cashCountDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.CashCountDao = error("cashCountDao is not available in HistoricalV9AppDatabase")
    override fun financeLedgerDao(): com.nizamkhadijah.laundrymanagement.data.local.dao.FinanceLedgerDao = error("financeLedgerDao is not available in HistoricalV9AppDatabase")
}

private fun JSONArray.toStringList(): List<String> = buildList(length()) {
    for (i in 0 until length()) {
        add(getString(i))
    }
}
