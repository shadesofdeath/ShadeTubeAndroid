package com.app.shadetube.lyrics

import java.text.Normalizer

/**
 * Offline romanization of lyric lines (no dictionary, no network):
 * - Cyrillic (Russian, Ukrainian, Belarusian, Serbian, Bulgarian…) with a practical transliteration table;
 * - Greek, accents dropped;
 * - Korean Hangul in Revised Romanization, with the common sound changes between syllables of a word (linking,
 *   nasalization, ㄹ assimilation, ㅎ aspiration);
 * - Japanese kana in Hepburn (long vowels doubled, っ geminates, ん before a vowel written n').
 *
 * Kanji and Chinese characters need a dictionary to read and are kept as they are. Everything else (Latin, digits,
 * punctuation) passes through.
 */
object Romanizer {

    /** True when [text] has a script this object romanizes. */
    fun applies(text: String): Boolean = text.any { scriptOf(it) != Script.Other }

    /** True when any line of [lyrics] would change. */
    fun applies(lyrics: Lyrics): Boolean = lyrics.lines.any { applies(it.text) }

    /** The romanized line, or null when [text] has nothing to romanize. */
    fun line(text: String): String? {
        if (!applies(text)) return null
        val out = StringBuilder(text.length * 2)
        var i = 0
        while (i < text.length) {
            val script = scriptOf(text[i])
            var j = i + 1
            while (j < text.length && scriptOf(text[j]) == script) j++
            val run = text.substring(i, j)
            val piece = when (script) {
                Script.Cyrillic -> cyrillic(run)
                Script.Greek -> greek(run)
                Script.Hangul -> hangul(run)
                Script.Kana -> kana(run)
                Script.Other -> run
            }
            // Japanese has no spaces: keep kana readings apart from neighbouring kanji.
            val prev = text.getOrNull(i - 1)
            if (prev != null && ((script == Script.Kana && isCjk(prev)) || (isCjk(text[i]) && scriptOf(prev) == Script.Kana))) out.append(' ')
            out.append(piece)
            i = j
        }
        return out.toString().trim().takeIf { it.isNotEmpty() && it != text }
    }

    private enum class Script { Cyrillic, Greek, Hangul, Kana, Other }

    private fun scriptOf(c: Char): Script = when (c) {
        in '\u0400'..'\u04FF' -> Script.Cyrillic
        in '\u0370'..'\u03FF', in '\u1F00'..'\u1FFF' -> Script.Greek
        in '\uAC00'..'\uD7A3' -> Script.Hangul
        in '\u3041'..'\u3096', in '\u30A1'..'\u30FA', '\u30FC', '\u309D', '\u309E', '\u30FD', '\u30FE' -> Script.Kana
        else -> Script.Other
    }

    private fun isCjk(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c == '々'

    // ---- case ---------------------------------------------------------------------------------------------------

    /** Applies the case of [src] (at [i] in [text]) to its romanization [r]: all caps inside an all-caps word. */
    private fun cased(r: String, text: String, i: Int): String {
        val src = text[i]
        if (!src.isUpperCase() || r.isEmpty()) return r
        val neighbourUpper = text.getOrNull(i + 1)?.let { it.isLetter() && it.isUpperCase() } == true ||
            text.getOrNull(i - 1)?.let { it.isLetter() && it.isUpperCase() } == true
        return if (neighbourUpper) r.uppercase() else r.replaceFirstChar { it.uppercaseChar() }
    }

    // ---- Cyrillic -----------------------------------------------------------------------------------------------

    private val CYRILLIC: Map<Char, String> = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "zh",
        'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o",
        'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts",
        'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu",
        'я' to "ya",
        // Ukrainian / Belarusian
        'і' to "i", 'ї' to "yi", 'є' to "ye", 'ґ' to "g", 'ў' to "w",
        // Serbian / Macedonian
        'ђ' to "dj", 'ј' to "j", 'љ' to "lj", 'њ' to "nj", 'ћ' to "c", 'џ' to "dzh", 'ѓ' to "gj", 'ќ' to "kj",
        'ѕ' to "dz",
    )

    private fun cyrillic(run: String): String = buildString {
        for (i in run.indices) {
            val c = run[i]
            val r = CYRILLIC[c.lowercaseChar()] ?: c.toString()
            append(cased(r, run, i))
        }
    }

    // ---- Greek --------------------------------------------------------------------------------------------------

