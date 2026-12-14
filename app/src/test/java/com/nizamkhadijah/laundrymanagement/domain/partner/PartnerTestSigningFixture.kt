package com.nizamkhadijah.laundrymanagement.domain.partner

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.HistoricalV9AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.domain.license.AppPinnedPublicKeyRegistry
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.P256PublicKeyValidator
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import java.io.File
import java.security.KeyPair
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Test-only ECDSA P-256 signing & Room test database helpers for M3-B3 (E11/E12).
 * Never ship test private keys in `src/main`.
 */
object PartnerTestSigningFixture {

    fun generateKeyPair(): KeyPair = H2TestSigningFixture.generateP256KeyPair()

    fun buildE11SyncClaimsJson(
        schemaVersion: Int = EcdsaPartnerProfileSyncAuthenticator.SCHEMA_VERSION_V1,
        purpose: String = EcdsaPartnerProfileSyncAuthenticator.PURPOSE_E11_PARTNER_SYNC_V1,
        syncId: String = "sync-e11-1",
        businessId: String,
        partnerCode: String,
        profileId: String? = null,
        targetStatus: String = PartnerProfileStatus.ACTIVE.name,
        issuedAt: Long = 1_700_000_000_000L
    ): String {
        val obj = JSONObject().apply {
            put("schema_version", schemaVersion)
            put("purpose", purpose)
            put("sync_id", syncId)
            put("business_id", businessId)
            put("partner_code", partnerCode)
            put("profile_id", profileId ?: JSONObject.NULL)
            put("target_status", targetStatus)
            put("issued_at", issuedAt)
        }
        return obj.toString()
    }

    fun buildSignedProof(
        jcs: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer(),
        keyId: String,
        keyPair: KeyPair,
        rawClaimsJson: String
    ): PartnerServerSyncProof {
        val canonicalBytes = (jcs.canonicalize(rawClaimsJson) as H2VerificationResult.Verified).value
        val signatureBase64Der = H2TestSigningFixture.signCanonicalBytes(keyPair.private, canonicalBytes)
        return PartnerServerSyncProof(
            rawSyncClaimsJson = rawClaimsJson,
            signaturePayload = signatureBase64Der,
            signatureAlgorithm = "ECDSA_P256_SHA256",
            signingKeyId = keyId
        )
    }

    fun createAuthenticator(
        pinnedKeys: Map<String, KeyPair>,
        jcs: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
    ): EcdsaPartnerProfileSyncAuthenticator {
        val registry = AppPinnedPublicKeyRegistry(
            pinnedKeys.map { (keyId, kp) ->
                P256PublicKeyValidator.validatePublicKey(keyId, kp.public)
            }
        )
        return EcdsaPartnerProfileSyncAuthenticator(
            jcsCanonicalizer = jcs,
            keyRegistry = registry
        )
    }

