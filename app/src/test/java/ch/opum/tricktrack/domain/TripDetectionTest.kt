package ch.opum.tricktrack.domain

import ch.opum.tricktrack.ui.TripTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Fixes in these tests are on a flat plane: lat and lon are metres north and east. */
private val flatMeter = DistanceMeter { a, b -> hypot(a.lat - b.lat, a.lon - b.lon).toFloat() }

/** A fix [x] metres east at [s] seconds. */
private fun fix(x: Double, s: Double, accuracy: Float? = 5f) = GpsFix(lat = 0.0, lon = x, timeMs = (s * 1000).toLong(), accuracyM = accuracy)

/** Metres covered in one second at [kmh]. */
private fun perSecond(kmh: Double) = kmh / 3.6

class MovementDetectorTest {

    private val lowPower = MonitoringSettings(lowPowerMode = true, wakeUpRadiusM = 50, minSpeedKmh = 10)
    private val continuous = lowPower.copy(lowPowerMode = false)

    @Test
    fun lowPower_wakesUpOnlyWhenTheRadiusIsCrossedFromTheFirstFix() {
        val d = MovementDetector(flatMeter)
        assertEquals(MonitoringStep.Baseline, d.onFix(fix(0.0, 0.0), lowPower))
        assertEquals(MonitoringStep.StillNearby(30f), d.onFix(fix(30.0, 15.0), lowPower))
        // Displacement is measured from the first fix, so small steps add up.
        assertEquals(MonitoringStep.StillNearby(45f), d.onFix(fix(45.0, 30.0), lowPower))
        assertEquals(MonitoringStep.WakeUp(55f, 50), d.onFix(fix(55.0, 45.0), lowPower))
    }

    @Test
    fun lowPower_radiusBelowTenMetresIsRaisedToTen() {
        val d = MovementDetector(flatMeter)
        val tiny = lowPower.copy(wakeUpRadiusM = 3)
        d.onFix(fix(0.0, 0.0), tiny)
        assertEquals(MonitoringStep.StillNearby(8f), d.onFix(fix(8.0, 5.0), tiny))
        assertEquals(MonitoringStep.WakeUp(10f, 10), d.onFix(fix(10.0, 10.0), tiny))
    }

