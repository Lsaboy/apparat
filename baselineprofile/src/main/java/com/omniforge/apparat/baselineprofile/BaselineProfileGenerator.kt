package com.omniforge.apparat.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Records the startup path, a scroll down and back up Home, and opening one tool. Run with
 * `./gradlew :app:generateBaselineProfile` on a device or emulator with API 33 or newer. It installs
 * a release-signed build, so uninstall any debug or preview build of Apparat first or the install fails.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun homeStartupAndScroll() = rule.collect(packageName = "com.omniforge.apparat") {
        pressHome()
        startActivityAndWait()

        // A fresh install asks for the appearance first.
        val confirm = By.text(Pattern.compile("(?i)confirm selection"))
        if (device.wait(Until.hasObject(confirm), 5_000)) {
            device.findObject(confirm).click()
            device.waitForIdle()
        }

        // The tool list is the tallest scrollable; the category tabs and shortcuts scroll sideways.
        device.wait(Until.hasObject(By.scrollable(true)), 10_000)
        val list = device.findObjects(By.scrollable(true)).maxByOrNull { it.visibleBounds.height() }
        if (list != null) {
            list.setGestureMargin(device.displayWidth / 5)
            list.fling(Direction.DOWN)
            device.waitForIdle()
            list.fling(Direction.UP)
            device.waitForIdle()
        }

        device.findObject(By.text("Compress PDF"))?.let { tool ->
            tool.click()
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
        }
    }
}
