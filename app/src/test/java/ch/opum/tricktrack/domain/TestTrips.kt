package ch.opum.tricktrack.domain

import ch.opum.tricktrack.data.Trip
import java.util.Date

/** A trip with only the fields a test cares about. */
fun testTrip(
    id: Long,
    time: Long = id * 1_000,
    vehicleId: Int? = 1,
    distance: Double = 10.0,
    type: String = TripRules.TYPE_BUSINESS,
    startLoc: String = "Start $id",
    endLoc: String = "End $id",
    description: String? = null,
    startOdometer: Double? = null,
    endOdometer: Double? = null,
    gpsDistance: Double? = null,
    isConfirmed: Boolean = true,
) = Trip(
    id = id,
    startLoc = startLoc,
    endLoc = endLoc,
    distance = distance,
    type = type,
    description = description,
    date = Date(time),
    isConfirmed = isConfirmed,
    vehicleId = vehicleId,
    startOdometer = startOdometer,
    endOdometer = endOdometer,
    gpsDistance = gpsDistance,
)