    @Test
    fun twoFastFixesInARowStartATripAtTheFixBeforeTheFirstFastOne() {
        val d = MovementDetector(flatMeter)
        assertEquals(MonitoringStep.Baseline, d.onFix(fix(0.0, 0.0), continuous))
        val v = perSecond(30.0)
        val first = d.onFix(fix(5 * v, 5.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.FAST, first.outcome)
        assertEquals(1, first.fastFixes)
        assertEquals(30.0, first.speedKmh, 0.01)
        val second = d.onFix(fix(10 * v, 10.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.START_TRIP, second.outcome)
        assertEquals(fix(0.0, 0.0), d.takeTripStart())
        assertNull("taken once", d.takeTripStart())
    }

    @Test
    fun aSlowFixBetweenFastOnesStartsTheCountAgain() {
        val d = MovementDetector(flatMeter)
        val v = perSecond(30.0)
        d.onFix(fix(0.0, 0.0), continuous)
        d.onFix(fix(5 * v, 5.0), continuous)
        val slow = d.onFix(fix(5 * v + 1, 10.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.SLOW_RESET, slow.outcome)
        assertEquals(0, slow.fastFixes)
        val again = d.onFix(fix(10 * v, 15.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.FAST, again.outcome)
        val start = d.onFix(fix(15 * v, 20.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.START_TRIP, start.outcome)
        // The start is where the new run of fast fixes began, not the first fix.
        assertEquals(fix(5 * v + 1, 10.0), d.takeTripStart())
    }

    @Test
    fun exactlyTheMinimumSpeedCountsAsFast() {
        val d = MovementDetector(flatMeter)
        val at18 = continuous.copy(minSpeedKmh = 18)
        d.onFix(fix(0.0, 0.0), at18)
        // 25 m in 5 s is exactly 18 km/h.
        val step = d.onFix(fix(25.0, 5.0), at18) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.FAST, step.outcome)
    }

    @Test
    fun walkingPaceIsSlow() {
        val d = MovementDetector(flatMeter)
        d.onFix(fix(0.0, 0.0), continuous)
        val step = d.onFix(fix(5 * perSecond(5.0), 5.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.SLOW, step.outcome)
    }

    @Test
    fun inaccurateFixesAreIgnoredAndDoNotBecomeTheReference() {
        val d = MovementDetector(flatMeter)
        d.onFix(fix(0.0, 0.0), continuous)
        val bad = d.onFix(fix(500.0, 5.0, accuracy = 80f), continuous) as MonitoringStep.Inaccurate
        assertFalse("only counted during the high-accuracy check", bad.countsTowardsDowngrade)
        // Speed is still measured from the first fix.
        val step = d.onFix(fix(5 * perSecond(5.0), 10.0), continuous) as MonitoringStep.Measured
        assertEquals(10.0, step.seconds, 0.001)
    }

    @Test
    fun fixWithoutAccuracyIsUsed() {
        val d = MovementDetector(flatMeter)
        assertEquals(MonitoringStep.Baseline, d.onFix(fix(0.0, 0.0, accuracy = null), continuous))
        assertTrue(d.onFix(fix(20.0, 5.0, accuracy = null), continuous) is MonitoringStep.Measured)
    }

    @Test
    fun fixesLessThanASecondApartAreSkipped() {
        val d = MovementDetector(flatMeter)
        d.onFix(fix(0.0, 0.0), continuous)
        assertEquals(MonitoringStep.TooSoon, d.onFix(fix(20.0, 1.0), continuous))
    }

    @Test
    fun anOldReferenceIsReplacedInsteadOfGivingASpeed() {
        val d = MovementDetector(flatMeter)
        d.onFix(fix(0.0, 0.0), continuous)
        assertEquals(MonitoringStep.StaleBaseline(31.0), d.onFix(fix(5000.0, 31.0), continuous))
        val step = d.onFix(fix(5000.0 + 5 * perSecond(30.0), 36.0), continuous) as MonitoringStep.Measured
        assertEquals(30.0, step.speedKmh, 0.01)
    }

    @Test
    fun aGpsJumpIsNotCountedAsSpeed() {
        val d = MovementDetector(flatMeter)
        d.onFix(fix(0.0, 0.0), continuous)
        val jump = d.onFix(fix(1000.0, 5.0), continuous)
        assertTrue(jump is MonitoringStep.Implausible)
        // The jump becomes the reference, so the next normal fix gives a normal speed.
        val step = d.onFix(fix(1000.0 + 5 * perSecond(40.0), 10.0), continuous) as MonitoringStep.Measured
        assertEquals(SpeedOutcome.FAST, step.outcome)
    }

    @Test
    fun elevatedCheck_givesUpAfterSixSlowFixes() {
        val d = MovementDetector(flatMeter)
        d.elevate()
        assertTrue(d.isElevated)
        d.onFix(fix(0.0, 0.0), lowPower)
        var last: MonitoringStep.Measured? = null
        for (i in 1..6) {
            last = d.onFix(fix(i.toDouble(), i * 5.0), lowPower) as MonitoringStep.Measured
            if (i < 6) assertEquals(SpeedOutcome.SLOW_ELEVATED, last.outcome)
        }
        assertEquals(SpeedOutcome.DOWNGRADE, last?.outcome)
        assertEquals(6, last?.slowFixes)
    }

    @Test
    fun elevatedCheck_aFastFixClearsTheSlowCount() {
        val d = MovementDetector(flatMeter)
        d.elevate()
        d.onFix(fix(0.0, 0.0), lowPower)
        var x = 0.0
        var t = 0.0
        repeat(5) { x += 1; t += 5; d.onFix(fix(x, t), lowPower) }
        x += 5 * perSecond(30.0); t += 5
        d.onFix(fix(x, t), lowPower)
        x += 1; t += 5
        val slow = d.onFix(fix(x, t), lowPower) as MonitoringStep.Measured
        assertEquals(1, slow.slowFixes)
        assertEquals(SpeedOutcome.SLOW_ELEVATED, slow.outcome)
    }

    @Test
    fun elevatedCheck_givesUpAfterFiveInaccurateFixesInARow() {
        val d = MovementDetector(flatMeter)
        d.elevate()
        for (i in 1..4) {
            val step = d.onFix(fix(0.0, i.toDouble(), accuracy = 60f), lowPower) as MonitoringStep.Inaccurate
            assertFalse(step.downgrade)
        }
        val fifth = d.onFix(fix(0.0, 5.0, accuracy = 60f), lowPower) as MonitoringStep.Inaccurate
        assertTrue(fifth.downgrade)
    }

    @Test
    fun elevatedCheck_anAccurateFixClearsTheInaccurateCount() {
        val d = MovementDetector(flatMeter)
        d.elevate()
        repeat(4) { d.onFix(fix(0.0, it.toDouble(), accuracy = 60f), lowPower) }
        d.onFix(fix(0.0, 10.0), lowPower)
        val step = d.onFix(fix(0.0, 11.0, accuracy = 60f), lowPower) as MonitoringStep.Inaccurate
        assertEquals(1, step.count)
    }

    @Test
    fun afterLoweringToLowPowerTheRadiusCheckStartsAgain() {
        val d = MovementDetector(flatMeter)
        d.elevate()
        d.onFix(fix(0.0, 0.0), lowPower)
        d.lowerToLowPower()
        assertFalse(d.isElevated)
        assertEquals(MonitoringStep.Baseline, d.onFix(fix(200.0, 60.0), lowPower))
        assertEquals(MonitoringStep.StillNearby(20f), d.onFix(fix(220.0, 75.0), lowPower))
    }
}

class TripDistanceTrackerTest {

    @Test
    fun startWaitsForAFixOfAtMost65Metres() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0)
        assertEquals(TripStep.WaitingForStart(90f), t.onFix(fix(0.0, 0.0, accuracy = 90f)))
        assertNull(t.start)
        assertEquals(TripStep.StartLocked(65f), t.onFix(fix(10.0, 5.0, accuracy = 65f)))
        assertEquals(fix(10.0, 5.0, accuracy = 65f), t.start)
        assertEquals(0.0, t.distanceM, 0.0)
    }

    @Test
    fun aFixWithoutAccuracyCanBeTheStart() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0)
        assertEquals(TripStep.StartLocked(null), t.onFix(fix(0.0, 0.0, accuracy = null)))
    }

    @Test
    fun distanceAddsUpAccurateMovesAndLeavesOutJitter() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0, knownStart = fix(0.0, 0.0))
        assertEquals(TripStep.Accepted(100f), t.onFix(fix(100.0, 10.0)))
        assertEquals(TripStep.Accepted(0f), t.onFix(fix(101.5, 15.0)))
        assertEquals(TripStep.Accepted(50f), t.onFix(fix(151.5, 20.0)))
        assertEquals(150.0, t.distanceM, 0.001)
        // Jitter fixes move "last" but are not part of the route.
        assertEquals(listOf(0.0, 100.0, 151.5), t.snapshot().route.map { it.lon })
        assertEquals(fix(151.5, 20.0), t.last)
    }

    @Test
    fun inaccurateFixesAreSkippedAndTheNextOneMeasuresFromTheLastGoodFix() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0, knownStart = fix(0.0, 0.0))
        assertEquals(TripStep.Skipped(35f), t.onFix(fix(400.0, 5.0, accuracy = 35f)))
        assertEquals(0.0, t.distanceM, 0.0)
        t.onFix(fix(80.0, 10.0, accuracy = 34f))
        assertEquals(80.0, t.distanceM, 0.001)
    }

    @Test
    fun beginClearsThePreviousTrip() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0, knownStart = fix(0.0, 0.0))
        t.onFix(fix(500.0, 30.0))
        t.begin(nowMs = 60_000)
        assertEquals(0.0, t.distanceM, 0.0)
        assertNull(t.start)
        assertNull(t.last)
        assertTrue(t.snapshot().route.isEmpty())
    }

    @Test
    fun checkpointFrom50MetresThenEvery15SecondsOr100Metres() {
        val t = TripDistanceTracker(flatMeter)
        t.begin(nowMs = 0, knownStart = fix(0.0, 0.0))
        t.onFix(fix(40.0, 20.0))
        assertFalse("under 50 m", t.checkpointDue(nowMs = 20_000))
        t.onFix(fix(60.0, 21.0))
        assertTrue(t.checkpointDue(nowMs = 21_000))
        t.onFix(fix(90.0, 22.0))
        assertFalse("5 s and 30 m later", t.checkpointDue(nowMs = 26_000))
        assertTrue("15 s later", t.checkpointDue(nowMs = 36_000))
        t.onFix(fix(195.0, 37.0))
        assertTrue("100 m later", t.checkpointDue(nowMs = 37_000))
    }
}

