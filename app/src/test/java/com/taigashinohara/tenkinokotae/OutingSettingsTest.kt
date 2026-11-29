package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.provider.Settings
import android.app.AlertDialog
import android.content.Context
import android.widget.Spinner
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config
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
        ScreenshotSupport.findByText(decor, "外出する時間　7時〜22時")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val pickers = ScreenshotSupport.allViews(dialog.window!!.decorView).filterIsInstance<Spinner>()
        pickers[0].setSelection(18)
        pickers[1].setSelection(2)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()

        shadowOf(Looper.getMainLooper()).idle()
        val saved = activity.getSharedPreferences("tenki_prefs", Context.MODE_PRIVATE).outingHours()
        val today = LocalDate.of(2026, 11, 29)
        assertEquals(OutingHours(18, 2), saved)
        assertEquals(today.minusDays(1), saved.activeDate(today, LocalTime.of(1, 59)))
        assertEquals(today, saved.activeDate(today, LocalTime.of(2, 0)))
        assertNotNull(ScreenshotSupport.findByText(decor, "外出する時間　18時〜翌2時"))
        controller.pause().stop().destroy()
    }
}
