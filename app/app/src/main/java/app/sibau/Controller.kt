package app.sibau

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.sibau.engine.SherpaAsr
import app.sibau.engine.Tidy
import app.sibau.engine.TinyAsr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlin.math.sqrt

sealed class BState {
    object Idle : BState()
    /** [text] is what has been heard so far. */
    data class Listening(val since: Long, val text: String = "") : BState()
    data class Working(val message: String) : BState()
    data class Typed(val label: String) : BState()
    data class Saved(val noteId: Long, val title: String, val copied: Boolean) : BState()
    data class Error(val message: String) : BState()
}

/** The whole tap -> listen -> transcribe -> type-or-save flow. */
object Controller {
    private lateinit var app: Context
    val state = MutableStateFlow<BState>(BState.Idle)
    val levels = MutableStateFlow(FloatArray(18))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val engine = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var asr: TinyAsr? = null
    private var asrPack = ""
    /** The picked bigger model, if any. It has its own thread, so loading it doesn't hold up the live words. */
    private val bigEngine = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var big: SherpaAsr? = null
    private var bigKey = ""
    private var recorder: Recorder? = null
    private var target: SibauAccessibility.Target? = null
    private var live: SibauAccessibility.Live? = null
    private var feed: Channel<FloatArray>? = null
    private var liveJob: Job? = null
    /** What the live recognition has made of this recording so far. */
    private var heard = ""
    private var startedAt = 0L
    private var releaseJob: Job? = null
    private var resetJob: Job? = null
    private var limitJob: Job? = null
    private var undo: (() -> Unit)? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun toggle(fromArm: Boolean = false) {
        when (state.value) {
            is BState.Listening -> stop()
            is BState.Working -> Unit
            else -> start(fromArm)
        }
    }