class StillnessDetectorTest {

    @Test
    fun speedComesFromTheFixTimes() {
        val d = StillnessDetector(flatMeter)
        val check = d.check(fix(0.0, 0.0), fix(5 * perSecond(36.0), 5.0), previousWallMs = 0, nowMs = 0, minSpeedKmh = 10)
        assertEquals(36.0, check.speedKmh, 0.01)
        assertTrue(check.isMoving)
        assertFalse("was already moving", check.movingAgain)
    }

    @Test
    fun withoutUsableFixTimesTheArrivalTimesAreUsed() {
        val d = StillnessDetector(flatMeter)
        val check = d.check(fix(0.0, 5.0), fix(50.0, 5.0), previousWallMs = 1_000, nowMs = 11_000, minSpeedKmh = 10)
        assertEquals(10.0, check.seconds, 0.0)
        assertEquals(18.0, check.speedKmh, 0.01)
    }

    @Test
    fun withNoTimesAtAllFiveSecondsAreAssumed() {
        val d = StillnessDetector(flatMeter)
        val check = d.check(fix(0.0, 5.0), fix(50.0, 5.0), previousWallMs = 0, nowMs = 11_000, minSpeedKmh = 10)
        assertEquals(5.0, check.seconds, 0.0)
    }

    @Test
    fun jitterCountsAsStandingStill() {
        val d = StillnessDetector(flatMeter)
        val check = d.check(fix(0.0, 0.0), fix(2.0, 0.2), previousWallMs = 0, nowMs = 0, minSpeedKmh = 10)
        assertEquals(0.0, check.speedKmh, 0.0)
        assertFalse(check.isMoving)
    }

