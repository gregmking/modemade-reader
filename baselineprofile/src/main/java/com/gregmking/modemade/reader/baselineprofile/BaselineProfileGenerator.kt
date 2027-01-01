package com.gregmking.modemade.reader.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

/** Records the code Reader runs when it opens, and while someone follows a site, reads an article and looks around. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val site = TestSite()

    @Before fun start() = site.start()
    @After fun stop() = site.close()

    /** Opening the app: the startup profile, and part of the baseline profile. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) { openApp() }

    /** What is read and looked at: the baseline profile only. */
    @Test
    fun journeys() = rule.collect(packageName = PACKAGE, includeInStartupProfile = false) {
        openApp()
        // What an earlier round followed is still there, without the articles it read.
        if (!device.wait(Until.hasObject(By.text(TestSite.TITLE)), 5_000)) follow()
        flingList()
        expect(tap(By.text(TestSite.TITLE))) { "No article is in the list" }
        expect(device.wait(Until.hasObject(By.textStartsWith(TestSite.WORDS)), 30_000)) { "The article has no text" }
        flingList()
        device.pressBack()
        for (tab in listOf("Saved", "Sites", "New")) {
            expect(press(tab)) { "$tab isn't there" }
            device.waitForIdle()
        }
        flingList()
        // One skin has them behind the sign for more.
        if (!tap(By.desc("Settings"), timeout = 2_000)) expect(tap(By.desc("More options")) && tap(By.text("Settings"))) { "Settings aren't there" }
        device.waitForIdle()
        flingList()
        device.pressBack()
    }

    private fun MacrobenchmarkScope.openApp() {
        pressHome()
        startActivityAndWait()
        expect(device.wait(Until.hasObject(By.text(Pattern.compile("Skip|Sites"))), 10_000)) { "Reader didn't open" }
        if (tap(By.text("Skip"), timeout = 500)) expect(device.wait(Until.hasObject(By.text("Sites")), 5_000)) { "The tabs didn't show" }
    }

    private fun MacrobenchmarkScope.follow() {
        expect(press("Search or add a link")) { "Search isn't there" }
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
        expect(field != null) { "There is no field" }
        field.text = site.address
        expect(tap(By.text("Follow"), timeout = 20_000)) { "The site wasn't found" }
        device.waitForIdle()
        repeat(3) { if (!device.wait(Until.hasObject(By.text("Sites")), 2_000)) device.pressBack() }
        expect(press("New")) { "New isn't there" }
        expect(device.wait(Until.hasObject(By.text(TestSite.TITLE)), 20_000)) { "Nothing is new" }
    }

    /** A button by what it says or shows, depending on the skin. */
    private fun MacrobenchmarkScope.press(name: String) = tap(By.text(name), timeout = 2_000) || tap(By.desc(name), timeout = 2_000)

    private fun MacrobenchmarkScope.expect(ok: Boolean, what: () -> String) {
        if (!ok) {
            val screen = ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString()
            throw AssertionError("${what()}. On screen:\n${screen.take(20_000)}")
        }
    }

    private fun MacrobenchmarkScope.flingList() {
        for (direction in listOf(Direction.DOWN, Direction.UP)) {
            try {
                val list = device.findObject(By.scrollable(true)) ?: return
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(direction)
            } catch (_: StaleObjectException) {
                // The list was redrawn while being found; carry on with the next fling.
            }
            device.waitForIdle()
        }
    }

    /**
     * Taps what [selector] finds within [timeout] ms. The screen keeps redrawing while it settles, which can replace a found element before it's tapped: find it again.
     */
    private fun MacrobenchmarkScope.tap(selector: BySelector, timeout: Long = 5_000): Boolean {
        val end = SystemClock.uptimeMillis() + timeout
        do {
            val found = device.wait(Until.findObject(selector), timeout) ?: return false
            try {
                found.click()
                return true
            } catch (_: StaleObjectException) {
                // Redrawn between finding and tapping: try again.
            }
        } while (SystemClock.uptimeMillis() < end)
        return false
    }

    private companion object {
        const val PACKAGE = "com.gregmking.modemade.reader"
    }
}
