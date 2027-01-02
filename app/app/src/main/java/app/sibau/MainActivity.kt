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
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Phones that need extra setup advice. Redmi and Poco are Xiaomi. */
enum class PhoneBrand { XIAOMI, SAMSUNG, OTHER }

fun phoneBrand(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): PhoneBrand {
    val names = listOf(manufacturer.lowercase(), brand.lowercase())
    return when {
        names.any { it == "xiaomi" || it == "redmi" || it == "poco" } -> PhoneBrand.XIAOMI
        "samsung" in names -> PhoneBrand.SAMSUNG
        else -> PhoneBrand.OTHER
    }
}

class MainActivity : ComponentActivity() {
    /** Bumped in onResume so setup checks refresh after returning from Android settings. */
    val resumeTick = mutableLongStateOf(0L)
    var openNote by mutableLongStateOf(-1L)
    var tab by mutableStateOf(0)
    var page by mutableStateOf(SettingsPage.HOME)

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resumeTick.longValue++ }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            Store.exportFolder = uri.toString()
            export()
        }
    }

    fun pickExportFolder() = folderPicker.launch(null)

    /** Saves notes into the chosen folder in the chosen format. */
    fun export() {
        val folder = Store.exportFolder ?: return pickExportFolder()
        val notes = Store.notes.value
        if (notes.isEmpty()) return toast("No notes to export yet")
        val format = Store.exportFormat
        inBackground("Export failed. Choose the folder again.", { Export.toFolder(applicationContext, Uri.parse(folder), notes, format) }) {
            toast(if (it == 0) "Already up to date" else "Exported $it note" + if (it == 1) "" else "s")
        }
    }

    fun shareNotes() {
        val notes = Store.notes.value
        if (notes.isEmpty()) return toast("No notes to share yet")
        val format = Store.exportFormat
        inBackground("Couldn't share the notes", { Export.shareIntent(applicationContext, notes, format) }) { startActivity(it) }
    }

    private val backupMaker = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) inBackground("Backup failed", {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.backup().toByteArray()) }
        }) { toast("Backup saved") }
    }

    private val backupPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) inBackground("That file isn't a Sibau backup", {
            Store.restore(contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
        }) { toast(if (it == 0) "No new notes in that backup" else "Restored $it note" + if (it == 1) "" else "s") }
    }

    fun backUp() = backupMaker.launch("Sibau backup ${java.time.LocalDate.now()}.json")

    // any type: file managers often don't label a .json file as JSON
    fun restoreBackup() = backupPicker.launch(arrayOf("*/*"))

    private fun <T> inBackground(failed: String, work: () -> T, done: (T) -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { runCatching(work) }.onSuccess(done).onFailure { toast(failed) }
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        else {
            openNote = savedInstanceState.getLong("openNote", -1L)
            tab = savedInstanceState.getInt("tab")
            page = SettingsPage.entries[savedInstanceState.getInt("page")]
        }
        setContent {
            SibauApp(this)
            BackHandler(enabled = openNote >= 0) { openNote = -1 }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("openNote", openNote)
        outState.putInt("tab", tab)
        outState.putInt("page", page.ordinal)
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

    /** Xiaomi only: Autostart list. Falls back to App info if that screen is missing. */
    fun openAutostart() {
        val i = Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        if (!go(i, quiet = true)) openAppInfo()
    }

    /** Xiaomi only: "Other permissions" (Show on lock screen). Falls back to App info. */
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
