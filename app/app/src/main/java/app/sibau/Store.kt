package app.sibau

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Note(
    val id: Long,
    val title: String,
    val text: String,
    val created: Long,
    val durationMs: Long,
    val aiTitle: Boolean,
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
    /** The language spoken to Sibau, a code from Models.languages. */
    var language: String get() = prefs.getString("language", "en") ?: "en"; set(v) { prefs.edit().putString("language", v).apply(); settingsVersion.value++ }
    /** 0 small, 1 medium, 2 large */
    var buttonSize: Int get() = prefs.getInt("buttonSize", 1); set(v) { prefs.edit().putInt("buttonSize", v).apply(); settingsVersion.value++ }
    /** idle opacity percent */
    var idleOpacity: Int get() = prefs.getInt("idleOpacity", 70); set(v) { prefs.edit().putInt("idleOpacity", v).apply(); settingsVersion.value++ }
    var buttonX: Int get() = prefs.getInt("bx", -1); set(v) = prefs.edit().putInt("bx", v).apply()
    var buttonY: Int get() = prefs.getInt("by", -1); set(v) = prefs.edit().putInt("by", v).apply()
    fun getLong(k: String) = prefs.getLong(k, -1L)
    fun putLong(k: String, v: Long) = prefs.edit().putLong(k, v).apply()

    // ---- notes ----
    private fun loadNotes(): List<Note> = try {
        if (!notesFile.exists()) emptyList() else {
            val a = JSONArray(notesFile.readText())
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Note(o.getLong("id"), o.getString("title"), o.getString("text"), o.getLong("created"),
                    o.optLong("durationMs"), o.optBoolean("aiTitle", true))
            }.sortedByDescending { it.created }
        }
    } catch (e: Exception) { emptyList() }

    @Synchronized private fun saveNotes(list: List<Note>) {
        val a = JSONArray()
        list.forEach { n ->
            a.put(JSONObject().put("id", n.id).put("title", n.title).put("text", n.text).put("created", n.created)
                .put("durationMs", n.durationMs).put("aiTitle", n.aiTitle))
        }
        val tmp = File(notesFile.parentFile, "notes.json.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(notesFile)
        _notes.value = list.sortedByDescending { it.created }
    }

    fun addNote(n: Note) = saveNotes(listOf(n) + _notes.value)
    fun updateNote(n: Note) = saveNotes(_notes.value.map { if (it.id == n.id) n else it })
    fun deleteNote(id: Long) = saveNotes(_notes.value.filter { it.id != id })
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
}
