package app.sibau

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/**
 * Draws the floating button over every app (and the lock screen) and types into the selected text box.
 * It only ever looks at the text box that has the cursor.
 */
class SibauAccessibility : AccessibilityService() {

    /** A box to type into. Without a [node] it can only be typed into the way a keyboard does. */
    class Target(val node: AccessibilityNodeInfo?, val label: String, val pkg: String?)

    private lateinit var wm: WindowManager
    private var button: ButtonView? = null
    private var capsule: CapsuleView? = null
    private val bp = overlayParams()
    private val cp = overlayParams()
    private val scope = MainScope()

    private fun overlayParams() = WindowManager.LayoutParams(
        0, 0, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    override fun onServiceConnected() {
        instance = this
        wm = getSystemService(WindowManager::class.java)
        scope.launch { Store.settingsVersion.collect { refreshButton() } }
        scope.launch { Controller.state.collect { render(it) } }
        scope.launch { Controller.levels.collect { capsule?.let { c -> c.levels = it; c.invalidate() }; button?.let { b -> b.level = it.last(); if (b.state is BState.Listening) b.invalidate() } } }
    }

    /** Rotating or folding changes the screen size: put the button back inside it. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (button != null) { removeViews(); refreshButton() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        removeViews(); instance = null; scope.cancel(); super.onDestroy()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    /** The width the button can use: not under a navigation bar at the side in landscape. */
    private fun screenW(): Int {
        if (Build.VERSION.SDK_INT < 30) return resources.displayMetrics.widthPixels
        val m = wm.currentWindowMetrics
        val side = m.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars())
        return m.bounds.width() - side.left - side.right
    }
    private fun screenH() = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.height() else resources.displayMetrics.heightPixels
    private fun size() = dp(ButtonStyle.dp(Store.buttonSize)).toInt()

