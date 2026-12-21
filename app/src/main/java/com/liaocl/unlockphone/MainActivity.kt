package com.liaocl.unlockphone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.liaocl.unlockphone.core.SettingsStore
import com.liaocl.unlockphone.ui.UnlockPhoneScreen
import com.liaocl.unlockphone.ui.UnlockPhoneTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.init(this)
        enableEdgeToEdge()
        setContent {
            UnlockPhoneTheme {
                UnlockPhoneScreen()
            }
        }
    }
}
