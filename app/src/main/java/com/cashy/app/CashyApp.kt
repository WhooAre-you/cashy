package com.cashy.app

import android.app.Application
import com.cashy.app.data.SettingsRepository
import com.cashy.app.data.db.CashyDatabase

class CashyApp : Application() {
    val database: CashyDatabase by lazy { CashyDatabase.getInstance(this) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
}
