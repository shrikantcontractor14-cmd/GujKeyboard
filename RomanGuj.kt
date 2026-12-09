package com.example.gujkeyboard

/**
 * Phonetic typing: English letters  ->  Gujarati script.   kem -> કેમ,  tame -> તમે,  chhe -> છે
 * Used by the EN.GU keyboard mode.
 *
 * Simple rules:
 *   a = (hidden a)   aa = ા   i = િ   ee = ી   u = ુ   oo = ૂ   e = ે   ai = ૈ   o = ો   au = ૌ
 *   word-final "a" -> ા,  word-final "i" -> ી   (kya -> ક્યા, mari -> મરી)
 *   kh gh ch chh jh th dh ph bh sh ksh are single letters
 *   r / y after a consonant join it (pr, kr, tr, ky, ty ...), also tt, dd, st, sp, kt ...
 *   n / m before another consonant become anusvara (sangit -> સંગિત, kampni -> કંપની)
 * The suggestion bar offers variants (ં, ણ, ળ, ટ ઠ ડ ઢ, ી ૂ) for anything the rules cannot guess.
 */
object RomanGuj {

    private class Tok(val kind: Char, val roman: String, val guj: String)   // 'C' consonant, 'V' vowel, 'X' other

    private val cons3 = mapOf("chh" to "છ", "ksh" to "ક્ષ")
    private val cons2 = mapOf(
        "ch" to "ચ", "kh" to "ખ", "gh" to "ઘ", "jh" to "ઝ", "th" to "થ",
        "dh" to "ધ", "ph" to "ફ", "bh" to "ભ", "sh" to "શ"
    )
    private val cons1 = mapOf(
        'k' to "ક", 'q' to "ક", 'c' to "ક", 'g' to "ગ", 'j' to "જ", 'z' to "ઝ",
        't' to "ત", 'd' to "દ", 'n' to "ન", 'p' to "પ", 'f' to "ફ", 'b' to "બ",
        'm' to "મ", 'y' to "ય", 'r' to "ર", 'l' to "લ", 'v' to "વ", 'w' to "વ",
        's' to "સ", 'h' to "હ", 'x' to "ક્ષ"
    )
    private val vowelSet = setOf("aa", "ee", "ii", "oo", "uu", "ai", "au", "a", "e", "i", "o", "u")

    private val indep = mapOf(
        "a" to "અ", "aa" to "આ", "i" to "ઇ", "ii" to "ઈ", "ee" to "ઈ", "u" to "ઉ", "uu" to "ઊ", "oo" to "ઊ",
        "e" to "એ", "ai" to "ઐ", "o" to "ઓ", "au" to "ઔ"
    )
    private val matra = mapOf(
        "a" to "", "aa" to "ા", "i" to "િ", "ii" to "ી", "ee" to "ી", "u" to "ુ", "uu" to "ૂ", "oo" to "ૂ",
        "e" to "ે", "ai" to "ૈ", "o" to "ો", "au" to "ૌ"
    )

    private val gemRoots = setOf("k", "g", "ch", "j", "t", "d", "p", "b", "m", "n", "l", "s", "th", "dh")
    private val pairs = setOf("st", "sth", "sk", "sp", "kt", "tm", "dm", "hm")

    private fun tokenize(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c !in 'a'..'z') {
                out.add(Tok('X', c.toString(), c.toString()))
                i++
                continue
            }
            var done = false
            for (len in 3 downTo 1) {
                if (i + len > s.length) continue
                val k = s.substring(i, i + len)
                val cg = when (len) {
                    3 -> cons3[k]
                    2 -> cons2[k]
                    else -> cons1[k[0]]
                }
                if (cg != null) {
                    out.add(Tok('C', k, cg))
                    i += len
                    done = true
                    break
                }
                if (k in vowelSet) {
                    out.add(Tok('V', k, k))
                    i += len
                    done = true
                    break
                }
            }
            if (!done) {
                out.add(Tok('X', c.toString(), c.toString()))
                i++
            }
        }
        return out
    }

    private fun conjunct(prev: String, cur: String): Boolean {
        if (prev == cur && prev in gemRoots) return true
        if ((cur == "r" || cur == "y") && prev != "h" && prev != "r" && prev != "y") return true
        return (prev + cur) in pairs
    }

    fun convert(buf: String): String {
        val t = tokenize(buf.lowercase())
        val sb = StringBuilder()
        var open = false          // last consonant still waiting for its vowel
        var prev = ""
        var afterVowel = false
        for ((i, tk) in t.withIndex()) {
            val isLast = i == t.size - 1
            when (tk.kind) {
                'V' -> {
                    if (open) {
                        var key = tk.roman
                        if (isLast && key == "a") key = "aa"
                        else if (isLast && key == "i") key = "ii"
                        sb.append(matra[key] ?: "")
                        open = false
                    } else {
                        sb.append(indep[tk.roman] ?: "")
                    }
                    afterVowel = true
                }
                'C' -> {
                    val next = if (i + 1 < t.size && t[i + 1].kind == 'C') t[i + 1].roman else null
                    val nasal = !open && afterVowel && next != null &&
                            ((tk.roman == "n" && next != "n" && next != "y" && next != "h") ||
                                    (tk.roman == "m" && (next[0] == 'p' || next[0] == 'b')))
                    if (nasal) {
                        sb.append('ં')
                        open = false
                        afterVowel = false
                    } else {
                        if (open && conjunct(prev, tk.roman)) sb.append('્')
                        sb.append(tk.guj)
                        open = true
                        prev = tk.roman
                        afterVowel = false
                    }
                }
                else -> {
                    sb.append(tk.guj)
                    open = false
                    afterVowel = false
                }
            }
        }
        return sb.toString()
    }

    /** Other spellings to offer in the suggestion bar. */
    fun variants(g: String): List<String> {
        val out = LinkedHashSet<String>()
        if (g.isNotEmpty() && g.last() in "ાિીુૂેૈોૌ") out.add(g + "ં")
        if ('ન' in g) out.add(g.replace('ન', 'ણ'))
        if ('લ' in g) out.add(g.replace('લ', 'ળ'))
        if (g.any { it in "તથદધ" }) {
            out.add(g.map { when (it) { 'ત' -> 'ટ'; 'થ' -> 'ઠ'; 'દ' -> 'ડ'; 'ધ' -> 'ઢ'; else -> it } }.joinToString(""))
        }
        if (g.any { it == 'િ' || it == 'ુ' }) {
            out.add(g.map { when (it) { 'િ' -> 'ી'; 'ુ' -> 'ૂ'; else -> it } }.joinToString(""))
        }
        out.remove(g)
        return out.toList()
    }
}
