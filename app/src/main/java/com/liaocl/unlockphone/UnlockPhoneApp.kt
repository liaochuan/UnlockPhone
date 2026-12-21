package com.liaocl.unlockphone

import android.app.Application
import com.liaocl.unlockphone.core.SettingsStore

class UnlockPhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
    }
}