    private val GREEK: Map<Char, String> = mapOf(
        'α' to "a", 'β' to "v", 'γ' to "g", 'δ' to "d", 'ε' to "e", 'ζ' to "z", 'η' to "i", 'θ' to "th",
        'ι' to "i", 'κ' to "k", 'λ' to "l", 'μ' to "m", 'ν' to "n", 'ξ' to "x", 'ο' to "o", 'π' to "p",
        'ρ' to "r", 'σ' to "s", 'ς' to "s", 'τ' to "t", 'υ' to "y", 'φ' to "f", 'χ' to "ch", 'ψ' to "ps",
        'ω' to "o",
    )
    private val GREEK_PAIRS = mapOf("ου" to "ou", "αυ" to "av", "ευ" to "ev", "γγ" to "ng", "γκ" to "gk", "μπ" to "b")

    private fun greek(run: String): String {
        // Accents and breathings off (per character, so other scripts never meet NFD).
        val base = buildString {
            for (c in run) append(Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c)
        }
        return buildString {
            var i = 0
            while (i < base.length) {
                val pair = if (i + 1 < base.length) GREEK_PAIRS[base.substring(i, i + 2).lowercase()] else null
                // μπ is "b" only at the start of a word.
                val usePair = pair != null && (pair != "b" || i == 0 || !base[i - 1].isLetter())
                if (usePair) {
                    // αυ / ευ: f before a voiceless consonant or at the end of the word, else v.
                    val next = base.getOrNull(i + 2)?.lowercaseChar()
                    val p = if ((pair == "av" || pair == "ev") && (next == null || !next.isLetter() || next in "θκξπστφχψ")) pair!!.dropLast(1) + "f" else pair!!
                    append(cased(p, base, i))
                    i += 2
                } else {
                    val c = base[i]
                    append(cased(GREEK[c.lowercaseChar()] ?: c.toString(), base, i))
                    i++
                }
            }
        }
    }

    // ---- Hangul -------------------------------------------------------------------------------------------------

