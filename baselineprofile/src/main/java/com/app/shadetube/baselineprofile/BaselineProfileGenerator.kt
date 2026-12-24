package com.app.shadetube.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the app's Baseline Profile: the classes and methods startup and the main screens use, so ART compiles them
 * ahead of time instead of interpreting them on first use. Run `gradlew :app:generateReleaseBaselineProfile` with a
 * device connected; the result goes to app/src/main/generated/baselineProfiles/ and is committed with the code.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = targetAppId, includeInStartupProfile = true) {
        grantPermissions()
        pressHome()
        startActivityAndWait()
        passWelcome()
        browseTheApp()
    }
}
