package com.homeflix.tv.comingsoon

import com.homeflix.tv.presentation.ui.Tile
import com.homeflix.tv.presentation.ui.TileKind
import javax.inject.Inject
import javax.inject.Singleton

/** Home's "Coming Soon: Movies" / "Coming Soon: Series" rows (hidden when empty or unreachable). */
@Singleton
class ComingSoonHome @Inject constructor(private val repo: ComingSoonRepository) {

    suspend fun rows(): Pair<List<Tile>, List<Tile>> {
        val l = repo.lineupShared()
        return l.movies.orEmpty().map(::tile) to l.series.orEmpty().map(::tile)
    }

    companion object {
        fun tile(item: ComingSoonItem): Tile = Tile(
            key = "cs${item.mediaType}${item.tmdbId}",
            kind = TileKind.COMING,
            id = item.tmdbId,
            title = item.title,
            posterUrl = item.posterUrl.orEmpty(),
            backdropUrl = item.backdropUrl ?: item.posterUrl.orEmpty(),
            logoUrl = item.logoUrl?.takeIf { it.isNotBlank() },
            // Muted trailer on focus: only once the server has the MP4.
            previewUrl = ComingSoonRepository.trailerUrl(item),
            meta = listOfNotNull(
                ComingSoonDates.fullDate(item).takeIf { it.isNotBlank() },
                item.studio?.takeIf { it.isNotBlank() },
                item.genres?.take(2)?.joinToString(", ")?.takeIf { it.isNotBlank() }
            ).joinToString("  •  "),
            description = item.overview,
            subtitle = ComingSoonDates.cardLine(item),
            badge = item.releaseLabel?.takeIf { item.isSeries && it.isNotBlank() },
            comingKey = item.key,
            bell = item.notifyOn,
            releaseDate = ComingSoonDates.fullDate(item).takeIf { it.isNotBlank() }
        )

        /**
         * Home billboard: Coming Soon titles slide in between the library's,
         * trailers first, at most [max]. Keys are their own, so the billboard
         * and the Coming Soon row never share a preview slot.
         */
        fun heroMix(library: List<Tile>, coming: List<Tile>, max: Int = 3): List<Tile> {
            val picks = (coming.filter { it.previewUrl != null } + coming.filter { it.previewUrl == null })
                .filter { it.backdropUrl.isNotBlank() }
                .take(max)
                .map { it.copy(key = "hero-${it.key}") }
            if (picks.isEmpty()) return library
            if (library.isEmpty()) return picks
            val out = ArrayList<Tile>(library.size + picks.size)
            var c = 0
            library.forEachIndexed { i, t ->
                out += t
                // After the 1st, 3rd, 5th library title.
                if (i % 2 == 0 && c < picks.size) out += picks[c++]
            }
            while (c < picks.size) out += picks[c++]
            return out
        }
    }
}
