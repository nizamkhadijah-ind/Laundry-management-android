package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "partner_credit_lots",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = PerfumePartnerProfileEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "partner_profile_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_e13_credit_lots_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_e13_credit_lots_business_grant_ref",
            value = ["business_id", "grant_reference_id"],
            unique = true
        ),
        Index(
            name = "idx_e13_credit_lots_fefo",
            value = ["business_id", "status", "expires_at", "granted_at", "id"]
        ),
        Index(
            name = "idx_e13_credit_lots_partner_profile",
            value = ["business_id", "partner_profile_id"]
        )
    ]
)
data class PartnerCreditLotEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "partner_profile_id")
    val partnerProfileId: String,
    @ColumnInfo(name = "grant_reference_id")
    val grantReferenceId: String,
    @ColumnInfo(name = "grant_payload_json")
    val grantPayloadJson: String,
    @ColumnInfo(name = "grant_signature")
    val grantSignature: String,
    @ColumnInfo(name = "grant_signing_key_id")
    val grantSigningKeyId: String,
    @ColumnInfo(name = "credits_granted")
    val creditsGranted: Long,
    @ColumnInfo(name = "credits_remaining")
    val creditsRemaining: Long,
    @ColumnInfo(name = "granted_at")
    val grantedAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long,
    @ColumnInfo(name = "status")
    val status: String
)
