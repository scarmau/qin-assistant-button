package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ButtonAction
import com.example.data.PowerSettings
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
    fun `button action resolves by id with fallback`() {
        assertEquals(
            ButtonAction.TOGGLE_FLASHLIGHT,
            ButtonAction.fromId("toggle_flashlight", ButtonAction.NONE),
        )
        assertEquals(
            ButtonAction.POWER_MENU,
            ButtonAction.fromId("unknown_id", ButtonAction.POWER_MENU),
        )
    }

    @Test
    fun `default power settings configure single and double press with 320ms window`() {
        val defaults = PowerSettings()
        assertEquals(ButtonAction.TOGGLE_SCREEN, defaults.singlePressAction)
        assertEquals(ButtonAction.POWER_MENU, defaults.doublePressAction)
        assertTrue(defaults.isDoublePressEnabled)
        assertEquals(320L, defaults.doubleTapWindowMs)
    }
}
