package com.example.gujkeyboard

import android.content.Context

/**
 * Built-in English grammar helper for the suggestion bar.
 *  - type "go"    -> goes, going, went, gone   (all forms of the word)
 *  - type "wen"   -> went                      (completes any known form)
 *  - after "he"   -> is, was, has, does ...    (grammar-correct next word)
 *
 * You can add your own lines in the app (one per line):   word = form1, form2, form3
 */
object EnglishGrammar {

    // base = other forms (irregular words, plurals, comparisons)
    private const val IRREGULAR = """
be = am, is, are, was, were, been, being
have = has, had, having
do = does, did, done, doing
go = goes, went, gone, going
come = comes, came, coming
see = sees, saw, seen, seeing
take = takes, took, taken, taking
give = gives, gave, given, giving
get = gets, got, gotten, getting
make = makes, made, making
know = knows, knew, known, knowing
think = thinks, thought, thinking
say = says, said, saying
tell = tells, told, telling
buy = buys, bought, buying
bring = brings, brought, bringing
eat = eats, ate, eaten, eating
drink = drinks, drank, drunk, drinking
write = writes, wrote, written, writing
read = reads, reading
run = runs, ran, running
sit = sits, sat, sitting
stand = stands, stood, standing
speak = speaks, spoke, spoken, speaking
begin = begins, began, begun, beginning
sing = sings, sang, sung, singing
swim = swims, swam, swum, swimming
drive = drives, drove, driven, driving
ride = rides, rode, ridden, riding
fly = flies, flew, flown, flying
fall = falls, fell, fallen, falling
feel = feels, felt, feeling
find = finds, found, finding
keep = keeps, kept, keeping
leave = leaves, left, leaving
lose = loses, lost, losing
meet = meets, met, meeting
pay = pays, paid, paying
put = puts, putting
sell = sells, sold, selling
send = sends, sent, sending
sleep = sleeps, slept, sleeping
spend = spends, spent, spending
teach = teaches, taught, teaching
win = wins, won, winning
wear = wears, wore, worn, wearing
forget = forgets, forgot, forgotten, forgetting
understand = understands, understood, understanding
choose = chooses, chose, chosen, choosing
build = builds, built, building
hold = holds, held, holding
hear = hears, heard, hearing
let = lets, letting
set = sets, setting
cut = cuts, cutting
hit = hits, hitting
break = breaks, broke, broken, breaking
grow = grows, grew, grown, growing
draw = draws, drew, drawn, drawing
throw = throws, threw, thrown, throwing
catch = catches, caught, catching
fight = fights, fought, fighting
hide = hides, hid, hidden, hiding
lend = lends, lent, lending
mean = means, meant, meaning
open = opens, opened, opening
listen = listens, listened, listening
visit = visits, visited, visiting
happen = happens, happened, happening
offer = offers, offered, offering
order = orders, ordered, ordering
child = children
man = men
woman = women
person = people
foot = feet
tooth = teeth
this = these
that = those
good = better, best
bad = worse, worst
far = farther, farthest
many = more, most
little = less, least
big = bigger, biggest
small = smaller, smallest
early = earlier, earliest
happy = happier, happiest
I = me, my, mine, myself
he = him, his, himself
she = her, hers, herself
we = us, our, ours
they = them, their, theirs
you = your, yours
it = its, itself
can = could
will = would
shall = should
may = might
"""

    // Regular verbs: all forms are made by the normal spelling rules
    private const val REGULAR = "work play help call ask need want use like love look talk walk wait watch start stop plan " +
            "close clean cook learn try study carry reply share book change check add agree allow answer arrive believe " +
            "borrow cancel complete continue create decide deliver discuss enjoy explain finish follow invite join jump " +
            "laugh live move notice pass pick prepare promise push remember repeat report request return save show smile " +
            "stay thank touch travel turn type wash wish need rent apply accept achieve improve include inform manage " +
            "mention miss mix note pack park plan post reach receive remind rest shift solve support suggest test treat " +
            "trust update wonder worry"

