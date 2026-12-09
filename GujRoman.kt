package com.example.gujkeyboard

/**
 * Writes Gujarati script in English letters, the way people type it in chats:
 *   "કેમ છો?"  ->  "kem chho?"
 *   "આજે meeting છે"  ->  "aaje meeting chhe"
 * English (Latin) text is left exactly as it is.
 * Used when the setting "English અક્ષરમાં ગુજરાતી" is on.
 */
object GujRoman {

    private val independentVowels = mapOf(
        'અ' to "a", 'આ' to "aa", 'ઇ' to "i", 'ઈ' to "i", 'ઉ' to "u", 'ઊ' to "u",
        'ઋ' to "ru", 'એ' to "e", 'ઐ' to "ai", 'ઓ' to "o", 'ઔ' to "au", 'ઍ' to "e", 'ઑ' to "o"
    )

    private val matras = mapOf(
        'ા' to "aa", 'િ' to "i", 'ી' to "i", 'ુ' to "u", 'ૂ' to "u", 'ૃ' to "ru",
        'ે' to "e", 'ૈ' to "ai", 'ો' to "o", 'ૌ' to "au", 'ૅ' to "e", 'ૉ' to "o"
    )

    private val consonants = mapOf(
        'ક' to "k", 'ખ' to "kh", 'ગ' to "g", 'ઘ' to "gh", 'ઙ' to "ng",
        'ચ' to "ch", 'છ' to "chh", 'જ' to "j", 'ઝ' to "jh", 'ઞ' to "ny",
        'ટ' to "t", 'ઠ' to "th", 'ડ' to "d", 'ઢ' to "dh", 'ણ' to "n",
        'ત' to "t", 'થ' to "th", 'દ' to "d", 'ધ' to "dh", 'ન' to "n",
        'પ' to "p", 'ફ' to "f", 'બ' to "b", 'ભ' to "bh", 'મ' to "m",
        'ય' to "y", 'ર' to "r", 'લ' to "l", 'ળ' to "l", 'વ' to "v",
        'શ' to "sh", 'ષ' to "sh", 'સ' to "s", 'હ' to "h"
    )

    // Words where the rules above give an unusual spelling
    private val overrides = mapOf(
        "નમસ્તે" to "namaste", "કૃષ્ણ" to "krishna", "ગુજરાતી" to "gujarati", "ગુજરાત" to "gujarat",
        "ભારત" to "bharat", "રૂપિયા" to "rupiya", "ધન્યવાદ" to "dhanyavad", "આભાર" to "aabhar"
    )

    private const val VIRAMA = '\u0ACD'      // ્
    private const val ANUSVARA = '\u0A82'    // ં
    private const val CANDRABINDU = '\u0A81' // ઁ
    private const val VISARGA = '\u0A83'     // ઃ
    private const val NUKTA = '\u0ABC'       // ઼

    /** One syllable-like unit: consonant + vowel sign (or the hidden "a"). */
    private class Syl(
        var c: String,
        var v: String,
        var inherent: Boolean
    ) {
        var halant = false      // consonant joined to the next one (no vowel)
        var keep = inherent     // keep the hidden "a"?
        var nasal = false
        var visarga = false
    }

    private fun isGu(ch: Char) = ch in '\u0A80'..'\u0AFF'

    fun hasGujarati(text: String): Boolean = text.any { isGu(it) }

    fun convert(text: String): String {
        if (!hasGujarati(text)) return text
        val out = StringBuilder()
        var i = 0
        val n = text.length
        while (i < n) {
            if (isGu(text[i])) {
                var j = i
                while (j < n && isGu(text[j])) j++
                out.append(convertWord(text.substring(i, j)))
                i = j
            } else {
                out.append(text[i])
                i++
            }
        }
        return out.toString()
    }

    private fun convertWord(w: String): String {
        overrides[w]?.let { return it }
        val units = ArrayList<Syl>()
        var i = 0
        val n = w.length
        while (i < n) {
            val ch = w[i]
            val last = units.lastOrNull()
            when {
                // જ્ઞ  ->  gy
                ch == 'જ' && i + 2 < n && w[i + 1] == VIRAMA && w[i + 2] == 'ઞ' -> {
                    units.add(Syl("gy", "", true))
                    i += 3
                    continue
                }
                independentVowels.containsKey(ch) -> units.add(Syl("", independentVowels.getValue(ch), false))
                consonants.containsKey(ch) -> units.add(Syl(consonants.getValue(ch), "", true))
                matras.containsKey(ch) -> {
                    if (last != null && last.inherent) {
                        last.v = matras.getValue(ch)
                        last.inherent = false
                        last.keep = false
                    }
                }
                ch == VIRAMA -> {
                    if (last != null && last.inherent) {
                        last.halant = true
                        last.inherent = false
                        last.keep = false
                    }
                }
                ch == ANUSVARA || ch == CANDRABINDU -> if (last != null) last.nasal = true
                ch == VISARGA -> if (last != null) last.visarga = true
                ch == NUKTA -> {}
                ch in '\u0AE6'..'\u0AEF' -> units.add(Syl(('0' + (ch - '\u0AE6')).toString(), "", false))
                ch == 'ૐ' -> units.add(Syl("om", "", false))
                else -> {}
            }
            i++
        }

        applySchwaDeletion(units)

        val sb = StringBuilder()
        for ((idx, u) in units.withIndex()) {
            sb.append(u.c)
            if (u.v.isNotEmpty()) sb.append(u.v) else if (u.inherent && u.keep) sb.append('a')
            if (u.nasal && idx < units.size - 1) {
                // word-final nasal is dropped (હું -> hu, છું -> chhu); inside a word: m before p/b/m, else n
                val next = units[idx + 1].c
                sb.append(if (next.startsWith("p") || next.startsWith("b") || next.startsWith("m")) "m" else "n")
            }
            if (u.visarga) sb.append('h')
        }
        return sb.toString()
    }

    /**
     * Gujarati drops the hidden "a" at the end of a word (કામ = kaam, not kaama)
     * and often in the middle (કરવું = karvu, છોકરો = chhokro).
     */
    private fun applySchwaDeletion(units: ArrayList<Syl>) {
        val m = units.size
        if (m == 0) return
        var lastIdx = m - 1
        while (lastIdx > 0 && units[lastIdx].halant) lastIdx--
        if (units[lastIdx].inherent) units[lastIdx].keep = false

        fun nextHasVowel(i: Int): Boolean {
            var j = i + 1
            while (j < m && units[j].halant) j++
            return j < m && (units[j].v.isNotEmpty() || units[j].keep)
        }

        for (i in lastIdx - 1 downTo 1) {
            val u = units[i]
            if (!u.inherent || u.halant) continue
            val prev = units[i - 1]
            val prevHasVowel = !prev.halant && (prev.v.isNotEmpty() || prev.inherent)
            if (prevHasVowel && nextHasVowel(i)) u.keep = false
        }
    }
}
