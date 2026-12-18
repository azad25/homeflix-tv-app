package com.homeflix.tv.presentation.screens.player

import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi

/**
 * Makes every cue look the same, whatever file or stream it came from:
 * literal tags removed (their italic/bold/underline kept), no colours, boxes or
 * sizes from the file, and dialogue placed at the bottom with our padding.
 * Cues placed near the top (signs, a second speaker) keep their place.
 * Picture subtitles (PGS/VobSub) are passed through untouched.
 */
@UnstableApi
object SubtitleCues {

    fun clean(cues: List<Cue>): List<Cue> {
        if (cues.isEmpty()) return cues
        val out = ArrayList<Cue>(cues.size)
        val bottom = ArrayList<Pair<Float, CharSequence>>()
        for (cue in cues) {
            if (cue.bitmap != null) { out.add(cue); continue }
            val text = styledText(cue.text ?: continue) ?: continue
            if (cue.verticalType == Cue.TYPE_UNSET && isBottom(cue)) {
                bottom.add(order(cue) to text)
            } else {
                out.add(
                    cue.buildUpon()
                        .setText(text)
                        .clearWindowColor()
                        .setTextSize(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
                        .setShearDegrees(0f)
                        .build()
                )
            }
        }
        if (bottom.isNotEmpty()) {
            // Several lines at once (two speakers, overlapping cues): one block, top line first,
            // so they never draw over each other.
            val joined = SpannableStringBuilder()
            bottom.sortedBy { it.first }.forEach { (_, t) ->
                if (joined.isNotEmpty()) joined.append('\n')
                joined.append(t)
            }
            out.add(Cue.Builder().setText(joined).setTextAlignment(Layout.Alignment.ALIGN_CENTER).build())
        }
        return out
    }

    /** Dialogue: no position, or placed in the lower half of the picture. */
    private fun isBottom(cue: Cue): Boolean = when {
        cue.line == Cue.DIMEN_UNSET -> true
        cue.lineType == Cue.LINE_TYPE_FRACTION -> cue.line >= 0.5f
        cue.lineType == Cue.LINE_TYPE_NUMBER -> cue.line < 0 // negative line numbers count up from the bottom
        else -> true
    }

    /** Smaller draws higher. */
    private fun order(cue: Cue): Float = when {
        cue.line == Cue.DIMEN_UNSET -> 2f
        cue.lineType == Cue.LINE_TYPE_FRACTION -> cue.line
        else -> 1f + cue.line / 1000f
    }

    /** Cleans [raw] (keeping its parser-made italic/bold/underline); null when nothing is left to show. */
    fun styledText(raw: CharSequence): CharSequence? {
        val source = if (raw is Spanned) {
            SubtitleText.tagged(raw) { i ->
                var bold = false; var italic = false; var underline = false
                raw.getSpans(i, i + 1, StyleSpan::class.java).forEach {
                    if (it.style == Typeface.BOLD || it.style == Typeface.BOLD_ITALIC) bold = true
                    if (it.style == Typeface.ITALIC || it.style == Typeface.BOLD_ITALIC) italic = true
                }
                if (raw.getSpans(i, i + 1, UnderlineSpan::class.java).isNotEmpty()) underline = true
                Triple(bold, italic, underline)
            }
        } else raw.toString()
        val styled = SubtitleText.clean(source)
        if (styled.isBlank) return null
        val sb = SpannableStringBuilder(styled.text)
        for (r in styled.runs) {
            val style = when {
                r.bold && r.italic -> Typeface.BOLD_ITALIC
                r.bold -> Typeface.BOLD
                r.italic -> Typeface.ITALIC
                else -> null
            }
            if (style != null) sb.setSpan(StyleSpan(style), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (r.underline) sb.setSpan(UnderlineSpan(), r.start, r.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }
}
