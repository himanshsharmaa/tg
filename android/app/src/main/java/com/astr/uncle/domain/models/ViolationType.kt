package com.astr.uncle.domain.models

/**
 * Sealed class representing all violation types the backend can detect and report.
 * Future violation types are added here without changing existing logic.
 */
sealed class ViolationType(val code: String, val displayName: String) {
    object NoHelmet : ViolationType("NO_HELMET", "No Helmet")
    object WrongLane : ViolationType("WRONG_LANE", "Wrong Lane")
    object SignalJump : ViolationType("SIGNAL_JUMP", "Signal Jump")
    object VehicleClassification : ViolationType("VEHICLE_CLASS", "Vehicle Classification")
    data class Unknown(val rawCode: String) : ViolationType(rawCode, rawCode)

    companion object {
        fun fromCode(code: String): ViolationType = when (code.uppercase()) {
            "NO_HELMET" -> NoHelmet
            "WRONG_LANE" -> WrongLane
            "SIGNAL_JUMP" -> SignalJump
            "VEHICLE_CLASS" -> VehicleClassification
            else -> Unknown(code)
        }

        fun all(): List<ViolationType> = listOf(
            NoHelmet, WrongLane, SignalJump, VehicleClassification
        )
    }
}
