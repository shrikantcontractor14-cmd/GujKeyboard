package com.example.gujkeyboard

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.*

class MainActivity : Activity() {

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }

        layout.addView(TextView(this).apply {
            text = "ગુજરાતી Voice Keyboard"
            textSize = 22f
        })

        layout.addView(TextView(this).apply {
            text = "સ્ટેજ 2: ટાઇપિંગ + લાંબું માઇક + મારો શબ્દકોશ\n\n" +
                    "1) પહેલું બટન દબાવી આ કીબોર્ડ ચાલુ (ON) કરો.\n" +
                    "2) બીજું બટન દબાવી આ કીબોર્ડ પસંદ કરો.\n" +
                    "3) ત્રીજું બટન દબાવી માઇકની પરવાનગી આપો.\n" +
                    "4) નીચેના બોક્સમાં ટેપ કરી કીબોર્ડનું 🎤 દબાવો અને બોલો."
            textSize = 15f
            setPadding(0, dp(10), 0, dp(10))
        })

        layout.addView(Button(this).apply {
            text = "1. કીબોર્ડ ચાલુ કરો"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }
        })

        layout.addView(Button(this).apply {
            text = "2. કીબોર્ડ પસંદ કરો"
            setOnClickListener {
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        })

        layout.addView(Button(this).apply {
            text = "3. માઇકની પરવાનગી આપો"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this@MainActivity, "પરવાનગી પહેલેથી મળેલી છે ✓", Toast.LENGTH_SHORT).show()
                } else {
                    startActivity(Intent(this@MainActivity, PermissionActivity::class.java))
                }
            }
        })

        layout.addView(TextView(this).apply {
            text = "મારો શબ્દકોશ: દરેક લાઇનમાં એક એન્ટ્રી, ફોર્મેટ  ખોટું = સાચું.\n" +
                    "માઇક જે ખોટી રીતે લખે તે અહીં સાચા સ્પેલિંગ સાથે લખો. ફક્ત એક શબ્દ લખશો તો એ શબ્દ ઓળખવામાં માઇકને મદદ મળશે."
            textSize = 14f
            setPadding(0, dp(18), 0, dp(6))
        })

        val dictBox = EditText(this).apply {
            setText(UserDict.load(this@MainActivity))
            hint = "દા.ત.\nશ્રીકાન્ત = શ્રીકાંત\nકોન્ટ્રેક્ટર = કોન્ટ્રાક્ટર"
            minLines = 4
            gravity = android.view.Gravity.TOP
            textSize = 16f
        }
        layout.addView(dictBox)

        layout.addView(Button(this).apply {
            text = "શબ્દકોશ સેવ કરો"
            setOnClickListener {
                UserDict.save(this@MainActivity, dictBox.text.toString())
                Toast.makeText(this@MainActivity, "સેવ થયું ✓", Toast.LENGTH_SHORT).show()
            }
        })

        layout.addView(EditText(this).apply {
            hint = "અહીં ટાઇપ કરી કે બોલીને ટેસ્ટ કરો..."
            minLines = 4
            gravity = android.view.Gravity.TOP
            textSize = 18f
        })

        setContentView(ScrollView(this).apply { addView(layout) })
    }
}

/** Small invisible screen used only to ask for the microphone permission. */
class PermissionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        finish()
    }
}


/** Personal dictionary: "wrong = right" lines stored on the phone. */
object UserDict {
    private const val PREFS = "userdict"
    private const val KEY = "text"

    fun load(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun save(ctx: Context, text: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, text).apply()
    }

    private fun parse(ctx: Context): List<Pair<String, String?>> {
        val out = ArrayList<Pair<String, String?>>()
        for (raw in load(ctx).lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val idx = line.indexOf('=')
            if (idx > 0) {
                out.add(Pair(line.substring(0, idx).trim(), line.substring(idx + 1).trim()))
            } else {
                out.add(Pair(line, null))
            }
        }
        return out
    }

    /** Replace wrong spellings with the preferred ones (match must start at a word start). */
    fun apply(ctx: Context, input: String): String {
        var result = input
        for ((wrong, right) in parse(ctx)) {
            if (right.isNullOrEmpty() || wrong.isEmpty()) continue
            val rx = Regex("(?<![\\p{L}\\p{M}\\p{N}])" + Regex.escape(wrong), RegexOption.IGNORE_CASE)
            result = rx.replace(result, Regex.escapeReplacement(right))
        }
        return result
    }

    /** Preferred words, used as hints for the speech recogniser. */
    fun biasWords(ctx: Context): ArrayList<String> {
        val set = LinkedHashSet<String>()
        for ((wrong, right) in parse(ctx)) {
            set.add(if (right.isNullOrEmpty()) wrong else right)
        }
        return ArrayList(set.take(100))
    }
}
