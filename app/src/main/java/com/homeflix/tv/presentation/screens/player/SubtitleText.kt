package com.homeflix.tv.presentation.screens.player

/**
 * Subtitle text cleaning, without Android (so it is unit-tested on the JVM).
 *
 * Subtitle files arrive in many shapes: SRT with HTML tags, SRT whose tags were
 * escaped twice ("&lt;i&gt;"), ASS/SSA with override blocks ("{\i1}", "{\an8}",
 * "\N"), WebVTT, OCR'd or machine-made files with stray markup. The parsers in
 * the player handle the clean cases; whatever they leave as literal text ends up
 * on screen as "<i>Hello</i>". [clean] removes every tag and keeps what the tags
 * meant: italic, bold and underline become [Run]s the player draws as styles.
 */
object SubtitleText {

    /** A stretch of [Styled.text] drawn in a style. [end] is exclusive. */
    data class Run(val start: Int, val end: Int, val bold: Boolean, val italic: Boolean, val underline: Boolean)

    data class Styled(val text: String, val runs: List<Run>) {
        val isBlank: Boolean get() = text.isBlank()
    }

    private data class Flags(val bold: Boolean, val italic: Boolean, val underline: Boolean) {
        val any: Boolean get() = bold || italic || underline
    }

    // <i>, </i>, <font color="#fff">, <br/>, <c.yellow>, <v Bob>, <00:00:01.000> (WebVTT karaoke time).
    private val HTML_TAG = Regex("""<\s*(/?)\s*([a-zA-Z][a-zA-Z0-9]*|\d{1,2}:\d{2}[:.\d]*)([^<>]*)>""")
    private val ASS_BLOCK = Regex("""\{[^{}]*\}""")
    private val NUMERIC_ENTITY = Regex("""&#(x?)([0-9a-fA-F]{1,6});""")
    private val NAMED_ENTITIES = mapOf(
        "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'",
        "&nbsp;" to " ", "&lrm;" to "", "&rlm;" to "", "&hellip;" to "…", "&mdash;" to "—",
        "&ndash;" to "–", "&lsquo;" to "‘", "&rsquo;" to "’", "&ldquo;" to "“", "&rdquo;" to "”"
    )

