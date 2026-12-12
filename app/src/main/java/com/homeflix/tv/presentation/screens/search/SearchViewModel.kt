package com.homeflix.tv.presentation.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.homeflix.tv.data.remote.dto.toDomain
import com.homeflix.tv.domain.repository.MediaRepository
import com.homeflix.tv.presentation.screens.tvshows.TvSeries
import com.homeflix.tv.presentation.ui.Tile
import com.homeflix.tv.presentation.ui.Tiles
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class SearchState(
    val query: String = "",
    val genre: String? = null,
    val title: String = "Your Search Recommendations",
    val results: List<Tile> = emptyList(),
    val loading: Boolean = false,
    val genres: List<String> = DEFAULT_GENRES
)

private val DEFAULT_GENRES = listOf(
    "Action", "Comedy", "Drama", "Thriller", "Science Fiction", "Horror", "Romance",
    "Animation", "Crime", "Adventure", "Family", "Mystery", "Documentary"
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repo: MediaRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SearchState(loading = true))
    val state: StateFlow<SearchState> = _state.asStateFlow()
    private var recommendations: List<Tile> = emptyList()
    private var series: List<TvSeries> = emptyList()
    /** Movies loaded for recommendations, kept so a genre tap still shows movies when the server's genre list fails. */
    private var knownMovies: List<com.homeflix.tv.domain.model.Media> = emptyList()
    private var job: Job? = null

    /** A failed load must degrade to "no results", never crash the app. */
    private val guard = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("SearchVM", "search load failed", e)
        _state.update { it.copy(loading = false) }
    }

    private suspend fun <T> safe(timeoutMs: Long, block: suspend () -> T?): T? = try {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { withTimeoutOrNull(timeoutMs) { block() } }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("SearchVM", "load failed: ${e.message}")
        null
    }

    init {
        viewModelScope.launch(guard) {
            val trending = async {
                safe(6_000) { repo.getTrendingRecommendations(30).body()?.map { it.toDomain() } }.orEmpty()
            }
            val latest = async { safe(8_000) { repo.getMovies(limit = 40).first().getOrNull() }.orEmpty() }
            val shows = async { safe(10_000) { repo.getTvSeries() }.orEmpty() }
            series = shows.await().distinctBy { it.id }
            val allMovies = (trending.await() + latest.await().sortedByDescending { it.createdAt?.time ?: 0 })
                .distinctBy { it.id }
            knownMovies = allMovies
            val movies = allMovies.take(24)
            recommendations = (movies.map { Tiles.movie(it, "r") } + series.take(8).map { Tiles.series(it, "rs") })
                .distinctBy { it.key }
            if (_state.value.query.isBlank() && _state.value.genre == null) {
                _state.update { it.copy(results = recommendations, loading = false) }
            }
        }
    }

    fun type(char: String) = setQuery(_state.value.query + char)
    fun backspace() = setQuery(_state.value.query.dropLast(1))
    fun clear() = setQuery("")

    fun setQuery(q: String) {
        _state.update { it.copy(query = q, genre = null) }
        job?.cancel()
        if (q.isBlank()) {
            _state.update { it.copy(title = "Your Search Recommendations", results = recommendations, loading = false) }
            return
        }
        job = viewModelScope.launch(guard) {
            delay(300) // debounce typing
            _state.update { it.copy(loading = true) }
            val movies = safe(8_000) { repo.searchMedia(q, 40).first().getOrNull() }.orEmpty()
            val shows = series.filter { it.title.contains(q, ignoreCase = true) }
            val tiles = shows.map { Tiles.series(it, "qs") } +
                movies.distinctBy { it.seriesId ?: -it.id }.map { m ->
                    if (m.seriesId != null) {
                        series.firstOrNull { it.id == m.seriesId }?.let { Tiles.series(it, "qe") } ?: Tiles.movie(m, "q")
                    } else Tiles.movie(m, "q")
                }
            _state.update {
                it.copy(
                    title = if (tiles.isEmpty()) "No results for “$q”" else "Results for “$q”",
                    results = tiles.distinctBy { t -> t.key },
                    loading = false
                )
            }
        }
    }

    fun selectGenre(genre: String) {
        job?.cancel()
        _state.update { it.copy(genre = genre, query = "", loading = true, title = genre) }
        job = viewModelScope.launch(guard) {
            val fromServer = safe(8_000) { repo.getMediaByGenre(genre, 40, 0).first().getOrNull() }.orEmpty()
                .filter { it.seriesId == null }
            // Older servers failed the genre query and sent nothing; fall back to
            // the movies already loaded so a genre never shows series alone.
            val movies = fromServer.ifEmpty { knownMovies.filter { m -> GenreMatch.matches(genre, m.genres.map { it.name } + m.genreNames) } }
            val shows = series.filter { s -> GenreMatch.matches(genre, s.genres) }
            // The server can list a title twice; duplicate keys crash a lazy grid.
            val tiles = (movies.map { m -> Tiles.movie(m, "g") } + shows.map { s -> Tiles.series(s, "gs") }).distinctBy { it.key }
            _state.update {
                it.copy(results = tiles, title = if (tiles.isEmpty()) "Nothing in $genre yet" else genre, loading = false)
            }
        }
    }
}

/**
 * Genre names differ between movies and shows (TMDB uses "Science Fiction" for
 * movies but "Sci-Fi & Fantasy" and "Action & Adventure" for shows), so match
 * on words, with a few aliases.
 */
internal object GenreMatch {
    // Movie (TMDB) and series genre names differ: "Science Fiction" vs "Sci-Fi & Fantasy",
    // "War" vs "War & Politics". Each group lists names that mean the same thing.
    private val groups = listOf(
        listOf("science fiction", "sci fi", "scifi"),
        listOf("war", "war & politics"),
        listOf("action", "action & adventure"),
        listOf("adventure", "action & adventure")
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9& ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun parts(s: String) = norm(s).split(" & ").map { it.trim() }.filter { it.isNotEmpty() }

    private fun expand(term: String): Set<String> =
        (listOf(term) + groups.filter { term in it }.flatten()).toSet()

    /** True when any of [names] is the tapped [genre], an alias of it, or shares a part ("Sci-Fi & Fantasy" ⇄ "Science Fiction"). */
    fun matches(genre: String, names: List<String>): Boolean {
        val g = norm(genre)
        if (g.isEmpty()) return false
        val wanted = (listOf(g) + parts(g)).flatMap(::expand).toSet()
        return names.any { raw ->
            val n = norm(raw)
            n.isNotEmpty() && (listOf(n) + parts(n)).any { it in wanted }
        }
    }
}
