package app.lockart

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

const val SPOTIFY_PACKAGE = "com.spotify.music"

data class Track(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long
)

/**
 * The single source of truth for what Spotify is playing. It is driven by Android media session
 * callbacks, never by polling. Everything here runs on the main thread except cover processing.
 */
object PlaybackHub {
    fun interface Listener {
        fun onPlaybackChanged()
    }

    private const val PAUSE_GRACE_MS = 10 * 60 * 1000L
    private const val COVER_WAIT_MS = 1500L

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArraySet<Listener>()

    private var sessions: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var state: PlaybackState? = null
    private var pausedAt = 0L
    private var requestedKey: Int? = null

    var track: Track? = null
        private set
    var artwork: Artwork? = null
        private set
    var notificationCount = 0
        private set

    val isPlaying: Boolean
        get() = when (state?.state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> true
            else -> false
        }

    /** True while a song plays, and for ten minutes after it is paused. */
    val shouldShow: Boolean
        get() = track != null &&
            (isPlaying || SystemClock.elapsedRealtime() - pausedAt < PAUSE_GRACE_MS)

    val canSeek: Boolean get() = allows(PlaybackState.ACTION_SEEK_TO)
    val canSkipNext: Boolean get() = allows(PlaybackState.ACTION_SKIP_TO_NEXT)
    val canSkipPrevious: Boolean get() = allows(PlaybackState.ACTION_SKIP_TO_PREVIOUS)

    val positionMs: Long
        get() {
            val s = state ?: return 0L
            var position = s.position
            if (s.state == PlaybackState.STATE_PLAYING && s.lastPositionUpdateTime > 0) {
                val elapsed = SystemClock.elapsedRealtime() - s.lastPositionUpdateTime
                position += (elapsed * s.playbackSpeed).toLong()
            }
            val duration = track?.durationMs ?: 0L
            position = maxOf(0L, position)
            return if (duration > 0) minOf(position, duration) else position
        }

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun togglePlay() {
        val controls = controller?.transportControls ?: return
        if (isPlaying) controls.pause() else controls.play()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.transportControls?.seekTo(positionMs)
    }

    // Connection, managed by SpotifyListenerService.

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { attach(it.orEmpty()) }

    fun connect(context: Context, listenerComponent: ComponentName) {
        disconnect()
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, main)
            sessions = manager
            attach(manager.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            // Notification access was withdrawn while connecting.
            disconnect()
        }
    }

    fun disconnect() {
        sessions?.removeOnActiveSessionsChangedListener(sessionsListener)
        sessions = null
        attach(emptyList())
    }

    fun setNotificationCount(count: Int) {
        if (count == notificationCount) return
        notificationCount = count
        notifyListeners()
    }

    private fun attach(active: List<MediaController>) {
        val spotify = active.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        if (spotify != null && spotify.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = spotify
        if (spotify == null) {
            clear()
            return
        }
        spotify.registerCallback(callback, main)
        applyState(spotify.playbackState)
        applyMetadata(spotify.metadata)
        notifyListeners()
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            applyMetadata(metadata)
            notifyListeners()
        }

        override fun onPlaybackStateChanged(newState: PlaybackState?) {
            applyState(newState)
            notifyListeners()
        }

        override fun onSessionDestroyed() {
            controller?.unregisterCallback(this)
            controller = null
            clear()
        }
    }

    private fun clear() {
        main.removeCallbacks(dropCover)
        main.removeCallbacks(pauseExpired)
        state = null
        track = null
        artwork = null
        requestedKey = null
        notifyListeners()
    }

    private fun applyState(newState: PlaybackState?) {
        val wasPlaying = isPlaying
        state = newState
        main.removeCallbacks(pauseExpired)
        if (!isPlaying) {
            if (wasPlaying || pausedAt == 0L) pausedAt = SystemClock.elapsedRealtime()
            main.postDelayed(pauseExpired, PAUSE_GRACE_MS)
        }
    }

    private fun applyMetadata(metadata: MediaMetadata?) {
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (metadata == null || title.isEmpty()) {
            track = null
            return
        }
        track = Track(
            title = title,
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            durationMs = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        )
        val cover = listOfNotNull(
            metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART),
            metadata.getBitmap(MediaMetadata.METADATA_KEY_ART),
            metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        ).maxByOrNull { it.width }

        main.removeCallbacks(dropCover)
        if (cover == null) {
            // Spotify can send the title just before the picture, so give it a moment.
            requestedKey = null
            main.postDelayed(dropCover, COVER_WAIT_MS)
        } else {
            loadCover(cover)
        }
    }

    private fun loadCover(cover: Bitmap) {
        val key = Artwork.fingerprint(cover)
        if (key == requestedKey) return
        requestedKey = key
        if (artwork?.key == key) return
        worker.execute {
            val ready = Artwork.from(cover)
            main.post {
                // Ignore the result if the song changed again in the meantime.
                if (requestedKey == key) {
                    artwork = ready
                    notifyListeners()
                }
            }
        }
    }

    private val dropCover = Runnable {
        artwork = null
        notifyListeners()
    }

    private val pauseExpired = Runnable { notifyListeners() }

    private fun allows(action: Long): Boolean = ((state?.actions ?: 0L) and action) != 0L

    private fun notifyListeners() {
        listeners.forEach { it.onPlaybackChanged() }
    }
}
