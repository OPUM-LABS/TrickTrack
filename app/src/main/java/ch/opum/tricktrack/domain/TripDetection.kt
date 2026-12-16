package ch.opum.tricktrack.domain

import ch.opum.tricktrack.ui.TripTrigger

/**
 * Trip detection without Android parts, so it can be unit-tested.
 *
 * LocationService owns the GPS, sensors, timers and notifications; it feeds every fix into one of
 * these classes and acts on what they return:
 * - [MovementDetector] while waiting for a trip (monitoring): when to wake the GPS, when to start a trip.
 * - [TripDistanceTracker] during a trip: start point, distance and route.
 * - [StillnessDetector] during an automatic trip: whether the car still moves, and what to do when
 *   the stillness timer runs out.
 *
 * All three keep plain state and are called from one thread (the service's main thread).
 */

/** One GPS fix. [accuracyM] is null when the fix has no accuracy. [timeMs] is the fix's own time. */
data class GpsFix(
    val lat: Double,
    val lon: Double,
    val timeMs: Long,
    val accuracyM: Float? = null,
)

/** Distance in metres between two fixes. The service uses Android's Location.distanceBetween. */
fun interface DistanceMeter {
    fun between(a: GpsFix, b: GpsFix): Float
}

object TripDetection {
    /** Fixes less accurate than this are ignored for speed checks and trip distance. */
    const val MAX_ACCURACY_M = 35f
    /** The first fix of a trip may be this inaccurate (cold GPS start). */
    const val MAX_START_ACCURACY_M = 65f
    /** Moves up to this many metres are GPS jitter, not driving. */
    const val JITTER_M = 2f
    /** Speeds above this are a GPS jump, not driving. */
    const val MAX_PLAUSIBLE_SPEED_KMH = 250.0
    /** Consecutive fast fixes needed to start an automatic trip. */
    const val FAST_FIXES_TO_START = 2
    const val MAX_INACCURATE_ELEVATED_FIXES = 5
    const val MAX_LOW_SPEED_ELEVATED_FIXES = 6
    /** A previous monitoring fix older than this is replaced instead of used for a speed. */
    const val STALE_BASELINE_S = 30.0
    /** Smallest Wake-Up Radius used, whatever the setting says. */
    const val MIN_WAKE_UP_RADIUS_M = 10
    /** A trip cut short (shutdown, service stop) is kept from this distance on, below the minimum. */
    const val MIN_INTERRUPTED_TRIP_M = 50.0
    const val CHECKPOINT_MIN_DISTANCE_M = 50f
    const val CHECKPOINT_INTERVAL_MS = 15_000L
    const val CHECKPOINT_DISTANCE_STEP_M = 100f

    /** Whether a finished trip is long enough to save. [interrupted]: it ended by shutdown or service stop. */
    fun shouldSaveTrip(distanceM: Double, minTripDistanceM: Int, interrupted: Boolean): Boolean =
        distanceM >= minTripDistanceM || (interrupted && distanceM >= MIN_INTERRUPTED_TRIP_M)

    fun speedKmh(distanceM: Float, seconds: Double): Double = distanceM / seconds * 3.6

