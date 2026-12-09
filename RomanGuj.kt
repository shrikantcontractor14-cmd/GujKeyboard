package com.example.gujkeyboard

/**
 * Roman Gujarati -> Gujarati script transliteration used by EN.GU mode.
 * The converter is intentionally deterministic and offline. It keeps English
 * punctuation/spaces and supports common Gujarati chat spellings.
 */
object RomanGuj {
    private const val VIRAMA = '\u0ACD'

    private val common = mapOf(
        "kirti" to "કીર્તિ",
        "kem" to "કેમ",
        "chho" to "છો",
        "chhe" to "છે",
        "chhu" to "છું",
        "hu" to "હું",
        "tame" to "તમે",
        "mane" to "મને",
        "maru" to "મારું",
        "મaru" to "મારું",
        "gujarati" to "ગુજરાતી",
        "gujarat" to "ગુજરાત",
        "bharat" to "ભારત",
        "aaje" to "આજે",
        "kaale" to "કાલે",
        "saras" to "સરસ",
        "majama" to "મજામાં",
        "maja" to "મજા",
        "namaste" to "નમસ્તે",
        "aabhar" to "આભાર",
        "dhanyavaad" to "ધન્યવાદ",
        "shukriya" to "શુક્રિયા",
        "shree" to "શ્રી",
        "sri" to "શ્રી",
        "krishna" to "કૃષ્ણ",
        "ram" to "રામ",
        "jay" to "જય",
        "ha" to "હા",
        "na" to "ના",
        "nahi" to "નહીં",
        "haan" to "હા",
        "pan" to "પણ",
        "ane" to "અને",
        "athva" to "અથવા",
        "karvu" to "કરવું",
        "karjo" to "કરજો",
        "aavjo" to "આવજો",
        "aavjo" to "આવજો"
    )

    private val vowels = linkedMapOf(
        "aa" to "ા", "ee" to "ી", "ii" to "ી", "oo" to "ૂ",
        "ai" to "ૈ", "au" to "ૌ", "a" to "", "i" to "િ",
        "u" to "ુ", "e" to "ે", "o" to "ો"
    )
    private val independentVowels = mapOf(
        "aa" to "આ", "ee" to "ઈ", "ii" to "ઈ", "oo" to "ઊ",
        "ai" to "ઐ", "au" to "ઔ", "a" to "અ", "i" to "ઇ",
        "u" to "ઉ", "e" to "એ", "o" to "ઓ"
    )
    private val consonants = linkedMapOf(
        "chh" to "છ", "sh" to "શ", "kh" to "ખ", "gh" to "ઘ",
        "ch" to "ચ", "jh" to "ઝ", "th" to "થ", "dh" to "ધ",
        "ph" to "ફ", "bh" to "ભ", "ng" to "ઙ", "ny" to "ઞ",
        "k" to "ક", "g" to "ગ", "c" to "ક", "j" to "જ",
        "T" to "ટ", "Th" to "ઠ", "D" to "ડ", "Dh" to "ઢ",
        "N" to "ણ", "t" to "ત", "d" to "દ", "n" to "ન",
        "p" to "પ", "f" to "ફ", "b" to "બ", "m" to "મ",
        "y" to "ય", "r" to "ર", "l" to "લ", "L" to "ળ",
        "v" to "વ", "w" to "વ", "s" to "સ", "h" to "હ",
        "q" to "ક", "x" to "ક્ષ"
    )

    fun convert(text: String): String {
        if (text.isEmpty()) return text
        val out = StringBuilder()
        val word = StringBuilder()
        fun flushWord() {
            if (word.isNotEmpty()) {
                val raw = word.toString()
                out.append(common[raw.lowercase()] ?: transliterateWord(raw))
                word.setLength(0)
            }
        }
        for (ch in text) {
            if (ch.isLetter() && ch.code < 128) {
                word.append(ch)
            } else {
                flushWord()
                out.append(ch)
            }
        }
        flushWord()
        return out.toString()
    }

    private fun transliterateWord(word: String): String {
        val out = StringBuilder()
        var i = 0
        var previousWasConsonant = false
        while (i < word.length) {
            val consonant = consonants.keys.firstOrNull { word.startsWith(it, i) }
            if (consonant != null) {
                if (previousWasConsonant) out.append(VIRAMA)
                out.append(consonants.getValue(consonant))
                i += consonant.length
                val vowel = vowels.keys.firstOrNull { word.startsWith(it, i) }
                if (vowel != null) {
                    out.append(vowels.getValue(vowel))
                    i += vowel.length
                    previousWasConsonant = false
                } else {
                    previousWasConsonant = true
                }
                continue
            }
            val vowel = vowels.keys.firstOrNull { word.startsWith(it, i) }
            if (vowel != null) {
                if (previousWasConsonant) {
                    out.append(vowels.getValue(vowel))
                } else {
                    out.append(independentVowels[vowel])
                }
                i += vowel.length
                previousWasConsonant = false
                continue
            }
            // Unknown Latin sequences are preserved instead of silently discarded.
            out.append(word[i])
            i++
            previousWasConsonant = false
        }
        return out.toString()
    }

    fun variants(gujarati: String): List<String> = listOf(gujarati)
}
