package com.example

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.service.PowerActionController
import com.example.ui.QinPowerScreen
import com.example.ui.theme.QinPowerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QinPowerTheme {
                QinPowerScreen()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (PowerActionController.isListeningForKey.value) {
            if (event.keyCode != KeyEvent.KEYCODE_BACK && event.keyCode != KeyEvent.KEYCODE_HOME) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    PowerActionController.completeKeyCapture(
                        context = this,
                        keyCode = event.keyCode,
                        scanCode = event.scanCode,
                    )
                    return true
                }
                if (event.action == KeyEvent.ACTION_UP) {
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
