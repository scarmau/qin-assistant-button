package com.example

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.PowerSettings
import com.example.service.PowerActionController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches Qin Power`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Qin Power", appName)
    }

    @Test
    fun `formatKeyLabel formats assistant keycode and scancode`() {
        val label = PowerActionController.formatKeyLabel(KeyEvent.KEYCODE_ASSIST, 217)
        assertTrue(label.contains("ASSIST"))
        assertTrue(label.contains("217"))
    }

    @Test
    fun `default power settings enable double tap with 320ms window`() {
        val defaults = PowerSettings()
        assertTrue(defaults.doubleTapPowerMenuFallback)
        assertEquals(320L, defaults.doubleTapWindowMs)
    }
}
