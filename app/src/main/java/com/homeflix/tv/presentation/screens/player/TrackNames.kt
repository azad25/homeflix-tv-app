package com.homeflix.tv.presentation.screens.player

import java.util.Locale

// Subtitle names in the player: only the language ("English"), never the
// long OpenSubtitles release / file name. Two tracks in one language become
// "English" and "English 2"; SDH and forced tracks say so.

/** What the player knows about one subtitle track. */
data class SubtitleInfo(
    val language: String?,
    val label: String? = null,
    val forced: Boolean = false,
    val sdh: Boolean = false
)

object TrackNames {
    private val englishNames: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        for (code in Locale.getISOLanguages()) {
            val name = Locale(code).getDisplayLanguage(Locale.ENGLISH)
            if (name.isNotBlank() && !name.equals(code, true)) out[name.lowercase(Locale.US)] = name
        }
        out
    }

    /** "en", "eng", "pt-BR", "English" -> "English"; null when it isn't a language. */
    fun language(raw: String?): String? {
        val code = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("und", true) } ?: return null
        englishNames[code.lowercase(Locale.US)]?.let { return it }
        val base = code.split('-', '_').first()
        if (base.length !in 2..3 || !base.all { it.isLetter() }) return null
        val name = runCatching { Locale(base.lowercase(Locale.US)).getDisplayLanguage(Locale.ENGLISH) }.getOrNull()
        return name?.takeIf { it.isNotBlank() && !it.equals(base, true) }
    }

    /** A language spelled inside a file or release name, if any ("Show.S01E02.WEB.en.srt" -> English). */
    fun languageInName(label: String?): String? {
        if (label.isNullOrBlank()) return null
        language(label)?.let { return it }
        val words = label.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        // Full names anywhere ("English", "Brazilian Portuguese" -> Portuguese).
        words.firstNotNullOfOrNull { w -> englishNames[w.lowercase(Locale.US)]?.takeIf { w.length > 3 } }?.let { return it }
        // Short codes only near the end, where file names put them ("...WEB-DL.en.srt").
        return words.takeLast(3).reversed()
            .filter { it.length in 2..3 && it.lowercase(Locale.US) !in notCodes }
            .firstNotNullOfOrNull { language(it) }
    }

    private val notCodes = setOf("srt", "ass", "ssa", "vtt", "sub", "web", "dl", "hd", "sdh", "cc", "hi", "x", "mkv", "mp")

    private val sdhWords = Regex("(?i)(\\bsdh\\b|\\bcc\\b|hearing|\\bhi\\b)")
    private val forcedWords = Regex("(?i)\\bforced\\b")

    /** Display names for [tracks], in order, unique among themselves. */
    fun subtitleNames(tracks: List<SubtitleInfo>): List<String> {
        val base = tracks.map { t ->
            val lang = language(t.language) ?: languageInName(t.label) ?: "Subtitles"
            val tag = when {
                t.forced || (t.label != null && forcedWords.containsMatchIn(t.label)) -> " (Forced)"
                t.sdh || (t.label != null && sdhWords.containsMatchIn(t.label)) -> " (SDH)"
                else -> ""
            }
            lang + tag
        }
        val seen = HashMap<String, Int>()
        return base.map { name ->
            val n = (seen[name] ?: 0) + 1
            seen[name] = n
            if (n == 1) name else "$name $n"
        }
    }
}