    /**
     * What the service does when the tracking conditions are checked again (app opened, a setting changed, the
     * schedule started or ended, a Bluetooth device connected or disconnected, the phone restarted).
     *
     * [activeTrigger]: the running trip's trigger, null when no trip runs. [bluetoothEnabled] / [autoTrackingEnabled]:
     * the two triggers in the settings. [deviceConnected]: a selected Bluetooth device (or car mode) is connected.
     * [scheduleAllows]: the schedule is off, or allows tracking now.
     *
     * A running trip only ends when what started it is gone: a manual trip never, a Bluetooth trip when the device
     * disconnects or the trigger is turned off, an automatic trip when automatic tracking is turned off. Checking
     * again must not cut a drive in two, and the end of the schedule lets a running trip finish; it only keeps new
     * trips from starting.
     */
    fun trackingDecision(
        activeTrigger: TripTrigger?,
        bluetoothEnabled: Boolean,
        deviceConnected: Boolean,
        autoTrackingEnabled: Boolean,
        scheduleAllows: Boolean,
    ): TrackingDecision {
        val bluetoothHolds = bluetoothEnabled && deviceConnected
        return when (activeTrigger) {
            TripTrigger.MANUAL -> TrackingDecision.KEEP_TRIP
            TripTrigger.BLUETOOTH -> if (bluetoothHolds) TrackingDecision.KEEP_TRIP else TrackingDecision.STOP_TRIP
            TripTrigger.AUTOMATIC ->
                if (autoTrackingEnabled || bluetoothHolds) TrackingDecision.KEEP_TRIP else TrackingDecision.STOP_TRIP
            null -> when {
                bluetoothHolds && scheduleAllows -> TrackingDecision.START_BLUETOOTH_TRIP
                autoTrackingEnabled && scheduleAllows -> TrackingDecision.MONITOR
                else -> TrackingDecision.STOP_SERVICE
            }
        }
    }
}

/** Answer of [TripDetection.trackingDecision]. */
enum class TrackingDecision {
    /** Leave the running trip alone. */
    KEEP_TRIP,
    /** End and save the running trip, then check again. */
    STOP_TRIP,
    START_BLUETOOTH_TRIP,
    /** No trip: wait for movement (automatic tracking). */
    MONITOR,
    /** Nothing to track: stop the service. */
    STOP_SERVICE,
}

/** Settings the movement check depends on. */
data class MonitoringSettings(
    /** Movement Sensitivity on: wait in low-power mode until the Wake-Up Radius is crossed. */
    val lowPowerMode: Boolean,
    val wakeUpRadiusM: Int,
    val minSpeedKmh: Int,
)

/** What one monitoring fix led to. */
sealed interface MonitoringStep {
    /** First usable fix: kept as the reference for the next one. */
    data object Baseline : MonitoringStep

    /** Low-power mode, still inside the Wake-Up Radius. */
    data class StillNearby(val distanceM: Float) : MonitoringStep

    /** Low-power mode, Wake-Up Radius crossed: switch to high-accuracy GPS. */
    data class WakeUp(val distanceM: Float, val radiusM: Int) : MonitoringStep

    /** Fix too inaccurate for a speed check. [downgrade]: too many in a row, go back to low power. */
    data class Inaccurate(val accuracyM: Float, val count: Int, val countsTowardsDowngrade: Boolean, val downgrade: Boolean) : MonitoringStep

    /** Less than a second after the reference fix: ignored. */
    data object TooSoon : MonitoringStep

    /** The reference fix was too old for a speed; this fix replaces it. */
    data class StaleBaseline(val seconds: Double) : MonitoringStep

    /** Impossible speed (GPS jump); this fix replaces the reference. */
    data class Implausible(val speedKmh: Double) : MonitoringStep

    /** A speed was measured. */
    data class Measured(
        val distanceM: Float,
        val seconds: Double,
        val speedKmh: Double,
        /** Consecutive fast fixes so far (0 when below the minimum speed). */
        val fastFixes: Int,
        val outcome: SpeedOutcome,
        /** Slow fixes in a row during the high-accuracy check. */
        val slowFixes: Int,
    ) : MonitoringStep
}

enum class SpeedOutcome {
    /** Fast, but not yet often enough to start a trip. */
    FAST,
    /** Fast often enough: start an automatic trip ([MovementDetector.takeTripStart] gives the start fix). */
    START_TRIP,
    /** Slow after one or more fast fixes: counting starts over. */
    SLOW_RESET,
    /** Slow, nothing was counting: a routine stationary fix. */
    SLOW,
    /** Slow during the high-accuracy check. */
    SLOW_ELEVATED,
    /** Too many slow fixes during the high-accuracy check: go back to low power. */
    DOWNGRADE,
}

