package ch.opum.tricktrack.domain

/**
 * Allowed ranges of the tracking settings. Values outside are clamped when saved: a stillness timer of 0 would end a
 * trip at every red light, a minimum speed of 0 would start trips from GPS jitter.
 */
object SettingLimits {
    val STILLNESS_S = 30..1800
    val MIN_SPEED_KMH = 3..50
    val MIN_TRIP_DISTANCE_M = 10..5000
    val SMART_LOCATION_RADIUS_M = 10..2000
    val WAKE_UP_RADIUS_M = 10..5000
}
