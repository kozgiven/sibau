package app.sibau

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    /** Bumped in onResume so setup checks refresh after returning from Android settings. */
    val resumeTick = mutableLongStateOf(0L)
    var openNote by mutableLongStateOf(-1L)
    var tab by mutableStateOf(0)

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resumeTick.longValue++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            SibauApp(this)
            BackHandler(enabled = openNote >= 0) { openNote = -1 }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        val id = i?.getLongExtra("note", -1L) ?: -1L
        if (id >= 0) { openNote = id; tab = 0 }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.longValue++
        if (Store.setupDone && micGranted()) MicService.start(this)   // (re)arm the mic while we're in the foreground
    }

    fun micGranted() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun askMic() {
        val p = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
        permLauncher.launch(p.toTypedArray())
    }

    fun batteryOk() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    fun openAccessibility() = go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openAppInfo() = go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    fun askBattery() {
        if (!go(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")), quiet = true)) openAppInfo()
    }

    /** Xiaomi: Autostart list. Falls back to App info on other phones. */
    fun openAutostart() {
        val i = Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        if (!go(i, quiet = true)) openAppInfo()
    }

    /** Xiaomi: "Other permissions" (Show on lock screen). Falls back to App info. */
    fun openXiaomiPermissions() {
        val i = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", packageName)
        if (!go(i, quiet = true)) openAppInfo()
    }

    fun finishSetup() {
        Store.setupDone = true
        Store.showButton = true
        MicService.start(this)
    }

    private fun go(i: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }
}
