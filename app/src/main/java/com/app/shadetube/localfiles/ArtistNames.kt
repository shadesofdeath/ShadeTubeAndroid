package com.app.shadetube.localfiles

import com.app.shadetube.core.SettingsStore

/**
 * Splits the artist tag of local files at ";", "," and "/" - for showing, grouping and playing only: the index and the
 * tag editor keep what the file says. Names that contain a separator themselves stay whole: [KNOWN] ones and the
 * user's own ([kept], Settings.localArtistNames).
 */
class ArtistNames(private val kept: List<String> = emptyList()) {
    /** One pattern for all names, the longest first ("Crosby, Stills, Nash & Young" before "Crosby, Stills & Nash"). */
    private val whole: Regex by lazy {
        val names = (KNOWN + kept).map { it.trim() }.filter(::hasSeparator).distinct().sortedByDescending { it.length }
        Regex(names.joinToString("|", "(?<![\\p{L}\\p{N}])(?:", ")(?![\\p{L}\\p{N}])", transform = ::pattern), RegexOption.IGNORE_CASE)
    }

    /** The single artists of the tag's [values], in order, each once. */
    fun split(values: List<String>): List<String> {
        if (values.none { v -> v.any { it in SEPARATORS } }) return values
        val out = LinkedHashMap<String, String>()
        for (v in values) for (name in split(v)) out.putIfAbsent(name.lowercase(), name)
        return out.values.toList()
    }

    private fun split(value: String): List<String> {
        if (value.none { it in SEPARATORS }) return listOf(value)
        val protected = whole.findAll(value).map { it.range }.toList()
        val out = ArrayList<String>()
        var start = 0
        for (i in value.indices) {
            if (value[i] !in SEPARATORS || protected.any { i in it } || partOfName(value, i)) continue
            out += value.substring(start, i)
            start = i + 1
        }
        out += value.substring(start)
        return out.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(value) }
    }

    /** "10,000 Maniacs", "Sammy Davis, Jr.", "Beatles, The", "M/A/R/R/S", "Someone w/ Someone". */
    private fun partOfName(s: String, i: Int): Boolean {
        val before = s.getOrNull(i - 1)
        val after = s.getOrNull(i + 1)
        if (before in '0'..'9' && after in '0'..'9') return true
        return when (s[i]) {
            ',' -> SUFFIX.matchesAt(s, i + 1)
            '/' -> {
                val from = s.lastIndexOfAny(charArrayOf(' ', ',', ';'), i) + 1
                val to = s.indexOfAny(charArrayOf(' ', ',', ';'), i).let { if (it < 0) s.length else it }
                val word = s.substring(from, to)
                word.lowercase() == "w/" || word.split('/').all { it.length == 1 }
            }
            else -> false
        }
    }

    companion object {
        private const val SEPARATORS = ";,/"
        private val SUFFIX = Regex("""\s*(?:(?:jr|sr)\b|(?:the|ii|iii|iv)\s*(?:$|[;,/]))""", RegexOption.IGNORE_CASE)

        /** Only these can be split by mistake (";" separates values in the tags themselves). */
        fun hasSeparator(name: String): Boolean = ',' in name || '/' in name

        /** Spaces around separators and "&" / "and" vary from file to file. */
        private fun pattern(name: String): String = buildString {
            for (part in Regex("""\s*[,/]\s*|\s+|[^,/\s]+""").findAll(name).map { it.value }) append(
                when {
                    ',' in part -> "\\s*,\\s*"
                    '/' in part -> "\\s*/\\s*"
                    part.isBlank() -> "\\s+"
                    part == "&" || part.equals("and", true) -> "(?:&|and)"
                    else -> Regex.escape(part)
                },
            )
        }

        @Volatile private var last: Pair<List<String>, ArtistNames>? = null

        /** With the names from the settings. */
        val current: ArtistNames
            get() {
                val own = SettingsStore.current.localArtistNames
                last?.let { (names, it) -> if (names == own) return it }
                return ArtistNames(own).also { last = own to it }
            }

        /** Artists whose names contain a comma or a slash. */
        val KNOWN = listOf(
            "AC/DC", "Alex, Jorge y Lena", "Ashton, Gardner & Dyke", "Beck, Bogert & Appice", "Black Country, New Road",
            "Blood, Sweat & Tears", "case/lang/veirs", "Crosby, Stills & Nash", "Crosby, Stills, Nash & Young",
            "Dave Dee, Dozy, Beaky, Mick & Tich", "Does It Offend You, Yeah?", "Earth, Wind & Fire", "Emerson, Lake & Palmer",
            "Emerson, Lake & Powell", "Fear, and Loathing in Las Vegas", "Goodnight, Texas", "Hamilton, Joe Frank & Reynolds",
            "I, Monster", "I, the Breather", "I, the Mighty", "Lambert, Hendricks & Bavan", "Lambert, Hendricks & Ross", "Love/Hate",
            "Medeski, Martin & Wood", "Medeski, Scofield, Martin & Wood", "nothing,nowhere.", "Now, Now", "Oh, Sleeper",
            "Peter, Paul & Mary", "Sly, Slick & Wicked", "Stock, Aitken & Waterman", "The Good, the Bad & the Queen",
            "The Souther, Hillman, Furay Band", "Tyler, the Creator", "V/Vm", "West, Bruce & Laing",
        )
    }
}
