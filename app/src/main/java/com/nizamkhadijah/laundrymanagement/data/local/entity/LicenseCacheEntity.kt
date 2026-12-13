package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "license_cache",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_h2_license_cache_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_h2_license_cache_business_central_license",
            value = ["business_id", "central_license_id"],
            unique = true
        )
    ]
)
data class LicenseCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "central_license_id")
    val centralLicenseId: String,
    @ColumnInfo(name = "license_status")
    val licenseStatus: String,
    @ColumnInfo(name = "package_code")
    val packageCode: String? = null,
    @ColumnInfo(name = "feature_entitlements_snapshot")
    val featureEntitlementsSnapshot: String,
    @ColumnInfo(name = "license_version")
    val licenseVersion: Long,
    @ColumnInfo(name = "issued_at")
    val issuedAt: Long,
    @ColumnInfo(name = "valid_until")
    val validUntil: Long? = null,
    @ColumnInfo(name = "last_validated_at")
    val lastValidatedAt: Long,
    @ColumnInfo(name = "signature_payload")
    val signaturePayload: String,
    @ColumnInfo(name = "signature_algorithm")
    val signatureAlgorithm: String,
    @ColumnInfo(name = "signing_key_id")
    val signingKeyId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