    @Test
    fun exactlyTheMinimumSpeedIsNotMoving() {
        val d = StillnessDetector(flatMeter)
        val check = d.check(fix(0.0, 0.0), fix(25.0, 5.0), previousWallMs = 0, nowMs = 0, minSpeedKmh = 18)
        assertEquals(18.0, check.speedKmh, 0.0)
        assertFalse(check.isMoving)
    }

    @Test
    fun reportsSlowingDownAndMovingAgainOnce() {
        val d = StillnessDetector(flatMeter)
        val stop1 = d.check(fix(0.0, 0.0), fix(1.0, 5.0), 0, 0, 10)
        assertTrue(stop1.justSlowed)
        val stop2 = d.check(fix(1.0, 5.0), fix(1.5, 10.0), 0, 0, 10)
        assertFalse(stop2.justSlowed)
        val go = d.check(fix(1.5, 10.0), fix(100.0, 15.0), 0, 0, 10)
        assertTrue(go.movingAgain)
    }

    @Test
    fun timeout_endsTheTripWhenTheCarStoodStill() {
        val d = StillnessDetector(flatMeter)
        d.check(fix(0.0, 0.0), fix(1.0, 5.0), 0, 0, 10)
        assertEquals(StillnessTimeout.END_TRIP, d.onTimeout(msSinceLastFix = 400_000, stillnessMs = 300_000, minSpeedKmh = 10))
    }

    @Test
    fun timeout_asksTheDriverWhenFixesStoppedWhileDrivingFast() {
        val d = StillnessDetector(flatMeter)
        d.check(fix(0.0, 0.0), fix(5 * perSecond(80.0), 5.0), 0, 0, 10)
        assertEquals(StillnessTimeout.ASK_DRIVER, d.onTimeout(msSinceLastFix = 300_000, stillnessMs = 300_000, minSpeedKmh = 10))
        // Recent fixes mean GPS works, so the trip ends.
        assertEquals(StillnessTimeout.END_TRIP, d.onTimeout(msSinceLastFix = 10_000, stillnessMs = 300_000, minSpeedKmh = 10))
    }

    @Test
    fun timeout_endsTheTripWhenTheDriverDoesNotAnswerAndTheSignalStaysLost() {
        val d = StillnessDetector(flatMeter)
        d.check(fix(0.0, 0.0), fix(5 * perSecond(80.0), 5.0), 0, 0, 10)
        assertEquals(StillnessTimeout.ASK_DRIVER, d.onTimeout(msSinceLastFix = 300_000, stillnessMs = 300_000, minSpeedKmh = 10))
        assertEquals(StillnessTimeout.END_TRIP_SIGNAL_LOST, d.onTimeout(msSinceLastFix = 900_000, stillnessMs = 300_000, minSpeedKmh = 10))
    }

