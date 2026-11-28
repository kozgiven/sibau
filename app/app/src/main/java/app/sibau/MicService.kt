package app.sibau

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder

/**
 * Foreground service that keeps microphone access available while you're in other apps.
 * Android only lets an app use the mic in the background if a service like this was started
 * while the app was open, which is why Android shows the quiet "Sibau is ready" notification.
 */
class MicService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Sibau is ready")
            .setContentText("Tap the floating button to talk")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(1, n)
            running = true
        } catch (e: Exception) {
            running = false
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() { running = false; super.onDestroy() }

    companion object {
        const val CHANNEL = "sibau_ready"
        @Volatile var running = false

        /** Only call while an activity of ours is in the foreground. */
        fun start(ctx: Context) {
            try { ctx.startForegroundService(Intent(ctx, MicService::class.java)) } catch (_: Exception) {}
        }
    }
}

/**
 * Invisible activity used when the mic service isn't running (after a reboot or if Android closed it).
 * Opening an activity puts Sibau in the foreground for a moment, which lets the mic service start.
 * Works on the lock screen too.
 */
class ArmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        MicService.start(this)
        val thenRecord = intent.getBooleanExtra("record", false)
        val started = System.currentTimeMillis()
        val check = object : Runnable {
            override fun run() {
                if (!MicService.running && System.currentTimeMillis() - started < 2500) { window.decorView.postDelayed(this, 150); return }
                if (thenRecord) Controller.toggle(fromArm = true)
                finish()
                overridePendingTransition(0, 0)
            }
        }
        window.decorView.postDelayed(check, 200)
    }

    companion object {
        fun launch(ctx: Context, record: Boolean) {
            ctx.startActivity(Intent(ctx, ArmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("record", record))
        }
    }
}