/**
 * Decides, fix by fix while no trip runs, whether the car has started to move.
 *
 * In low-power mode only displacement counts: crossing the Wake-Up Radius (or the motion sensor,
 * via [elevate]) switches to high-accuracy GPS. With high-accuracy fixes the speed between two
 * fixes is measured; [TripDetection.FAST_FIXES_TO_START] fast fixes in a row start a trip, whose
 * start is the fix before the first fast one.
 */
class MovementDetector(private val meter: DistanceMeter) {

    /** High-accuracy GPS check running (after motion or the Wake-Up Radius). */
    var isElevated: Boolean = false
        private set

    private var reference: GpsFix? = null
    private var fastFixes = 0
    private var tripStart: GpsFix? = null
    private var inaccurateFixes = 0
    private var slowFixes = 0

    /** Back to the start state, as when monitoring begins or ends. */
    fun reset() {
        isElevated = false
        reference = null
        fastFixes = 0
        tripStart = null
        inaccurateFixes = 0
        slowFixes = 0
    }

    /** Motion detected: start the high-accuracy speed check from scratch. */
    fun elevate() {
        isElevated = true
        inaccurateFixes = 0
        slowFixes = 0
        fastFixes = 0
        reference = null
    }

    /** The speed check found nothing (timeout, indoors or slow): back to low power. */
    fun lowerToLowPower() {
        reset()
    }

    /** The start of the trip that was just detected; clears it and the fast-fix count. */
    fun takeTripStart(): GpsFix? {
        val start = tripStart
        tripStart = null
        fastFixes = 0
        return start
    }

    fun onFix(fix: GpsFix, settings: MonitoringSettings): MonitoringStep {
        val radius = settings.wakeUpRadiusM.coerceAtLeast(TripDetection.MIN_WAKE_UP_RADIUS_M)

        // 1. Low power: only crossing the Wake-Up Radius matters.
        if (settings.lowPowerMode && !isElevated) {
            val previous = reference ?: run {
                reference = fix
                return MonitoringStep.Baseline
            }
            val distance = meter.between(previous, fix)
            return if (distance >= radius) {
                MonitoringStep.WakeUp(distance, radius)
            } else {
                MonitoringStep.StillNearby(distance)
            }
        }

        // 2. High accuracy: ignore poor fixes; too many in a row means indoors, so give up.
        val accuracy = fix.accuracyM
        if (accuracy != null && accuracy > TripDetection.MAX_ACCURACY_M) {
            val counts = settings.lowPowerMode && isElevated
            if (counts) inaccurateFixes++
            return MonitoringStep.Inaccurate(
                accuracyM = accuracy,
                count = inaccurateFixes,
                countsTowardsDowngrade = counts,
                downgrade = counts && inaccurateFixes >= TripDetection.MAX_INACCURATE_ELEVATED_FIXES,
            )
        }
        inaccurateFixes = 0

        val previous = reference
        val previousAccuracy = previous?.accuracyM
        if (previous == null || (previousAccuracy != null && previousAccuracy > TripDetection.MAX_ACCURACY_M)) {
            reference = fix
            return MonitoringStep.Baseline
        }

        val seconds = (fix.timeMs - previous.timeMs) / 1000.0
        if (seconds <= 1.0) return MonitoringStep.TooSoon
        if (seconds > TripDetection.STALE_BASELINE_S) {
            reference = fix
            return MonitoringStep.StaleBaseline(seconds)
        }

        val distance = meter.between(previous, fix)
        val speed = TripDetection.speedKmh(distance, seconds)
        if (speed > TripDetection.MAX_PLAUSIBLE_SPEED_KMH) {
            reference = fix
            return MonitoringStep.Implausible(speed)
        }

        val elevatedCheck = settings.lowPowerMode && isElevated
        val outcome: SpeedOutcome
        if (speed >= settings.minSpeedKmh) {
            slowFixes = 0
            if (fastFixes == 0) tripStart = previous
            fastFixes++
            outcome = if (fastFixes >= TripDetection.FAST_FIXES_TO_START) SpeedOutcome.START_TRIP else SpeedOutcome.FAST
        } else {
            val wasCounting = fastFixes > 0
            fastFixes = 0
            tripStart = null
            outcome = when {
                elevatedCheck -> {
                    slowFixes++
                    if (slowFixes >= TripDetection.MAX_LOW_SPEED_ELEVATED_FIXES) SpeedOutcome.DOWNGRADE else SpeedOutcome.SLOW_ELEVATED
                }
                wasCounting -> SpeedOutcome.SLOW_RESET
                else -> SpeedOutcome.SLOW
            }
        }
        val step = MonitoringStep.Measured(distance, seconds, speed, fastFixes, outcome, slowFixes)
        if (outcome != SpeedOutcome.DOWNGRADE) reference = fix
        return step
    }
}