    fun openInMemoryDb(context: Context): AppDatabase {
        return Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.constraintCallback)
            .build()
    }

    fun openMigratedV8ToV9FileDb(context: Context, dbName: String): AppDatabase {
        val dbFile = context.getDatabasePath(dbName)
        dbFile.delete()
        File("${dbFile.absolutePath}-wal").delete()
        File("${dbFile.absolutePath}-shm").delete()

        val dbFqn = AppDatabase::class.java.name
        val schemaFile = listOf(
            File("schemas/$dbFqn/8.json"),
            File("app/schemas/$dbFqn/8.json")
        ).firstOrNull { it.exists() } ?: error("Exported Room schema 8.json not found")

        val v8Node = JSONObject(schemaFile.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = v8Node.getJSONArray("entities")
        val setupQueries = v8Node.getJSONArray("setupQueries")

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onCreate(db: SupportSQLiteDatabase) {
                        for (i in 0 until entities.length()) {
                            val entityObj = entities.getJSONObject(i)
                            val tableName = entityObj.getString("tableName")
                            db.execSQL(
                                entityObj.getString("createSql")
                                    .replace("\${TABLE_NAME}", tableName)
                            )
                            val indices = entityObj.optJSONArray("indices")
                            if (indices != null) {
                                for (j in 0 until indices.length()) {
                                    db.execSQL(
                                        indices.getJSONObject(j)
                                            .getString("createSql")
                                            .replace("\${TABLE_NAME}", tableName)
                                    )
                                }
                            }
                        }
                        for (i in 0 until setupQueries.length()) {
                            db.execSQL(setupQueries.getString(i))
                        }
                        AppDatabase.installCanonicalPartialIndexes(db)
                        AppDatabase.installConstraintTriggers(db)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.use { /* creates v8 database */ }
        helper.close()

        return Room.databaseBuilder(context, HistoricalV9AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9
            )
            .addCallback(AppDatabase.constraintCallback)
            .build()
    }

    fun seedBusiness(db: AppDatabase, businessId: String, nowUtcMillis: Long = 1_700_000_000_000L) {
        runBlocking {
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Laundry $businessId",
                    ownerName = "Owner $businessId",
                    ownerPhone = "08123456789",
                    businessAddress = "Jl. Merdeka",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    identityVerifiedAt = null,
                    createdAt = nowUtcMillis,
                    updatedAt = nowUtcMillis
                )
            )
        }
    }

    fun buildTestE12Envelope(
        businessId: String,
        centralRuleId: String,
        ruleVersion: Long,
        ruleType: String,
        ruleConfig: String,
        effectiveFrom: Long,
        effectiveUntil: Long? = null,
        serverSyncedAtUtcMillis: Long? = null,
        rowIdForInsert: String? = null
    ): CentralPartnerRuleSyncEnvelope {
        val payload = JSONObject().apply {
            put("business_id", businessId)
            put("central_rule_id", centralRuleId)
            put("rule_version", ruleVersion)
            put("rule_type", ruleType)
            put("rule_config", ruleConfig)
            put("effective_from", effectiveFrom)
            if (effectiveUntil != null) put("effective_until", effectiveUntil)
            if (serverSyncedAtUtcMillis != null) put("server_synced_at", serverSyncedAtUtcMillis)
            if (rowIdForInsert != null) put("row_id", rowIdForInsert)
        }.toString()
        return CentralPartnerRuleSyncEnvelope(
            businessId = businessId,
            rawSyncPayloadJson = payload,
            signaturePayload = "test-only-stub-sig",
            signatureAlgorithm = "TEST_ONLY",
            signingKeyId = "test-only-key"
        )
    }

    /**
     * Test-only subclass of [PartnerProgramRuleSyncAuthenticator] exercising the `protected`
     * [verifyStructureAndCreateToken] factory to test downstream `persistVerifiedCentralRuleSync`
     * invariants in `src/test` without placing any uncontracted sync auth in `src/main`.
     */
    class TestCentralPartnerRuleSyncAuthenticator(
        private val jcs: H2JcsCanonicalizer = Rfc8785JcsCanonicalizer()
    ) : PartnerProgramRuleSyncAuthenticator() {
        override fun authenticateCentralSync(
            envelope: CentralPartnerRuleSyncEnvelope,
            nowUtcMillis: Long
        ): PartnerRuleResult<VerifiedPartnerProgramRuleSync> {
            val obj = JSONObject(envelope.rawSyncPayloadJson)
            val effectiveUntil = if (obj.has("effective_until") && !obj.isNull("effective_until")) {
                obj.getLong("effective_until")
            } else {
                null
            }
            val serverSyncedAt = if (obj.has("server_synced_at") && !obj.isNull("server_synced_at")) {
                obj.getLong("server_synced_at")
            } else {
                nowUtcMillis
            }
            val rowIdForInsert = if (obj.has("row_id") && !obj.isNull("row_id")) {
                obj.getString("row_id")
            } else {
                null
            }
            return verifyStructureAndCreateToken(
                jcsCanonicalizer = jcs,
                businessId = obj.getString("business_id"),
                centralRuleId = obj.getString("central_rule_id"),
                ruleVersion = obj.getLong("rule_version"),
                ruleTypeWire = obj.getString("rule_type"),
                rawRuleConfig = obj.getString("rule_config"),
                effectiveFrom = obj.getLong("effective_from"),
                effectiveUntil = effectiveUntil,
                serverSyncedAtUtcMillis = serverSyncedAt,
                rowIdForInsert = rowIdForInsert
            )
        }
    }
}
