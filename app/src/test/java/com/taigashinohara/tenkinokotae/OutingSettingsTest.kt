package com.taigashinohara.tenkinokotae

import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Spinner
import android.widget.TextView
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class OutingSettingsTest {
    @Test fun returningAfterMidnightUsesTheOriginalDepartureAndPersists() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ScreenshotSupport.seedSunnyCache(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        decor.findViewWithTag<View>("outing-hours")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val dialogDecor = dialog.window!!.decorView
        val pickers = ScreenshotSupport.allViews(dialogDecor).filterIsInstance<Spinner>()
        pickers[0].setSelection(18)
        pickers[1].setSelection(2)
        shadowOf(Looper.getMainLooper()).idle()
        ScreenshotSupport.findByText(dialogDecor, "保存")!!.performClick()

        shadowOf(Looper.getMainLooper()).idle()
        val saved = activity.getSharedPreferences("tenki_prefs", Context.MODE_PRIVATE).outingHours()
        val today = LocalDate.of(2026, 11, 29)
        assertEquals(OutingHours(18, 2), saved)
        assertEquals(today.minusDays(1), saved.activeDate(today, LocalTime.of(1, 59)))
        assertEquals(today, saved.activeDate(today, LocalTime.of(2, 0)))
        assertTrue(
            ScreenshotSupport.allViews(decor).filterIsInstance<TextView>()
                .any { it.text.toString().contains("18時〜翌2時") }
        )
        controller.pause().stop().destroy()
    }

    @Test fun identicalStartAndEndHoursDisablesSaveAndShowsHelperNote() {
        ScreenshotSupport.repinClock()
        val app = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ScreenshotSupport.seedSunnyCache(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        ScreenshotSupport.awaitSettled(activity)

        var saved: OutingHours? = null
        showOutingHoursPicker(activity, OutingHours(7, 22)) { saved = it }
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val dialogDecor = dialog.window!!.decorView
        val pickers = ScreenshotSupport.allViews(dialogDecor).filterIsInstance<Spinner>()
        val saveButton = ScreenshotSupport.findByText(dialogDecor, "保存")!!
        val helperNote = ScreenshotSupport.findByText(dialogDecor, "出発と帰宅は別の時間を選んでください")!!

        assertTrue(saveButton.isEnabled)
        assertEquals(View.GONE, helperNote.visibility)

        // Identical start and end hours cannot be saved.
        pickers[1].setSelection(7)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(saveButton.isEnabled)
        assertEquals(View.VISIBLE, helperNote.visibility)
        saveButton.callOnClick()
        assertNull(saved)
        assertTrue(dialog.isShowing)

        // Overnight range (end < start) stays valid and saves cleanly.
        pickers[1].setSelection(2)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(saveButton.isEnabled)
        assertEquals(View.GONE, helperNote.visibility)
        saveButton.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(OutingHours(7, 2), saved)
        assertFalse(dialog.isShowing)

        controller.pause().stop().destroy()
    }
}