    private val INITIAL = arrayOf("g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h")
    private val VOWEL = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i",
    )
    /** Final consonant said before a pause or a consonant. */
    private val CODA = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t",
    )
    /** Before a vowel (next initial ㅇ): what stays as the final, what moves over as the next initial. */
    private val LINK = arrayOf(
        "" to "", "" to "g", "" to "kk", "k" to "s", "" to "n", "n" to "j", "" to "n", "" to "d", "" to "r", "l" to "g",
        "l" to "m", "l" to "b", "l" to "s", "l" to "t", "l" to "p", "" to "r", "" to "m", "" to "b", "p" to "s", "" to "s",
        "" to "ss", "ng" to "", "" to "j", "" to "ch", "" to "k", "" to "t", "" to "p", "" to "",
    )
    private const val L_G = 0
    private const val L_N = 2
    private const val L_D = 3
    private const val L_R = 5
    private const val L_M = 6
    private const val L_SILENT = 11
    private const val L_J = 12
    private const val L_H = 18
    private const val T_N = 4
    private const val T_NH = 6
    private const val T_R = 8
    private const val T_RH = 15
    private const val T_M = 16
    private const val T_NG = 21
    private const val T_H = 27

    private fun hangul(run: String): String {
        val l = IntArray(run.length)
        val v = IntArray(run.length)
        val t = IntArray(run.length)
        for ((i, c) in run.withIndex()) {
            val s = c.code - 0xAC00
            l[i] = s / (21 * 28); v[i] = s % (21 * 28) / 28; t[i] = s % 28
        }
        val out = StringBuilder()
        var nextInitial: String? = null
        for (i in run.indices) {
            out.append(nextInitial ?: INITIAL[l[i]]).append(VOWEL[v[i]])
            nextInitial = null
            val fin = t[i]
            if (i + 1 == run.length) {
                out.append(CODA[fin])
                break
            }
            val nl = l[i + 1]
            val coda = CODA[fin]
            val (keep, carry) = when {
                fin == 0 -> "" to null
                nl == L_SILENT -> LINK[fin].let { (k, c) -> k to c.ifEmpty { null } }
                (fin == T_H || fin == T_NH || fin == T_RH) && (nl == L_G || nl == L_D || nl == L_J) ->
                    (if (fin == T_NH) "n" else if (fin == T_RH) "l" else "") to aspirated(nl)
                nl == L_H && coda in setOf("k", "t", "p") -> "" to (if (coda == "t" && t[i] in intArrayOf(22, 23)) "ch" else coda)
                nl == L_R && (fin == T_R || fin == T_N) -> "l" to "l"
                nl == L_N && fin == T_R -> "l" to "l"
                nl == L_R && (fin == T_M || fin == T_NG) -> coda to "n"
                nl == L_R -> nasal(coda) to "n"
                nl == L_N || nl == L_M -> nasal(coda) to null
                else -> coda to null
            }
            out.append(keep)
            nextInitial = carry
        }
        return out.toString()
    }

    private fun nasal(coda: String) = when (coda) {
        "k" -> "ng"
        "t" -> "n"
        "p" -> "m"
        else -> coda
    }

    private fun aspirated(initial: Int) = when (initial) {
        L_G -> "k"
        L_D -> "t"
        else -> "ch"
    }

    // ---- Kana ---------------------------------------------------------------------------------------------------

    private val KANA: Map<Char, String> = buildMap {
        val rows = listOf(
            "あいうえお" to listOf("a", "i", "u", "e", "o"),
            "かきくけこ" to listOf("ka", "ki", "ku", "ke", "ko"),
            "がぎぐげご" to listOf("ga", "gi", "gu", "ge", "go"),
            "さしすせそ" to listOf("sa", "shi", "su", "se", "so"),
            "ざじずぜぞ" to listOf("za", "ji", "zu", "ze", "zo"),
            "たちつてと" to listOf("ta", "chi", "tsu", "te", "to"),
            "だぢづでど" to listOf("da", "ji", "zu", "de", "do"),
            "なにぬねの" to listOf("na", "ni", "nu", "ne", "no"),
            "はひふへほ" to listOf("ha", "hi", "fu", "he", "ho"),
            "ばびぶべぼ" to listOf("ba", "bi", "bu", "be", "bo"),
            "ぱぴぷぺぽ" to listOf("pa", "pi", "pu", "pe", "po"),
            "まみむめも" to listOf("ma", "mi", "mu", "me", "mo"),
            "やゆよ" to listOf("ya", "yu", "yo"),
            "らりるれろ" to listOf("ra", "ri", "ru", "re", "ro"),
            "わゐゑをん" to listOf("wa", "i", "e", "o", "n"),
            "ゔゕゖ" to listOf("vu", "ka", "ke"),
        )
        for ((chars, roms) in rows) chars.forEachIndexed { k, c -> put(c, roms[k]) }
    }
    private val SMALL_Y = mapOf('ゃ' to "a", 'ゅ' to "u", 'ょ' to "o")
    private val SMALL_VOWEL = mapOf('ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o", 'ゎ' to "a")

    private fun hira(c: Char): Char = if (c in '\u30A1'..'\u30F6') (c.code - 0x60).toChar() else c

    private fun kana(run: String): String {
        // Syllables first (with small ya/yu/yo and loanword small vowels folded in), then っ, ー and ん.
        val syl = ArrayList<String>()
        for (raw in run) {
            val c = hira(raw)
            val prev = syl.lastOrNull()
            when {
                c in SMALL_Y && prev != null && prev.endsWith("i") && prev.length > 1 -> {
                    val stem = prev.dropLast(1)
                    syl[syl.size - 1] = if (stem.endsWith("sh") || stem.endsWith("ch") || stem.endsWith("j")) stem + SMALL_Y[c] else stem + "y" + SMALL_Y[c]
                }
                c in SMALL_Y -> syl += "y" + SMALL_Y[c]
                c in SMALL_VOWEL && prev != null && prev.length > 1 && prev.last() in "aiueo" ->
                    syl[syl.size - 1] = prev.dropLast(1) + (if (c == 'ゎ') "wa" else SMALL_VOWEL[c])
                c in SMALL_VOWEL && prev == "u" -> syl[syl.size - 1] = "w" + SMALL_VOWEL[c]
                c in SMALL_VOWEL -> syl += SMALL_VOWEL.getValue(c)
                c == 'っ' -> syl += "\u0000" // geminate marker
                c == 'ー' -> syl += "\u0001" // long vowel marker
                c == 'ゝ' || c == 'ゞ' -> prev?.let { syl += it }
                else -> syl += KANA[c] ?: c.toString()
            }
        }
        val out = StringBuilder()
        for ((i, s) in syl.withIndex()) {
            when (s) {
                "\u0000" -> {
                    val next = syl.getOrNull(i + 1)?.takeIf { it.length > 1 && it[0] !in "aiueo" }
                    if (next != null) out.append(if (next.startsWith("ch")) 't' else next[0])
                }
                "\u0001" -> out.lastOrNull { it in "aiueo" }?.let { if (out.isNotEmpty() && out.last() in "aiueo") out.append(it) }
                "n" -> {
                    val next = syl.getOrNull(i + 1)
                    out.append(if (next != null && next.isNotEmpty() && next[0] in "aiueoy") "n'" else "n")
                }
                else -> out.append(s)
            }
        }
        return out.toString()
    }
}
