package com.example.gujkeyboard

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class KeyboardService : InputMethodService() {

    private enum class Page { GU_MAIN, GU_MORE, EN }

    private var page = Page.GU_MAIN
    private var shift = false

    private lateinit var root: LinearLayout
    private lateinit var keysArea: LinearLayout
    private lateinit var langPill: TextView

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

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        val mic = TextView(this).apply {
            text = "🎤"
            textSize = 20f
            gravity = Gravity.CENTER
            background = bg(Color.parseColor("#FEE2E2"))
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(38))
            setOnClickListener {
                Toast.makeText(
                    this@KeyboardService,
                    "માઇક સ્ટેજ 2 માં ચાલુ થશે",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        strip.addView(langPill)
        strip.addView(spacer)
        strip.addView(mic)

        keysArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        root.addView(strip)
        root.addView(keysArea)

        render()
        return root
    }

    private fun toggleLanguage() {
        page = if (page == Page.EN) Page.GU_MAIN else Page.EN
        shift = false
        render()
    }

    private fun addRow(chars: List<String>, shiftable: Boolean = false, leading: View? = null, trailing: View? = null) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        leading?.let { row.addView(it) }
        chars.forEach { ch ->
            val shown = if (shiftable && shift) ch.uppercase() else ch
            row.addView(makeKey(shown) {
                commit(shown)
                if (shift && page == Page.EN) {
                    shift = false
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
        langPill.text = if (page == Page.EN) "English" else "ગુજરાતી"

        when (page) {
            Page.GU_MAIN -> guMain.forEach { addRow(it) }
            Page.GU_MORE -> guMore.forEach { addRow(it) }
            Page.EN -> {
                addRow(enRows[0])
                addRow(enRows[1], shiftable = true)
                addRow(enRows[2], shiftable = true)
                val shiftKey = fnKey(if (shift) "⬆" else "⇧", 1.5f) {
                    shift = !shift
                    render()
                }
                addRow(enRows[3], shiftable = true, leading = shiftKey, trailing = deleteKey(1.5f))
            }
        }

        // Bottom row
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        when (page) {
            Page.GU_MAIN -> bottom.addView(fnKey("અ ૧ ?", 1.5f) { page = Page.GU_MORE; render() })
            Page.GU_MORE -> bottom.addView(fnKey("ક ખ", 1.5f) { page = Page.GU_MAIN; render() })
            Page.EN -> bottom.addView(fnKey(",", 1f) { commit(",") })
        }

        bottom.addView(fnKey("🌐", 1f) { toggleLanguage() })
        bottom.addView(makeKey(if (page == Page.EN) "Space" else "સ્પેસ", 4f, textSp = 14f) { commit(" ") })

        if (page == Page.EN) bottom.addView(fnKey(".", 1f) { commit(".") })
        if (page != Page.EN) bottom.addView(deleteKey(1.3f))

        bottom.addView(
            makeKey("↵", 1.5f, Color.parseColor("#2563EB"), Color.WHITE, 18f) { pressEnter() }
        )
        keysArea.addView(bottom)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        repeatTask?.let { handler.removeCallbacks(it) }
        repeatTask = null
    }
}
