package com.example.gujkeyboard

import android.content.Context

/**
 * Famous Gujarati proverbs (કહેવતો) for the suggestion bar.
 * While you type the beginning of a proverb, the full proverb appears as a suggestion.
 * Add your own in the app, one proverb per line.
 */
object GujaratiProverbs {

    private val BUILT_IN = listOf(
        "અન્ન તેવો ઓડકાર", "ઉતાવળે આંબા ન પાકે", "એક હાથે તાળી ન પડે", "કામ કરે તે કુટાય",
        "કીડીને કણ ને હાથીને મણ", "ખાડો ખોદે તે પડે", "ઘરની મરઘી દાળ બરાબર", "ચોરની દાઢીમાં તણખલું",
        "જેવું વાવો તેવું લણો", "જેવું કરો તેવું ભરો", "જે ગરજે તે વરસે નહીં", "ના મામા કરતાં કાણો મામો સારો",
        "નાચવું ન આવડે તો આંગણું વાંકું", "પારકી આશ સદા નિરાશ", "બોલે તેના બોર વેચાય", "મન હોય તો માળવે જવાય",
        "રાઈનો પર્વત કરવો", "સો સોનાની એક લોહાની", "સોનાની થાળીમાં લોઢાની મેખ", "હસે તેનું ઘર વસે",
        "આ બાજુ કૂવો ને પેલી બાજુ ખાઈ", "અંધારામાં તીર મારવું", "આભ ફાટે ત્યાં થીંગડું ક્યાં દેવું",
        "એક સાંધે ત્યાં તેર તૂટે", "કાગડો દહીંથરું લઈ ગયો", "ગાંડાના ગામ ન વસે", "ઘી ઢોળાયું તો ખીચડીમાં",
        "ચેતતો નર સદા સુખી", "ડૂબતાને તરણાનો સહારો", "દૂરના ડુંગર રળિયામણા", "દીવા તળે અંધારું",
        "ધીરજના ફળ મીઠા", "નમે તે સૌને ગમે", "પાપનો ઘડો ભરાય એટલે ફૂટે", "ભેંસ આગળ ભાગવત",
        "લાતોના ભૂત વાતોથી ન માને", "શેરને માથે સવાશેર", "સંપ ત્યાં જંપ", "દૂધનો દાઝ્યો છાશ ફૂંકી ફૂંકીને પીએ",
        "ખાલી ચણો વાગે ઘણો", "ગામને મોઢે ગરણું ન બંધાય", "ઊગતા સૂરજને સૌ નમે", "સમય બડો બળવાન",
        "પાણી પહેલાં પાળ બાંધવી", "કાંટો કાંટાથી નીકળે", "હાથી જાય બજાર કૂતરાં ભસે હજાર",
        "ગરજ સરી એટલે વૈદ્ય વેરી", "ભૂખ ન જુએ એઠું ને ઊંઘ ન જુએ ખાટલો", "સો વાતની એક વાત",
        "આંખ આડા કાન કરવા", "નાણા વિનાનો નાથિયો નાણે નાથાલાલ", "બિલાડીના ગળે ઘંટ કોણ બાંધે",
        "ઘરનો ભેદી લંકા ઢાહે", "પોથી માંહેના રીંગણાં", "વાડ જ ચીભડાં ગળે",
        "ટીપે ટીપે સરોવર ભરાય",
        "સંઘર્યો સાપ પણ કામનો",
        "બાર ગાઉએ બોલી બદલાય",
        "ઝાઝા હાથ રળિયામણા",
        "મા તે મા બીજા વગડાના વા",
        "જેવો દેશ તેવો વેશ",
        "ન બોલ્યામાં નવ ગુણ",
        "પહેલું સુખ તે જાતે નર્યા",
        "અધૂરો ઘડો છલકાય",
        "અતિ લોભ તે પાપનું મૂળ",
        "લોભે લક્ષણ જાય",
        "ખોદ્યો ડુંગર ને કાઢ્યો ઉંદર",
        "ધોબીનો કૂતરો ન ઘરનો ન ઘાટનો",
        "બાવાના બેય બગડ્યા",
        "મોરનાં ઈંડાં ચીતરવાં ન પડે",
        "વાંદરો ઘરડો થાય પણ ગુલાંટ ન ભૂલે",
        "સો દહાડા સાસુના તો એક દહાડો વહુનો",
        "ભસતા કૂતરા કરડે નહીં",
        "પારકે ભાણે લાડુ મોટો",
        "આપ ભલા તો જગ ભલા",
        "જ્યાં ન પહોંચે રવિ ત્યાં પહોંચે કવિ",
        "અક્કરમીનો પડિયો કાણો",
        "પુત્રના લક્ષણ પારણામાં",
        "ઝાઝી કીડીઓ સાપને તાણે",
        "ઘર ફૂટે ઘર જાય"
    )

    private var cacheKey: String? = null
    private var all: List<String> = BUILT_IN

    private fun load(ctx: Context) {
        val user = AppPrefs.proverbsText(ctx)
        if (cacheKey == user) return
        cacheKey = user
        val mine = user.lines().map { it.trim() }.filter { it.isNotEmpty() }
        all = (mine + BUILT_IN).distinct()
    }

    private fun squash(s: String) = s.trim().replace(Regex("\\s+"), " ")

    /** Proverbs that continue what is typed before the cursor. Returns pairs of (proverb, characters to delete). */
    fun match(ctx: Context, before: String, limit: Int = 2): List<Pair<String, Int>> {
        load(ctx)
        val out = LinkedHashMap<String, Int>()
        // 1) the last 1-4 typed words are the beginning of a proverb
        for (n in 4 downTo 1) {
            val m = Regex("(\\S+\\s+){" + (n - 1) + "}\\S+$").find(before) ?: continue
            val tail = squash(m.value)
            if (tail.length < 2) continue
            for (p in all) {
                if (p.length > tail.length && p.startsWith(tail)) out.putIfAbsent(p, m.value.length)
            }
            if (out.isNotEmpty()) break
        }
        // 2) the last word starts any word inside a proverb (3+ letters)
        if (out.isEmpty()) {
            val m = Regex("\\S+$").find(before)
            val w = m?.value ?: ""
            if (w.length >= 3) {
                for (p in all) {
                    if (p.split(" ").any { it.length > w.length && it.startsWith(w) }) out.putIfAbsent(p, w.length)
                }
            }
        }
        return out.entries.take(limit).map { Pair(it.key, it.value) }
    }
}
