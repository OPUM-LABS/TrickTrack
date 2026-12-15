package ch.opum.tricktrack.domain

import ch.opum.tricktrack.GeocoderHelper
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.place.SavedPlace

/** Shows a favourite's name instead of the street address when a trip starts or ends near it ("smart location"). */
object SmartAddresses {

    fun apply(
        trips: List<TripWithVehicle>,
        geocoderHelper: GeocoderHelper,
        favourites: List<SavedPlace>,
        isEnabled: Boolean,
        radius: Int
    ): List<TripWithVehicle> {
        if (!isEnabled) return trips
        return trips.map { item ->
            val trip = item.trip
            item.copy(
                trip = trip.copy(
                    startLoc = geocoderHelper.getSmartAddress(trip.startLoc, trip.startLat, trip.startLon, favourites, true, radius),
                    endLoc = geocoderHelper.getSmartAddress(trip.endLoc, trip.endLat, trip.endLon, favourites, true, radius)
                )
            )
        }
    }
}
