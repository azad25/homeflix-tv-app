package com.homeflix.tv.presentation.ui

import com.homeflix.tv.domain.model.Media

/**
 * Netflix-style quality labels for a title page: resolution, HDR format and
 * audio format, best first, each at most once ("4K", "Dolby Vision",
 * "Dolby Atmos", "5.1", "CC").
 *
 * Built from what the server knows: the probed stream (size, bit depth,
 * audio channels and codec) and the tags it read from the file name. A label is
 * only shown when something backs it, never guessed from the codec alone.
 */
object QualityLabels {

    fun of(media: Media): List<String> = of(
        tags = media.qualityTags,
        width = media.videoWidth,
        height = media.videoHeight,
        audioCodec = media.audioCodec,
        audioChannels = media.audioChannels,
        quality = media.quality,
        resolution = media.resolution,
        fileName = media.filePath.substringAfterLast('/'),
        hasSubtitles = media.subtitles.isNotEmpty()
    )

    fun of(
        tags: List<String> = emptyList(),
        width: Int = 0,
        height: Int = 0,
        audioCodec: String? = null,
        audioChannels: Int = 0,
        quality: String? = null,
        resolution: String? = null,
        fileName: String? = null,
        hasSubtitles: Boolean = false
    ): List<String> {
        val words = (tags + listOfNotNull(quality, resolution, fileName))
            .joinToString(" ") { it.uppercase() }
            .replace(Regex("[._\\-\\[\\]()]"), " ")
        fun has(vararg w: String) = w.any { Regex("(^|\\s)" + Regex.escape(it) + "(\\s|$)").containsMatchIn(words) }

        val labels = mutableListOf<String>()

        // Resolution: the probed size wins; otherwise the tags / file name.
        val res = when {
            width >= 3200 || height >= 1800 -> "4K"
            width >= 1200 || height >= 700 -> "HD"
            width > 0 || height > 0 -> null
            has("4K", "2160P", "UHD") -> "4K"
            has("1080P", "720P", "HD", "FHD", "FULLHD") -> "HD"
            else -> null
        }
        res?.let(labels::add)

        // HDR format, strongest first.
        when {
            has("DOLBY VISION", "DOLBYVISION", "DV", "DOVI") -> "Dolby Vision"
            has("HDR10+", "HDR10PLUS") -> "HDR10+"
            has("HDR10", "HDR") -> "HDR"
            else -> null
        }?.let(labels::add)

        // Audio: object audio first, then the channel layout.
        val codec = audioCodec.orEmpty().lowercase()
        when {
            has("ATMOS", "DOLBY ATMOS") -> "Dolby Atmos"
            has("DTS:X", "DTS X", "DTSX") -> "DTS:X"
            else -> null
        }?.let(labels::add)
        val layout = when {
            audioChannels >= 8 -> "7.1"
            audioChannels >= 6 -> "5.1"
            audioChannels > 0 -> null
            has("7 1", "7.1") -> "7.1"
            has("5 1", "5.1", "DD5 1", "DDP5 1") -> "5.1"
            else -> null
        }
        when {
            layout != null -> labels.add(layout)
            codec == "eac3" || codec == "ac3" || has("DD+", "DDP", "EAC3", "AC3") -> labels.add("Dolby Digital")
        }

        if (hasSubtitles) labels.add("CC")
        return labels.distinct()
    }
}
