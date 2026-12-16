package ch.opum.tricktrack.data

import androidx.annotation.Keep
import ch.opum.tricktrack.data.place.SavedPlace
import com.google.gson.annotations.SerializedName

@Keep
data class BackupContainer(
    @SerializedName("version")
    val version: Int = 1,
    @SerializedName(value = "trips", alternate = ["a"])
    val trips: List<Trip>? = null,
    @SerializedName(value = "places", alternate = ["b"])
    val places: List<SavedPlace>? = null,
    @SerializedName(value = "drivers", alternate = ["c"])
    val drivers: List<DriverEntity>? = null,
    @SerializedName(value = "companies", alternate = ["d"])
    val companies: List<CompanyEntity>? = null,
    @SerializedName(value = "vehicles", alternate = ["e"])
    val vehicles: List<VehicleEntity>? = null,
    // Not "settings": automatic backups up to 2.7.2 wrote an untyped "settings" map under that name.
    @SerializedName("appSettings")
    val settings: List<BackupSetting>? = null
)

/** One app setting in a backup, with its type so it can be restored as it was. */
@Keep
data class BackupSetting(
    @SerializedName("key")
    val key: String,
    @SerializedName("type")
    val type: String,
    @SerializedName("value")
    val value: String? = null,
    @SerializedName("values")
    val values: List<String>? = null
)
