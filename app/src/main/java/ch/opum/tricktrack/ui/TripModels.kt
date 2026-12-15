package ch.opum.tricktrack.ui

import ch.opum.tricktrack.data.TripWithVehicle

enum class TripType {
    ALL, BUSINESS, PERSONAL
}

sealed class MergeValidationResult {
    object Valid : MergeValidationResult()
    object TooFewTrips : MergeValidationResult()
    object DifferentVehicles : MergeValidationResult()
    object NotConsecutive : MergeValidationResult()
}

data class FilterState(
    val type: TripType = TripType.ALL,
    val keyword: String = "",
    val startDate: Long? = null, // Timestamp for start of day
    val endDate: Long? = null,    // Timestamp for end of day
    val vehicleIds: Set<Int> = emptySet(),
) {
    val isActive: Boolean
        get() = type != TripType.ALL || keyword.isNotEmpty() || startDate != null || endDate != null || vehicleIds.isNotEmpty()
}

data class TripGroup(
    val date: Long,
    val trips: List<TripWithVehicle>,
    val totalDistance: Double,
)

enum class CalculationError {
    NO_INTERNET,
    ADDRESS_NOT_FOUND,
    ROUTING_FAILED
}