    @Test
    fun timeout_asksAgainAfterAFixOrAnAnswer() {
        val d = StillnessDetector(flatMeter)
        d.check(fix(0.0, 0.0), fix(5 * perSecond(80.0), 5.0), 0, 0, 10)
        d.onTimeout(msSinceLastFix = 300_000, stillnessMs = 300_000, minSpeedKmh = 10)
        d.driverAnswered()
        assertEquals(StillnessTimeout.ASK_DRIVER, d.onTimeout(msSinceLastFix = 600_000, stillnessMs = 300_000, minSpeedKmh = 10))
        d.check(fix(0.0, 0.0), fix(5 * perSecond(80.0), 5.0), 0, 0, 10)
        assertFalse(d.askedDriver)
    }

    @Test
    fun resetForgetsTheLastSpeed() {
        val d = StillnessDetector(flatMeter)
        d.check(fix(0.0, 0.0), fix(5 * perSecond(80.0), 5.0), 0, 0, 10)
        d.reset()
        assertEquals(StillnessTimeout.END_TRIP, d.onTimeout(msSinceLastFix = 300_000, stillnessMs = 300_000, minSpeedKmh = 10))
    }
}

class TripSaveRuleTest {

    @Test
    fun savesFromTheMinimumDistance() {
        assertFalse(TripDetection.shouldSaveTrip(499.0, minTripDistanceM = 500, interrupted = false))
        assertTrue(TripDetection.shouldSaveTrip(500.0, minTripDistanceM = 500, interrupted = false))
    }

    @Test
    fun interruptedTripsAreKeptFrom50Metres() {
        assertTrue(TripDetection.shouldSaveTrip(50.0, minTripDistanceM = 500, interrupted = true))
        assertFalse(TripDetection.shouldSaveTrip(49.0, minTripDistanceM = 500, interrupted = true))
    }
}

class TrackingDecisionTest {

    private fun decide(
        trigger: TripTrigger?,
        bluetooth: Boolean = false,
        connected: Boolean = false,
        auto: Boolean = true,
        schedule: Boolean = true,
    ) = TripDetection.trackingDecision(trigger, bluetooth, connected, auto, schedule)

    @Test
    fun checkingAgainKeepsARunningAutomaticTrip() {
        // App opened, a setting changed, a headset connected: the drive goes on.
        assertEquals(TrackingDecision.KEEP_TRIP, decide(TripTrigger.AUTOMATIC))
        assertEquals(TrackingDecision.KEEP_TRIP, decide(TripTrigger.AUTOMATIC, bluetooth = true, connected = true))
    }

    @Test
    fun theEndOfTheScheduleLetsARunningTripFinish() {
        assertEquals(TrackingDecision.KEEP_TRIP, decide(TripTrigger.AUTOMATIC, schedule = false))
        assertEquals(TrackingDecision.KEEP_TRIP, decide(TripTrigger.BLUETOOTH, bluetooth = true, connected = true, schedule = false))
    }

    @Test
    fun automaticTripEndsWhenAutomaticTrackingIsTurnedOff() {
        assertEquals(TrackingDecision.STOP_TRIP, decide(TripTrigger.AUTOMATIC, auto = false))
    }

    @Test
    fun bluetoothTripEndsWhenTheDeviceDisconnectsOrTheTriggerIsOff() {
        assertEquals(TrackingDecision.STOP_TRIP, decide(TripTrigger.BLUETOOTH, bluetooth = true, connected = false))
        assertEquals(TrackingDecision.STOP_TRIP, decide(TripTrigger.BLUETOOTH, bluetooth = false, connected = true))
    }

    @Test
    fun manualTripIsNeverEndedByTheCheck() {
        assertEquals(TrackingDecision.KEEP_TRIP, decide(TripTrigger.MANUAL, auto = false, schedule = false))
    }

    @Test
    fun withoutATripTheCheckStartsBluetoothMonitorsOrStops() {
        assertEquals(TrackingDecision.START_BLUETOOTH_TRIP, decide(null, bluetooth = true, connected = true))
        assertEquals(TrackingDecision.MONITOR, decide(null))
        assertEquals(TrackingDecision.STOP_SERVICE, decide(null, auto = false))
    }

    @Test
    fun outsideTheScheduleNoNewTripStarts() {
        assertEquals(TrackingDecision.STOP_SERVICE, decide(null, bluetooth = true, connected = true, schedule = false))
    }
}
