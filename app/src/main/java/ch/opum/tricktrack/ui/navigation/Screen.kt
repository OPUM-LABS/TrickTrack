package ch.opum.tricktrack.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import ch.opum.tricktrack.R
import kotlinx.serialization.Serializable

/** The navigation destinations. Each is a type, so a wrong route is a compile error instead of a crash. */
sealed interface Route {
    @Serializable data object Review : Route
    @Serializable data object TripList : Route
    @Serializable data object PlacesList : Route
    @Serializable data object Settings : Route
    @Serializable data object Onboarding : Route
}

sealed class Screen(val route: Route, @param:StringRes val title: Int, val icon: ImageVector) {
    object Review : Screen(Route.Review, R.string.screen_title_review, Icons.AutoMirrored.Filled.FactCheck)
    object TripList : Screen(Route.TripList, R.string.screen_title_trips, Icons.Default.Route)
    object PlacesList : Screen(Route.PlacesList, R.string.screen_title_favourites, Icons.Default.Star)
    object Settings : Screen(Route.Settings, R.string.screen_title_settings, Icons.Default.Settings)
    object Onboarding : Screen(Route.Onboarding, R.string.screen_title_onboarding, Icons.Default.Route)

    /** True if [destination] is this screen or lies inside it. */
    fun isShownIn(destination: NavDestination?): Boolean =
        destination?.hierarchy?.any { it.hasRoute(route::class) } == true

    companion object {
        val all: List<Screen> get() = listOf(Review, TripList, PlacesList, Settings, Onboarding)

        /** The screen shown at [destination], or null while nothing is shown yet. */
        fun of(destination: NavDestination?): Screen? = all.find { it.isShownIn(destination) }
    }
}