    private fun start(fromArm: Boolean) {
        resetJob?.cancel()
        Models.settle(app)
        if (!Models.speechReady(app)) { fail("Download this language in Sibau's Settings first."); openApp(); return }
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Sibau needs the microphone. Open Sibau to allow it."); openApp(); return
        }
        if (!MicService.running) {
            if (fromArm) fail("Android blocked the microphone. Open Sibau once, then try again.")
            else ArmActivity.launch(app, record = true)
            return
        }
        releaseJob?.cancel()
        target = SibauAccessibility.instance?.captureTarget()
        val r = Recorder()
        val audio = Channel<FloatArray>(Channel.UNLIMITED)
        try { r.start(levels) { audio.trySend(it) } } catch (e: Exception) { fail("Microphone is busy or blocked."); return }
        recorder = r
        heard = ""
        startedAt = System.currentTimeMillis()
        state.value = BState.Listening(startedAt)
        // a forgotten recording stops by itself, so nothing is silently thrown away past the limit
        limitJob = scope.launch { delay(Recorder.MAX_MINUTES * 60_000L); stop() }
        // type into the box as you talk, unless the naming pop-up is waiting for your words
        live = target?.takeIf {
            NameNoteActivity.spoken == null && (Store.typeIntoBox || it.node.packageName?.toString() == app.packageName)
        }?.let { SibauAccessibility.instance?.startLive(it) }
        feed = audio
        liveJob = scope.launch(engine) { listenLive(audio) }
        // load the bigger model while you talk, so it's ready when you stop
        val l = Models.language()
        if (Models.active(app, l) !== Models.TINY) scope.launch(bigEngine) { try { ensureBig(l) } catch (_: Throwable) {} }
    }

    /** The finished text, by the picked model. TinyASR steps in when that one can't run. */
    private suspend fun write(samples: FloatArray, l: Models.Language): String {
        if (Models.active(app, l) !== Models.TINY) {
            val text = try { withContext(bigEngine) { ensureBig(l)?.transcribe(samples) } }
                catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            if (text != null) return text
        }
        check(Models.onPhone(app, l)) { "not enough memory for this model" }
        return withContext(engine) { ensureAsr(l).transcribe(samples, l.code) }
    }

    /** Runs on the engine thread while you talk. Only a preview: the whole recording is read again at the end. */
    private suspend fun listenLive(audio: Channel<FloatArray>) {
        var stream: TinyAsr.Stream? = null
        try {
            val code = Models.language().code
            stream = ensureAsr().stream(code)
            var last = ""
            for (first in audio) {
                var chunk = first
                while (true) chunk += audio.tryReceive().getOrNull() ?: break   // catch up if behind
                val raw = stream.push(chunk).removeSuffix("...")
                if (raw.isBlank() || raw == last) continue
                last = raw
                val text = Tidy.apply(raw, Store.tidy, Store.words.value, code)
                withContext(Dispatchers.Main) { showLive(text) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {   // no live words; the recording still gets written out when you stop
        } finally { stream?.close() }
    }

    private fun showLive(text: String) {
        val s = state.value as? BState.Listening ?: return
        heard = text
        live?.let { SibauAccessibility.instance?.writeLive(it, text) }
        // not on the lock screen: the bar would show what you said
        if (!app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) state.value = s.copy(text = text)
    }

    /** Takes the preview back out of the box when there is nothing to keep. */
    private fun dropLive() { live?.let { SibauAccessibility.instance?.restore(it) }; live = null }

    private fun stop() {
        val r = recorder ?: return
        recorder = null
        limitJob?.cancel()
        val samples = r.stop()
        val duration = System.currentTimeMillis() - startedAt
        feed?.cancel(); feed = null   // the whole recording is read again, so live work still waiting is dropped
        if (heard.isNotBlank() && NameNoteActivity.spoken == null && live?.shown == null && boxToTypeInto() == null) {
            live = null
            saveNow(samples, heard, duration)
            return
        }
        state.value = BState.Working("Writing it out…")
        scope.launch {
            try {
                liveJob?.join()
                if (samples.size < 8000) { fail("Too short. Tap, talk, then tap again."); return@launch }
                var peak = 0f; for (s in samples) { val a = if (s < 0) -s else s; if (a > peak) peak = a }
                if (peak < 0.002f) { fail("Heard only silence. Open Sibau once, then try again."); MicService.running = false; return@launch }
                val raw = write(samples, Models.language())
                scheduleRelease()
                if (raw.isBlank()) { fail("Didn't catch that. Try again a bit closer."); return@launch }
                val text = Tidy.apply(raw, Store.tidy, Store.words.value, Models.language().code)

                // the naming box is open: what you just said is the name, saved with no further taps
                NameNoteActivity.spoken?.invoke(text)?.let {
                    state.value = BState.Saved(it.id, it.title, false)
                    resetLater(3000)
                    return@launch
                }

                val a11y = SibauAccessibility.instance
                var copied = false

                // words already typed live: swap the preview for the finished text, in the same box
                val typing = live?.takeIf { it.shown != null }
                live = null
                if (typing != null && a11y != null && a11y.writeLive(typing, text)) {
                    undo = { a11y.restore(typing) }
                    state.value = BState.Typed(typing.target.label)
                    resetLater(4500)
                    return@launch
                }

                // Sibau's own boxes (like the name pop-up) are always typed into, even with typing into other apps off.
                val t = boxToTypeInto()
                // the box changed under us while typing live: leave it alone and keep the text as a note
                if (typing != null) { copy(text); copied = true }
                if (typing == null && t != null && a11y != null) {
                    val u = a11y.insert(t, text)
                    if (u != null) {
                        undo = u
                        state.value = BState.Typed(t.label)
                        resetLater(4500)
                        return@launch
                    }
                    copy(text); copied = true
                }
                saveNote(text, duration, copied)
            } catch (e: Throwable) {
                fail("Something went wrong: " + (e.message ?: e.javaClass.simpleName).take(60))
            }
        }
    }

    private fun boxToTypeInto(): SibauAccessibility.Target? =
        SibauAccessibility.instance?.let { it.captureTarget() ?: target?.takeIf { t -> it.stillValid(t) } }
            ?.takeIf { Store.typeIntoBox || it.node.packageName?.toString() == app.packageName }

    private fun saveNote(text: String, duration: Long, copied: Boolean): Note {
        val note = Note(System.currentTimeMillis(), Tidy.title(text), text, startedAt, duration)
        Store.addNote(note)
        val locked = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        state.value = BState.Saved(note.id, if (locked) "Unlock to read it" else note.title, copied)
        resetLater(5000)
        // the note is already safe; the pop-up only renames it
        if (Store.askName) NameNoteActivity.launch(app, note.id)
        return note
    }

    /** Saves the live words at once, so the naming pop-up doesn't wait, then swaps in the careful version. */
    private fun saveNow(samples: FloatArray, preview: String, duration: Long) {
        val lang = Models.language()
        val note = try { saveNote(preview, duration, false) } catch (e: Exception) { fail("Couldn't save the note."); return }
        scope.launch {
            try {
                // naming comes first: a name you say needs the engine, which does one thing at a time
                delay(1500)
                while (NameNoteActivity.spoken != null || recorder != null || state.value is BState.Working) delay(300)
                val raw = write(samples, lang)
                val text = Tidy.apply(raw, Store.tidy, Store.words.value, lang.code)
                val now = Store.note(note.id) ?: return@launch   // deleted meanwhile
                if (text.isBlank() || now.text != note.text) return@launch   // nothing better, or you edited it
                Store.updateNote(now.copy(text = text, title = if (now.title == note.title) Tidy.title(text) else now.title))
            } catch (_: Throwable) {   // the live words stay saved
            } finally { if (recorder == null) scheduleRelease() }
        }
    }

    fun undoTyping() {
        undo?.invoke(); undo = null
        state.value = BState.Idle
    }

    fun dismiss() { if (state.value !is BState.Listening && state.value !is BState.Working) state.value = BState.Idle }

    /** Only used on the engine thread. */
    private fun ensureAsr(l: Models.Language = Models.language()): TinyAsr {
        asr?.let { if (asrPack == l.pack) return it }
        closeAsr()
        return TinyAsr(Models.speechModel(app, l), Models.voiceDetector(app)).also { asr = it; asrPack = l.pack }
    }

    private fun closeAsr() { asr?.close(); asr = null }

    /** Only used on the big model's thread. Null when this phone can't run it right now. */
    private fun ensureBig(l: Models.Language): SherpaAsr? {
        val m = Models.active(app, l)
        if (m === Models.TINY) return null
        val key = m.id + "/" + l.code
        big?.let { if (bigKey == key) return it }
        closeBig()
        if (!Models.memoryFor(app, m)) return null
        Models.loading(m)   // stays counted if loading takes the app down
        return SherpaAsr(Models.folder(app, m), l.code).also { big = it; bigKey = key; Models.loaded(m) }
    }

    private fun closeBig() { big?.close(); big = null }

    /** Deletes a model once nothing is reading it. */
    fun deleteModel(m: Model) { scope.launch { withContext(bigEngine) { if (bigKey.startsWith(m.id + "/")) closeBig(); Models.delete(app, m) } } }

    /** Free the speech models' memory when Sibau hasn't been used for 3 minutes. */
    private fun scheduleRelease() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(180_000)
            withContext(engine) { closeAsr() }
            withContext(bigEngine) { closeBig() }
        }
    }

    private fun resetLater(ms: Long) {
        resetJob?.cancel()
        resetJob = scope.launch {
            delay(ms)
            val s = state.value
            if (s is BState.Typed || s is BState.Saved || s is BState.Error) { state.value = BState.Idle; undo = null }
        }
    }

    private fun fail(msg: String) { dropLive(); state.value = BState.Error(msg); resetLater(4500) }

    private fun copy(text: String) {
        app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Sibau", text))
    }

    fun openApp(noteId: Long = -1) {
        app.startActivity(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("note", noteId))
    }
}

