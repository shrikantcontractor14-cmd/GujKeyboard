package com.example.gujkeyboard

import android.Manifest
import android.app.Activity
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
            text = "સ્ટેજ 2: ટાઇપિંગ + માઇક (બોલેલું લખાણ)\n\n" +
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
