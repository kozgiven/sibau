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
import kotlin.math.sqrt

sealed class BState {
    object Idle : BState()
    data class Listening(val since: Long) : BState()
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
    private var recorder: Recorder? = null
    private var target: SibauAccessibility.Target? = null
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
        try { r.start(levels) } catch (e: Exception) { fail("Microphone is busy or blocked."); return }
        recorder = r
        startedAt = System.currentTimeMillis()
        state.value = BState.Listening(startedAt)
        // a forgotten recording stops by itself, so nothing is silently thrown away past the limit
        limitJob = scope.launch { delay(Recorder.MAX_MINUTES * 60_000L); stop() }
        scope.launch(engine) { try { ensureAsr() } catch (_: Throwable) {} }   // warm up while you talk
    }

    private fun stop() {
        val r = recorder ?: return
        recorder = null
        limitJob?.cancel()
        val samples = r.stop()
        val duration = System.currentTimeMillis() - startedAt
        state.value = BState.Working("Writing it out…")
        scope.launch {
            try {
                if (samples.size < 8000) { fail("Too short. Tap, talk, then tap again."); return@launch }
                var peak = 0f; for (s in samples) { val a = if (s < 0) -s else s; if (a > peak) peak = a }
                if (peak < 0.002f) { fail("Heard only silence. Open Sibau once, then try again."); MicService.running = false; return@launch }
                val raw = withContext(engine) { ensureAsr().transcribe(samples, Models.language().code) }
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
                // Sibau's own boxes (like the name pop-up) are always typed into, even with typing into other apps off.
                val box = a11y?.let { it.captureTarget() ?: target?.takeIf { t -> it.stillValid(t) } }
                val t = box?.takeIf { Store.typeIntoBox || it.node.packageName?.toString() == app.packageName }
                var copied = false
                if (t != null && a11y != null) {
                    val u = a11y.insert(t, text)
                    if (u != null) {
                        undo = u
                        state.value = BState.Typed(t.label)
                        resetLater(4500)
                        return@launch
                    }
                    copy(text); copied = true
                }
                val note = Note(System.currentTimeMillis(), Tidy.title(text), text, startedAt, duration)
                Store.addNote(note)
                val locked = app.getSystemService(KeyguardManager::class.java).isKeyguardLocked
                state.value = BState.Saved(note.id, if (locked) "Unlock to read it" else note.title, copied)
                resetLater(5000)
                // the note is already safe; the pop-up only renames it
                if (Store.askName) NameNoteActivity.launch(app, note.id)
            } catch (e: Throwable) {
                fail("Something went wrong: " + (e.message ?: e.javaClass.simpleName).take(60))
            }
        }
    }

    fun undoTyping() {
        undo?.invoke(); undo = null
        state.value = BState.Idle
    }

    fun dismiss() { if (state.value !is BState.Listening && state.value !is BState.Working) state.value = BState.Idle }

    /** Only used on the engine thread. */
    private fun ensureAsr(): TinyAsr {
        val l = Models.language()
        asr?.let { if (asrPack == l.pack) return it }
        closeAsr()
        return TinyAsr(Models.speechModel(app, l), Models.voiceDetector(app)).also { asr = it; asrPack = l.pack }
    }

    private fun closeAsr() { asr?.close(); asr = null }

    /** Free the speech model's memory when Sibau hasn't been used for 3 minutes. */
    private fun scheduleRelease() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(180_000)
            withContext(engine) { closeAsr() }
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

    private fun fail(msg: String) { state.value = BState.Error(msg); resetLater(4500) }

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
    fun start(levels: MutableStateFlow<FloatArray>) {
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
