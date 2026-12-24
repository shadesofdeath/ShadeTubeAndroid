package com.app.shadetube.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

/** The app under test: the Baseline Profile plugin passes its id (the variant's application id). */
internal val targetAppId: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId")
        ?: error("targetAppId is missing: run through the Baseline Profile Gradle tasks")

private const val WAIT_MS = 5_000L

/** No permission dialog in the way (notifications are asked for on Android 13+). */
internal fun MacrobenchmarkScope.grantPermissions() {
    device.executeShellCommand("pm grant $packageName android.permission.POST_NOTIFICATIONS")
}

/** First run shows the welcome screen: go on without signing in. Nothing happens when it isn't there. */
internal fun MacrobenchmarkScope.passWelcome() {
    device.wait(Until.findObject(By.text("Explore without Spotify")), WAIT_MS)?.click()
    device.waitForIdle()
}

/** Opens a bottom-bar tab by its label; false when it isn't on screen. */
private fun MacrobenchmarkScope.openTab(label: String): Boolean {
    val tab = device.wait(Until.findObject(By.text(label)), WAIT_MS) ?: return false
    tab.click()
    device.waitForIdle()
    return true
}

/** Scrolls the biggest scrollable list down and back up, so list and image code gets compiled. */
private fun MacrobenchmarkScope.scrollMainList() {
    val list = device.findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.height() } ?: return
    list.setGestureMargin(device.displayWidth / 5)
    repeat(2) { list.scroll(Direction.DOWN, 1f) }
    list.scroll(Direction.UP, 2f)
    device.waitForIdle()
}

/** What people do most after opening the app: the tabs, their lists, the More menu. */
internal fun MacrobenchmarkScope.browseTheApp() {
    for (tab in listOf("Home", "Search", "Library")) {
        if (openTab(tab)) scrollMainList()
    }
    if (openTab("More")) device.pressBack()
    openTab("Home")
}
