package com.example.gujkeyboard

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder
import java.io.File

class KeyboardService : InputMethodService() {

    private enum class Page { GU_MAIN, GU_MORE, EN, SYM, EMOJI }
    private enum class Shift { OFF, ONCE, LOCK }

    private var page = Page.GU_MAIN
    private var shiftState = Shift.OFF      // OFF = small letters, ONCE = next letter capital, LOCK = CAPS LOCK
    private var lastShiftTap = 0L
    private var symReturn = Page.EN         // which page to return to from symbols
    private var emojiReturn = Page.GU_MAIN  // which page to return to from emoji
    private var emojiCat = 0
    private var vibrateMs = 22L
    private var vibrator: Vibrator? = null
    private val shift: Boolean get() = shiftState != Shift.OFF

    private lateinit var root: LinearLayout
    private lateinit var keysArea: LinearLayout
    private lateinit var langPill: TextView
    private lateinit var micBtn: MicButton
    private lateinit var micLangChip: TextView
    private lateinit var suggestScroll: HorizontalScrollView
    private lateinit var suggestBar: LinearLayout
    private val mutedStreams = ArrayList<Int>()
    private val unmuteTask = Runnable { unmuteBeepNow() }
    private val refreshTask = Runnable { refreshSuggestions() }
    private lateinit var statusText: TextView

    // Top bars: toolbar (opens with the arrow) and Google search bar
    private lateinit var strip: LinearLayout
    private lateinit var searchRow: LinearLayout
    private lateinit var searchQuery: TextView
    private lateinit var arrowBtn: TextView
    private lateinit var searchMic: TextView
    private var toolbarOpen = false
    private var searchMode = false
    private val searchBuf = StringBuilder()
    private var builtKeyH = 0

    // EN.GU mode: English letters typed so far for the current word (shown as Gujarati while typing)
    private val guBuf = StringBuilder()
    private var lastGuEdit = 0L

    // Clipboard paste pop-up
    private lateinit var clipBar: LinearLayout
    private var clipMgr: ClipboardManager? = null
    private var clipText = ""
    private var lastClipHandled = ""   // text already pasted / dismissed: do not offer it again
    private val hideClipTask = Runnable { hideClipBar() }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    private var recognizer: SpeechRecognizer? = null
    private var listening = false      // recogniser is actively listening right now
    private var continuous = false     // user wants continuous dictation (until they tap stop)
    private var silentCycles = 0       // consecutive rounds with no speech
    private val restartTask = Runnable { if (continuous) startListening() }

    private val handler = Handler(Looper.getMainLooper())
    private var repeatTask: Runnable? = null

    // ---------- Layout data ----------
    private val guMain = listOf(
        listOf("ક", "ખ", "ગ", "ઘ", "ચ", "છ", "જ", "ઝ", "ટ", "ઠ", "ડ"),
        listOf("ઢ", "ણ", "ત", "થ", "દ", "ધ", "ન", "પ", "ફ", "બ", "ભ"),
        listOf("મ", "ય", "ર", "લ", "ળ", "વ", "શ", "ષ", "સ", "હ"),
        listOf("ા", "િ", "ી", "ુ", "ૂ", "ે", "ૈ", "ો", "ૌ", "ં", "્")
    )

    private val guMore = listOf(
        listOf("અ", "આ", "ઇ", "ઈ", "ઉ", "ઊ", "એ", "ઐ", "ઓ", "ઔ"),
        listOf("ઋ", "ઃ", "ઁ", "ક્ષ", "જ્ઞ", "ઙ", "ઞ", "ૃ"),
        listOf("૧", "૨", "૩", "૪", "૫", "૬", "૭", "૮", "૯", "૦"),
        listOf(".", ",", "?", "!", "'", "-", ":", ";", "(", ")")
    )

