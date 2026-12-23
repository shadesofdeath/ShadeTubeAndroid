package com.app.shadetube.localfiles.tags

/** The numbered genres of ID3v1 (and Winamp's additions), which ID3v2 and MP4 tags may refer to by number. */
object Genres {
    private val NAMES: List<String> = (
        "Blues|Classic Rock|Country|Dance|Disco|Funk|Grunge|Hip-Hop|Jazz|Metal|New Age|Oldies|Other|Pop|R&B|Rap|Reggae|Rock|" +
            "Techno|Industrial|Alternative|Ska|Death Metal|Pranks|Soundtrack|Euro-Techno|Ambient|Trip-Hop|Vocal|Jazz+Funk|Fusion|" +
            "Trance|Classical|Instrumental|Acid|House|Game|Sound Clip|Gospel|Noise|Alternative Rock|Bass|Soul|Punk|Space|Meditative|" +
            "Instrumental Pop|Instrumental Rock|Ethnic|Gothic|Darkwave|Techno-Industrial|Electronic|Pop-Folk|Eurodance|Dream|" +
            "Southern Rock|Comedy|Cult|Gangsta|Top 40|Christian Rap|Pop/Funk|Jungle|Native American|Cabaret|New Wave|Psychedelic|" +
            "Rave|Showtunes|Trailer|Lo-Fi|Tribal|Acid Punk|Acid Jazz|Polka|Retro|Musical|Rock & Roll|Hard Rock|Folk|Folk-Rock|" +
            "National Folk|Swing|Fast Fusion|Bebop|Latin|Revival|Celtic|Bluegrass|Avantgarde|Gothic Rock|Progressive Rock|" +
            "Psychedelic Rock|Symphonic Rock|Slow Rock|Big Band|Chorus|Easy Listening|Acoustic|Humour|Speech|Chanson|Opera|" +
            "Chamber Music|Sonata|Symphony|Booty Bass|Primus|Porn Groove|Satire|Slow Jam|Club|Tango|Samba|Folklore|Ballad|" +
            "Power Ballad|Rhythmic Soul|Freestyle|Duet|Punk Rock|Drum Solo|A Cappella|Euro-House|Dance Hall"
        ).split('|')

    /** "" for an unknown number (255 = none). */
    fun name(number: Int): String = NAMES.getOrElse(number) { "" }

    /** The number of a genre name; 255 (none) when it has none. */
    fun number(name: String): Int = NAMES.indexOfFirst { it.equals(name, ignoreCase = true) }.let { if (it < 0) 255 else it }

    private fun byNumber(s: String): String? = if (s.isNotEmpty() && s.length <= 3 && s.all { it in '0'..'9' }) name(s.toInt()) else null

    /** "17" -> "Rock"; anything else as it is. */
    fun plain(s: String): String = byNumber(s)?.ifEmpty { null } ?: s

    /** An ID3 genre frame's values: "Rock", "17", "(17)", "(17)(13)", "(17)Hard stuff", "((Live)" (an escaped bracket). */
    fun fromId3(values: List<String>): String {
        val out = ArrayList<String>()
        for (v in values) {
            var rest = v
            val numbered = ArrayList<String>()
            while (rest.startsWith("(") && !rest.startsWith("((")) {
                val end = rest.indexOf(')')
                val n = if (end > 0) byNumber(rest.substring(1, end)) else null
                n ?: break
                if (n.isNotEmpty()) numbered += n
                rest = rest.substring(end + 1)
            }
            if (rest.startsWith("((")) rest = rest.substring(1)
            // A text after the numbers says it more exactly.
            if (rest.isBlank()) out += numbered else out += rest.split(';').map { plain(it.trim()) }
        }
        return out.filter { it.isNotEmpty() }.distinct().joinToString("; ")
    }

    /** What an ID3 frame holds for [genre]: a leading bracket is doubled, it would announce a number. */
    fun toId3(genre: String): String = if (genre.startsWith("(")) "($genre" else genre
}
