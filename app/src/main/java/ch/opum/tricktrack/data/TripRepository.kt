package ch.opum.tricktrack.data

import ch.opum.tricktrack.data.place.SavedPlace
import ch.opum.tricktrack.data.place.SavedPlaceDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class TripRepository(
    private val tripDao: TripDao,
    private val savedPlaceDao: SavedPlaceDao,
    private val driverDao: DriverDao,
    private val companyDao: CompanyDao,
    private val vehicleDao: VehicleDao,
    // Runs a block atomically. Production passes Room's withTransaction; the default just runs the block.
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() }
) {

    val confirmedTrips: Flow<List<TripWithVehicle>> = tripDao.getConfirmedTrips()
    val unconfirmedTrips: Flow<List<TripWithVehicle>> = tripDao.getUnconfirmedTrips()

    fun getAllSavedPlaces(): Flow<List<SavedPlace>> {
        return savedPlaceDao.getAll()
    }

    // FIXED: Changed to 'suspend' and removed 'runBlocking'.
    // Use this when you need a single snapshot of the list (not a live stream).
    suspend fun getSavedPlacesList(): List<SavedPlace> {
        return savedPlaceDao.getAll().first()
    }

    suspend fun insert(trip: Trip): Long {
        return tripDao.insert(trip)
    }

    suspend fun getTripById(id: Long): Trip? {
        return tripDao.getTripById(id)
    }

    /** Whether a trip that started at exactly [startMs] is saved (a recovered checkpoint may already be). */
    suspend fun existsTripStartingAt(startMs: Long): Boolean = tripDao.existsStartingAt(startMs)

    suspend fun updateTrip(trip: Trip) {
        tripDao.update(trip)
    }

    /**
     * Fills in addresses found later, changing nothing else: an approval or edit made meanwhile stays. An address the
     * user changed meanwhile (no longer [oldStart] / [oldEnd]) stays too.
     */
    suspend fun replaceAddresses(id: Long, oldStart: String, newStart: String, oldEnd: String, newEnd: String) {
        if (newStart != oldStart) tripDao.replaceStartLoc(id, oldStart, newStart)
        if (newEnd != oldEnd) tripDao.replaceEndLoc(id, oldEnd, newEnd)
    }

    suspend fun updateTrips(trips: List<Trip>) {
        tripDao.updateTrips(trips)
    }

    /** The end reading of the vehicle's newest confirmed trip that has one. */
    suspend fun latestEndOdometer(vehicleId: Int): Double? = tripDao.getLatestEndOdometerForVehicle(vehicleId)

    suspend fun updateTripAndCascade(trip: Trip): Double? {
        return tripDao.updateTripAndCascade(trip)
    }

    suspend fun insertTripAndCascade(trip: Trip): Pair<Long, Double?> {
        return tripDao.insertTripAndCascade(trip)
    }

    suspend fun deleteTrip(trip: Trip) {
        tripDao.delete(trip)
    }

    suspend fun deleteTrips(trips: List<TripWithVehicle>) {
        tripDao.deleteTrips(trips.map { it.trip })
    }

    suspend fun deleteTripsByIds(ids: List<Long>) {
        tripDao.deleteTripsByIds(ids)
    }

    suspend fun mergeTripsAndCascade(mergedTrip: Trip, originalTripIds: List<Long>): Pair<Long, Double?> {
        return tripDao.mergeTripsAndCascade(mergedTrip, originalTripIds)
    }

    suspend fun getTripsForBackup(): List<Trip> {
        return tripDao.getTripsForBackup()
    }

    suspend fun getAllDataForBackup(): BackupContainer {
        val trips = tripDao.getTripsForBackup()
        val places = savedPlaceDao.getAll().first()
        val drivers = driverDao.getAll().first()
        val companies = companyDao.getAll().first()
        val vehicles = vehicleDao.getAll().first()

        return BackupContainer(
            trips = trips,
            places = places,
            drivers = drivers,
            companies = companies,
            vehicles = vehicles
        )
    }

    /**
     * Replaces the data with the backup's. A list the file doesn't have (null: an older backup format, such as the
     * automatic backups before 2.7.3 with only trips and places) keeps what the app has now; an empty list empties it.
     */
    suspend fun restoreFullBackup(container: BackupContainer) = runInTransaction {
        // All-or-nothing: if any insert fails, the transaction rolls back and the existing data is kept.
        container.trips?.let {
            tripDao.deleteAll()
            tripDao.insertAll(it)
        }
        container.places?.let {
            savedPlaceDao.deleteAll()
            savedPlaceDao.insertAll(it)
        }
        container.drivers?.let {
            driverDao.deleteAll()
            driverDao.insertAll(it)
        }
        container.companies?.let {
            companyDao.deleteAll()
            companyDao.insertAll(it)
        }
        container.vehicles?.let {
            vehicleDao.deleteAll()
            vehicleDao.insertAll(it)
        }
    }
}