    private val symRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "₹", "%", "&", "*", "-", "+", "(", ")"),
        listOf("=", "/", ":", ";", "!", "?", "\"", "'", "_", "~"),
        listOf("\$", "€", "£", "^", "<", ">", "[", "]", "{", "}")
    )

    private val enRows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m")
    )

    // ---------- Helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, radius: Int = 8): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun ovalBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun keyH(): Int = dp(
        when (AppPrefs.keyHeight(this)) {
            1 -> 42
            2 -> 46
            else -> 38
        }
    )

    private fun makeKey(
        label: String,
        weight: Float = 1f,
        bgColor: Int = Color.WHITE,
        fgColor: Int = Color.parseColor("#111827"),
        textSp: Float = 18f,
        onTap: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = textSp
            gravity = Gravity.CENTER
            setTextColor(fgColor)
            background = bg(bgColor)
            layoutParams = LinearLayout.LayoutParams(0, keyH(), weight).apply {
                setMargins(dp(2), dp(2), dp(2), dp(2))
            }
            isClickable = true
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.alpha = 0.55f
                        buzz()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.alpha = 1f
                }
                false
            }
            setOnClickListener { onTap() }
        }
    }

    private fun commit(text: String) {
        finishGuComposing()
        if (searchMode) {
            searchBuf.append(text)
            updateSearchUi()
            scheduleRefresh()
            return
        }
        hideResultBar()
        hideClipBar()
        val ic = currentInputConnection ?: return
        if (text.length == 1 && " .,!?;:".indexOf(text[0]) >= 0 && !isPasswordField()) {
            Suggest.learnLast(this, ic.getTextBeforeCursor(60, 0)?.toString() ?: "")
        }
        ic.commitText(text, 1)
        scheduleRefresh()
    }

    private fun deleteOne() {
        if (guBuf.isNotEmpty()) {
            guBuf.deleteCharAt(guBuf.length - 1)
            updateGuComposing()
            return
        }
        if (searchMode) {
            val n = searchBuf.length
            if (n > 0) {
                val cut = if (n >= 2 && Character.isLowSurrogate(searchBuf[n - 1]) && Character.isHighSurrogate(searchBuf[n - 2])) 2 else 1
                searchBuf.setLength(n - cut)
            }
            updateSearchUi()
            scheduleRefresh()
            return
        }
        hideResultBar()
        hideClipBar()
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        scheduleRefresh()
    }

    /** Computer-style Delete: removes the character to the RIGHT of the cursor. */
    private fun deleteForward() {
        finishGuComposing()
        if (searchMode) return
        hideResultBar()
        hideClipBar()
        sendDownUpKeyEvents(KeyEvent.KEYCODE_FORWARD_DEL)
        scheduleRefresh()
    }

    private fun pressEnter() {
        finishGuComposing()
        if (searchMode) {
            runSearch()
            return
        }
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    override fun onCreate() {
        super.onCreate()
        clipMgr = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipMgr?.addPrimaryClipChangedListener(clipListener)
    }

    // ---------- Build UI ----------
    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#DFE5EC"))
            setPadding(dp(3), dp(2), dp(3), dp(6))
        }

        // Toolbar (hidden until the arrow is tapped): language pill + mic placeholder
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }

        langPill = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            background = bg(Color.parseColor("#1D4ED8"))
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { toggleLanguage() }
        }

        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#475569"))
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.START
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        micBtn = MicButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener { onMicTapped() }
        }

        micLangChip = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener {
                buzz()
                AppPrefs.setMicLang(this@KeyboardService, (AppPrefs.micLang(this@KeyboardService) + 1) % 3)
                updateMicLangChip()
            }
        }
        updateMicLangChip()

        val searchBtn = TextView(this).apply {
            text = "🔍"
            textSize = 16f
            gravity = Gravity.CENTER
            background = ovalBg(Color.parseColor("#E2E8F0"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener { buzz(); openSearch() }
        }

        val settingsBtn = TextView(this).apply {
            text = "⚙"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#334155"))
            background = ovalBg(Color.parseColor("#E2E8F0"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener {
                buzz()
                startActivity(
                    Intent(this@KeyboardService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }

        strip.addView(langPill)
        strip.addView(statusText)
        strip.addView(settingsBtn)
        strip.addView(searchBtn)
        strip.addView(micLangChip)
        strip.addView(micBtn)

        // Google search bar (replaces the toolbar while searching)
        searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        val backBtn = TextView(this).apply {
            text = "‹"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#334155"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener { buzz(); closeSearch() }
        }
        searchQuery = TextView(this).apply {
            textSize = 16f
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.START
            gravity = Gravity.CENTER_VERTICAL
            background = bg(Color.WHITE, 20)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(4), 0, dp(8), 0) }
        }
        val goBtn = TextView(this).apply {
            text = "→"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = ovalBg(Color.parseColor("#2563EB"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            setOnClickListener { buzz(); runSearch() }
        }
        searchMic = TextView(this).apply {
            text = "🎤"
            textSize = 16f
            gravity = Gravity.CENTER
            background = ovalBg(Color.parseColor("#E2E8F0"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener { onMicTapped() }
        }
        searchRow.addView(backBtn)
        searchRow.addView(searchQuery)
        searchRow.addView(searchMic)
        searchRow.addView(goBtn)
        updateSearchUi()

        clipBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(4), dp(2), dp(4), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
        }

        resultBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = bg(Color.parseColor("#E0F2FE"), 12)
            setPadding(dp(10), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), dp(2), dp(4), dp(4)) }
        }

        keysArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        suggestBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        suggestScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            addView(suggestBar)
        }

        arrowBtn = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#475569"))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(38))
            setOnClickListener { buzz(); onArrowTapped() }
        }
        val sugRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(arrowBtn)
            addView(suggestScroll)
        }

        root.addView(strip)
        root.addView(searchRow)
        root.addView(clipBar)
        root.addView(sugRow)
        root.addView(resultBar)
        root.addView(keysArea)

        page = if (AppPrefs.kbMode(this) == 0) Page.GU_MAIN else Page.EN
        render()
        updateTopBars()
        return root
    }

    private fun isEnglish(): Boolean = when (page) {
        Page.EN -> true
        Page.SYM -> symReturn == Page.EN
        Page.EMOJI -> emojiReturn == Page.EN || (emojiReturn == Page.SYM && symReturn == Page.EN)
        else -> false
    }

    // Modes: 0 = ગુજરાતી (Gujarati script keys), 1 = GU.EN (Gujarati in English letters), 2 = English
    private fun toggleLanguage() {
        applyMode((AppPrefs.kbMode(this) + 1) % 4, announce = true)
    }

    private fun applyMode(mode: Int, announce: Boolean = false) {
        finishGuComposing()
        AppPrefs.setKbMode(this, mode)
        page = if (mode == 0) Page.GU_MAIN else Page.EN
        shiftState = Shift.OFF
        render()
        if (announce) {
            flash(
                when (mode) {
                    0 -> "ગુજરાતી લિપિ (કેમ છો)"
                    1 -> "GU.EN: ગુજરાતી English અક્ષરમાં (kem chho)"
                    3 -> "EN.GU: English દબાવો, ગુજરાતી લખાશે"
                    else -> "English"
                }
            )
        }
        scheduleRefresh()
    }

    // Tap = next letter capital, quick double-tap = CAPS LOCK, tap again = back to small
    private fun onShiftTapped() {
        val now = System.currentTimeMillis()
        shiftState = when {
            shiftState == Shift.LOCK -> Shift.OFF
            shiftState == Shift.ONCE && now - lastShiftTap < 400 -> Shift.LOCK
            shiftState == Shift.ONCE -> Shift.OFF
            else -> Shift.ONCE
        }
        lastShiftTap = now
        render()
    }

    private fun addRow(chars: List<String>, shiftable: Boolean = false, leading: View? = null, trailing: View? = null) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leading?.let { row.addView(it) }
        chars.forEach { ch ->
            val shown = if (shiftable && shift) ch.uppercase() else ch
            row.addView(makeKey(shown) {
                if (page == Page.EN && AppPrefs.kbMode(this) == 3 && ch.length == 1 && ch[0] in 'a'..'z') {
                    guType(ch[0])
                } else {
                    commit(shown)
                }
                if (shiftState == Shift.ONCE && page == Page.EN) {
                    shiftState = Shift.OFF
                    render()
                }
            })
        }
        trailing?.let { row.addView(it) }
        keysArea.addView(row)
    }

    private fun fnKey(label: String, weight: Float, onTap: () -> Unit) =
        makeKey(label, weight, Color.parseColor("#CBD5E1"), textSp = 15f, onTap = onTap)

    private fun deleteKey(weight: Float, forward: Boolean = false): TextView {
        val key = makeKey(if (forward) "⌦" else "⌫", weight, Color.parseColor("#CBD5E1"), textSp = 18f) {}
        key.setOnClickListener(null)
        key.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.alpha = 0.55f
                    buzz()
                    if (forward) deleteForward() else deleteOne()
                    val task = object : Runnable {
                        override fun run() {
                            if (forward) deleteForward() else deleteOne()
                            handler.postDelayed(this, 50)
                        }
                    }
                    repeatTask = task
                    handler.postDelayed(task, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 1f
                    repeatTask?.let { handler.removeCallbacks(it) }
                    repeatTask = null
                    stopMicForEditing()
                }
            }
            true
        }
        return key
    }

    private fun stopMicForEditing() {
        if (continuous) stopDictation()
        if (smartRecording) finishSmartRecording(true)
    }

    private fun addPlainRows(rows: List<List<String>>) {
        addRow(rows[0])
        addRow(rows[1])
        addRow(rows[2], trailing = deleteKey(1.2f, forward = true))
        addRow(rows[3], trailing = deleteKey(1.3f))
    }

    // ---------- Space bar: long-press = trackpad (move the cursor by sliding) ----------
    private var trackpadOn = false

    private fun sendDpad(code: Int) {
        val ic = currentInputConnection ?: return
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun setKeysHidden(hidden: Boolean, except: View) {
        for (i in 0 until keysArea.childCount) {
            val row = keysArea.getChildAt(i) as? LinearLayout ?: continue
            for (j in 0 until row.childCount) {
                val k = row.getChildAt(j)
                if (k !== except) k.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
            }
        }
        keysArea.background = if (hidden) bg(Color.parseColor("#CBD5E1"), 12) else null
    }

    private fun spaceKey(label: String, weight: Float): TextView {
        val key = makeKey(label, weight, textSp = 14f) {}
        key.setOnClickListener(null)
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val stepX = dp(11).toFloat()      // sideways distance for one letter
        val stepY = dp(26).toFloat()      // up/down distance for one line
        var downX = 0f; var downY = 0f
        var lastX = 0f; var lastY = 0f
        var accX = 0f; var accY = 0f
        var cancelled = false

        val startTrackpad = Runnable {
            trackpadOn = true
            stopMicForEditing()
            finishGuComposing()
            buzz()
            setKeysHidden(true, key)
            key.text = "◀  કર્સર ખસેડો  ▶"
            key.background = bg(Color.parseColor("#94A3B8"), 8)
            key.setTextColor(Color.WHITE)
        }
        fun endTrackpad() {
            if (trackpadOn) {
                trackpadOn = false
                setKeysHidden(false, key)
                key.text = label
                key.background = bg(Color.WHITE)
                key.setTextColor(Color.parseColor("#111827"))
            }
        }

        key.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; lastX = e.rawX; lastY = e.rawY
                    accX = 0f; accY = 0f; cancelled = false
                    v.alpha = 0.55f
                    buzz()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    handler.postDelayed(startTrackpad, 350)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (trackpadOn) {
                        accX += e.rawX - lastX
                        accY += e.rawY - lastY
                        while (accX >= stepX) { sendDpad(KeyEvent.KEYCODE_DPAD_RIGHT); accX -= stepX }
                        while (accX <= -stepX) { sendDpad(KeyEvent.KEYCODE_DPAD_LEFT); accX += stepX }
                        while (accY >= stepY) { sendDpad(KeyEvent.KEYCODE_DPAD_DOWN); accY -= stepY }
                        while (accY <= -stepY) { sendDpad(KeyEvent.KEYCODE_DPAD_UP); accY += stepY }
                    } else if (!cancelled &&
                        (Math.abs(e.rawX - downX) > slop || Math.abs(e.rawY - downY) > slop)) {
                        cancelled = true                    // finger moved before long-press: not a tap
                        handler.removeCallbacks(startTrackpad)
                    }
                    lastX = e.rawX; lastY = e.rawY
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 1f
                    handler.removeCallbacks(startTrackpad)
                    if (trackpadOn) endTrackpad()
                    else if (!cancelled) commit(" ")        // normal short tap = space
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 1f
                    handler.removeCallbacks(startTrackpad)
                    endTrackpad()
                }
            }
            true
        }
        return key
    }

    private fun render() {
        builtKeyH = keyH()
        keysArea.removeAllViews()
        langPill.text = when {
            !isEnglish() -> "ગુજરાતી"
            AppPrefs.kbMode(this) == 1 -> "GU.EN"
            AppPrefs.kbMode(this) == 3 -> "EN.GU"
            else -> "English"
        }

        if (page == Page.EMOJI) {
            renderEmoji()
            return
        }

        when (page) {
            Page.EMOJI -> {}
            Page.GU_MAIN -> addPlainRows(guMain)
            Page.GU_MORE -> addPlainRows(guMore)
            Page.SYM -> addPlainRows(symRows)
            Page.EN -> {
                addRow(enRows[0])
                addRow(enRows[1], shiftable = true)
                addRow(enRows[2], shiftable = true, trailing = deleteKey(1.2f, forward = true))
                val shiftKey = when (shiftState) {
                    Shift.OFF -> makeKey("⇧", 1.5f, Color.parseColor("#CBD5E1"), textSp = 18f) { onShiftTapped() }
                    Shift.ONCE -> makeKey("⇧", 1.5f, Color.WHITE, Color.parseColor("#1D4ED8"), 18f) { onShiftTapped() }
                    Shift.LOCK -> makeKey("⇪", 1.5f, Color.parseColor("#1D4ED8"), Color.WHITE, 18f) { onShiftTapped() }
                }
                addRow(enRows[3], shiftable = true, leading = shiftKey, trailing = deleteKey(1.5f))
            }
        }

        // Bottom row
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        when (page) {
            Page.EMOJI -> {}
            Page.GU_MAIN -> bottom.addView(fnKey("અ ૧ ?", 1.5f) { page = Page.GU_MORE; render() })
            Page.GU_MORE -> {
                bottom.addView(fnKey("ક ખ", 1.3f) { page = Page.GU_MAIN; render() })
                bottom.addView(fnKey("@#₹", 1.3f) { symReturn = Page.GU_MORE; page = Page.SYM; render() })
            }
            Page.EN -> {
                bottom.addView(fnKey("?123", 1.5f) { symReturn = Page.EN; page = Page.SYM; render() })
                bottom.addView(fnKey(",", 1f) { commit(",") })
            }
            Page.SYM -> {
                bottom.addView(fnKey(if (symReturn == Page.EN) "ABC" else "અ ૧", 1.5f) { page = symReturn; render() })
                bottom.addView(fnKey(",", 1f) { commit(",") })
            }
        }

        bottom.addView(fnKey("🌐", 1f) { toggleLanguage() })
        bottom.addView(fnKey("😊", 1f) { emojiReturn = page; page = Page.EMOJI; render() })
        bottom.addView(spaceKey(spaceLabel(), 3f))

        if (page == Page.EN || page == Page.SYM) bottom.addView(fnKey(".", 1f) { commit(".") })
        bottom.addView(fnKey("?", 1f) { commit("?") })

        bottom.addView(
            makeKey("↵", 1.5f, Color.parseColor("#2563EB"), Color.WHITE, 18f) { pressEnter() }
        )
        keysArea.addView(bottom)
    }


    // ---------- No beep (basic mic) ----------
    // The Google recogniser plays a start/stop sound. We silence the streams while basic dictation is on.
    // (The smart mic with a Gemini key records silently and has no sound at all.)
    private fun muteBeep() {
        handler.removeCallbacks(unmuteTask)
        if (mutedStreams.isNotEmpty()) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val streams = intArrayOf(
            AudioManager.STREAM_NOTIFICATION,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_MUSIC
        )
        for (stream in streams) {
            try {
                if (!am.isStreamMute(stream)) {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                    mutedStreams.add(stream)
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun unmuteBeepSoon() {
        handler.removeCallbacks(unmuteTask)
        if (mutedStreams.isNotEmpty()) handler.postDelayed(unmuteTask, 1500)
    }

    private fun unmuteBeepNow() {
        handler.removeCallbacks(unmuteTask)
        if (mutedStreams.isEmpty()) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            for (stream in mutedStreams) {
                try {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                } catch (e: Exception) {
                }
            }
        }
        mutedStreams.clear()
    }

    // ---------- Suggestion bar ----------
    private fun isPasswordField(): Boolean {
        val t = currentInputEditorInfo?.inputType ?: return false
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }
        if (cls == InputType.TYPE_CLASS_NUMBER) {
            return v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        return false
    }

    private fun scheduleRefresh() {
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 40)
    }

    private fun refreshSuggestions() {
        if (!::suggestBar.isInitialized) return
        val ic = currentInputConnection
        if (ic == null || smartRecording || isPasswordField()) {
            suggestScroll.visibility = View.GONE
            return
        }
        suggestScroll.visibility = View.VISIBLE
        val before = if (searchMode) searchBuf.toString() else (ic.getTextBeforeCursor(60, 0)?.toString() ?: "")
        val items = if (AppPrefs.kbMode(this) == 3 && guBuf.isNotEmpty()) guCandidates() else Suggest.suggest(this, before)
        suggestBar.removeAllViews()
        for (item in items) {
            suggestBar.addView(TextView(this).apply {
                text = item.label
                textSize = 15f
                setTextColor(Color.parseColor("#0F172A"))
                gravity = Gravity.CENTER
                background = bg(Color.WHITE, 16)
                setPadding(dp(14), dp(6), dp(14), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(4), 0, dp(4), 0) }
                setOnClickListener { applySuggestion(item) }
            })
        }
        suggestScroll.scrollTo(0, 0)
    }

    private fun applySuggestion(item: SuggestItem) {
        buzz()
        hideResultBar()
        if (searchMode) {
            if (item.deleteBefore < 0) {
                guBuf.setLength(0)
            } else {
                searchBuf.setLength(searchBuf.length - minOf(item.deleteBefore, searchBuf.length))
            }
            searchBuf.append(item.insert)
            updateSearchUi()
            scheduleRefresh()
            return
        }
        val ic = currentInputConnection ?: return
        if (item.deleteBefore < 0) {
            // EN.GU candidate: replaces the word being typed
            guBuf.setLength(0)
            ic.commitText(item.insert, 1)
            if (!isPasswordField()) Suggest.learnText(this, item.insert)
            scheduleRefresh()
            return
        }
        ic.beginBatchEdit()
        if (item.deleteBefore > 0) ic.deleteSurroundingText(item.deleteBefore, 0)
        ic.commitText(item.insert, 1)
        ic.endBatchEdit()
        Suggest.learnText(this, item.insert)
        scheduleRefresh()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // the cursor was moved away while a word was being typed: forget it
        if (!searchMode && guBuf.isNotEmpty() && candidatesStart < 0 && System.currentTimeMillis() - lastGuEdit > 400) {
            guBuf.setLength(0)
        }
        handler.removeCallbacks(learnTask)
        if (learnOrig.isNotEmpty()) handler.postDelayed(learnTask, 2500)
        scheduleRefresh()
    }

    // ---------- Vibration ----------
    @Suppress("DEPRECATION")
    private fun buzz() {
        if (vibrateMs <= 0L) return
        var v = vibrator
        if (v == null) {
            v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vibrator = v
        }
        if (v == null || !v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(vibrateMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                v.vibrate(vibrateMs)
            }
        } catch (e: Exception) {
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        toolbarOpen = getSharedPreferences("appprefs", Context.MODE_PRIVATE)
            .getBoolean("toolbar_open", true)
        updateTopBars()
        vibrateMs = when (AppPrefs.vibrateLevel(this)) {
            0 -> 0L
            1 -> 12L
            3 -> 38L
            else -> 22L
        }
        updateMicLangChip()
        if (::keysArea.isInitialized && builtKeyH != keyH()) render()
        hideClipBar(markHandled = false)
        showClipIfFresh()
        scheduleRefresh()
    }

    // ---------- Clipboard paste pop-up ----------
    private fun readClip(): String? {
        val cm = clipMgr ?: return null
        return try {
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            // Do not show things the app marked as sensitive (passwords, OTP from password managers)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
            ) return null
            clip.getItemAt(0).coerceToText(this)?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    // Something was just copied while the keyboard is open
    private fun onClipChanged() {
        if (!isInputViewShown) return
        val t = readClip() ?: return
        showClip(t)
    }

    // Keyboard just opened: offer the text if it was copied in the last 2 minutes (Android 8+)
    private fun showClipIfFresh() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val cm = clipMgr ?: return
        try {
            val clip = cm.primaryClip ?: return
            val age = System.currentTimeMillis() - clip.description.timestamp
            if (age < 0 || age > 120_000L) return
        } catch (e: Exception) {
            return
        }
        val t = readClip() ?: return
        showClip(t)
    }

    private fun showClip(text: String) {
        if (!::clipBar.isInitialized) return
        if (!AppPrefs.clipPopup(this) || isPasswordField()) return
        if (text == lastClipHandled) return
        clipText = text
        clipBar.removeAllViews()
        // small orange oval pop-up with only the word "પેસ્ટ"
        clipBar.addView(TextView(this).apply {
            this.text = "પેસ્ટ"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            elevation = dp(4).toFloat()
            background = bg(Color.parseColor("#F97316"), 20)
            setPadding(dp(22), dp(7), dp(22), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { pasteClip() }
        })
        clipBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideClipTask)
        handler.postDelayed(hideClipTask, 10_000L)
    }

    private fun pasteClip() {
        if (clipText.isEmpty()) return
        if (searchMode) {
            buzz()
            searchBuf.append(clipText)
            updateSearchUi()
            hideClipBar()
            scheduleRefresh()
            return
        }
        val ic = currentInputConnection ?: return
        buzz()
        ic.commitText(clipText, 1)
        hideClipBar()
        scheduleRefresh()
    }

    private fun hideClipBar(markHandled: Boolean = true) {
        handler.removeCallbacks(hideClipTask)
        if (!::clipBar.isInitialized) return
        if (clipBar.visibility == View.VISIBLE && markHandled && clipText.isNotEmpty()) lastClipHandled = clipText
        clipBar.visibility = View.GONE
    }

    // ---------- Toolbar arrow + Google search bar ----------
    private fun updateTopBars() {
        if (!::strip.isInitialized) return
        strip.visibility = if (toolbarOpen && !searchMode) View.VISIBLE else View.GONE
        searchRow.visibility = if (searchMode) View.VISIBLE else View.GONE
        arrowBtn.text = if (toolbarOpen || searchMode) "▲" else "▼"
        updateMicUi()
    }

    private fun onArrowTapped() {
        if (searchMode) {
            closeSearch()
        } else {
            toolbarOpen = !toolbarOpen
            getSharedPreferences("appprefs", Context.MODE_PRIVATE).edit()
                .putBoolean("toolbar_open", toolbarOpen).apply()
            updateTopBars()
        }
    }

    private fun updateSearchUi() {
        if (!::searchQuery.isInitialized) return
        val t = searchBuf.toString() + (if (guBuf.isNotEmpty()) RomanGuj.convert(guBuf.toString()) else "")
        if (t.isEmpty()) {
            searchQuery.text = "Google Search"
            searchQuery.setTextColor(Color.parseColor("#94A3B8"))
        } else {
            searchQuery.text = t
            searchQuery.setTextColor(Color.parseColor("#0F172A"))
        }
    }

    private fun openSearch() {
        finishGuComposing()
        hideClipBar()
        hideResultBar()
        searchBuf.setLength(0)
        searchMode = true
        updateSearchUi()
        updateTopBars()
        scheduleRefresh()
    }

    private fun closeSearch() {
        finishGuComposing()
        searchBuf.setLength(0)
        searchMode = false
        updateTopBars()
        scheduleRefresh()
    }

    private fun runSearch() {
        finishGuComposing()
        val q = searchBuf.toString().trim()
        if (q.isEmpty()) return
        try {
            val uri = Uri.parse("https://www.google.com/search?q=" + URLEncoder.encode(q, "UTF-8"))
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closeSearch()
        } catch (e: Exception) {
            Toast.makeText(this, "બ્રાઉઝર ખૂલ્યું નહીં", Toast.LENGTH_SHORT).show()
        }
    }

    /** Short message: in the toolbar if it is open, otherwise a small toast. */
    private fun flash(msg: String) {
        if (toolbarOpen && !searchMode) setStatus(msg) else Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ---------- EN.GU: type English letters, get Gujarati script ----------
    private fun spaceLabel(): String = when {
        !isEnglish() -> "સ્પેસ"
        AppPrefs.kbMode(this) == 3 -> "EN → ગુજરાતી"
        AppPrefs.kbMode(this) == 1 -> "GU.EN"
        else -> "Space"
    }

    private fun guType(c: Char) {
        if (!searchMode && isPasswordField()) {
            commit(c.toString())
            return
        }
        hideResultBar()
        hideClipBar()
        if (guBuf.length >= 30) finishGuComposing()
        guBuf.append(c)
        updateGuComposing()
    }

    private fun updateGuComposing() {
        if (searchMode) {
            updateSearchUi()
            scheduleRefresh()
            return
        }
        val ic = currentInputConnection ?: return
        lastGuEdit = System.currentTimeMillis()
        ic.setComposingText(if (guBuf.isEmpty()) "" else RomanGuj.convert(guBuf.toString()), 1)
        scheduleRefresh()
    }

    /** Keeps the Gujarati word that is shown while typing and clears the English letters behind it. */
    private fun finishGuComposing() {
        if (guBuf.isEmpty()) return
        if (searchMode) {
            searchBuf.append(RomanGuj.convert(guBuf.toString()))
            guBuf.setLength(0)
            updateSearchUi()
            return
        }
        guBuf.setLength(0)
        currentInputConnection?.finishComposingText()
    }

    private fun guCandidates(): List<SuggestItem> {
        val raw = guBuf.toString()
        val primary = RomanGuj.convert(raw)
        val out = ArrayList<SuggestItem>()
        val seen = HashSet<String>()
        fun add(label: String) {
            if (label.isNotEmpty() && seen.add(label)) out.add(SuggestItem(label, -1, "$label "))
        }
        add(primary)
        add(raw)                                   // keep the English word as typed
        for (v in RomanGuj.variants(primary).take(4)) add(v)
        for (w in Suggest.matchRoman(this, raw.lowercase(), 3)) add(w)
        return out.take(9)
    }

    // ---------- Four modes: ગુજરાતી / GU.EN / English / EN.GU ----------
    /** In "English letters" mode, any Gujarati script in dictated text is written in English letters. */
    private fun scriptOut(text: String): String =
        if (AppPrefs.isRoman(this)) GujRoman.convert(text) else text

    // ---------- Emoji ----------
    private val emojiTabs = listOf("⭐", "😀", "👍", "❤️", "🪔", "🍔")

    private val popularEmojis = listOf(
        "😂", "❤️", "😍", "🙏", "👍", "😊", "😭", "🔥", "😘", "🥰", "😁", "😅",
        "🤣", "😎", "🎉", "👏", "💯", "🙌", "😢", "😉", "🤔", "😡", "🙂", "😴",
        "🤝", "👌", "✌️", "💪", "🌹", "🎂", "🥳", "😇", "🤗", "😋", "🤩", "💔"
    )

    private val emojiFaces = listOf(
        "😂", "🤣", "😊", "😍", "🥰", "😘", "😁", "😅", "😭", "😢", "😎", "🤩",
        "😉", "🙂", "😇", "🤗", "🤔", "🙄", "😏", "😒", "😔", "😴", "🤤", "😋",
        "😜", "🤪", "😬", "😱", "😳", "🥺", "😡", "🤬", "😤", "🥵", "🥶", "🤯",
        "🥳", "🤠", "😷", "🤒", "🤕", "🤮", "😈", "💀", "👻", "🤡", "💩", "🙈",
        "🙉", "🙊", "😀", "😃", "😄", "😆", "😐", "😶", "😪", "😓", "😩", "😫"
    )

    private val emojiHands = listOf(
        "👍", "👎", "👏", "🙌", "🙏", "🤝", "👌", "✌️", "🤞", "🤟", "🤘", "🤙",
        "👋", "🤚", "✋", "🖐️", "👊", "✊", "🤛", "🤜", "💪", "☝️", "👆", "👇",
        "👈", "👉", "✍️", "🤳", "💅", "👀", "👅", "👄", "🧠", "👶", "👦", "👧",
        "👨", "👩", "👴", "👵", "🤦", "🤷", "🙋", "🙇"
    )

    private val emojiHearts = listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❣️", "💕",
        "💞", "💓", "💗", "💖", "💘", "💝", "💯", "✨", "🌟", "⭐", "🔥", "💥",
        "💫", "💢", "💦", "💤", "✅", "❌", "❓", "❗", "⚠️", "🚫", "🔔", "🔒",
        "🔑", "📌", "📍", "➕", "➖", "➡️", "⬅️", "⬆️", "⬇️", "✔️", "☑️", "💲"
    )

    private val emojiIndia = listOf(
        "🙏", "🕉️", "🚩", "🪔", "🇮🇳", "🎉", "🎊", "🎂", "🎁", "🎈", "🪁", "🏏",
        "🥭", "🌸", "🌹", "🌺", "🌼", "🌻", "💐", "🐘", "🐅", "🦚", "🐄", "🛕",
        "🕌", "⛪", "🌙", "☀️", "🌈", "🎆", "🎇", "🧨", "🍬", "🥁", "🎶", "🎵"
    )

    private val emojiFood = listOf(
        "☕", "🍵", "🍛", "🍲", "🍚", "🍞", "🥪", "🍕", "🍔", "🍟", "🌮", "🍦",
        "🍰", "🍫", "🍎", "🍌", "🍉", "🍇", "🥥", "🥕", "🌽", "🥤", "💧", "🍷",
        "📱", "💻", "📷", "🎧", "🚗", "🏍️", "✈️", "🏠", "🏢", "💰", "💵", "📞", "📧"
    )

    private fun emojiPrefs() = getSharedPreferences("emoji", Context.MODE_PRIVATE)

    private fun recentEmojis(): List<String> =
        (emojiPrefs().getString("recent", "") ?: "").split(" ").filter { it.isNotEmpty() }

    private fun addRecentEmoji(e: String) {
        val list = ArrayList(recentEmojis())
        list.remove(e)
        list.add(0, e)
        emojiPrefs().edit().putString("recent", list.take(24).joinToString(" ")).apply()
    }

    private fun emojiListFor(tab: Int): List<String> = when (tab) {
        0 -> {
            val all = LinkedHashSet<String>()
            all.addAll(recentEmojis())
            all.addAll(popularEmojis)
            all.take(48)
        }
        1 -> emojiFaces
        2 -> emojiHands
        3 -> emojiHearts
        4 -> emojiIndia
        else -> emojiFood
    }

    private fun renderEmoji() {
        // category tabs
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in emojiTabs.indices) {
            val color = if (i == emojiCat) "#93C5FD" else "#CBD5E1"
            tabs.addView(makeKey(emojiTabs[i], 1f, Color.parseColor(color), textSp = 18f) {
                emojiCat = i
                render()
            })
        }
        keysArea.addView(tabs)

        // scrollable emoji grid, 8 per row
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val items = emojiListFor(emojiCat)
        var i = 0
        while (i < items.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 8) {
                if (i + c < items.size) {
                    val e = items[i + c]
                    row.addView(makeKey(e, 1f, Color.WHITE, textSp = 22f) {
                        commit(e)
                        addRecentEmoji(e)
                    })
                } else {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, keyH(), 1f).apply {
                            setMargins(dp(2), dp(2), dp(2), dp(2))
                        }
                    })
                }
            }
            list.addView(row)
            i += 8
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(160)
            )
            addView(list)
        }
        keysArea.addView(scroll)

        // bottom row: back, space, delete, enter
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(fnKey(if (isEnglish()) "ABC" else "ગુજ", 1.5f) {
            page = if (emojiReturn == Page.EMOJI) Page.GU_MAIN else emojiReturn
            render()
        })
        bottom.addView(makeKey(if (isEnglish()) "Space" else "સ્પેસ", 4f, textSp = 14f) { commit(" ") })
        bottom.addView(deleteKey(1.5f))
        bottom.addView(
            makeKey("↵", 1.5f, Color.parseColor("#2563EB"), Color.WHITE, 18f) { pressEnter() }
        )
        keysArea.addView(bottom)
    }

    // ---------- Voice (continuous dictation + personal dictionary) ----------
    // Small chip next to the mic: ઑટો -> ગુજરાતી -> English (language of your VOICE, independent of the keys)
    private fun updateMicLangChip() {
        if (!::micLangChip.isInitialized) return
        val lang = AppPrefs.micLang(this)
        micLangChip.text = when (lang) {
            1 -> "ગુજરાતી"
            2 -> "English"
            else -> "ઑટો"
        }
        micLangChip.setTextColor(if (lang == 0) Color.parseColor("#334155") else Color.WHITE)
        micLangChip.background = bg(Color.parseColor(if (lang == 0) "#E2E8F0" else "#059669"), 14)
    }

    // Keep the screen awake while the mic is listening (no touches happen while you speak)
    private fun keepScreenAwake(on: Boolean) {
        try {
            val w = window?.window
            if (on) w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (::micBtn.isInitialized) micBtn.keepScreenOn = on
        } catch (e: Exception) { }
    }

    private fun updateMicUi() {
        keepScreenAwake(continuous || smartRecording)
        if (continuous) muteBeep() else unmuteBeepSoon()
        if (!::micBtn.isInitialized) return
        micBtn.recording = continuous || smartRecording
        if (::searchMic.isInitialized) {
            searchMic.background = ovalBg(Color.parseColor(if (micBtn.recording) "#FCA5A5" else "#E2E8F0"))
        }
        if (::arrowBtn.isInitialized) {
            arrowBtn.setTextColor(Color.parseColor(if (micBtn.recording && !toolbarOpen) "#DC2626" else "#475569"))
        }
    }

    private fun setStatus(msg: String) {
        if (::statusText.isInitialized) statusText.text = msg
    }

    private fun onMicTapped() {
        if (isPasswordField() && !smartRecording && !continuous) {
            setStatus("પાસવર્ડ ફીલ્ડમાં માઇક બંધ છે")
            return
        }
        if (smartRecording) {
            finishSmartRecording(true)
            return
        }
        if (continuous) {
            stopDictation()
            return
        }
        if (AppPrefs.apiKey(this).isNotEmpty()) startSmartRecording() else onBasicMicTapped()
    }

    private fun onBasicMicTapped() {
        if (continuous) {
            stopDictation()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            setStatus("માઇકની પરવાનગી આપો, પછી ફરી મિક દબાવો")
            val i = Intent(this, PermissionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("આ ફોનમાં સ્પીચ રેકગ્નિશન ઉપલબ્ધ નથી")
            return
        }
        continuous = true
        silentCycles = 0
        updateMicUi()
        startListening()
    }

    private fun stopDictation() {
        continuous = false
        handler.removeCallbacks(restartTask)
        updateMicUi()
        if (listening) {
            setStatus("પ્રોસેસ થાય છે…")
            recognizer?.stopListening()
        } else {
            setStatus("")
        }
    }

    private fun startListening() {
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (AppPrefs.micLang(this@KeyboardService) == 2) "en-IN" else "gu-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Ask the recogniser to wait longer during pauses (some phones ignore these)
            putExtra("android.speech.extras.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 4000L)
            putExtra("android.speech.extras.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 4000L)
            putExtra("android.speech.extras.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS", 8000L)
            // Hint words from the personal dictionary (Android 13+, may be ignored)
            val hints = UserDict.biasWords(this@KeyboardService)
            if (hints.isNotEmpty()) {
                putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", hints)
            }
        }
        setStatus("તૈયાર થાય છે…")
        r.startListening(intent)
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH -> "સમજાયું નહીં, ફરી બોલો"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "કંઈ સંભળાયું નહીં"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ઇન્ટરનેટ ચકાસો"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "માઇકની પરવાનગી જોઈએ"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "થોડી વાર પછી ફરી પ્રયત્ન કરો"
        12, 13 -> "આ ભાષા ઉપલબ્ધ નથી (Google એપમાં ભાષા ડાઉનલોડ કરો)"
        else -> "એરર ($code)"
    }

    // Called after every round: either restart (continuous) or finish.
    private fun afterRound() {
        if (continuous) {
            if (silentCycles >= 12) {
                continuous = false
                updateMicUi()
                setStatus("કંઈ સંભળાયું નહીં, માઇક બંધ કર્યું")
            } else {
                setStatus("સાંભળી રહ્યો છું…")
                handler.postDelayed(restartTask, 250)
            }
        } else {
            updateMicUi()
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            listening = true
            setStatus("બોલો…")
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {}

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            listening = false
            recognizer?.destroy()
            recognizer = null
            val quiet = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_CLIENT ||
                    error == 11   // recogniser service disconnected
            if (continuous && quiet) {
                silentCycles++
                afterRound()
            } else if (error == SpeechRecognizer.ERROR_CLIENT) {
                continuous = false
                updateMicUi()
                setStatus("")
            } else {
                continuous = false
                updateMicUi()
                setStatus(errorText(error))
            }
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                val finalText = scriptOut(UserDict.apply(this@KeyboardService, LocalCleaner.clean(text)))
                commit("$finalText ")
                if (!isPasswordField()) Suggest.learnText(this@KeyboardService, finalText)
                silentCycles = 0
                setStatus("")
            } else {
                silentCycles++
            }
            afterRound()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!partial.isNullOrEmpty()) setStatus(partial)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------- Smart mic (Gemini): record -> cut at pauses -> send each piece -> clean text ----------
    // While you speak, the keyboard listens for pauses. At every pause the piece you just said is sent to Gemini
    // (in speaking order) and typed, while you keep talking. With "auto insert" off, one single piece is sent at the end.
    private var audioRec: AudioRecord? = null
    @Volatile private var capturing = false
    @Volatile private var captureCancel = false
    @Volatile private var smartLevel = 0
    private var smartRecording = false
    private var smartStart = 0L
    @Volatile private var lastVoiceAt = 0L
    private var streamMode = true
    private var waveView: WaveView? = null
    private var timerText: TextView? = null

    private var lastRaw = ""
    private var lastClean = ""
    private var lastInserted = ""
    private var lastUncertain = ""

    private lateinit var resultBar: LinearLayout

    private val chunkQueue = ArrayList<File>()   // pieces waiting for Gemini, in speaking order
    private var chunkBusy = false                 // a piece is on its way to Gemini
    private var chunkBlocked = false              // an error happened: wait for the retry button
    @Volatile private var discardGen = 0          // bumped whenever queued pieces are thrown away
    private var prevText = ""                     // text typed so far, given to Gemini as context
    private var piecesThisSession = 0

    private val pollTask = object : Runnable {
        override fun run() {
            if (!smartRecording) return
            val lv = Math.sqrt((smartLevel / 16000.0).coerceIn(0.0, 1.0)).toFloat()
            waveView?.push(lv)
            val sec = ((System.currentTimeMillis() - smartStart) / 1000).toInt()
            timerText?.text = String.format("%d:%02d", sec / 60, sec % 60)
            if (System.currentTimeMillis() - lastVoiceAt > 60000) {
                finishSmartRecording(true)
                return
            }
            // One single piece must stay below Gemini's 20 MB request limit
            if (!streamMode && sec >= 240) {
                finishSmartRecording(true)
                return
            }
            handler.postDelayed(this, 70)
        }
    }

    private fun hasMicPermission() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun startSmartRecording() {
        if (!hasMicPermission()) {
            setStatus("માઇકની પરવાનગી આપો, પછી ફરી મિક દબાવો")
            startActivity(
                Intent(this, PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        hideResultBar()
        hideClipBar()
        if (chunkBlocked) clearChunks()          // leftovers of a failed earlier recording
        streamMode = AppPrefs.autoInsert(this)

        val rate = 16000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec: AudioRecord? = try {
            if (minBuf <= 0) null else AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(minBuf, rate * 2)
            )
        } catch (e: Exception) { null }
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec?.release() } catch (e: Exception) { }
            setStatus("રેકોર્ડિંગ શરૂ ન થયું")
            return
        }
        val fx = ArrayList<AudioEffect>()
        try {
            // No NoiseSuppressor / AutomaticGainControl: the recogniser gets the unprocessed voice
        } catch (e: Exception) { }
        try {
            rec.startRecording()
        } catch (e: Exception) { }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            try { rec.release() } catch (e: Exception) { }
            for (f in fx) try { f.release() } catch (e: Exception) { }
            setStatus("રેકોર્ડિંગ શરૂ ન થયું")
            return
        }
        audioRec = rec
        captureCancel = false
        capturing = true
        smartRecording = true
        smartStart = System.currentTimeMillis()
        lastVoiceAt = smartStart
        piecesThisSession = 0
        prevText = try {
            currentInputConnection?.getTextBeforeCursor(150, 0)?.toString().orEmpty()
        } catch (e: Exception) { "" }
        setStatus("")
        updateMicUi()
        showVoicePanel()
        scheduleRefresh()
        handler.post(pollTask)
        val gen = discardGen
        val stream = streamMode
        Thread { captureLoop(rec, fx, gen, stream) }.start()
    }

    /** Runs on its own thread: reads the microphone, finds pauses, hands finished pieces over. */
    private fun captureLoop(rec: AudioRecord, fx: List<AudioEffect>, gen: Int, stream: Boolean) {
        val frame = ShortArray(320)                    // 20 ms
        val pcm = java.io.ByteArrayOutputStream()
        var voiced = 0                                 // loud frames in the current piece
        var quiet = 0                                  // quiet frames in a row
        var noise = 150.0                              // learned background noise level
        var emitted = 0
        try {
            while (capturing) {
                val n = rec.read(frame, 0, frame.size)
                if (n < 0) break
                if (n == 0) continue
                var sum = 0.0
                var peak = 0
                for (i in 0 until n) {
                    val v = frame[i].toInt()
                    sum += v.toDouble() * v
                    if (Math.abs(v) > peak) peak = Math.abs(v)
                    pcm.write(v and 0xFF)
                    pcm.write((v shr 8) and 0xFF)
                }
                smartLevel = peak
                val rms = Math.sqrt(sum / n)
                if (rms < noise * 1.6) noise = (noise * 0.97 + rms * 0.03).coerceIn(80.0, 1500.0)
                val loud = rms > Math.max(250.0, noise * 1.8)
                if (loud) { voiced++; quiet = 0; lastVoiceAt = System.currentTimeMillis() } else quiet++

                if (stream && voiced == 0 && pcm.size() > 128000) {
                    // only silence so far: keep the last 3 s so the start of the next word is not cut
                    val b = pcm.toByteArray()
                    pcm.reset()
                    pcm.write(b, b.size - 96000, 96000)
                }
                if (stream && voiced >= 10) {
                    val ms = pcm.size() / 32
                    val cut = (quiet >= 50 && ms >= 3000) ||      // 1.0 s pause after 3 s of speech
                            (quiet >= 80 && ms >= 1200) ||        // 1.6 s pause after short speech
                            (ms >= 20000 && quiet >= 12) ||       // long speech: cut at the next small gap
                            ms >= 28000                           // never longer than 28 s
                    if (cut) {
                        if (emitPiece(pcm.toByteArray(), gen)) emitted++
                        pcm.reset()
                        voiced = 0
                        quiet = 0
                    }
                }
            }
        } catch (e: Exception) {
        } finally {
            try { rec.stop() } catch (e: Exception) { }
            try { rec.release() } catch (e: Exception) { }
            for (f in fx) try { f.release() } catch (e: Exception) { }
        }
        if (!captureCancel) {
            if ((!stream || voiced >= 3) && emitPiece(pcm.toByteArray(), gen)) emitted++
            handler.post {
                if (gen == discardGen && !smartRecording && chunkQueue.isEmpty() && !chunkBusy) {
                    setStatus(if (piecesThisSession == 0) "કંઈ સંભળાયું નહીં, ફરી બોલો" else "")
                }
            }
        }
    }

    private fun emitPiece(pcmBytes: ByteArray, gen: Int): Boolean {
        val f = File(cacheDir, "voice_" + System.nanoTime() + ".wav")
        try {
            f.writeBytes(wavHeader(pcmBytes.size) + pcmBytes)
        } catch (e: Exception) {
            return false
        }
        handler.post {
            if (gen != discardGen) {
                f.delete()
            } else {
                piecesThisSession++
                chunkQueue.add(f)
                pumpChunks()
            }
        }
        return true
    }

    private fun wavHeader(dataLen: Int): ByteArray {
        val rate = 16000
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + dataLen)
        b.put("WAVE".toByteArray()); b.put("fmt ".toByteArray()); b.putInt(16)
        b.putShort(1.toShort()); b.putShort(1.toShort())          // PCM, mono
        b.putInt(rate); b.putInt(rate * 2)
        b.putShort(2.toShort()); b.putShort(16.toShort())
        b.put("data".toByteArray()); b.putInt(dataLen)
        return b.array()
    }

    /** Throws away every waiting piece (cancel, or the user gave up on a failed one). */
    private fun clearChunks() {
        discardGen++
        for (f in chunkQueue) f.delete()
        chunkQueue.clear()
        chunkBusy = false
        chunkBlocked = false
    }

    private fun releaseRecorder() {
        handler.removeCallbacks(pollTask)
        captureCancel = true
        capturing = false
        smartRecording = false
        clearChunks()
    }

    private fun finishSmartRecording(send: Boolean) {
        if (!smartRecording) return
        val durationMs = System.currentTimeMillis() - smartStart
        handler.removeCallbacks(pollTask)
        capturing = false
        smartRecording = false
        smartLevel = 0
        if (!send) {
            captureCancel = true
            clearChunks()
            setStatus("")
        } else if (durationMs < 700) {
            captureCancel = true
            setStatus("બહુ ટૂંકું રેકોર્ડિંગ, ફરી બોલો")
        } else {
            setStatus("⏳ પ્રોસેસ થાય છે…")
        }
        updateMicUi()
        render()
        scheduleRefresh()
    }

    /** Sends the oldest waiting piece to Gemini (one at a time, so the text always comes out in order). */
    private fun pumpChunks() {
        if (chunkBusy || chunkBlocked || chunkQueue.isEmpty()) return
        val f = chunkQueue[0]
        val key = AppPrefs.apiKey(this)
        val model = AppPrefs.voiceModel(this)
        val prompt = VoicePrompt.build(this, prevText)
        val gen = discardGen
        chunkBusy = true
        if (!smartRecording) setStatus("⏳ પ્રોસેસ થાય છે…")
        Thread {
            val result: VoiceResult = try {
                GeminiClient.transcribe(key, model, f.readBytes(), "audio/wav", prompt)
            } catch (e: Exception) {
                VoiceResult("", "", "", GeminiClient.networkMessage(e))
            }
            handler.post { onChunkResult(f, result, gen) }
        }.start()
    }

    private fun onChunkResult(f: File, res: VoiceResult, gen: Int) {
        if (gen != discardGen) {          // cancelled while it was on its way
            f.delete()
            return
        }
        chunkBusy = false
        val err = res.error
        if (err != null) {
            chunkBlocked = true            // keep this piece (and the ones after it) until you tap retry
            setStatus(err)
            showResultBar("⚠ " + err + " (રેકોર્ડિંગ સચવાયેલું છે)", listOf(
                act("↻ ફરી મોકલો") { chunkBlocked = false; hideResultBar(); setStatus(""); pumpChunks() },
                act("✕") { clearChunks(); hideResultBar(); setStatus("") }
            ))
            return
        }
        chunkQueue.remove(f)
        f.delete()
        val raw = scriptOut(res.raw.trim())
        val clean = scriptOut(UserDict.apply(this, res.clean.trim()))
        if (clean.isNotEmpty()) {
            lastRaw = raw
            lastClean = clean
            lastUncertain = res.uncertain
            prevText = (prevText + " " + clean).takeLast(200)
            autoSwitchLanguage(res.language, clean)
            val lang = res.language
            if (AppPrefs.autoInsert(this)) {
                insertVoice(clean)
                showInsertedBar(lang, false)
            } else {
                showResultBar(
                    if (res.uncertain.isEmpty()) clean else clean + "\n⚠ ચકાસો: " + res.uncertain,
                    listOf(
                        act("✓ લખો") { insertVoice(lastClean); showInsertedBar(lang, false) },
                        act("મૂળ") { insertVoice(lastRaw); showInsertedBar(lang, true) },
                        act("✕") { hideResultBar() }
                    )
                )
            }
        }
        if (chunkQueue.isEmpty() && !smartRecording) {
            setStatus(if (clean.isEmpty() && piecesThisSession <= 1) "કંઈ સંભળાયું નહીં, ફરી બોલો" else "")
        }
        pumpChunks()
    }

    // If you speak Gujarati on the English keyboard (or the opposite), switch the keyboard to match.
    private fun autoSwitchLanguage(language: String, clean: String) {
        if (AppPrefs.isRoman(this) || AppPrefs.kbMode(this) == 3) return   // GU.EN / EN.GU: stay on the English keys
        if (clean.trim().split(Regex("\\s+")).size < 2) return
        if (language == "gu" && isEnglish()) {
            applyMode(0)
        } else if (language == "en" && !isEnglish()) {
            applyMode(2)
        }
    }

    private fun langLabel(language: String): String = when (language) {
        "gu" -> "ગુજરાતી"
        "en" -> "English"
        "hi" -> "हिन्दी"
        "mixed" -> "ગુજરાતી + English"
        else -> "ઓળખાયું"
    }

    private fun insertVoice(text: String) {
        finishGuComposing()
        if (searchMode) {
            searchBuf.append(text).append(' ')
            updateSearchUi()
            scheduleRefresh()
            return
        }
        val ic = currentInputConnection ?: return
        val t = "$text "
        ic.commitText(t, 1)
        lastInserted = t
        learnOrig = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        learnUnc = uncertainWords().map { stripWord(it) }.toSet()
        if (!isPasswordField()) Suggest.learnText(this, text)
        scheduleRefresh()
    }

    // ---------- Doubtful words: tap to select, then type or say the right word ----------
    private fun uncertainWords(): List<String> =
        lastUncertain.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun selectWordForFix(word: String) {
        val ic = currentInputConnection ?: return
        val len = lastInserted.length
        val before = if (len > 0) ic.getTextBeforeCursor(len, 0)?.toString() else null
        if (before == null || before != lastInserted) {
            setStatus("હવે બદલી શકાય નહીં")
            hideResultBar()
            return
        }
        var idx = before.indexOf(word)
        if (idx < 0) idx = before.indexOf(word, ignoreCase = true)
        if (idx < 0) { flash("શબ્દ મળ્યો નહીં, જાતે સુધારો"); return }
        val ex = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (ex == null || ex.text == null) {
            flash("આ ફીલ્ડમાં શબ્દ પસંદ ન થયો, જાતે સુધારો")
            return
        }
        val cursorAbs = ex.startOffset + ex.selectionEnd
        val start = cursorAbs - len + idx
        ic.setSelection(start, start + word.length)
        flash("શબ્દ પસંદ થયો: સાચો શબ્દ લખો અથવા બોલો")
    }

    // ---------- Learn from the user's corrections of dictated text ----------
    private var learnOrig: List<String> = emptyList()    // words of the last dictated piece, as inserted
    private var learnUnc: Set<String> = emptySet()       // words Gemini was unsure about in that piece
    private val learnTask = Runnable { learnFromEdit() }

    private fun stripWord(w: String): String =
        w.trim { !it.isLetterOrDigit() && Character.getType(it) != Character.NON_SPACING_MARK.toInt() &&
                Character.getType(it) != Character.COMBINING_SPACING_MARK.toInt() }

    private fun learnFromEdit() {
        val orig = learnOrig
        if (orig.size < 3 || searchMode || isPasswordField()) return
        val ic = currentInputConnection ?: return
        val win = (ic.getTextBeforeCursor(600, 0)?.toString() ?: "") + (ic.getTextAfterCursor(600, 0)?.toString() ?: "")
        val words = win.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val n = orig.size
        if (words.size < n) return
        var bestI = -1
        var bestMis = Int.MAX_VALUE
        var ties = 0
        for (i in 0..words.size - n) {
            var mis = 0
            for (k in 0 until n) if (words[i + k] != orig[k]) mis++
            if (mis < bestMis) { bestMis = mis; bestI = i; ties = 1 } else if (mis == bestMis) ties++
        }
        if (bestMis == 0 || bestMis > 2 || ties != 1) return    // not edited, too different, or not sure where it is
        val learnedPairs = ArrayList<String>()
        for (k in 0 until n) {
            val a = stripWord(orig[k])
            val b = stripWord(words[bestI + k])
            if (a == b || a.length < 2 || b.length < 2) continue
            val trusted = learnUnc.any { it.equals(a, ignoreCase = true) }
            if (UserDict.learn(this, a, b, trusted)) learnedPairs.add("$a → $b")
        }
        learnOrig = emptyList()
        if (learnedPairs.isNotEmpty()) flash("શીખ્યું: " + learnedPairs.joinToString(", "))
    }

    // Replace the text we inserted last (only if the cursor is still right after it)
    private fun replaceLast(newText: String): Boolean {
        val ic = currentInputConnection ?: return false
        val len = lastInserted.length
        if (len == 0) return false
        val before = ic.getTextBeforeCursor(len, 0)?.toString()
        if (before != lastInserted) {
            setStatus("હવે બદલી શકાય નહીં")
            hideResultBar()
            return false
        }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(len, 0)
        val t = if (newText.isEmpty()) "" else "$newText "
        if (t.isNotEmpty()) ic.commitText(t, 1)
        ic.endBatchEdit()
        lastInserted = t
        scheduleRefresh()
        return true
    }

    private fun act(label: String, f: () -> Unit): Pair<String, () -> Unit> = Pair(label, f)

    private fun showInsertedBar(language: String, isRaw: Boolean) {
        val unc = uncertainWords()
        val msg = if (isRaw) {
            "મૂળ લખાણ મૂક્યું"
        } else if (unc.isEmpty()) {
            "✓ " + langLabel(language)
        } else {
            "✓ " + langLabel(language) + "\nટેપ કરી સુધારો"
        }
        val actions = ArrayList<Pair<String, () -> Unit>>()
        if (!isRaw) {
            for (w in unc.take(2)) {
                val shown = if (w.length > 9) w.take(8) + "…" else w
                actions.add(act("⚠ " + shown) { selectWordForFix(w) })
            }
        }
        if (isRaw) {
            actions.add(act("✨ સાફ") { if (replaceLast(lastClean)) showInsertedBar(language, false) })
        } else {
            actions.add(act("↩ મૂળ") { if (replaceLast(lastRaw)) showInsertedBar(language, true) })
        }
        actions.add(act("✕ કાઢો") { if (replaceLast("")) hideResultBar() })
        showResultBar(msg, actions)
    }

    private fun hideResultBar() {
        if (::resultBar.isInitialized) resultBar.visibility = View.GONE
    }

    private fun showResultBar(message: String, actions: List<Pair<String, () -> Unit>>) {
        if (!::resultBar.isInitialized || searchMode) return
        resultBar.removeAllViews()
        resultBar.addView(TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(Color.parseColor("#0F172A"))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        for ((label, action) in actions) {
            resultBar.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(Color.WHITE)
                background = bg(Color.parseColor(if (label.startsWith("⚠")) "#EA580C" else "#2563EB"), 16)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(6), 0, 0, 0) }
                setOnClickListener { action() }
            })
        }
        resultBar.visibility = View.VISIBLE
    }

    private fun circleButton(label: String, sizeDp: Int, colorHex: String, startMarginDp: Int = 0, onTap: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = (sizeDp / 3).toFloat()
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = ovalBg(Color.parseColor(colorHex))
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
                setMargins(dp(startMarginDp), 0, 0, 0)
            }
            setOnClickListener { onTap() }
        }
    }

    // Full-width recording panel: timer + live level bars + cancel / done
    private fun showVoicePanel() {
        keysArea.removeAllViews()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = bg(Color.parseColor("#0F172A"), 20)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minimumHeight = dp(250)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
        }
        panel.addView(TextView(this).apply {
            text = "બોલો… ગુજરાતી, English કે મિશ્ર"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
        })
        val timer = TextView(this).apply {
            text = "0:00"
            textSize = 30f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        timerText = timer
        panel.addView(timer)

        val wave = WaveView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { setMargins(0, dp(6), 0, dp(10)) }
        }
        waveView = wave
        panel.addView(wave)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        row.addView(circleButton("✕", 52, "#334155") { finishSmartRecording(false) })
        row.addView(circleButton("✓", 72, "#22C55E", 28) { finishSmartRecording(true) })
        panel.addView(row)

        panel.addView(TextView(this).apply {
            text = "પૂરું થાય ત્યારે ✓ દબાવો  •  રદ કરવા ✕"
            textSize = 12f
            setTextColor(Color.parseColor("#64748B"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        keysArea.addView(panel)
    }

    override fun onDestroy() {
        clipMgr?.removePrimaryClipChangedListener(clipListener)
        handler.removeCallbacks(hideClipTask)
        continuous = false
        handler.removeCallbacks(restartTask)
        recognizer?.destroy()
        recognizer = null
        releaseRecorder()
        keepScreenAwake(false)
        unmuteBeepNow()
        Suggest.save(this)
        super.onDestroy()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        continuous = false
        handler.removeCallbacks(restartTask)
        recognizer?.cancel()
        listening = false
        if (smartRecording) finishSmartRecording(false)
        finishGuComposing()
        if (searchMode) closeSearch()
        hideResultBar()
        hideClipBar(markHandled = false)
        updateMicUi()
        unmuteBeepNow()
        Suggest.save(this)
        setStatus("")
        repeatTask?.let { handler.removeCallbacks(it) }
        repeatTask = null
    }
}


/** Simple animated level bars shown while recording. */
private class WaveView(ctx: Context) : View(ctx) {
    private val levels = FloatArray(32)
    private var idx = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeCap = Paint.Cap.ROUND
    }

    fun push(v: Float) {
        levels[idx % levels.size] = v
        idx++
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = levels.size
        val w = width.toFloat()
        val h = height.toFloat()
        val slot = w / n
        paint.strokeWidth = slot * 0.5f
        for (i in 0 until n) {
            val lv = levels[(idx + i) % n]
            val barH = h * 0.12f + h * 0.88f * lv
            val x = slot * i + slot / 2f
            canvas.drawLine(x, h / 2f - barH / 2f, x, h / 2f + barH / 2f, paint)
        }
    }
}


/** Standard microphone icon (capsule + holder + stem + base) drawn on a round button. */
private class MicButton(ctx: Context) : View(ctx) {
    var recording = false
        set(value) {
            field = value
            invalidate()
        }

    private val circle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        val u = size / 44f
        val cx = width / 2f
        val cy = height / 2f
        circle.color = Color.parseColor(if (recording) "#EF4444" else "#2563EB")
        canvas.drawCircle(cx, cy, size / 2f, circle)

        if (recording) {
            // stop square
            val r = RectF(cx - 7f * u, cy - 7f * u, cx + 7f * u, cy + 7f * u)
            canvas.drawRoundRect(r, 2.5f * u, 2.5f * u, fill)
        } else {
            val top = cy - 22f * u
            // capsule
            val capsule = RectF(cx - 5f * u, top + 9f * u, cx + 5f * u, top + 27f * u)
            canvas.drawRoundRect(capsule, 5f * u, 5f * u, fill)
            // U-shaped holder, stem and base
            stroke.strokeWidth = 2.2f * u
            val arc = RectF(cx - 9f * u, top + 13f * u, cx + 9f * u, top + 31f * u)
            canvas.drawArc(arc, 0f, 180f, false, stroke)
            canvas.drawLine(cx, top + 31f * u, cx, top + 35f * u, stroke)
            canvas.drawLine(cx - 4.5f * u, top + 35f * u, cx + 4.5f * u, top + 35f * u, stroke)
        }
    }
}
