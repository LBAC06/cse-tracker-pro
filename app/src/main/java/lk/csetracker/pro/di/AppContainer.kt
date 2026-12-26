package lk.csetracker.pro.di

import android.content.Context
import lk.csetracker.pro.data.local.CseDatabase
import lk.csetracker.pro.data.notifications.AlertNotifier
import lk.csetracker.pro.data.preferences.SettingsRepository
import lk.csetracker.pro.data.remote.CseApiClient
import lk.csetracker.pro.data.repository.CseRepository

class AppContainer(context: Context) {
    val database: CseDatabase = CseDatabase.create(context)
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val apiClient: CseApiClient = CseApiClient()
    val notifier: AlertNotifier = AlertNotifier(context)
    val repository: CseRepository = CseRepository(
        db = database,
        api = apiClient,
        settingsRepo = settingsRepository,
        notifier = notifier
    )
}
