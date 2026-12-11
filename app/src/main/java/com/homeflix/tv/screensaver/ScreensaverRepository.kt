package com.homeflix.tv.screensaver

import android.os.SystemClock
import com.homeflix.tv.comingsoon.ComingSoonItem
import com.homeflix.tv.comingsoon.ComingSoonRepository
import com.homeflix.tv.data.remote.api.HomeFlixApiService
import com.homeflix.tv.data.remote.dto.toDomain
import com.homeflix.tv.domain.model.Media
import com.homeflix.tv.domain.model.MediaType
import com.homeflix.tv.util.ApiUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The screen saver's slides. Asks the server's /api/screensaver; a server
 * without it (older HomeFlix) gets the same mix built from Coming Soon and
 * the recently added movies. Kept for a few minutes so the screen saver
 * starts instantly the next time.
 */
@Singleton
class ScreensaverRepository @Inject constructor(
    private val api: HomeFlixApiService,
    private val comingSoon: ComingSoonRepository
) {
    @Volatile private var cached: Pair<Long, List<SaverSlide>>? = null

    /** Last answer, even if old (shown while a fresh one loads). */
    fun cachedSlides(): List<SaverSlide> = cached?.second.orEmpty()

    suspend fun slides(): List<SaverSlide> {
        cached?.let { (at, l) -> if (l.isNotEmpty() && SystemClock.elapsedRealtime() - at < FRESH_MS) return l }
        val root = ApiUtils.getRootUrl()
        val fromServer = call {
            val r = api.getScreensaver(LIMIT)
            if (r.code() == 404) null else if (!r.isSuccessful) error("HTTP ${r.code()}") else r.body()?.items.orEmpty()
        }
        val list = (fromServer.getOrNull() ?: if (fromServer.isSuccess) fallback() else emptyList())
            .filter { it.key.isNotBlank() && it.title.isNotBlank() }
            .map { it.resolved(root) }
        if (list.isNotEmpty()) cached = SystemClock.elapsedRealtime() to list
        return list.ifEmpty { cachedSlides() }
    }

    /** Older servers: Coming Soon trailers + recently added movies with clips. */
    private suspend fun fallback(): List<SaverSlide> {
        val upcoming = runCatching { comingSoon.lineupShared() }.getOrNull()
            ?.let { it.movies.orEmpty() + it.series.orEmpty() }.orEmpty()
            .map(::fromComingSoon)
        val recent = call {
            val r = api.getRecentRecommendations(LIMIT)
            if (r.isSuccessful) r.body().orEmpty().map { it.toDomain() } else emptyList()
        }.getOrDefault(emptyList()).filter { it.type == MediaType.MOVIE }.map(::fromMedia)
        return mix(recent, upcoming, LIMIT)
    }

    private suspend fun <T> call(block: suspend () -> T): Result<T> = try {
        Result.success(withTimeout(8_000) { block() })
    } catch (e: Exception) {
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        Result.failure(e)
    }

    companion object {
        private const val LIMIT = 24
        private const val FRESH_MS = 10 * 60_000L

        /** Same order as the server: alternate new and upcoming, slides with video first in each. */
        fun mix(arrivals: List<SaverSlide>, upcoming: List<SaverSlide>, limit: Int): List<SaverSlide> {
            fun videoFirst(l: List<SaverSlide>) = l.filter { it.hasVideo } + l.filterNot { it.hasVideo }
            val a = videoFirst(arrivals)
            val u = videoFirst(upcoming)
            val out = LinkedHashMap<String, SaverSlide>()
            for (i in 0 until maxOf(a.size, u.size)) {
                a.getOrNull(i)?.let { out.putIfAbsent(it.key, it) }
                u.getOrNull(i)?.let { out.putIfAbsent(it.key, it) }
            }
            return out.values.take(limit)
        }

        fun fromComingSoon(c: ComingSoonItem): SaverSlide = SaverSlide(
            key = "soon:${c.mediaType}:${c.tmdbId}", kind = SaverSlide.KIND_COMING_SOON, mediaType = c.mediaType,
            tmdbId = c.tmdbId, title = c.title, tagline = c.tagline, overview = c.overview,
            year = c.releaseDate?.take(4)?.toIntOrNull() ?: 0, genres = c.genres?.take(3),
            releaseDate = c.releaseDate, releaseLabel = c.releaseLabel, daysUntil = c.daysUntil,
            posterUrl = c.posterUrl, backdropUrl = c.backdropUrl, logoUrl = c.logoUrl,
            videoUrl = ComingSoonRepository.trailerUrl(c),
            videoStart = highlight(c.trailer?.duration ?: 0.0).first, videoDuration = highlight(c.trailer?.duration ?: 0.0).second
        )

        fun fromMedia(m: Media): SaverSlide = SaverSlide(
            key = "new:${m.id}", kind = SaverSlide.KIND_NEW, mediaType = "movie", mediaId = m.id,
            title = m.title, tagline = m.tagline, overview = m.shortDesc ?: m.description,
            year = m.year ?: 0, rating = m.rating, certification = m.certification,
            genres = m.genres.map { it.name }.take(3),
            addedAt = m.createdAt?.let { d ->
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(d)
            },
            posterUrl = ApiUtils.getPosterUrl(m), backdropUrl = ApiUtils.getBackdropUrl(m), logoUrl = ApiUtils.getLogoUrl(m),
            videoUrl = if (!m.previewClipPath.isNullOrBlank() || !m.previewPath.isNullOrBlank()) ApiUtils.getPreviewClipUrl(m.id) else null
        )

        /** Same as the server: trailers start past the studio cards and play ~30 s. */
        fun highlight(durationSec: Double): Pair<Double, Double> {
            val want = 30.0
            if (durationSec <= want + 10) return 0.0 to 0.0
            val start = minOf(durationSec * 0.12, 12.0).let { if (it + want > durationSec) durationSec - want else it }
            return start to want
        }
    }
}
