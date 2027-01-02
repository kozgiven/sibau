package app.sibau

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Controller.init(this)
        Models.deleteOldModels(this)
        Models.settle(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(MicService.CHANNEL, "Sibau button", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps the Sibau button ready to listen"
                setShowBadge(false)
            }
        )
    }
}
