package ch.opum.tricktrack.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

/** The package under test: ch.opum.tricktrack.benchmark, set in baselineprofile/build.gradle.kts. */
internal val targetAppId: String =
    InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: error("targetAppId is missing (baselineprofile/build.gradle.kts)")

private const val TIMEOUT_MS = 5_000L

/** Skips the onboarding of a fresh install, if it shows. */
internal fun MacrobenchmarkScope.skipOnboarding() {
    device.wait(Until.findObject(By.text("Skip")), TIMEOUT_MS)?.click()
    device.waitForIdle()
}

/** Opens each main page once: what a user does in the first minute after an update. */
internal fun MacrobenchmarkScope.visitMainPages() {
    for (page in listOf("Trips", "Favourites", "Settings", "Review")) {
        device.wait(Until.findObject(By.text(page)), TIMEOUT_MS)?.click()
        device.waitForIdle()
    }
    // A settings group and the trips list are the screens with the most code behind them.
    device.wait(Until.findObject(By.text("Settings")), TIMEOUT_MS)?.click()
    device.wait(Until.findObject(By.textContains("Tracking")), TIMEOUT_MS)?.click()
    device.waitForIdle()
    device.wait(Until.findObject(By.text("Trips")), TIMEOUT_MS)?.click()
    device.waitForIdle()
}
