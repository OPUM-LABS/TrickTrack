package ch.opum.tricktrack.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ch.opum.tricktrack.data.CompanyEntity
import ch.opum.tricktrack.data.DriverEntity
import ch.opum.tricktrack.data.TripWithVehicle
import ch.opum.tricktrack.data.UserPreferencesRepository
import ch.opum.tricktrack.data.VehicleEntity
import ch.opum.tricktrack.data.repository.FavouritesRepository
import ch.opum.tricktrack.domain.ExportOptions
import ch.opum.tricktrack.domain.TripExporter
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** The export dialog: columns, driver, company and vehicle for the report, and the CSV and PDF files. */
class ExportViewModel(
    application: Application,
    private val prefs: UserPreferencesRepository,
    private val favouritesRepository: FavouritesRepository,
    private val exporter: TripExporter,
) : AndroidViewModel(application) {

    val exportColumns: StateFlow<Set<String>> = prefs.exportColumns.whileShown(
        viewModelScope, setOf("DATE", "TIME", "START_LOCATION", "END_LOCATION", "DISTANCE", "TYPE", "EXPENSES")
    )
    val expenseTrackingEnabled: StateFlow<Boolean> = prefs.expenseTrackingEnabled.whileShown(viewModelScope, false)
    val exportIncludeDriver: StateFlow<Boolean> = prefs.exportIncludeDriver.whileShown(viewModelScope, true)
    val exportIncludeCompany: StateFlow<Boolean> = prefs.exportIncludeCompany.whileShown(viewModelScope, true)
    val exportIncludeVehicle: StateFlow<Boolean> = prefs.exportIncludeVehicle.whileShown(viewModelScope, true)

    val allDrivers: StateFlow<List<DriverEntity>> = favouritesRepository.getAllDrivers().whileShown(viewModelScope, emptyList())
    val allCompanies: StateFlow<List<CompanyEntity>> = favouritesRepository.getAllCompanies().whileShown(viewModelScope, emptyList())
    val allVehicles: StateFlow<List<VehicleEntity>> = favouritesRepository.getAllVehicles().whileShown(viewModelScope, emptyList())
    val hasDrivers: StateFlow<Boolean> = favouritesRepository.getAllDrivers().map { it.isNotEmpty() }.whileShown(viewModelScope, false)
    val hasCompanies: StateFlow<Boolean> = favouritesRepository.getAllCompanies().map { it.isNotEmpty() }.whileShown(viewModelScope, false)
    val hasVehicles: StateFlow<Boolean> = favouritesRepository.getAllVehicles().map { it.isNotEmpty() }.whileShown(viewModelScope, false)

    // Chosen in the dialog; they start with the defaults set in Favourites.
    var selectedDriver by mutableStateOf<DriverEntity?>(null)
    var selectedCompany by mutableStateOf<CompanyEntity?>(null)
    var selectedVehicle by mutableStateOf<VehicleEntity?>(null)

    private val _pdfFileCreated = MutableSharedFlow<Uri>()
    val pdfFileCreated: SharedFlow<Uri> = _pdfFileCreated.asSharedFlow()

    init {
        prefs.defaultDriverId.onEach { id ->
            selectedDriver = if (id != -1) favouritesRepository.getDriverById(id) else null
        }.launchIn(viewModelScope)
        prefs.defaultCompanyId.onEach { id ->
            selectedCompany = if (id != -1) favouritesRepository.getCompanyById(id) else null
        }.launchIn(viewModelScope)
        prefs.defaultVehicleId.onEach { id ->
            selectedVehicle = if (id != -1) favouritesRepository.getVehicleById(id) else null
        }.launchIn(viewModelScope)
    }

    fun setExportColumns(columns: Set<String>) {
        viewModelScope.launch { prefs.setExportColumns(columns) }
    }

    fun toggleIncludeDriver() {
        viewModelScope.launch { prefs.setExportIncludeDriver(!prefs.exportIncludeDriver.first()) }
    }

    fun toggleIncludeCompany() {
        viewModelScope.launch { prefs.setExportIncludeCompany(!prefs.exportIncludeCompany.first()) }
    }

    fun toggleIncludeVehicle() {
        viewModelScope.launch { prefs.setExportIncludeVehicle(!prefs.exportIncludeVehicle.first()) }
    }

    suspend fun exportCsv(trips: List<TripWithVehicle>): Uri? {
        val options = options(vehicle = selectedVehicle)
        return exporter.csv(trips, options)
    }

    /**
     * Creates the PDF and sends its link to [pdfFileCreated]. Without a chosen vehicle, the report names a vehicle
     * only when all exported trips belong to it (not the filter's vehicle when all trips are exported).
     */
    fun exportPdf(trips: List<TripWithVehicle>) {
        viewModelScope.launch {
            val vehicle = if (prefs.exportIncludeVehicle.first()) {
                selectedVehicle ?: trips.map { it.trip.vehicleId }.distinct().singleOrNull()
                    ?.let { id -> favouritesRepository.getVehicleById(id) }
            } else null
            exporter.pdf(trips, options(vehicle))?.let { _pdfFileCreated.emit(it) }
        }
    }

    private suspend fun options(vehicle: VehicleEntity?): ExportOptions {
        val columns = prefs.exportColumns.first()
        return ExportOptions(
            columns = columns,
            isExpenseEnabled = prefs.expenseTrackingEnabled.first() && "EXPENSES" in columns,
            expenseRate = prefs.expenseRatePerKm.first(),
            expenseCurrency = prefs.expenseCurrency.first(),
            isOdometerMode = prefs.isOdometerModeEnabled.first(),
            distanceUnit = prefs.distanceUnit.first(),
            includeDriver = prefs.exportIncludeDriver.first(),
            includeCompany = prefs.exportIncludeCompany.first(),
            driverName = selectedDriver?.name,
            companyName = selectedCompany?.name,
            vehicleName = vehicle?.licensePlate,
            vehicleBrand = vehicle?.brand,
        )
    }
}
