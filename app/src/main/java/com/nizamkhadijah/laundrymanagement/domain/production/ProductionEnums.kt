package com.nizamkhadijah.laundrymanagement.domain.production

enum class ProductionWorkflowType {
    SIMPLE,
    MEDIUM,
    DETAILED,
    CUSTOM;

    companion object {
        fun fromStorage(value: String): ProductionWorkflowType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe workflow produksi tidak dikenali: $value")
    }
}

enum class ProductionWorkflowStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): ProductionWorkflowStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status workflow produksi tidak dikenali: $value")
    }
}

enum class CanonicalMediumStage(
    val sequenceNumber: Int,
    val defaultIndonesianName: String,
    val isRequiredByDefault: Boolean = true,
    val isSystemManaged: Boolean = false
) {
    RECEIVED(sequenceNumber = 1, defaultIndonesianName = "Diterima"),
    SORTING(sequenceNumber = 2, defaultIndonesianName = "Penyortiran"),
    WASHING(sequenceNumber = 3, defaultIndonesianName = "Pencucian"),
    DRYING(sequenceNumber = 4, defaultIndonesianName = "Pengeringan"),
    FINISHING(sequenceNumber = 5, defaultIndonesianName = "Finishing"),
    QC(sequenceNumber = 6, defaultIndonesianName = "QC"),
    READY_FOR_PICKUP(sequenceNumber = 7, defaultIndonesianName = "Siap diambil"),
    HANDED_OVER(sequenceNumber = 8, defaultIndonesianName = "Diserahkan", isRequiredByDefault = true, isSystemManaged = true);

    companion object {
        const val HANDED_OVER_CODE = "HANDED_OVER"
        const val DEFAULT_MEDIUM_WORKFLOW_NAME = "Alur Produksi Standar (Medium)"

        fun fromCodeOrNull(code: String): CanonicalMediumStage? =
            entries.firstOrNull { it.name == code }
    }
}

enum class OrderItemStageStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED;

    companion object {
        fun fromStorage(value: String): OrderItemStageStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status tahapan produksi tidak dikenali: $value")
    }
}

enum class ProductionStageEventType {
    STARTED,
    COMPLETED,
    SKIPPED,
    REOPENED;

    companion object {
        fun fromStorage(value: String): ProductionStageEventType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe event tahapan produksi tidak dikenali: $value")
    }
}

enum class ProductionTaskType {
    PRODUCTION,
    QC,
    HANDOVER,
    FOLLOW_UP,
    OTHER;

    companion object {
        fun fromStorage(value: String): ProductionTaskType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe tugas produksi tidak dikenali: $value")
    }
}

enum class ProductionTaskScope {
    GENERAL,
    ORDER,
    ORDER_ITEM,
    PRODUCTION_STAGE,
    INCIDENT;

    companion object {
        fun fromStorage(value: String): ProductionTaskScope =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Cakupan tugas produksi tidak dikenali: $value")
    }
}

enum class ProductionTaskPriority {
    LOW,
    NORMAL,
    HIGH,
    URGENT;

    companion object {
        fun fromStorage(value: String): ProductionTaskPriority =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Prioritas tugas produksi tidak dikenali: $value")
    }
}

enum class ProductionTaskStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED

    companion object {
        fun fromStorage(value: String): ProductionTaskStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status tugas produksi tidak dikenali: $value")
    }
}

enum class TaskAssigneeStatus {
    ACTIVE,
    COMPLETED,
    REMOVED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == REMOVED

    companion object {
        fun fromStorage(value: String): TaskAssigneeStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status penugasan staf tidak dikenali: $value")
    }
}

enum class QualityCheckStatus {
    PASS,
    FAIL;

    companion object {
        fun fromStorage(value: String): QualityCheckStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status quality check tidak dikenali: $value")
    }
}

enum class QcFindingType {
    STAIN,
    DAMAGE,
    COLOR,
    ODOR,
    OTHER;

    companion object {
        fun fromStorage(value: String): QcFindingType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe temuan QC tidak dikenali: $value")
    }
}

enum class QcFindingSeverity {
    LOW,
    MEDIUM,
    HIGH;

    companion object {
        fun fromStorage(value: String): QcFindingSeverity =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tingkat keparahan temuan QC tidak dikenali: $value")
    }
}

enum class QcFindingResolutionStatus {
    OPEN,
    RESOLVED,
    ACCEPTED;

    companion object {
        fun fromStorage(value: String): QcFindingResolutionStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status penyelesaian temuan QC tidak dikenali: $value")
    }
}

enum class OrderHandoverStatus {
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromStorage(value: String): OrderHandoverStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status serah terima tidak dikenali: $value")
    }
}

enum class IncidentType {
    DAMAGE,
    LOST,
    STAIN,
    COLOR_BLEED,
    MISMATCH,
    OTHER;

    companion object {
        fun fromStorage(value: String): IncidentType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe insiden tidak dikenali: $value")
    }
}

enum class IncidentSeverity {
    LOW,
    MEDIUM,
    HIGH;

    companion object {
        fun fromStorage(value: String): IncidentSeverity =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tingkat keparahan insiden tidak dikenali: $value")
    }
}

enum class IncidentStatus {
    OPEN,
    INVESTIGATING,
    RESOLVED,
    CLOSED;

    val isBlocking: Boolean
        get() = this == OPEN || this == INVESTIGATING

    companion object {
        fun fromStorage(value: String): IncidentStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status insiden tidak dikenali: $value")
    }
}

enum class IncidentEventType {
    REPORTED,
    ASSIGNED,
    INVESTIGATED,
    DECISION,
    RESOLVED,
    CLOSED,
    REOPENED;

    companion object {
        fun fromStorage(value: String): IncidentEventType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe event insiden tidak dikenali: $value")
    }
}

enum class IncidentDecisionType {
    REWASH,
    REPROCESS,
    REPAIR,
    COMPENSATE,
    NO_ACTION;

    companion object {
        fun fromStorage(value: String): IncidentDecisionType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe keputusan insiden tidak dikenali: $value")
    }
}

enum class ReworkType {
    REWASH,
    REPROCESS,
    REPAIR,
    OTHER;

    companion object {
        fun fromStorage(value: String): ReworkType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe pengerjaan ulang tidak dikenali: $value")
    }
}

enum class ReworkStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    val isActive: Boolean
        get() = this == PENDING || this == IN_PROGRESS

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED

    companion object {
        fun fromStorage(value: String): ReworkStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pengerjaan ulang tidak dikenali: $value")
    }
}