    private fun removeViews() {
        button?.let { try { wm.removeView(it) } catch (_: Exception) {} }; button = null
        capsule?.let { try { wm.removeView(it) } catch (_: Exception) {} }; capsule = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun refreshButton() {
        if (!Store.showButton) { removeViews(); return }
        val s = size()
        val pad = ButtonStyle.pad(resources.displayMetrics.density)
        val box = s + 2 * pad
        bp.width = box; bp.height = box
        if (button == null) {
            // it always rests against a side, so only the side is kept: the screen may have turned since
            bp.x = if (Store.buttonX == 0) 0 else screenW() - box
            bp.y = if (Store.buttonY >= 0) Store.buttonY.coerceIn(0, screenH() - box) else (screenH() * 0.38f).toInt()
            // the bar goes on first so the button sits above it and gets its own taps
            val c = CapsuleView(this)
            cp.width = dp(240f).toInt(); cp.height = dp(52f).toInt()
            c.visibility = View.GONE
            c.setOnClickListener {
                when (val st = Controller.state.value) {
                    is BState.Typed -> Controller.undoTyping()
                    is BState.Saved -> { Controller.dismiss(); Controller.openApp(st.noteId) }
                    is BState.Listening -> Controller.toggle()
                    else -> Controller.dismiss()
                }
            }
            wm.addView(c, cp); capsule = c
            val b = ButtonView(this)
            b.setOnTouchListener(Touch())
            b.setOnClickListener { Controller.toggle() }   // for screen readers; fingers go through Touch
            wm.addView(b, bp); button = b
        } else {
            wm.updateViewLayout(button, bp)
        }
        render(Controller.state.value)
    }

    private fun render(s: BState) {
        val b = button ?: return
        b.show(s)
        b.contentDescription = when (s) {
            is BState.Listening -> "Stop and write it out"
            is BState.Working -> s.message
            else -> "Talk to Sibau"
        }
        b.animate().alpha(if (s is BState.Idle) Store.idleOpacity / 100f else 1f).setDuration(220).start()
        val c = capsule ?: return
        if (s is BState.Idle) { c.slideBack(); return }
        c.show(s)
        c.contentDescription = when (s) {
            is BState.Listening -> "Listening"
            is BState.Working -> s.message
            is BState.Typed -> "Typed into ${s.label}. Undo"
            is BState.Saved -> "Saved as a note: ${s.title}. Open"
            is BState.Error -> s.message
            BState.Idle -> null
        }
        placeCapsule()
        c.slideOut()
        c.invalidate()
    }

    private fun placeCapsule() {
        val c = capsule ?: return
        val s = size()
        val pad = ButtonStyle.pad(resources.displayMetrics.density)
        val centreX = bp.x + pad + s / 2
        val centreY = bp.y + pad + s / 2
        val right = centreX > screenW() / 2
        // the bar reaches the middle of the button
        cp.width = dp(236f).toInt() + s / 2 + pad
        cp.height = dp(ButtonStyle.BAR).toInt() + 2 * pad
        cp.x = if (right) centreX + pad - cp.width else centreX - pad
        cp.x = cp.x.coerceIn(0, maxOf(0, screenW() - cp.width))
        cp.y = centreY - cp.height / 2
        c.rightSide = right
        c.hole.set((centreX - s / 2 - cp.x).toFloat(), (centreY - s / 2 - cp.y).toFloat(),
            (centreX + s / 2 - cp.x).toFloat(), (centreY + s / 2 - cp.y).toFloat())
        try { wm.updateViewLayout(c, cp) } catch (_: Exception) {}
        c.invalidate()
    }

    private inner class Touch : View.OnTouchListener {
        private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0
        private var dragging = false; private var longPressed = false
        private val slop = ViewConfiguration.get(this@SibauAccessibility).scaledTouchSlop * 1.5f
        private val longPress = Runnable {
            if (!dragging) {
                longPressed = true
                if (Store.haptics) button?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                Controller.openApp()
            }
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    button?.press(true)
                    downX = e.rawX; downY = e.rawY; startX = bp.x; startY = bp.y
                    dragging = false; longPressed = false
                    v.postDelayed(longPress, 550)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && hypot(dx, dy) > slop) { dragging = true; v.removeCallbacks(longPress) }
                    if (dragging) {
                        bp.x = (startX + dx).toInt(); bp.y = (startY + dy).toInt().coerceIn(0, screenH() - bp.height)
                        wm.updateViewLayout(v, bp); placeCapsule()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    button?.press(false)
                    v.removeCallbacks(longPress)
                    if (dragging) {
                        if (e.rawY > screenH() - dp(90f)) {
                            Store.buttonY = startY
                            Store.showButton = false
                            Toast.makeText(this@SibauAccessibility, "Sibau button hidden. Open Sibau to show it again.", Toast.LENGTH_LONG).show()
                        } else snap(v)
                    } else if (!longPressed && e.actionMasked == MotionEvent.ACTION_UP) {
                        if (Store.haptics) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        Controller.toggle()
                    }
                }
            }
            return true
        }