/** What one trip fix did to the distance. */
sealed interface TripStep {
    /** No start yet and this fix is too inaccurate to be one. */
    data class WaitingForStart(val accuracyM: Float) : TripStep

    /** This fix became the trip's start. */
    data class StartLocked(val accuracyM: Float?) : TripStep

    /** Accurate fix; [addedM] metres were added (0 for jitter). */
    data class Accepted(val addedM: Float) : TripStep

    /** Too inaccurate to count. */
    data class Skipped(val accuracyM: Float) : TripStep
}

/** A copy of the trip so far, taken for a checkpoint or for saving. */
data class TripSnapshot(
    val start: GpsFix?,
    val last: GpsFix?,
    val distanceM: Double,
    val route: List<GpsFix>,
)

/**
 * Adds up the distance of a running trip and keeps its route.
 *
 * The first fix up to [TripDetection.MAX_START_ACCURACY_M] becomes the start. After that only fixes
 * better than [TripDetection.MAX_ACCURACY_M] count, and moves up to [TripDetection.JITTER_M] are
 * left out of the distance and the route.
 */
class TripDistanceTracker(private val meter: DistanceMeter) {

    var start: GpsFix? = null
        private set
    /** Last accepted fix (the start until another fix is accepted). */
    var last: GpsFix? = null
        private set
    var distanceM: Double = 0.0
        private set

    private val route = mutableListOf<GpsFix>()
    private var lastCheckpointTimeMs = 0L
    private var lastCheckpointDistanceM = 0f

    /** Start a new trip, optionally at the fix where the movement check saw it begin. */
    fun begin(nowMs: Long, knownStart: GpsFix? = null) {
        start = knownStart
        last = knownStart
        distanceM = 0.0
        route.clear()
        knownStart?.let { route.add(it) }
        lastCheckpointTimeMs = nowMs
        lastCheckpointDistanceM = 0f
    }

    fun onFix(fix: GpsFix): TripStep {
        val accuracy = fix.accuracyM
        val currentStart = start
        if (currentStart == null) {
            if (accuracy != null && accuracy > TripDetection.MAX_START_ACCURACY_M) {
                return TripStep.WaitingForStart(accuracy)
            }
            start = fix
            last = fix
            route.add(fix)
            return TripStep.StartLocked(accuracy)
        }

        // A fix without accuracy counts as accurate, as Location.accuracy is then 0.
        val previous = last ?: currentStart
        if ((accuracy ?: 0f) >= TripDetection.MAX_ACCURACY_M) {
            return TripStep.Skipped(accuracy ?: 0f)
        }
        val distance = meter.between(previous, fix)
        val added = if (distance > TripDetection.JITTER_M) distance else 0f
        if (added > 0f) {
            distanceM += added
            route.add(fix)
        }
        last = fix
        return TripStep.Accepted(added)
    }