    /** Cleans one cue's text. Lines are trimmed, empty lines dropped. */
    fun clean(raw: String): Styled {
        // Escaped markup is decoded first so "&lt;i&gt;" becomes a real tag (twice for "&amp;lt;").
        var s = raw
        repeat(2) { s = decodeEntities(s) }
        s = s.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
            .replace("\r\n", "\n").replace('\r', '\n')

        val out = StringBuilder()
        val flagsAt = ArrayList<Flags>() // style of each output char
        var htmlBold = 0; var htmlItalic = 0; var htmlUnderline = 0
        var assBold = false; var assItalic = false; var assUnderline = false
        var drawing = false // ASS \p1: vector drawing commands, not words

        fun current() = Flags(htmlBold > 0 || assBold, htmlItalic > 0 || assItalic, htmlUnderline > 0 || assUnderline)
        fun emit(text: String) {
            if (drawing || text.isEmpty()) return
            val f = current()
            for (ch in text) { out.append(ch); flagsAt.add(f) }
        }

        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '<') {
                val m = HTML_TAG.matchAt(s, i)
                if (m != null) {
                    val closing = m.groupValues[1] == "/"
                    when (m.groupValues[2].lowercase()) {
                        "b", "strong" -> htmlBold = (htmlBold + if (closing) -1 else 1).coerceAtLeast(0)
                        "i", "em" -> htmlItalic = (htmlItalic + if (closing) -1 else 1).coerceAtLeast(0)
                        "u", "ins" -> htmlUnderline = (htmlUnderline + if (closing) -1 else 1).coerceAtLeast(0)
                        "br" -> emit("\n")
                        "p", "div" -> if (closing) emit("\n")
                        // font, span, c, v, lang, ruby, timestamps, anything else: dropped, text kept.
                    }
                    i = m.range.last + 1
                    continue
                }
            } else if (c == '{') {
                val m = ASS_BLOCK.matchAt(s, i)
                if (m != null) {
                    val body = m.value.substring(1, m.value.length - 1)
                    if (body.contains('\\')) {
                        // An ASS override block: read the styles, drop the rest (\an8, \pos, \c, \fad...).
                        for (code in body.split('\\')) {
                            val t = code.trim()
                            when {
                                t.startsWith("r") -> { // \r or \rStyleName: back to the plain style
                                    assBold = false; assItalic = false; assUnderline = false
                                }
                                t.matches(Regex("""i[01]""")) -> assItalic = t == "i1"
                                t.matches(Regex("""b\d+""")) -> assBold = t != "b0" && (t == "b1" || (t.drop(1).toIntOrNull() ?: 0) >= 600)
                                t.matches(Regex("""u[01]""")) -> assUnderline = t == "u1"
                                t.matches(Regex("""p\d+""")) -> drawing = t != "p0"
                            }
                        }
                    }
                    // A {comment} without a backslash is a translator's note in ASS: dropped too.
                    i = m.range.last + 1
                    continue
                }
            }
            emit(c.toString())
            i++
        }
        return tidy(out, flagsAt)
    }

    /** Trims lines, drops empty ones, squeezes runs of spaces; keeps each char's style. */
    private fun tidy(text: CharSequence, flags: List<Flags>): Styled {
        val chars = StringBuilder()
        val kept = ArrayList<Flags>()
        val lines = splitLines(text.length) { text[it] == '\n' }
        for ((start, end) in lines) {
            var a = start; var b = end
            while (a < b && text[a].isWhitespace()) a++
            while (b > a && text[b - 1].isWhitespace()) b--
            if (a >= b) continue
            if (chars.isNotEmpty()) { chars.append('\n'); kept.add(Flags(false, false, false)) }
            var lastSpace = false
            for (k in a until b) {
                val ch = text[k].let { if (it == '\t' || it == '\u00A0') ' ' else it }
                if (ch == ' ') { if (lastSpace) continue; lastSpace = true } else lastSpace = false
                chars.append(ch); kept.add(flags[k])
            }
        }
        val runs = ArrayList<Run>()
        var k = 0
        while (k < kept.size) {
            val f = kept[k]
            var e = k + 1
            while (e < kept.size && (kept[e] == f || chars[e] == '\n' && e + 1 < kept.size && kept[e + 1] == f)) e++
            if (f.any) runs.add(Run(k, e, f.bold, f.italic, f.underline))
            k = e
        }
        return Styled(chars.toString(), runs)
    }

    private inline fun splitLines(length: Int, isBreak: (Int) -> Boolean): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var start = 0
        for (k in 0 until length) if (isBreak(k)) { out.add(start to k); start = k + 1 }
        out.add(start to length)
        return out
    }

    fun decodeEntities(s: String): String {
        if (!s.contains('&')) return s
        var r = s
        for ((k, v) in NAMED_ENTITIES) r = r.replace(k, v, ignoreCase = true)
        return NUMERIC_ENTITY.replace(r) { m ->
            val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
            if (code == null || code !in 0..0x10FFFF) m.value else String(Character.toChars(code))
        }
    }

    /**
     * Writes styles back as tags ("<b>", "<i>", "<u>"), so a cue whose parser
     * already applied styles can go through [clean] with its literal leftovers.
     * [style] gives the style of each char of [text].
     */
    fun tagged(text: CharSequence, style: (Int) -> Triple<Boolean, Boolean, Boolean>): String {
        val sb = StringBuilder()
        var b = false; var it = false; var u = false
        for (k in text.indices) {
            val (nb, ni, nu) = style(k)
            if (u && !nu) sb.append("</u>")
            if (it && !ni) sb.append("</i>")
            if (b && !nb) sb.append("</b>")
            if (nb && !b) sb.append("<b>")
            if (ni && !it) sb.append("<i>")
            if (nu && !u) sb.append("<u>")
            b = nb; it = ni; u = nu
            sb.append(text[k])
        }
        if (u) sb.append("</u>")
        if (it) sb.append("</i>")
        if (b) sb.append("</b>")
        return sb.toString()
    }
}

/** The three subtitle sizes in Audio & Subtitles. Fractions are of the screen height. */
enum class SubtitleSize(val label: String, val fraction: Float) {
    SMALL("Small", 0.040f),
    MEDIUM("Medium", 0.048f),
    LARGE("Large", 0.058f);

    companion object {
        val DEFAULT = MEDIUM
        fun of(name: String?): SubtitleSize = entries.firstOrNull { it.name == name } ?: DEFAULT

        /** Gap under the lowest line, as a fraction of the screen height (Netflix sits low, not on the edge). */
        const val BOTTOM_PADDING = 0.055f
    }
}