        private fun snap(v: View) {
            val s = bp.width
            val endX = if (bp.x + s / 2 < screenW() / 2) 0 else screenW() - s
            ValueAnimator.ofInt(bp.x, endX).apply {
                duration = 340; interpolator = android.view.animation.OvershootInterpolator(1.1f)
                addUpdateListener {
                    bp.x = it.animatedValue as Int
                    try { wm.updateViewLayout(v, bp) } catch (_: Exception) {}
                    placeCapsule()
                }
                start()
            }
            Store.buttonX = endX; Store.buttonY = bp.y
        }
    }

    // ---------------- typing into other apps ----------------

    /** The box that has the cursor. Null when there is none, or when it holds a password. */
    fun captureTarget(): Target? {
        val found = try { findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (_: Exception) { null }
        if (found?.isPassword == true) return null
        val node = found?.takeIf { BoxFinder.takesText(it) } ?: try { searchForBox(found) } catch (_: Exception) { null }
        if (node != null) {
            if (node.isPassword) return null
            val hint = (if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString() else null).orEmpty()
            val id = node.viewIdResourceName.orEmpty()
            val pkg = node.packageName?.toString()
            return Target(node, if (hint.contains("search", true) || id.contains("search", true)) "Search box" else appLabel(pkg), pkg)
        }
        return keyboardBox()
    }

    /** Many apps (Sibau too) don't answer "which box has the cursor?", so look through what's on screen. */
    private fun searchForBox(host: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        host?.let { h -> BoxFinder.find(h, false)?.let { return it } }
        val open = windows.orEmpty()
        val keyboard = open.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val apps = open.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isFocused || it.isActive) }.mapNotNull { it.root }
        for (root in apps.ifEmpty { listOfNotNull(rootInActiveWindow) }) BoxFinder.find(root, keyboard)?.let { return it }
        return null
    }

    /** Android 13+: the box the keyboard is connected to, for apps that don't describe their boxes at all. */
    private fun keyboardBox(): Target? {
        if (Build.VERSION.SDK_INT < 33) return null
        return try {
            val im = inputMethod ?: return null
            val info = im.currentInputEditorInfo
            if (!im.currentInputStarted || im.currentInputConnection == null || info == null || !BoxFinder.plainText(info.inputType)) null
            else Target(null, appLabel(info.packageName), info.packageName)
        } catch (_: Exception) { null }
    }

    fun stillValid(t: Target): Boolean = try {
        if (t.node == null) keyboardBox()?.pkg == t.pkg else t.node.refresh() && BoxFinder.takesText(t.node) && t.node.isFocused
    } catch (e: Exception) { false }

    /** Types through the keyboard's own connection (Android 13+). */
    private suspend fun typeAsKeyboard(pkg: String?, text: String): (() -> Unit)? {
        if (Build.VERSION.SDK_INT < 33 || keyboardBox()?.pkg != pkg) return null
        return try {
            val c = inputMethod?.currentInputConnection ?: return null
            // the app answers on its own main thread, which for Sibau's pages is this one: don't block it
            val near = withContext(Dispatchers.Default) { try { c.getSurroundingText(40, 40, 0) } catch (_: Exception) { null } }
            val around = near?.text?.toString().orEmpty()
            val s = (near?.selectionStart ?: 0).coerceIn(0, around.length); val e = (near?.selectionEnd ?: 0).coerceIn(s, around.length)
            val ins = if (near == null) text else fitted(true, around.substring(0, s), around.substring(e), text)
            c.commitText(ins, 1, null);
            {
                // undo: only while our words are still right before the cursor
                if (keyboardBox()?.pkg == pkg) inputMethod?.currentInputConnection?.let { now ->
                    scope.launch(Dispatchers.Default) { try {
                        val t = now.getSurroundingText(ins.length, 0, 0)
                        if (t != null && t.text.toString().take(t.selectionStart).endsWith(ins)) now.deleteSurroundingText(ins.length, 0)
                    } catch (_: Exception) {} }
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    private fun appLabel(pkg: String?): String = try {
        if (pkg == null) "text box" else packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { "text box" }

    /**
     * Inserts at the cursor. Returns an undo action, or null if the box refused the text.
     *
     * Pastes when the box supports it, so only the new words are added and the rest of the box
     * (bold, headings, links, Obsidian/Notion formatting) is left exactly as it was.
     * Replacing the whole text is only a fallback for plain boxes that can't paste.
     */
    suspend fun insert(t: Target, text: String): (() -> Unit)? {
        val node = t.node ?: return typeAsKeyboard(t.pkg, text)
        try { node.refresh() } catch (_: Exception) {}
        val showingHint = Build.VERSION.SDK_INT >= 26 && node.isShowingHintText
        val cur = if (showingHint) "" else node.text?.toString().orEmpty()
        val rawS = node.textSelectionStart; val rawE = node.textSelectionEnd
        val known = rawS in 0..cur.length && rawE in rawS..cur.length
        // the app won't say where the cursor is: the keyboard's connection knows
        if (!known && cur.isNotEmpty()) typeAsKeyboard(t.pkg, text)?.let { return it }
        val s = if (known) rawS else cur.length
        val e = if (known) rawE else s
        val before = cur.substring(0, s); val after = cur.substring(e)
        val ins = fitted(node.isMultiLine, before, after, text)

        val canPaste = node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_PASTE }
        if (canPaste) {
            val cm = getSystemService(ClipboardManager::class.java)
            val old = try { cm.primaryClip } catch (_: Exception) { null }
            cm.setPrimaryClip(ClipData.newPlainText("Sibau", ins))
            if (node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                // put back whatever you had copied before (Android allows this on some phones only)
                if (old != null) Handler(Looper.getMainLooper()).postDelayed({ try { cm.setPrimaryClip(old) } catch (_: Exception) {} }, 600)
                if (!known) return { try { node.refresh(); setText(node, cur) } catch (_: Exception) {} }
                val start = s; val end = s + ins.length
                return {
                    // undo: select exactly the words we added and cut them, leaving everything else alone
                    try {
                        node.refresh()
                        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
                        })
                        node.performAction(AccessibilityNodeInfo.ACTION_CUT)
                    } catch (_: Exception) {}
                }
            }
        }

        // plain boxes that can't paste: rebuild the text (no formatting to lose there)
        val ok = setText(node, before + ins + after)
        if (!ok) return typeAsKeyboard(t.pkg, text)
        setSelection(node, before.length + ins.length)
        return {
            try { node.refresh(); setText(node, cur); setSelection(node, s) } catch (_: Exception) {}
        }
    }

    /** Capital, spaces and full stop to suit where the words land. */
    private fun fitted(multiLine: Boolean, before: String, after: String, text: String): String {
        var ins = text
        val prev = before.trimEnd()
        if (prev.isNotEmpty() && prev.last() !in ".!?\n" && ins.takeWhile { it.isLetter() }.lowercase() in SENTENCE_STARTERS)
            ins = ins[0].lowercaseChar() + ins.substring(1)
        if (!multiLine && (before + after).isBlank() && ins.endsWith(".") && ins.count { it == '.' } == 1) ins = ins.dropLast(1)
        if (before.isNotEmpty() && !before.last().isWhitespace()) ins = " $ins"
        if (after.isNotEmpty() && !after.first().isWhitespace() && after.first() !in ".,!?") ins = "$ins "
        return ins
    }

    // ---------------- typing while you talk ----------------

    /** A box being typed into live: what it held before, and what we last put there. */
    class Live(val target: Target, val original: String, val cursor: Int, val before: String, val after: String) {
        var shown: String? = null
        var earlier = original   // what it held before that; slow boxes still show this for a moment
        var words = ""           // our part of [shown]
        var waits = 0
        var lost = false     // you changed the box yourself, or it stopped taking text
    }

    /**
     * Live typing rewrites the whole box, which would strip formatting from a document. So it is only for
     * empty boxes and one-line boxes; anywhere else the words are added once, when you stop.
     */
    fun startLive(t: Target): Live? = try {
        val node = t.node ?: return null
        node.refresh()
        val hint = Build.VERSION.SDK_INT >= 26 && node.isShowingHintText
        val cur = if (hint) "" else node.text?.toString().orEmpty()
        val s = node.textSelectionStart; val e = node.textSelectionEnd
        val known = s in 0..cur.length && e in s..cur.length
        when {
            cur.isEmpty() -> Live(t, "", 0, "", "")
            !node.isMultiLine && known -> Live(t, cur, s, cur.substring(0, s), cur.substring(e))
            else -> null
        }
    } catch (e: Exception) { null }

    private fun textOf(node: AccessibilityNodeInfo) =
        if (Build.VERSION.SDK_INT >= 26 && node.isShowingHintText) "" else node.text?.toString().orEmpty()

    /** Puts the words so far into the box. False once the box is no longer ours to rewrite. */
    fun writeLive(l: Live, text: String): Boolean {
        if (l.lost || text.isEmpty()) return !l.lost
        try {
            val node = l.target.node
            if (node == null || !node.refresh()) { l.lost = true; return false }
            val last = l.shown
            if (last != null) when (BoxFinder.state(textOf(node), last, l.earlier)) {
                BoxFinder.Box.OURS -> l.waits = 0
                BoxFinder.Box.BEHIND -> { if (++l.waits > 8) l.lost = true; return !l.lost }   // a slow box: the next words try again
                BoxFinder.Box.CHANGED -> { l.lost = true; return false }
            }
            val ins = fitted(node.isMultiLine, l.before, l.after, text)
            val value = l.before + ins + l.after
            if (value == last) return true
            if (!setText(node, value)) { l.lost = true; return false }
            setSelection(node, l.before.length + ins.length)
            l.earlier = last ?: l.original; l.shown = value; l.words = ins
        } catch (e: Exception) { l.lost = true }
        return !l.lost
    }

    /** Swaps the live words for the finished text. Returns an undo action, or null when the box can't be used. */
    suspend fun finishLive(l: Live, text: String): (() -> Unit)? = try {
        val node = l.target.node
        val last = l.shown
        if (node == null || last == null || !node.refresh()) null
        else {
            var tries = 0   // slow boxes get a moment to show the last words
            while (BoxFinder.state(textOf(node), last, l.earlier) == BoxFinder.Box.BEHIND && tries++ < 6) { delay(120); node.refresh() }
            val now = textOf(node)
            l.lost = false
            when {
                BoxFinder.same(now, last) -> {
                    val ins = fitted(node.isMultiLine, l.before, l.after, text)
                    if (setText(node, l.before + ins + l.after)) { setSelection(node, l.before.length + ins.length); ({ try { node.refresh(); setText(node, l.original); setSelection(node, l.cursor) } catch (_: Exception) {} }) } else null
                }
                // it never really took the live words, or you sent them already: type the way a paste does
                now.isBlank() || BoxFinder.same(now, l.original) -> insert(l.target, text)
                // you added to it, or the app tidied it: swap only our words
                else -> BoxFinder.swap(now, l.words, text)?.let { new ->
                    if (setText(node, new)) ({ try { node.refresh(); setText(node, now) } catch (_: Exception) {} }) else null
                }
            }
        }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** Puts the box back the way it was before you started talking. */
    fun restore(l: Live) {
        val node = l.target.node
        if (l.shown == null || l.lost || node == null) return
        try { node.refresh(); setText(node, l.original); setSelection(node, l.cursor) } catch (_: Exception) {}
    }

    private fun setText(node: AccessibilityNodeInfo, value: String): Boolean = node.performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })

    private fun setSelection(node: AccessibilityNodeInfo, pos: Int) {
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        })
    }

    companion object {
        /** Only these lose their capital mid-sentence: a name like "Paris" keeps it. */
        private val SENTENCE_STARTERS = setOf("a", "an", "the", "and", "but", "or", "so", "because", "if", "then", "also", "it",
            "this", "that", "these", "those", "we", "you", "they", "he", "she", "my", "your", "to", "for", "with", "in", "on",
            "at", "of", "is", "are", "was", "be", "not", "no", "yes", "can", "will", "just", "maybe", "please", "when", "what",
            "how", "why", "where", "who")
        @Volatile var instance: SibauAccessibility? = null
        fun isEnabled(ctx: Context): Boolean {
            if (instance != null) return true
            val list = android.provider.Settings.Secure.getString(ctx.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.contains(ctx.packageName + "/" + SibauAccessibility::class.java.name) ||
                list.contains(ctx.packageName + "/.SibauAccessibility")
        }
    }
}