/** 16 kHz mono recorder with a small level history for the waveform. */
class Recorder {
    companion object { const val MAX_MINUTES = 15 }
    private val sr = 16000
    private var rec: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    private var data = ShortArray(sr * 30)
    private var size = 0

    @SuppressLint("MissingPermission")
    fun start(levels: MutableStateFlow<FloatArray>, onAudio: (FloatArray) -> Unit) {
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sr, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, sr))
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); throw IllegalStateException("mic") }
        r.startRecording()
        rec = r; running = true
        thread = Thread {
            val tmp = ShortArray(800)
            val hist = FloatArray(18)
            val maxSamples = sr * 60 * MAX_MINUTES
            while (running) {
                val n = r.read(tmp, 0, tmp.size)
                if (n <= 0) continue
                onAudio(FloatArray(n) { tmp[it] / 32768f })
                if (size + n <= maxSamples) {
                    if (size + n > data.size) data = data.copyOf(maxOf(data.size * 2, size + n))
                    System.arraycopy(tmp, 0, data, size, n); size += n
                }
                var e = 0.0; for (i in 0 until n) e += tmp[i] * tmp[i].toDouble()
                val rms = (sqrt(e / n) / 6000.0).coerceIn(0.0, 1.0).toFloat()
                System.arraycopy(hist, 1, hist, 0, hist.size - 1); hist[hist.size - 1] = rms
                levels.value = hist.copyOf()
            }
        }.apply { name = "sibau-rec"; start() }
    }

    fun stop(): FloatArray {
        running = false
        thread?.join(1500)
        rec?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        rec = null
        return FloatArray(size) { data[it] / 32768f }
    }
}
