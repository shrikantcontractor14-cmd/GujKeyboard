package com.example.gujkeyboard

import android.content.Context

/** One chip in the suggestion bar: delete [deleteBefore] characters before the cursor, then insert [insert]. */
class SuggestItem(val label: String, val deleteBefore: Int, val insert: String)

/**
 * Word suggestions for the bar above the keys.
 *  - e-mail domains after "@"          (name@  ->  gmail.com, yahoo.com ...)
 *  - endings after "gmail."            (.com, .in ...)
 *  - your special words                (set in the app: @gmail.com, .com, Claude ...)
 *  - words you often write             (learned on the phone only, never in password fields)
 *  - next words after the previous word
 */
object Suggest {
    private const val PREFS = "suggest"

    private val emailRx = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]*$")
    private val wordRx = Regex("[\\p{L}\\p{M}\\p{N}'’]+$")
    private val anyWordRx = Regex("[\\p{L}\\p{M}\\p{N}'’]+")
    private val dotWordRx = Regex("([A-Za-z0-9\\-]+)\\.$")

    private val domains = listOf(
        "gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "icloud.com", "yahoo.co.in", "rediffmail.com"
    )
    private val tlds = listOf("com", "in", "co.in", "org", "net")
    private val knownSites = setOf(
        "gmail", "yahoo", "outlook", "hotmail", "icloud", "google", "claude", "anthropic",
        "whatsapp", "rediffmail", "github", "facebook", "instagram", "youtube", "linkedin"
    )

    // A small starter list so suggestions work from day one. The phone learns your own words on top of this.
    private val builtIn: List<String> = (
            "the and you that have for not with this but from they will would there their what about which when your can " +
                    "other time hello thanks thank please regards sorry meeting tomorrow today morning evening message number " +
                    "address email call send received okay good great welcome office work home money payment invoice project " +
                    "contractor client report document file photo video location delivery order booking confirm available update " +
                    "urgent reminder schedule tonight weekend yesterday monday tuesday wednesday thursday friday saturday sunday " +
                    "સવારે સાંજે રાત્રે બપોરે આજે કાલે પરમદિવસે હમણાં અત્યારે પછી પહેલા કેમ છો શું ક્યાં ક્યારે કેટલા કેટલું " +
                    "મારે તમારે અમારે આપણે તમે અમે હતું હતો હતી નથી થશે થયું કરો કરીશ આવીશ જઈશ મળીએ મળશું સારું ઠીક બરાબર " +
                    "આભાર ધન્યવાદ નમસ્તે જય શ્રી કૃષ્ણ રામ પૈસા કામ ઘરે ઓફિસ મીટિંગ વાત ફોન મેસેજ જરૂર વાંધો કદાચ ચોક્કસ " +
                    "આવો જાઓ કહો જુઓ રહ્યો રહ્યા રહી ગયો ગયા ગઈ આવ્યો આવ્યા આવી"
            ).split(" ").filter { it.isNotBlank() }

    // The same starter words written in English letters (used when Gujarati is set to English letters)
    private val builtInRoman: List<String> by lazy {
        builtIn.filter { GujRoman.hasGujarati(it) }.map { GujRoman.convert(it) }.distinct()
    }

    // Gujarati words with their English-letter spelling (for the EN.GU mode suggestions)
    private val romanCache = HashMap<String, String>()
    private fun romanOf(w: String): String = romanCache.getOrPut(w) { GujRoman.convert(w).lowercase() }

    /** Gujarati words (learned + starter list) whose English spelling starts with [prefix]. */
    fun matchRoman(ctx: Context, prefix: String, limit: Int): List<String> {
        load(ctx)
        if (prefix.isEmpty()) return emptyList()
        val found = ArrayList<Pair<String, Int>>()
        for ((w, c) in uni) {
            if (GujRoman.hasGujarati(w) && romanOf(w).startsWith(prefix)) found.add(Pair(w, c + 1000))
        }
        for (w in builtIn) {
            if (GujRoman.hasGujarati(w) && romanOf(w).startsWith(prefix)) found.add(Pair(w, 1))
        }
        return found.sortedByDescending { it.second }.map { it.first }.distinct().take(limit)
    }

    private var loaded = false
    private val uni = HashMap<String, Int>()
    private val bi = HashMap<String, Int>()
    private var dirty = 0

    // ---------------------------------------------------------------- storage
    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        parseInto(sp.getString("uni", "") ?: "", uni)
        parseInto(sp.getString("bi", "") ?: "", bi)
    }

    private fun parseInto(text: String, map: HashMap<String, Int>) {
        for (line in text.lines()) {
            val i = line.lastIndexOf('\t')
            if (i <= 0) continue
            val n = line.substring(i + 1).toIntOrNull() ?: continue
            map[line.substring(0, i)] = n
        }
    }

    private fun serialize(map: HashMap<String, Int>, limit: Int): String {
        val top = map.entries.sortedByDescending { it.value }.take(limit)
        val sb = StringBuilder()
        for (e in top) sb.append(e.key).append('\t').append(e.value).append('\n')
        return sb.toString()
    }

    fun save(ctx: Context) {
        if (!loaded || dirty == 0) return
        dirty = 0
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("uni", serialize(uni, 3000))
            .putString("bi", serialize(bi, 3000))
            .apply()
    }

    fun clearLearned(ctx: Context) {
        loaded = true
        uni.clear()
        bi.clear()
        dirty = 0
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    // ---------------------------------------------------------------- learning
    private fun normalize(w: String): String? {
        val k = w.trim('\'', '’').lowercase()
        if (k.length < 2) return null
        if (k.all { it.isDigit() }) return null
        return k
    }

    private fun bump(map: HashMap<String, Int>, key: String) {
        map[key] = (map[key] ?: 0) + 1
        if (map.size > 8000) {
            val iter = map.entries.iterator()
            while (iter.hasNext()) {
                if (iter.next().value <= 1) iter.remove()
            }
        }
    }

    /** Called when a word has just been finished by typing a space or punctuation. */
    fun learnLast(ctx: Context, before: String) {
        load(ctx)
        val w = wordRx.find(before)?.value ?: return
        val key = normalize(w) ?: return
        bump(uni, key)
        val head = before.dropLast(w.length).trimEnd()
        val prev = wordRx.find(head)?.value?.let { normalize(it) }
        if (prev != null) bump(bi, "$prev $key")
        dirty++
        if (dirty >= 25) save(ctx)
    }

    /** Called with whole sentences (voice results, accepted suggestions). */
    fun learnText(ctx: Context, text: String) {
        load(ctx)
        var prev: String? = null
        for (m in anyWordRx.findAll(text)) {
            val key = normalize(m.value)
            if (key == null) {
                prev = null
                continue
            }
            bump(uni, key)
            if (prev != null) bump(bi, "$prev $key")
            prev = key
            dirty++
        }
        if (dirty >= 25) save(ctx)
    }

    // ---------------------------------------------------------------- suggestions
    private fun nextWords(prev: String): List<String> {
        val prefix = "$prev "
        val found = ArrayList<Pair<String, Int>>()
        for ((k, v) in bi) {
            if (k.startsWith(prefix)) found.add(Pair(k.substring(prefix.length), v))
        }
        return found.sortedByDescending { it.second }.take(3).map { it.first }
    }

    private fun matchCase(token: String, word: String): String {
        if (word.any { it.isUpperCase() }) return word
        if (token.length >= 2 && token.all { it.isUpperCase() }) return word.uppercase()
        if (token.isNotEmpty() && token[0].isUpperCase()) return word.replaceFirstChar { it.uppercase() }
        return word
    }

    private fun isGlue(sp: String) = sp.startsWith("@") || sp.startsWith(".")

    fun suggest(ctx: Context, before: String): List<SuggestItem> {
        load(ctx)
        val specials = AppPrefs.specialWords(ctx)
        val out = ArrayList<SuggestItem>()

        // 1) e-mail domain after "@"
        val em = emailRx.find(before)
        if (em != null) {
            val part = em.value.substringAfter('@')
            for (d in domains) {
                if (d.startsWith(part, ignoreCase = true) && !d.equals(part, ignoreCase = true)) {
                    out.add(SuggestItem(d, part.length, d))
                }
            }
            return out.take(8)
        }

        // 2) ending after a known site name, e.g. "gmail."
        if (before.endsWith(".")) {
            val site = dotWordRx.find(before)?.groupValues?.get(1)?.lowercase()
            if (site != null && site in knownSites) {
                return tlds.map { SuggestItem("." + it, 0, it) }
            }
        }

        val token = wordRx.find(before)?.value ?: ""
        val head = before.dropLast(token.length)
        val prev = wordRx.find(head.trimEnd())?.value?.let { normalize(it) }

        if (token.isEmpty()) {
            // 3) nothing typed yet: next words you usually write, then your special words
            if (prev != null) {
                for (w in nextWords(prev)) out.add(SuggestItem(w, 0, "$w "))
                // English grammar: the word that normally comes next (he -> is, was, has ...)
                for (w in EnglishGrammar.next(prev)) out.add(SuggestItem(w, 0, "$w "))
            }
            for (sp in specials) {
                if (isGlue(sp)) {
                    val del = if (before.endsWith(" ")) 1 else 0
                    out.add(SuggestItem(sp, del, sp))
                } else {
                    val tail = if (sp.endsWith("/") || sp.endsWith(".")) "" else " "
                    out.add(SuggestItem(sp, 0, sp + tail))
                }
            }
        } else {
            // 4) completions of the word being typed
            val low = token.lowercase()
            val cands = LinkedHashMap<String, Int>()
            // English grammar: other forms of the word (go -> goes, going, went, gone) or its completion
            for (w in EnglishGrammar.related(ctx, low)) cands.putIfAbsent(w, 50_000)
            for (sp in specials) {
                if (!isGlue(sp) && sp.startsWith(token, ignoreCase = true) && !sp.equals(token, ignoreCase = true)) {
                    cands[sp] = 1_000_000
                }
            }
            for ((w, c) in uni) {
                if (w.length > low.length && w.startsWith(low)) cands.putIfAbsent(w, c + 1000)
            }
            for (w in builtIn) {
                if (w.length > low.length && w.startsWith(low)) cands.putIfAbsent(w, 1)
            }
            if (AppPrefs.isRoman(ctx)) {
                for (w in builtInRoman) {
                    if (w.length > low.length && w.startsWith(low)) cands.putIfAbsent(w, 1)
                }
            }
            val ranked = cands.entries.sortedByDescending { it.value }.take(6)
            for (e in ranked) {
                val shown = matchCase(token, e.key)
                out.add(SuggestItem(shown, token.length, "$shown "))
            }
            // Famous Gujarati proverbs (કહેવતો)
            if (GujRoman.hasGujarati(token)) {
                for ((p, del) in GujaratiProverbs.match(ctx, before)) {
                    val shown = if (p.length > 26) p.take(26) + "…" else p
                    out.add(SuggestItem(shown, del, "$p "))
                }
            }
            // handy for e-mail / website typing: @gmail.com, .com ...
            if (token.all { it.code < 128 }) {
                for (sp in specials) {
                    if (isGlue(sp)) out.add(SuggestItem(sp, 0, sp))
                }
            }
        }
        return out.distinctBy { it.insert }.take(8)
    }
}
