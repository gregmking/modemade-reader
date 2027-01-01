package com.gregmking.modemade.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.createBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.hypot

/** The real app, from its icon to its settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun text(id: Int) = context.getString(id)
    private fun draw(name: String) { rule.waitForIdle(); rule.onRoot().captureToImage().asAndroidBitmap().keep(name) }
    private fun tab(id: Int) = rule.onNode((hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction())

    /** The first page stands before all of it. */
    @Before fun skip() {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text(R.string.skip)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(text(R.string.skip)).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text(R.string.skip)).fetchSemanticsNodes().isEmpty() }
    }

    private fun openSettings() {
        // One skin has them behind the sign for more.
        if (skinName == "oneui") rule.onNodeWithContentDescription(text(R.string.more_options)).performClick().also { rule.onNodeWithText(text(R.string.settings)).performClick() }
        else rule.onNodeWithContentDescription(text(R.string.settings)).performClick()
        rule.waitForIdle()
    }

    @Test fun `each tab opens its page`() {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text(R.string.sites_empty)).fetchSemanticsNodes().isNotEmpty() }
        tab(R.string.tab_saved).performClick()
        rule.onNodeWithText(text(R.string.saved_empty)).assertIsDisplayed()
        draw("saved-empty")
        tab(R.string.tab_sites).performClick()
        rule.onNodeWithText(text(R.string.sites_empty)).assertIsDisplayed()
        draw("sites-empty")
    }

    @Test fun `back leads to New, and then out of the app`() {
        tab(R.string.tab_sites).performClick()
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        tab(R.string.tab_new).assertIsSelected()
        assertFalse(rule.activity.isFinishing)
        rule.runOnUiThread { assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks()) }
    }

    /** How light the page is, from 0 to 1, beside the bar at the top. */
    private fun light() = rule.onRoot().captureToImage().asAndroidBitmap().let { Color.luminance(it.getPixel(it.width / 2, it.height - 40)) }

    @Test fun `the chosen theme is used at once and stays`() {
        openSettings()
        assertTrue(light() > 0.7f)
        draw("settings")
        rule.onNodeWithText(text(R.string.theme_dark)).performClick()
        // It is stored first, and shown from there.
        rule.waitUntil(5_000) { light() < 0.1f }
        draw("settings-dark")
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        assertTrue(light() < 0.1f)
        rule.onAllNodesWithText(text(R.string.skip)).assertCountEquals(0)
        rule.onNodeWithText(text(R.string.theme)).assertIsDisplayed()
    }

    @Test fun `every license can be read`() {
        for ((name, read) in notices) assertTrue(name, read(context).length > 500)
        openSettings()
        rule.onNodeWithText(text(R.string.licenses)).performScrollTo().performClick()
        rule.onNodeWithText(notices.last().first).performScrollTo().performClick()
        rule.waitUntil { rule.onAllNodesWithText("Apache License", substring = true).fetchSemanticsNodes().isNotEmpty() }
        draw("license")
    }

    @Test fun `the build has the skin it says it has`() =
        assertEquals("${skinName}Skin".lowercase(), SelectedSkin::class.java.simpleName.lowercase())

    @Test fun `the icon stays inside what every launcher shows`() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        for ((name, layer) in listOf("foreground" to icon.foreground, "monochrome" to checkNotNull(icon.monochrome))) {
            val size = 432
            val drawn = createBitmap(size, size)
            layer.setBounds(0, 0, size, size)
            layer.draw(Canvas(drawn))
            var marks = 0
            for (y in 0 until size) for (x in 0 until size) if (Color.alpha(drawn.getPixel(x, y)) > 128) {
                marks++
                // Launchers may cut the icon down to a circle 66 of its 108 dp across.
                assertFalse("$name at $x, $y", hypot(x + .5 - size / 2, y + .5 - size / 2) * 108 / size > 33)
            }
            assertTrue("$name is empty", marks > 1000)
        }
        createBitmap(432, 432).also { whole -> icon.setBounds(0, 0, 432, 432); icon.draw(Canvas(whole)); whole.keep("icon") }
    }
}
