package app.sibau

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class Note(
    val id: Long,
    val title: String,
    val text: String,
    val created: Long,
    val durationMs: Long,
)

/** Settings, notes and the Words list. Everything lives in the app's private storage. */
object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var notesFile: File

    private val _notes = MutableStateFlow<List<Note>>(emptyList())
    val notes: StateFlow<List<Note>> = _notes
    private val _words = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val words: StateFlow<List<Pair<String, String>>> = _words
    /** Bumped on every settings change so UI and overlay can react. */
    val settingsVersion = MutableStateFlow(0)

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("sibau", Context.MODE_PRIVATE)
        notesFile = File(ctx.filesDir, "notes.json")
        _notes.value = loadNotes()
        _words.value = loadWords()
    }

    // ---- settings ----
    private fun b(key: String, def: Boolean) = prefs.getBoolean(key, def)
    private fun setB(key: String, v: Boolean) { prefs.edit().putBoolean(key, v).apply(); settingsVersion.value++ }

    var showButton: Boolean get() = b("showButton", true); set(v) = setB("showButton", v)
    var haptics: Boolean get() = b("haptics", true); set(v) = setB("haptics", v)
    var typeIntoBox: Boolean get() = b("typeIntoBox", true); set(v) = setB("typeIntoBox", v)
    var tidy: Boolean get() = b("tidy", true); set(v) = setB("tidy", v)
    var setupDone: Boolean get() = b("setupDone", false); set(v) = setB("setupDone", v)
    var askName: Boolean get() = b("askName", true); set(v) = setB("askName", v)
    /** The folder notes were last exported to (a content:// tree URI). */
    var exportFolder: String? get() = prefs.getString("exportFolder", null); set(v) { prefs.edit().putString("exportFolder", v).apply(); settingsVersion.value++ }
    /** The language spoken to Sibau, a code from Models.languages. */
    var language: String get() = prefs.getString("language", "en") ?: "en"; set(v) { prefs.edit().putString("language", v).apply(); settingsVersion.value++ }
    /** The picked speech model, an id from Models.models. */
    var model: String get() = prefs.getString("model", "tiny") ?: "tiny"; set(v) { prefs.edit().putString("model", v).apply(); settingsVersion.value++ }
    /** 0 Pearl, 1 Clear glass, 2 Dark. */
    var buttonStyle: Int get() = prefs.getInt("buttonStyle", 0); set(v) { prefs.edit().putInt("buttonStyle", v).apply(); settingsVersion.value++ }
    /** 0 small, 1 medium, 2 large */
    var buttonSize: Int get() = prefs.getInt("buttonSize", 1); set(v) { prefs.edit().putInt("buttonSize", v).apply(); settingsVersion.value++ }
    /** idle opacity percent */
    var idleOpacity: Int get() = prefs.getInt("idleOpacity", 90); set(v) { prefs.edit().putInt("idleOpacity", v).apply(); settingsVersion.value++ }
    var buttonX: Int get() = prefs.getInt("bx", -1); set(v) = prefs.edit().putInt("bx", v).apply()
    var buttonY: Int get() = prefs.getInt("by", -1); set(v) = prefs.edit().putInt("by", v).apply()
    fun getLong(k: String) = prefs.getLong(k, -1L)
    fun putLong(k: String, v: Long) = prefs.edit().putLong(k, v).apply()
    /** On disk before this returns, so it survives a crash right after. */
    fun putNow(k: String, v: Long) { prefs.edit().putLong(k, v).commit() }
    /** Something the settings pages show has changed, such as a finished download. */
    fun touch() { settingsVersion.update { it + 1 } }

    // ---- notes ----
    private fun parseNotes(a: JSONArray) = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Note(o.getLong("id"), o.getString("title"), o.getString("text"), o.getLong("created"), o.optLong("durationMs"))
    }

    private fun notesJson(list: List<Note>) = JSONArray().also { a ->
        list.forEach { n ->
            a.put(JSONObject().put("id", n.id).put("title", n.title).put("text", n.text).put("created", n.created)
                .put("durationMs", n.durationMs))
        }
    }

    private fun loadNotes(): List<Note> = try {
        if (!notesFile.exists()) emptyList() else parseNotes(JSONArray(notesFile.readText())).sortedByDescending { it.created }
    } catch (e: Exception) {
        // keep the unreadable file: the next new note would otherwise overwrite it
        notesFile.renameTo(File(notesFile.parentFile, "notes.damaged-${System.currentTimeMillis()}.json"))
        emptyList()
    }

    @Synchronized private fun saveNotes(list: List<Note>) {
        val tmp = File(notesFile.parentFile, "notes.json.tmp")
        FileOutputStream(tmp).use { it.write(notesJson(list).toString().toByteArray()); it.fd.sync() }
        check(tmp.renameTo(notesFile)) { "couldn't save the notes" }
        _notes.value = list.sortedByDescending { it.created }
    }

    @Synchronized fun addNote(n: Note) = saveNotes(listOf(n) + _notes.value)
    @Synchronized fun updateNote(n: Note) = saveNotes(_notes.value.map { if (it.id == n.id) n else it })
    @Synchronized fun deleteNote(id: Long) = saveNotes(_notes.value.filter { it.id != id })
    fun note(id: Long) = _notes.value.firstOrNull { it.id == id }

    // ---- words ----
    private fun loadWords(): List<Pair<String, String>> = try {
        val a = JSONArray(prefs.getString("words", "[]"))
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
    } catch (e: Exception) { emptyList() }

    fun setWords(list: List<Pair<String, String>>) {
        val a = JSONArray(); list.forEach { a.put(JSONArray().put(it.first).put(it.second)) }
        prefs.edit().putString("words", a.toString()).apply()
        _words.value = list
    }

    // ---- backup ----
    fun backup(): String = JSONObject().put("app", "sibau").put("notes", notesJson(_notes.value))
        .put("words", JSONArray().also { a -> _words.value.forEach { a.put(JSONArray().put(it.first).put(it.second)) } })
        .toString()

    /** Adds what's in a backup without replacing anything already here. Returns how many notes were added. */
    @Synchronized fun restore(json: String): Int {
        val o = JSONObject(json)
        require(o.optString("app") == "sibau") { "not a Sibau backup" }
        val have = _notes.value.mapTo(HashSet()) { it.id }
        val new = parseNotes(o.getJSONArray("notes")).filter { it.id !in have }
        val w = o.optJSONArray("words") ?: JSONArray()
        val known = _words.value.mapTo(HashSet()) { it.first }
        val words = (0 until w.length()).map { w.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
            .filter { it.first !in known }
        if (new.isNotEmpty()) saveNotes(_notes.value + new)
        if (words.isNotEmpty()) setWords(_words.value + words)
        return new.size
    }

    var exportFormat: Int get() = prefs.getInt("exportFormat", 0); set(v) { prefs.edit().putInt("exportFormat", v).apply(); settingsVersion.value++ }
}