    // Words that normally come after these words (grammar-correct next word)
    private val NEXT = mapOf(
        "i" to listOf("am", "was", "have", "will", "can", "do"),
        "he" to listOf("is", "was", "has", "will", "does"),
        "she" to listOf("is", "was", "has", "will", "does"),
        "it" to listOf("is", "was", "has", "will", "does"),
        "we" to listOf("are", "were", "have", "will", "can"),
        "they" to listOf("are", "were", "have", "will", "can"),
        "you" to listOf("are", "were", "have", "will", "can"),
        "to" to listOf("be", "do", "go", "have", "make"),
        "will" to listOf("be", "have", "not", "go"),
        "would" to listOf("be", "have", "like", "not"),
        "could" to listOf("be", "have", "not", "you"),
        "should" to listOf("be", "have", "not", "we"),
        "can" to listOf("be", "not", "you", "do"),
        "must" to listOf("be", "have", "not", "go"),
        "is" to listOf("not", "a", "the", "going"),
        "are" to listOf("not", "going", "you", "the"),
        "was" to listOf("not", "a", "the", "going"),
        "were" to listOf("not", "going", "you", "the"),
        "has" to listOf("been", "not", "a", "the"),
        "have" to listOf("been", "not", "a", "to"),
        "had" to listOf("been", "not", "a", "to"),
        "do" to listOf("not", "you", "we", "it"),
        "does" to listOf("not", "he", "she", "it"),
        "did" to listOf("not", "you", "he", "she"),
        "of" to listOf("the", "a", "course", "this"),
        "in" to listOf("the", "a", "this", "my"),
        "on" to listOf("the", "a", "my", "time"),
        "at" to listOf("the", "a", "home", "least")
    )

    private var cacheKey: String? = null
    private var index = HashMap<String, MutableList<List<String>>>()
    private var allWords = ArrayList<String>()

    private fun isVowel(c: Char) = c in "aeiou"

    private fun regularForms(b: String): List<String> {
        val s = when {
            b.endsWith("s") || b.endsWith("x") || b.endsWith("z") || b.endsWith("ch") || b.endsWith("sh") || b.endsWith("o") -> b + "es"
            b.endsWith("y") && b.length > 1 && !isVowel(b[b.length - 2]) -> b.dropLast(1) + "ies"
            else -> b + "s"
        }
        val dbl = b.length in 3..4 && b.length >= 3 &&
                !isVowel(b[b.length - 1]) && b.last() !in "wxy" &&
                isVowel(b[b.length - 2]) && !isVowel(b[b.length - 3])
        val ed = when {
            b.endsWith("e") -> b + "d"
            b.endsWith("y") && b.length > 1 && !isVowel(b[b.length - 2]) -> b.dropLast(1) + "ied"
            dbl -> b + b.last() + "ed"
            else -> b + "ed"
        }
        val ing = when {
            b.endsWith("ie") -> b.dropLast(2) + "ying"
            b.endsWith("e") && !b.endsWith("ee") -> b.dropLast(1) + "ing"
            dbl -> b + b.last() + "ing"
            else -> b + "ing"
        }
        return listOf(b, s, ed, ing)
    }

    private fun addGroup(g: List<String>) {
        val clean = g.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.size < 2) return
        for (w in clean) {
            val key = w.lowercase()
            index.getOrPut(key) { ArrayList() }.add(clean)
        }
    }

    private fun build(ctx: Context) {
        val user = AppPrefs.grammarText(ctx)
        if (cacheKey == user) return
        cacheKey = user
        index = HashMap()
        for (line in IRREGULAR.lines()) {
            val p = line.split("=")
            if (p.size == 2) addGroup(listOf(p[0]) + p[1].split(","))
        }
        for (v in REGULAR.split(" ").filter { it.isNotBlank() }) addGroup(regularForms(v))
        // your own lines:  word = form1, form2
        for (line in user.lines()) {
            val p = line.split("=")
            if (p.size == 2) addGroup(listOf(p[0]) + p[1].split(","))
        }
        allWords = ArrayList(index.keys.sorted())
    }

    /** Words related to [typed] (lower-case): other forms of the same word, or completions of what is being typed. */
    fun related(ctx: Context, typed: String): List<String> {
        build(ctx)
        if (typed.length < 2 || !typed.all { it in 'a'..'z' || it == '\'' }) return emptyList()
        val out = LinkedHashSet<String>()
        val exact = index[typed]
        if (exact != null) {
            for (g in exact) for (w in g) if (!w.equals(typed, ignoreCase = true)) out.add(w)
        } else {
            for (k in allWords) {
                if (k.length > typed.length && k.startsWith(typed)) {
                    out.add(k)
                    if (out.size >= 4) break
                }
            }
        }
        return out.take(6)
    }

    fun next(prev: String): List<String> = NEXT[prev.lowercase()] ?: emptyList()
}
