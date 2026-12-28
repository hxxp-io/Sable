package com.hxxp.sable.devtools

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hxxp.sable.R
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.data.repository.TrackerRepository
import com.hxxp.sable.ui.SableApp
import com.hxxp.sable.ui.theme.SableTheme
import com.hxxp.sable.ui.theme.SableThemeCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * A DEVELOPER TOOL, not a test: photographs the real screens for the README and the wiki.
 *
 * The running app blocks screenshots on purpose (FLAG_SECURE in MainActivity). This draws the same
 * [SableApp] in the test's own window, so nothing in the app has to be loosened to picture it.
 *
 * Only ever run it on an emulator filled by [DemoDataSeeder]: the pictures are published. It is skipped
 * unless you pass the flag. The steps are in docs/wiki/README.md.
 */
@RunWith(AndroidJUnit4::class)
class DocsScreenshots {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as SableApplication
    private val out = File(app.getExternalFilesDir(null), "docs-screenshots")

    private var run by mutableIntStateOf(0)
    private var dark by mutableStateOf(DarkModePref.LIGHT)
    private var themeId by mutableStateOf(SableThemeCatalog.DEFAULT_ID)

    @Test
    fun photographScreens() {
        assumeTrue(
            "Skipped: pass -e docsScreenshots true to take pictures (demo data only).",
            InstrumentationRegistry.getArguments().getString("docsScreenshots") == "true",
        )
        // Testers' phones run this same package, and this writes to the diary.
        assumeTrue("Skipped: emulators only.", Build.HARDWARE in setOf("ranchu", "goldfish"))
        out.mkdirs()
        runBlocking { logSomethingToday() }

        rule.setContent {
            SableTheme(themeId = themeId, darkMode = dark) { key(run) { SableApp() } }
        }

        rule.waitUntil(10_000) {
            rule.onAllNodesWithText(string(R.string.home_wheel_estimate_note), substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        shoot("cycle")

        tab(R.string.nav_today)
        shoot("today")
        scrollTo(R.string.tracker_today_title, fromTop = 60f)
        shoot("today-trackers")
        rule.onNode(hasContentDescription(string(R.string.tracker_add_a11y, string(R.string.tracker_cat_symptom))))
            .performScrollTo().performClick()
        shoot("today-symptoms")
        tap(R.string.tracker_options_done)

        tab(R.string.nav_calendar)
        shoot("calendar")
        rule.onAllNodes(hasContentDescription(string(R.string.calendar_day_period_suffix), substring = true))
            .onFirst().performClick()
        shoot("calendar-day")
        tap(R.string.sheet_close)

        tab(R.string.nav_insights)
        shoot("insights")
        scrollTo(R.string.insights_forecast_title, fromTop = 60f)
        shoot("insights-next")
        scrollTo(R.string.symptom_pattern_title, fromTop = 60f)
        shoot("insights-patterns")
        scrollTo(R.string.insights_cycle_chart_title, fromTop = 60f)
        shoot("insights-charts")
        scrollTo(R.string.insights_track_record_title, fromTop = 60f)
        shoot("insights-track-record")
        rule.onNode(hasText(string(R.string.export_button))).performScrollTo()
        shoot("insights-doctor-summary")

        openSettings()
        shoot("settings")
        listOf(
            "birth-control" to R.string.settings_entry_birth_control,
            "appearance" to R.string.settings_entry_appearance,
            "backup" to R.string.settings_entry_backup,
            "storage" to R.string.settings_entry_storage,
            "health-connect" to R.string.settings_entry_health_connect,
        ).forEach { (name, label) ->
            tap(label)
            shoot(name)
            rule.onNode(hasContentDescription(string(R.string.back))).performClick()
        }

        rule.runOnUiThread { dark = DarkModePref.DARK; run++ }
        shoot("cycle-dark")
        rule.runOnUiThread { dark = DarkModePref.LIGHT; themeId = "ocean"; run++ }
        shoot("cycle-ocean")
    }

    private suspend fun logSomethingToday() {
        val tracker = TrackerRepository({ app.database }, app.timeProvider)
        val today = app.timeProvider.todayEpochDay()
        val wanted = listOf(
            TrackerOption.MOOD_CALM, TrackerOption.MOOD_HAPPY, TrackerOption.SYMPTOM_FATIGUE,
            TrackerOption.DISCHARGE_CREAMY, TrackerOption.FITNESS_WALKING,
        )
        val logged = app.database.trackerDao().getForDate(today).map { it.categoryCode to it.optionCode }
        wanted.filterNot { (it.category.code to it.code) in logged }.forEach { tracker.toggle(today, it) }
    }

    private fun string(id: Int, vararg args: Any) = app.getString(id, *args)

    private fun tab(label: Int) = rule.onAllNodesWithText(string(label)).onFirst().performClick().let { }

    private fun tap(label: Int) = rule.onAllNodesWithText(string(label)).onFirst().performClick().let { }

    private fun openSettings() =
        rule.onNode(hasContentDescription(string(R.string.settings_open))).performClick().let { }

    /** Brings a heading near the top of the screen: far down first, then up until it shows. */
    private fun scrollTo(label: Int, fromTop: Float) {
        val heading = rule.onAllNodesWithText(string(label)).onFirst()
        heading.performScrollTo()
        rule.waitForIdle()
        val top = heading.fetchSemanticsNode().boundsInRoot.top
        val list = rule.onAllNodes(hasScrollAction()).onFirst()
        val listTop = list.fetchSemanticsNode().boundsInRoot.top
        var left = top - listTop - fromTop
        while (left > 40f) {
            val step = minOf(left, 900f)
            list.performTouchInput {
                down(Offset(centerX, bottom - 60f))
                moveBy(Offset(0f, -viewConfiguration.touchSlop))
                repeat(20) { moveBy(Offset(0f, -step / 20f), delayMillis = 30) }
                advanceEventTime(400)
                up()
            }
            rule.waitForIdle()
            left -= step
        }
    }

    private fun shoot(name: String) {
        rule.runOnUiThread {
            val window = rule.activity.window
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
                dark != DarkModePref.DARK
        }
        rule.waitForIdle()
        SystemClock.sleep(1_200)
        rule.waitForIdle()
        val picture = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(out, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
