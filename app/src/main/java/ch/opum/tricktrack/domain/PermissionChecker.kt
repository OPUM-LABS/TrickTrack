package ch.opum.tricktrack.domain

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import ch.opum.tricktrack.ui.settings.PermissionRequirement
import ch.opum.tricktrack.ui.settings.PermissionStatus

/** Which of the permissions the app needs are granted right now. */
object PermissionChecker {

    fun check(context: Context): List<PermissionStatus> {
        val requirements = buildList {
            add(PermissionRequirement.PreciseLocation)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(PermissionRequirement.BackgroundLocation)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(PermissionRequirement.Bluetooth)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(PermissionRequirement.Notifications)
            add(PermissionRequirement.BatteryOptimization)
        }
        return requirements.map { requirement ->
            val isGranted = when (requirement) {
                PermissionRequirement.BatteryOptimization ->
                    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
                else -> requirement.permission?.let {
                    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                } ?: true
            }
            PermissionStatus(requirement, isGranted)
        }
    }
}
