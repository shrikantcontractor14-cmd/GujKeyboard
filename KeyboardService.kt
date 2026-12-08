package com.example.gujkeyboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView

class KeyboardService : InputMethodService() {

    private enum class Page { GU_MAIN, GU_MORE, EN, SYM }
    private enum class Shift { OFF, ONCE, LOCK }

    private var page = Page.GU_MAIN
    private var shiftState = Shift.OFF      // OFF = small letters, ONCE = next letter capital, LOCK = CAPS LOCK
    private var lastShiftTap = 0L
    private var symReturn = Page.EN         // which page to return to from symbols
    private val shift: Boolean get() = shiftState != Shift.OFF

    private lateinit var root: LinearLayout
    private lateinit var keysArea: LinearLayout
    private lateinit var langPill: TextView
    private lateinit var micBtn: TextView
    private lateinit var statusText: TextView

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

    private fun bg(color: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(8).toFloat()
    }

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
            layoutParams = LinearLayout.LayoutParams(0, dp(46), weight).apply {
                setMargins(dp(2), dp(3), dp(2), dp(3))
            }
            isClickable = true
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> v.alpha = 0.55f
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.alpha = 1f
                }
                false
            }
            setOnClickListener { onTap() }
        }
    }

    private fun commit(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun deleteOne() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private fun pressEnter() {
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noEnterAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    // ---------- Build UI ----------
    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#DFE5EC"))
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }

        // Top strip: language pill + mic placeholder
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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

        micBtn = TextView(this).apply {
            text = "🎤"
            textSize = 20f
            gravity = Gravity.CENTER
            background = bg(Color.parseColor("#FEE2E2"))
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(38))
            setOnClickListener { onMicTapped() }
        }

        strip.addView(langPill)
        strip.addView(statusText)
        strip.addView(micBtn)

        keysArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        root.addView(strip)
        root.addView(keysArea)

        render()
        return root
    }

    private fun isEnglish() = page == Page.EN || (page == Page.SYM && symReturn == Page.EN)

    private fun toggleLanguage() {
        page = if (isEnglish()) Page.GU_MAIN else Page.EN
        shiftState = Shift.OFF
        render()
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
                commit(shown)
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

    private fun deleteKey(weight: Float): TextView {
        val key = makeKey("⌫", weight, Color.parseColor("#CBD5E1"), textSp = 18f) {}
        key.setOnClickListener(null)
        key.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.alpha = 0.55f
                    deleteOne()
                    val task = object : Runnable {
                        override fun run() {
                            deleteOne()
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
                }
            }
            true
        }
        return key
    }

    private fun render() {
        keysArea.removeAllViews()
        langPill.text = if (isEnglish()) "English" else "ગુજરાતી"

        when (page) {
            Page.GU_MAIN -> guMain.forEach { addRow(it) }
            Page.GU_MORE -> guMore.forEach { addRow(it) }
            Page.SYM -> symRows.forEach { addRow(it) }
            Page.EN -> {
                addRow(enRows[0])
                addRow(enRows[1], shiftable = true)
                addRow(enRows[2], shiftable = true)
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
        bottom.addView(makeKey(if (isEnglish()) "Space" else "સ્પેસ", 3.5f, textSp = 14f) { commit(" ") })

        if (page == Page.EN || page == Page.SYM) bottom.addView(fnKey(".", 1f) { commit(".") })
        if (page != Page.EN) bottom.addView(deleteKey(1.3f))

        bottom.addView(
            makeKey("↵", 1.5f, Color.parseColor("#2563EB"), Color.WHITE, 18f) { pressEnter() }
        )
        keysArea.addView(bottom)
    }


    // ---------- Voice (continuous dictation + personal dictionary) ----------
    private fun updateMicUi() {
        if (!::micBtn.isInitialized) return
        val on = continuous
        micBtn.text = if (on) "⏹" else "🎤"
        micBtn.setTextColor(if (on) Color.WHITE else Color.BLACK)
        micBtn.background = bg(Color.parseColor(if (on) "#EF4444" else "#FEE2E2"))
    }

    private fun setStatus(msg: String) {
        if (::statusText.isInitialized) statusText.text = msg
    }

    private fun onMicTapped() {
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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (isEnglish()) "en-IN" else "gu-IN")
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
            if (silentCycles >= 3) {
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
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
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
                commit(UserDict.apply(this@KeyboardService, text) + " ")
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

    override fun onDestroy() {
        continuous = false
        handler.removeCallbacks(restartTask)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        continuous = false
        handler.removeCallbacks(restartTask)
        recognizer?.cancel()
        listening = false
        updateMicUi()
        setStatus("")
        repeatTask?.let { handler.removeCallbacks(it) }
        repeatTask = null
    }
}