    /** True when a checkpoint is due; it then counts as written. */
    fun checkpointDue(nowMs: Long): Boolean {
        val distance = distanceM.toFloat()
        val due = distance >= TripDetection.CHECKPOINT_MIN_DISTANCE_M &&
            (nowMs - lastCheckpointTimeMs >= TripDetection.CHECKPOINT_INTERVAL_MS ||
                distance - lastCheckpointDistanceM >= TripDetection.CHECKPOINT_DISTANCE_STEP_M)
        if (due) {
            lastCheckpointTimeMs = nowMs
            lastCheckpointDistanceM = distance
        }
        return due
    }

    fun snapshot(): TripSnapshot = TripSnapshot(start, last, distanceM, route.toList())
}

/** Result of one stillness check during an automatic trip. */
data class StillnessCheck(
    val speedKmh: Double,
    val seconds: Double,
    val distanceM: Float,
    val isMoving: Boolean,
    /** Just dropped below the minimum speed (the countdown now matters). */
    val justSlowed: Boolean,
    /** Moving again after being slow. */
    val movingAgain: Boolean,
)

enum class StillnessTimeout {
    /** No fixes for the whole countdown while last seen fast: GPS may be lost, ask the driver. */
    ASK_DRIVER,
    /** The car stood still: end the trip. */
    END_TRIP,
    /** Still no fixes after the driver was asked and didn't answer: end the trip where the signal was lost. */
    END_TRIP_SIGNAL_LOST,
}

/**
 * Tells whether an automatic trip is still moving. The service restarts its stillness countdown on
 * every fix where [StillnessCheck.isMoving] is true, so the countdown also runs out when the fixes
 * stop (GPS lost in a garage or tunnel); then [onTimeout] decides.
 */
class StillnessDetector(private val meter: DistanceMeter) {

    /** Speed at the last check, used when the countdown runs out. */
    var lastSpeedKmh: Double = 0.0
        private set
    private var wasMoving = true
    /** The driver was asked "Still driving?" and no fix came since. */
    var askedDriver: Boolean = false
        private set

    fun reset() {
        lastSpeedKmh = 0.0
        wasMoving = true
        askedDriver = false
    }

    /** The driver answered "Still driving: yes": ask again if the signal stays lost. */
    fun driverAnswered() {
        askedDriver = false
    }

    /**
     * [previous]: the fix before this one (or the start). [previousWallMs] and [nowMs] are the device
     * times the two fixes arrived, used when the fixes' own times can't give a time difference.
     */
    fun check(previous: GpsFix, current: GpsFix, previousWallMs: Long, nowMs: Long, minSpeedKmh: Int): StillnessCheck {
        val seconds = when {
            current.timeMs > previous.timeMs -> (current.timeMs - previous.timeMs) / 1000.0
            previousWallMs in 1..<nowMs -> (nowMs - previousWallMs) / 1000.0
            else -> 5.0
        }
        val distance = meter.between(current, previous)
        // Displacement within GPS jitter means standing still.
        val speed = if (distance > TripDetection.JITTER_M && seconds > 0) TripDetection.speedKmh(distance, seconds) else 0.0
        lastSpeedKmh = speed
        askedDriver = false
        val isMoving = speed > minSpeedKmh
        val result = StillnessCheck(
            speedKmh = speed,
            seconds = seconds,
            distanceM = distance,
            isMoving = isMoving,
            justSlowed = !isMoving && wasMoving,
            movingAgain = isMoving && !wasMoving,
        )
        wasMoving = isMoving
        return result
    }

    fun onTimeout(msSinceLastFix: Long, stillnessMs: Long, minSpeedKmh: Int): StillnessTimeout = when {
        msSinceLastFix < stillnessMs || lastSpeedKmh <= minSpeedKmh -> StillnessTimeout.END_TRIP
        askedDriver -> StillnessTimeout.END_TRIP_SIGNAL_LOST
        else -> {
            askedDriver = true
            StillnessTimeout.ASK_DRIVER
        }
    }
}
