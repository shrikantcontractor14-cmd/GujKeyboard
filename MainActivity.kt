package com.example.gujkeyboard

import android.app.Activity
import android.content.Intent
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
            text = "સ્ટેજ 1: ટાઇપિંગ કીબોર્ડ (ગુજરાતી + English)\n\n" +
                    "1) નીચેનું પહેલું બટન દબાવી લિસ્ટમાં આ કીબોર્ડ ચાલુ (ON) કરો.\n" +
                    "2) બીજું બટન દબાવી આ કીબોર્ડ પસંદ કરો.\n" +
                    "3) નીચેના બોક્સમાં ટાઇપ કરી ચકાસો."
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

        layout.addView(EditText(this).apply {
            hint = "અહીં ટાઇપ કરી ટેસ્ટ કરો..."
            minLines = 4
            gravity = android.view.Gravity.TOP
            textSize = 18f
        })

        setContentView(ScrollView(this).apply { addView(layout) })
    }
}
