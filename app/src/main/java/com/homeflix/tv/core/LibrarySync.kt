package com.homeflix.tv.core

import android.os.SystemClock
import com.homeflix.tv.data.remote.api.HomeFlixApiService
import com.homeflix.tv.util.ServerConfig
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the TV knows about the server's library, so browse pages rebuild only
 * when titles actually changed.
 *
 * The server answers `GET /api/library/version` with a short fingerprint
 * (a few dozen bytes) and pushes `library_changed` over the cast socket when
 * it moves. A page remembers the version its rows were built from and rebuilds
 * once when [version] differs. Older servers have no version: there the TV
 * falls back to one quiet rebuild per [LEGACY_EVERY_MS] while idle.
 */
object LibrarySync {
    private val _version = MutableStateFlow<String?>(null)
    /** The newest library version the TV knows of; null until the first answer. */
    val version: StateFlow<String?> = _version.asStateFlow()

    private val _checks = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Asks the idle watcher to look now (socket reconnected, screen saver closed). */
    val checkRequests: SharedFlow<Unit> = _checks.asSharedFlow()

    @Volatile internal var learnedAt = 0L
    @Volatile internal var learnedFrom: String? = null

    /** The server pushed a change over the cast socket. */
    fun pushed(version: String?) {
        if (version.isNullOrBlank()) requestCheck() else learn(version)
    }

    /** Something may have changed while nobody looked. Cheap: the watcher spaces out its checks. */
    fun requestCheck() {
        _checks.tryEmit(Unit)
    }

    internal fun learn(version: String) {
        learnedAt = SystemClock.elapsedRealtime()
        learnedFrom = ServerConfig.activeApiBase
        _version.value = version
    }

    /** Servers without a version: a bucket that moves every half hour. */
    internal fun legacyVersion(): String = "legacy-" + SystemClock.elapsedRealtime() / LEGACY_EVERY_MS

    const val LEGACY_EVERY_MS = 30 * 60_000L
}

/** Asks the server for its library version, at most every [MIN_GAP_MS]. */
@Singleton
class LibraryWatcher @Inject constructor(private val api: HomeFlixApiService) {
    private val lock = Mutex()
    @Volatile private var lastAskedAt = 0L
    /** The server (base URL) that answered 404: an older server with no version. */
    @Volatile private var legacyServer: String? = null

    /**
     * The version to stamp a feed with, asked just before building it so a
     * change during the build is never missed. Shared by pages that build
     * at the same moment. Null when the server can't be reached.
     */
    suspend fun current(): String? = lock.withLock {
        val now = SystemClock.elapsedRealtime()
        val known = LibrarySync.version.value
        if (known != null && now - LibrarySync.learnedAt < SHARE_MS && LibrarySync.learnedFrom == ServerConfig.activeApiBase) {
            return@withLock known
        }
        askLocked()
    }

    /** Idle check: asks unless it asked a moment ago. */
    suspend fun check() {
        lock.withLock {
            if (SystemClock.elapsedRealtime() - lastAskedAt >= MIN_GAP_MS) askLocked()
        }
    }

    private suspend fun askLocked(): String? {
        lastAskedAt = SystemClock.elapsedRealtime()
        if (legacyServer == ServerConfig.activeApiBase) return LibrarySync.legacyVersion().also(LibrarySync::learn)
        val r = runCatching { withTimeoutOrNull(TIMEOUT_MS) { api.getLibraryVersion() } }.getOrNull() ?: return null
        val v = when {
            r.isSuccessful -> r.body()?.version?.takeIf { it.isNotBlank() }
            r.code() == 404 || r.code() == 405 -> { legacyServer = ServerConfig.activeApiBase; LibrarySync.legacyVersion() }
            else -> null
        } ?: return null
        LibrarySync.learn(v)
        return v
    }

    private companion object {
        const val MIN_GAP_MS = 20_000L
        const val SHARE_MS = 15_000L
        const val TIMEOUT_MS = 3_000L
    }
}
